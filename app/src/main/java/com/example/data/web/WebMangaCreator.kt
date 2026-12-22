package com.example.data.web

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.util.Base64
import com.example.data.model.CapturedImageDiagnostic
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.model.WebCaptureBuildResult
import com.example.data.parser.FileParserService
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

import java.io.BufferedOutputStream
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request

object WebMangaCreator {

    private const val MAX_DIAGNOSTICS_IN_MEMORY = 1000
    private const val RESUME_ROOT_DIR_NAME = "kuro_build_resume"
    private const val STALE_RESUME_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_PARSED_VISUAL_HASH_FULL_PACK = 40
    private const val MAX_CHAPTER_VISUAL_WINDOW = 160
    private const val PREFETCH_BUFFER_FILE_LIMIT = 2 * 1024 * 1024

    private val PRECOMPRESSED_ZIP_EXTS = hashSetOf(
        "jpg", "jpeg", "png", "webp", "avif", "gif", "heic", "heif", "jxl"
    )

    private val bgCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val readChunkBufferLocal = ThreadLocal.withInitial { ByteArray(256 * 1024) }

    private val httpDispatcher = Dispatcher().apply {
        maxRequests = 512
        maxRequestsPerHost = 512
    }

    private val http1Dispatcher = Dispatcher().apply {
        maxRequests = 256
        maxRequestsPerHost = 64
    }

    private val httpClient: OkHttpClient by lazy {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()
        OkHttpClient.Builder()
            .dispatcher(httpDispatcher)
            .connectionPool(ConnectionPool(256, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(7, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val http1Client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(http1Dispatcher)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(128, 5, TimeUnit.MINUTES))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(7, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val viewerHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(32, TimeUnit.SECONDS)
            .build()
    }

    private val probeHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val hostTransformMissCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val hostWorkingRefererMode = ConcurrentHashMap<String, Int>()
    private val cookieCacheByHost = ConcurrentHashMap<String, Pair<Long, String>>()
    private val viewerUrlCache = ConcurrentHashMap<String, Pair<Long, String>>()
    private val viewerFailCache = ConcurrentHashMap<String, Long>()

    private class HostTrafficState(initialLimit: Int) {
        val lock = Object()
        var maxPermits: Int = initialLimit
        var inFlight: Int = 0
        var cooldownUntilMonoMs: Long = 0L
        var consecutiveOk: Int = 0
        var consecutive403: Int = 0
        var consecutiveTransient: Int = 0
        @Volatile var everRateLimited: Boolean = false
    }

    private val hostTrafficStates = ConcurrentHashMap<String, HostTrafficState>()

    private fun extractHostKey(urlStr: String): String =
        runCatching { URL(urlStr).host?.lowercase().orEmpty() }.getOrDefault("")

    internal fun isCloudflareSensitiveGalleryHost(hostKey: String): Boolean {
        val h = hostKey.lowercase()
        return h.contains("3hentai.net") || h.contains("nhentai.net")
    }

    internal fun isCloudflareSensitiveUrl(urlStr: String): Boolean {
        if (urlStr.isBlank()) return false
        return isCloudflareSensitiveGalleryHost(extractHostKey(urlStr))
    }

    private fun hostStateFor(hostKey: String): HostTrafficState =
        hostTrafficStates.computeIfAbsent(hostKey) {
            HostTrafficState(initialLimit = if (isCloudflareSensitiveGalleryHost(hostKey)) 28 else 48)
        }

    private fun recordHostOutcome(
        urlStr: String,
        statusCode: Int? = null,
        isRateLimited: Boolean = false,
        retryAfterMs: Long = 0L,
        isTransientError: Boolean = false,
        isSuccess: Boolean = false
    ) {
        val hostKey = extractHostKey(urlStr)
        if (hostKey.isBlank()) return
        val state = hostStateFor(hostKey)
        val maxCap = if (isCloudflareSensitiveGalleryHost(hostKey)) 44 else 80
        val nowMono = System.nanoTime() / 1_000_000L
        synchronized(state.lock) {
            when {
                isSuccess -> {
                    state.consecutive403 = 0
                    state.consecutiveTransient = 0
                    state.consecutiveOk++
                    // AIMD additive increase: ramp healthy CDNs smoothly (capped lower on Cloudflare-sensitive galleries)
                    if (state.consecutiveOk >= 3 && state.maxPermits < maxCap) {
                        state.maxPermits = (state.maxPermits + 8).coerceAtMost(maxCap)
                        state.consecutiveOk = 0
                    }
                    state.lock.notifyAll()
                }
                isRateLimited || statusCode == 429 || statusCode == 503 -> {
                    state.everRateLimited = true
                    state.consecutiveOk = 0
                    state.consecutiveTransient++
                    state.maxPermits = (state.maxPermits / 2).coerceAtLeast(6)
                    val baseWait = if (retryAfterMs > 0L) retryAfterMs else 500L
                    val jitter = java.util.concurrent.ThreadLocalRandom.current().nextLong(80L, 300L)
                    val cooldown = (baseWait + jitter).coerceIn(300L, 2_500L)
                    val targetUntil = nowMono + cooldown
                    if (targetUntil > state.cooldownUntilMonoMs) {
                        state.cooldownUntilMonoMs = targetUntil
                    }
                    state.lock.notifyAll()
                }
                statusCode == 403 -> {
                    state.consecutiveOk = 0
                    state.consecutive403++
                    if (state.consecutive403 >= 5) {
                        state.everRateLimited = true
                        state.maxPermits = (state.maxPermits / 2).coerceAtLeast(4)
                        val targetUntil = nowMono + java.util.concurrent.ThreadLocalRandom.current().nextLong(350L, 850L)
                        if (targetUntil > state.cooldownUntilMonoMs) {
                            state.cooldownUntilMonoMs = targetUntil
                        }
                        state.consecutive403 = 0
                    }
                    state.lock.notifyAll()
                }
                isTransientError -> {
                    state.consecutiveOk = 0
                    state.consecutiveTransient++
                    if (state.consecutiveTransient >= 4) {
                        state.maxPermits = (state.maxPermits - 3).coerceAtLeast(3)
                        val targetUntil = nowMono + 500L
                        if (targetUntil > state.cooldownUntilMonoMs) {
                            state.cooldownUntilMonoMs = targetUntil
                        }
                        state.consecutiveTransient = 0
                    }
                    state.lock.notifyAll()
                }
            }
        }
    }

    private fun wasAnyHostRateLimited(urls: Collection<String>): Boolean {
        for (u in urls) {
            val h = extractHostKey(u)
            if (h.isNotBlank() && hostTrafficStates[h]?.everRateLimited == true) return true
        }
        return false
    }

    private fun resetHostTrafficBurstFlags(urls: Collection<String>) {
        urls.map { extractHostKey(it) }.filter { it.isNotBlank() }.distinct().forEach { h ->
            hostTrafficStates[h]?.let { st ->
                synchronized(st.lock) {
                    st.maxPermits = st.maxPermits.coerceAtLeast(4)
                    st.consecutive403 = 0
                    st.consecutiveTransient = 0
                }
            }
        }
    }

    private data class GalleryCdnPattern(
        val origin: String,
        val dirPrefix: String,
        val ext: String
    )
    private val predictableGalleryPatternCache = ConcurrentHashMap<String, GalleryCdnPattern>()

    private val threeHentaiPathRe = Regex("""^(/(?:d|data)(?:/\d+|\d+))/(\d+)(t?)\.(jpe?g|png|webp|avif)$""", RegexOption.IGNORE_CASE)
    private val nHentaiPathRe = Regex("""^(/galleries/\d+)/(\d+)(t?)\.(jpe?g|png|webp|avif|gif)(?:\.(?:jpe?g|png|webp|avif|gif))?$""", RegexOption.IGNORE_CASE)

    private fun extractGalleryCacheKey(urlStr: String): String? {
        return runCatching {
            val u = URL(urlStr)
            val host = u.host.orEmpty().lowercase()
            val path = u.path.orEmpty()
            when {
                host.contains("3hentai.net") -> {
                    val m = threeHentaiPathRe.find(path) ?: return@runCatching null
                    val idDigits = m.groupValues[1].replace(Regex("""^/(?:data|d)/?""", RegexOption.IGNORE_CASE), "")
                    if (idDigits.isNotBlank()) "3h:$idDigits" else null
                }
                host.contains("nhentai.net") -> {
                    val m = nHentaiPathRe.find(path) ?: return@runCatching null
                    val idDigits = m.groupValues[1].substringAfterLast('/')
                    if (idDigits.isNotBlank()) "nh:$idDigits" else null
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun recordPredictableGalleryPattern(urlStr: String) {
        runCatching {
            val u = URL(urlStr)
            val host = u.host.orEmpty().lowercase()
            if (Regex("""^t\d*\.""").containsMatchIn(host)) return@runCatching
            val path = u.path.orEmpty()
            val origin = "${u.protocol}://${u.authority}"
            when {
                host.contains("3hentai.net") -> {
                    val m = threeHentaiPathRe.find(path) ?: return@runCatching
                    if (m.groupValues[3].isNotEmpty()) return@runCatching // never cache thumb suffix
                    val dirPrefix = m.groupValues[1]
                    val idDigits = dirPrefix.replace(Regex("""^/(?:data|d)/?""", RegexOption.IGNORE_CASE), "")
                    val ext = m.groupValues[4].lowercase()
                    if (idDigits.isNotBlank()) {
                        predictableGalleryPatternCache["3h:$idDigits"] = GalleryCdnPattern(origin, dirPrefix, ext)
                    }
                }
                host.contains("nhentai.net") -> {
                    val m = nHentaiPathRe.find(path) ?: return@runCatching
                    if (m.groupValues[3].isNotEmpty()) return@runCatching
                    val dirPrefix = m.groupValues[1]
                    val idDigits = dirPrefix.substringAfterLast('/')
                    val ext = m.groupValues[4].lowercase()
                    if (idDigits.isNotBlank()) {
                        predictableGalleryPatternCache["nh:$idDigits"] = GalleryCdnPattern(origin, dirPrefix, ext)
                    }
                }
            }
        }
    }

    private fun predictGalleryCachedUrl(urlStr: String): String? {
        return runCatching {
            val u = URL(urlStr)
            val host = u.host.orEmpty().lowercase()
            val path = u.path.orEmpty()
            when {
                host.contains("3hentai.net") -> {
                    val m = threeHentaiPathRe.find(path) ?: return@runCatching null
                    val idDigits = m.groupValues[1].replace(Regex("""^/(?:data|d)/?""", RegexOption.IGNORE_CASE), "")
                    val pattern = predictableGalleryPatternCache["3h:$idDigits"] ?: return@runCatching null
                    val pageNum = m.groupValues[2]
                    "${pattern.origin}${pattern.dirPrefix}/$pageNum.${pattern.ext}"
                }
                host.contains("nhentai.net") -> {
                    val m = nHentaiPathRe.find(path) ?: return@runCatching null
                    val idDigits = m.groupValues[1].substringAfterLast('/')
                    val pattern = predictableGalleryPatternCache["nh:$idDigits"] ?: return@runCatching null
                    val pageNum = m.groupValues[2]
                    val isThumb = m.groupValues[3].isNotEmpty()
                    val ownExt = m.groupValues[4].lowercase()
                    val chosenExt = if (isThumb) pattern.ext else ownExt
                    "${pattern.origin}${pattern.dirPrefix}/$pageNum.$chosenExt"
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun executeCallInterruptibly(
        client: OkHttpClient,
        request: Request,
        isCancelledOrPaused: () -> Boolean,
        activeCalls: MutableSet<okhttp3.Call>? = null
    ): okhttp3.Response {
        if (isCancelledOrPaused()) {
            activeCalls?.toList()?.forEach { runCatching { it.cancel() } }
            throw InterruptedException("Cancelado")
        }
        val call = client.newCall(request)
        activeCalls?.add(call)
        try {
            if (isCancelledOrPaused()) {
                runCatching { call.cancel() }
                throw InterruptedException("Cancelado")
            }
            return call.execute()
        } catch (ioe: IOException) {
            if (isCancelledOrPaused() || call.isCanceled()) {
                throw InterruptedException("Cancelado")
            }
            throw ioe
        } finally {
            activeCalls?.remove(call)
        }
    }

    private fun <T> withHostConcurrencyPermit(
        urlStr: String,
        isCancelledOrPaused: () -> Boolean,
        maxOverride: Int = Int.MAX_VALUE,
        block: () -> T
    ): T {
        val hostKey = extractHostKey(urlStr)
        if (hostKey.isBlank()) {
            if (isCancelledOrPaused()) throw InterruptedException("Pausado")
            return block()
        }
        val state = hostStateFor(hostKey)
        var acquired = false
        try {
            synchronized(state.lock) {
                while (true) {
                    if (isCancelledOrPaused()) throw InterruptedException("Pausado")
                    val nowMono = System.nanoTime() / 1_000_000L
                    val effectiveMax = minOf(state.maxPermits, maxOverride).coerceAtLeast(1)
                    val cooldownLeft = state.cooldownUntilMonoMs - nowMono
                    if (cooldownLeft <= 0L && state.inFlight < effectiveMax) {
                        state.inFlight++
                        acquired = true
                        break
                    }
                    val waitMs = if (cooldownLeft > 0L) minOf(cooldownLeft, 25L) else 20L
                    try {
                        state.lock.wait(waitMs)
                    } catch (ie: InterruptedException) {
                        throw ie
                    }
                }
            }
            return block()
        } finally {
            if (acquired) {
                synchronized(state.lock) {
                    state.inFlight = (state.inFlight - 1).coerceAtLeast(0)
                    state.lock.notifyAll()
                }
            }
        }
    }

    private fun isLowResThumbnailDims(
        w: Int,
        h: Int,
        usedUrl: String,
        domWidth: Int = 0
    ): Boolean {
        val maxDim = maxOf(w, h)
        val minDim = minOf(w, h)
        val isThumbUrl = WebPageImageScanner.isLikelyThumbnailUrl(usedUrl) || OriginalQualityOracle.isThumbSubdomainUrl(usedUrl)
        val isWideDirectStrip = !isThumbUrl && w >= 440 && h >= 72
        if (!isWideDirectStrip && (maxDim < 440 || (minDim < 180 && maxDim < 600))) return true
        if (isThumbUrl && maxDim < 820) {
            return true
        }
        if (domWidth >= 600 && w in 1 until ((domWidth * 0.72f).toInt())) return true
        return false
    }

    private fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    private fun computeFileCrc32(file: File): Long {
        val crc = CRC32()
        val buf = readChunkBufferLocal.get() ?: ByteArray(256 * 1024)
        val ok = runCatching {
            FileInputStream(file).use { inp ->
                var read = inp.read(buf)
                while (read >= 0) {
                    if (read > 0) crc.update(buf, 0, read)
                    read = inp.read(buf)
                }
            }
        }.isSuccess
        return if (ok) crc.value else -1L
    }

    private fun appendZeroPadded(sb: StringBuilder, value: Int, width: Int) {
        val s = value.toString()
        for (i in s.length until width) sb.append('0')
        sb.append(s)
    }

    private fun formatChapterPageEntryName(folderPrefix: String?, pageNum: Int, ext: String): String {
        val sb = StringBuilder(64)
        if (!folderPrefix.isNullOrEmpty()) {
            sb.append(folderPrefix).append('/')
        }
        appendZeroPadded(sb, pageNum, 4)
        sb.append('.').append(ext)
        return sb.toString()
    }

    private fun verifyZipHasCentralDirectory(file: File): Boolean {
        if (!file.exists()) return false
        val len = file.length()
        if (len < 22L) return false
        val fastCheck = runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val tailLen = minOf(len, 65_557L).toInt()
                val tailStart = len - tailLen
                val tail = ByteArray(tailLen)
                raf.seek(tailStart)
                raf.readFully(tail)
                var eocdIdx = -1
                var i = tailLen - 22
                while (i >= 0) {
                    if (tail[i] == 0x50.toByte() &&
                        tail[i + 1] == 0x4B.toByte() &&
                        tail[i + 2] == 0x05.toByte() &&
                        tail[i + 3] == 0x06.toByte()
                    ) {
                        val commentLen = (tail[i + 20].toInt() and 0xFF) or ((tail[i + 21].toInt() and 0xFF) shl 8)
                        if (i + 22 + commentLen == tailLen) {
                            eocdIdx = i
                            break
                        }
                    }
                    i--
                }
                if (eocdIdx < 0) return@use null
                val totalEntries = (tail[eocdIdx + 10].toInt() and 0xFF) or ((tail[eocdIdx + 11].toInt() and 0xFF) shl 8)
                val cdOffset = ((tail[eocdIdx + 16].toLong() and 0xFFL)) or
                    ((tail[eocdIdx + 17].toLong() and 0xFFL) shl 8) or
                    ((tail[eocdIdx + 18].toLong() and 0xFFL) shl 16) or
                    ((tail[eocdIdx + 19].toLong() and 0xFFL) shl 24)
                if (totalEntries == 0xFFFF) null else (totalEntries > 0 && cdOffset in 0L until len)
            }
        }.getOrNull()
        if (fastCheck != null) return fastCheck
        return runCatching {
            ZipFile(file).use { zip -> zip.size() > 0 }
        }.getOrDefault(false)
    }

    internal fun sanitizeCbzFolderName(chapterTitle: String, chapterNum: Int): String {
        val cleaned = chapterTitle.trim()
            .replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '_')
            .take(48)
            .ifBlank { "Capitulo_$chapterNum" }
        return String.format(java.util.Locale.US, "%03d_%s", chapterNum, cleaned)
    }

    private fun getCachedHostCookies(urlStr: String): String {
        val hostKey = runCatching {
            val u = URL(urlStr)
            "${u.protocol}://${u.host}".lowercase()
        }.getOrDefault(urlStr)
        val now = (System.nanoTime() / 1_000_000L)
        val cached = cookieCacheByHost[hostKey]
        if (cached != null && now - cached.first < 45_000L) {
            return cached.second
        }
        val fresh = runCatching {
            android.webkit.CookieManager.getInstance()?.getCookie(urlStr)
        }.getOrNull().orEmpty()
        cookieCacheByHost[hostKey] = now to fresh
        if (cookieCacheByHost.size > 64) {
            cookieCacheByHost.entries.removeIf { now - it.value.first > 45_000L }
        }
        return fresh
    }

    private fun invalidateHostCookies(urlStr: String) {
        val hostKey = runCatching {
            val u = URL(urlStr)
            "${u.protocol}://${u.host}".lowercase()
        }.getOrDefault(urlStr)
        cookieCacheByHost.remove(hostKey)
    }

    private fun getMergedCookieHeader(urlStr: String, explicitCookies: String): String {
        val hostCookies = getCachedHostCookies(urlStr)
        if (explicitCookies.isBlank()) return hostCookies
        if (hostCookies.isBlank()) return explicitCookies
        val jar = linkedMapOf<String, String>()
        explicitCookies.split(';').forEach { part ->
            val t = part.trim()
            val eq = t.indexOf('=')
            if (eq > 0) {
                val k = t.substring(0, eq).trim()
                if (k.isNotEmpty()) jar[k] = t.substring(eq + 1).trim()
            }
        }
        hostCookies.split(';').forEach { part ->
            val t = part.trim()
            val eq = t.indexOf('=')
            if (eq > 0) {
                val k = t.substring(0, eq).trim()
                if (k.isNotEmpty()) jar[k] = t.substring(eq + 1).trim()
            }
        }
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    data class DiskStagedImageResult(
        val file: File? = null,
        val ext: String = "",
        val urlUsed: String = "",
        val width: Int = 0,
        val height: Int = 0,
        val byteSize: Long = 0L,
        val isThumbnailWarning: Boolean = false,
        val candidatesTested: Int = 0,
        val error: String? = null,
        val crc32: Long = -1L,
        val dHash: Long = 0L,
        val luminanceSpread: Int = 0,
        val hasVisualHash: Boolean = false
    )

    data class DiskCbzPageSpec(
        val id: String,
        val imageFile: File,
        val ext: String,
        val urlUsed: String,
        val width: Int,
        val height: Int,
        val byteSize: Long,
        val isThumbnailWarning: Boolean,
        val candidatesTested: Int,
        val precomputedCrc32: Long = -1L,
        val dHash: Long = 0L,
        val luminanceSpread: Int = 0,
        val hasVisualHash: Boolean = false
    )

    data class DiskCbzChapterSpec(
        val chapterNumber: Int,
        val title: String,
        val pages: List<DiskCbzPageSpec>
    )

    private data class PrefetchedZipEntryData(
        val file: File,
        val fileSize: Long,
        val crc32: Long,
        val cachedBytes: ByteArray?,
        val visualFingerprint: ImageVisualHash.VisualFingerprint?
    )

    private fun deleteDirectoryAsyncBestEffort(dir: File) {
        if (!dir.exists()) return
        val parent = dir.parentFile
        if (parent != null && parent.exists()) {
            val trashDir = File(parent, ".kuro_trash_${dir.name}_${System.nanoTime()}")
            if (runCatching { dir.renameTo(trashDir) }.getOrDefault(false)) {
                bgCleanupScope.launch {
                    runCatching { trashDir.deleteRecursively() }
                }
                return
            }
        }
        bgCleanupScope.launch {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun readFileExactUpToLimit(file: File, fileSize: Long): ByteArray? {
        if (fileSize <= 0L || fileSize > PREFETCH_BUFFER_FILE_LIMIT) return null
        val targetLen = fileSize.toInt()
        val buf = ByteArray(targetLen)
        var offset = 0
        FileInputStream(file).use { inp ->
            while (offset < targetLen) {
                val n = inp.read(buf, offset, targetLen - offset)
                if (n < 0) break
                offset += n
            }
        }
        return if (offset == targetLen) buf else buf.copyOf(offset)
    }

    private fun prefetchFileForZip(
        file: File,
        precomputedCrc: Long,
        knownSize: Long,
        knownWidth: Int,
        knownHeight: Int,
        existingDHash: Long,
        existingLuminanceSpread: Int,
        hasVisualHash: Boolean,
        computeVisualHashIfMissing: Boolean
    ): PrefetchedZipEntryData? {
        if (!file.exists()) return null
        val fileLen = if (knownSize > 0L) knownSize else file.length()
        if (fileLen <= 0L) return null
        val intSize = fileLen.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val cachedBytes = runCatching { readFileExactUpToLimit(file, fileLen) }.getOrNull()
        val crc = when {
            precomputedCrc >= 0L -> precomputedCrc
            cachedBytes != null -> computeCrc32(cachedBytes)
            else -> runCatching { computeFileCrc32(file) }.getOrDefault(-1L)
        }
        val fp = when {
            hasVisualHash -> ImageVisualHash.VisualFingerprint(
                dHash = existingDHash,
                width = knownWidth,
                height = knownHeight,
                luminanceSpread = existingLuminanceSpread,
                byteCrc32 = crc,
                byteSize = intSize
            )
            computeVisualHashIfMissing && cachedBytes != null ->
                ImageVisualHash.computeFromBytes(cachedBytes, crc32Hint = crc, knownWidth = knownWidth, knownHeight = knownHeight)
            computeVisualHashIfMissing ->
                ImageVisualHash.computeFromFile(file, crc32Hint = crc, knownWidth = knownWidth, knownHeight = knownHeight)
            else -> ImageVisualHash.VisualFingerprint(
                dHash = 0L,
                width = knownWidth,
                height = knownHeight,
                luminanceSpread = 0,
                byteCrc32 = crc,
                byteSize = intSize
            )
        }
        return PrefetchedZipEntryData(
            file = file,
            fileSize = fileLen,
            crc32 = crc,
            cachedBytes = cachedBytes,
            visualFingerprint = fp
        )
    }

    private fun putCompressedZipEntryFromPrefetched(
        zos: ZipOutputStream,
        entryName: String,
        data: PrefetchedZipEntryData,
        ioBuffer: ByteArray
    ) {
        val bytes = data.cachedBytes
        if (bytes != null) {
            putCompressedZipEntry(
                zos = zos,
                entryName = entryName,
                bytes = bytes,
                precomputedCrc = data.crc32
            )
        } else {
            putCompressedZipEntryFromFile(
                zos = zos,
                entryName = entryName,
                file = data.file,
                ioBuffer = ioBuffer,
                precomputedCrc = data.crc32,
                fileSize = data.fileSize
            )
        }
    }

    private fun putCompressedZipEntry(
        zos: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
        precomputedCrc: Long = -1L
    ) {
        val entry = ZipEntry(entryName)
        val ext = entryName.substringAfterLast('.', "").lowercase()
        if (ext in PRECOMPRESSED_ZIP_EXTS && bytes.isNotEmpty()) {
            val crc = if (precomputedCrc >= 0L) precomputedCrc else computeCrc32(bytes)
            entry.method = ZipEntry.STORED
            entry.size = bytes.size.toLong()
            entry.compressedSize = bytes.size.toLong()
            entry.crc = crc
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun putCompressedZipEntryFromFile(
        zos: ZipOutputStream,
        entryName: String,
        file: File,
        ioBuffer: ByteArray,
        precomputedCrc: Long = -1L,
        fileSize: Long = -1L
    ) {
        val entry = ZipEntry(entryName)
        val ext = entryName.substringAfterLast('.', "").lowercase()
        val sz = if (fileSize > 0L) fileSize else file.length()
        if (ext in PRECOMPRESSED_ZIP_EXTS && sz > 0L) {
            val crc = if (precomputedCrc >= 0L) precomputedCrc else computeFileCrc32(file)
            if (crc >= 0L) {
                entry.method = ZipEntry.STORED
                entry.size = sz
                entry.compressedSize = sz
                entry.crc = crc
            } else {
                entry.method = ZipEntry.DEFLATED
            }
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        FileInputStream(file).use { inp ->
            var n = inp.read(ioBuffer)
            while (n >= 0) {
                if (n > 0) zos.write(ioBuffer, 0, n)
                n = inp.read(ioBuffer)
            }
        }
        zos.closeEntry()
    }

    private data class VerifiedImagePayload(
        val bytes: ByteArray,
        val ext: String,
        val urlUsed: String,
        val width: Int,
        val height: Int,
        val isThumbnailWarning: Boolean,
        val candidatesTested: Int,
        val crc32: Long = computeCrc32(bytes),
        val visualFingerprint: ImageVisualHash.VisualFingerprint? = null
    )

    private data class FetchAttemptResult(
        val payload: VerifiedImagePayload? = null,
        val error: String? = null
    )

    suspend fun createMangaFromWebImages(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        pageUrl: String,
        userAgent: String,
        cookies: String,
        images: List<ExtractedWebImage>,
        onProgress: (completed: Int, total: Int) -> Unit,
        optimizePreset: MangaCompressionPreset? = null
    ): MangaItem {
        val singleChapter = com.example.data.model.StagedWebChapter(
            id = "ch1",
            chapterNumber = 1,
            title = "Capítulo 1",
            pageUrl = pageUrl,
            userAgent = userAgent,
            cookies = cookies,
            images = images
        )
        return createMultiChapterMangaFromWeb(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = listOf(singleChapter),
            onProgress = onProgress,
            optimizePreset = optimizePreset
        )
    }

    suspend fun createMultiChapterMangaFromWeb(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.StagedWebChapter>,
        onProgress: (completed: Int, total: Int) -> Unit,
        optimizePreset: MangaCompressionPreset? = null
    ): MangaItem {
        val result = createMultiChapterMangaWithReport(
            context = context,
            title = title,
            author = author,
            readingDirection = readingDirection,
            seriesId = seriesId,
            chapters = chapters,
            onProgress = onProgress,
            optimizePreset = optimizePreset
        )
        return result.manga
            ?: throw IllegalStateException("No se pudo descargar ninguna de las imágenes seleccionadas.")
    }

    private fun canAcceptDiagnostic(
        list: List<CapturedImageDiagnostic>,
        isThumbnailWarning: Boolean
    ): Boolean = list.size < MAX_DIAGNOSTICS_IN_MEMORY || isThumbnailWarning

    private fun recordBoundedDiagnostic(
        list: MutableList<CapturedImageDiagnostic>,
        diag: CapturedImageDiagnostic
    ) {
        if (list.size < MAX_DIAGNOSTICS_IN_MEMORY) {
            list.add(diag)
        } else if (diag.isThumbnailWarning) {
            val replaceIdx = list.indexOfFirst { !it.isThumbnailWarning }
            if (replaceIdx >= 0) {
                list[replaceIdx] = diag
            }
        }
    }

    private data class StagedPageFileMeta(
        val file: File,
        val imgIdx: Int,
        val width: Int,
        val height: Int,
        val isThumbnailWarning: Boolean,
        val crc32: Long,
        val candidatesTested: Int,
        val dHash: Long,
        val luminanceSpread: Int,
        val ext: String
    )

    private fun buildStagedPageFileName(
        imgIdx: Int,
        width: Int,
        height: Int,
        isThumbnailWarning: Boolean,
        crc32: Long,
        candidatesTested: Int,
        dHash: Long,
        luminanceSpread: Int,
        ext: String
    ): String {
        val cleanExt = ext.lowercase().ifBlank { "jpg" }
        val thumbFlag = if (isThumbnailWarning) 1 else 0
        val crcHex = java.lang.Long.toHexString(crc32)
        val dHashHex = java.lang.Long.toHexString(dHash)
        return "p_${imgIdx}_${width}x${height}_${thumbFlag}_${crcHex}_${candidatesTested}_${dHashHex}_${luminanceSpread}.$cleanExt"
    }

    private fun parseStagedPageFile(file: File): StagedPageFileMeta? {
        if (!file.isFile || file.length() <= 0L) return null
        val name = file.name
        if (name.endsWith(".tmp", ignoreCase = true) || name.endsWith(".bak", ignoreCase = true)) return null
        val dotIdx = name.lastIndexOf('.')
        if (dotIdx <= 0) return null
        val ext = name.substring(dotIdx + 1).lowercase().ifBlank { "jpg" }
        val parts = name.substring(0, dotIdx).split('_')
        if (parts.size != 8 || parts[0] != "p") return null
        val imgIdx = parts[1].toIntOrNull() ?: return null
        val dims = parts[2].split('x')
        if (dims.size != 2) return null
        val w = dims[0].toIntOrNull() ?: return null
        val h = dims[1].toIntOrNull() ?: return null
        val isThumb = parts[3] == "1"
        val crc32 = runCatching { java.lang.Long.parseUnsignedLong(parts[4], 16) }.getOrNull() ?: return null
        val cand = parts[5].toIntOrNull() ?: 1
        val dHash = runCatching { java.lang.Long.parseUnsignedLong(parts[6], 16) }.getOrNull() ?: 0L
        val spread = parts[7].toIntOrNull() ?: 0
        return StagedPageFileMeta(
            file = file,
            imgIdx = imgIdx,
            width = w,
            height = h,
            isThumbnailWarning = isThumb,
            crc32 = crc32,
            candidatesTested = cand,
            dHash = dHash,
            luminanceSpread = spread,
            ext = ext
        )
    }

    fun clearResumeStaging(context: Context, resumeKey: String? = null) {
        val resumeRoot = File(context.filesDir, RESUME_ROOT_DIR_NAME)
        if (!resumeRoot.exists()) return
        if (resumeKey.isNullOrBlank()) {
            runCatching { resumeRoot.deleteRecursively() }
        } else {
            val cleanKey = resumeKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48).ifBlank { "default" }
            runCatching { File(resumeRoot, cleanKey).deleteRecursively() }
        }
    }

    suspend fun createMultiChapterMangaWithReport(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.StagedWebChapter>,
        onProgress: (completed: Int, total: Int) -> Unit,
        onBytesProgress: (Long) -> Unit = {},
        resumeKey: String? = null,
        optimizePreset: MangaCompressionPreset? = null
    ): WebCaptureBuildResult = withContext(Dispatchers.IO) {
        val normalizedChapters = chapters.mapNotNull { ch ->
            val sel = ch.images.filter { it.selected }
            if (sel.isEmpty()) null else ch.copy(images = sel)
        }
        if (normalizedChapters.isEmpty()) {
            throw IllegalArgumentException("Selecciona al menos una imagen para crear el manga.")
        }

        val totalToDownload = normalizedChapters.sumOf { it.images.size }
        val firstUrl = normalizedChapters.first().pageUrl
        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Manga Web" }
        val cleanAuthor = author.trim().ifBlank {
            runCatching { URL(firstUrl).host.removePrefix("www.") }.getOrDefault("Web")
        }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_manga" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val cbzFile = File(filesDir, "${id}_${safeBase}.cbz")
        val coverFile = File(coversDir, "${id}_cover.jpg")

        val isResumable = !resumeKey.isNullOrBlank()
        val stageDir = if (isResumable) {
            val resumeRoot = File(context.filesDir, RESUME_ROOT_DIR_NAME).apply { mkdirs() }
            val cleanKey = resumeKey!!.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48).ifBlank { "default" }
            val staleCutoff = System.currentTimeMillis() - STALE_RESUME_MAX_AGE_MS
            resumeRoot.listFiles()?.forEach { sibling ->
                if (sibling.isDirectory && (sibling.name.startsWith(".kuro_trash_") || (sibling.name != cleanKey && sibling.lastModified() < staleCutoff))) {
                    deleteDirectoryAsyncBestEffort(sibling)
                }
            }
            File(resumeRoot, cleanKey).apply { mkdirs() }
        } else {
            context.cacheDir.listFiles()?.forEach { sibling ->
                if (sibling.isDirectory && sibling.name.startsWith(".kuro_trash_")) {
                    deleteDirectoryAsyncBestEffort(sibling)
                }
            }
            File(context.cacheDir, "kuro_cbz_stage_$id").apply { mkdirs() }
        }

        val savedPagesByChapter = Array(normalizedChapters.size) { ConcurrentHashMap<Int, StagedPageFileMeta>() }
        val resolvedUrlByChapter = Array(normalizedChapters.size) { ConcurrentHashMap<Int, String>() }
        val failedSlots = Array(normalizedChapters.size) { ConcurrentHashMap<Int, ExtractedWebImage>() }

        var alreadyDoneCount = 0
        var alreadyDoneBytes = 0L
        if (isResumable && stageDir.exists()) {
            for (chIdx in normalizedChapters.indices) {
                val chDir = File(stageDir, String.format(java.util.Locale.US, "ch_%04d", chIdx))
                if (!chDir.exists() || !chDir.isDirectory) continue
                val maxImgIdx = normalizedChapters[chIdx].images.lastIndex
                val chFiles = chDir.listFiles() ?: continue
                for (f in chFiles) {
                    if (f.name.endsWith(".tmp", ignoreCase = true)) {
                        runCatching { f.delete() }
                        continue
                    }
                    val meta = parseStagedPageFile(f) ?: continue
                    if (meta.imgIdx !in 0..maxImgIdx) continue
                    val prev = savedPagesByChapter[chIdx].putIfAbsent(meta.imgIdx, meta)
                    if (prev != null) {
                        if (meta.file.lastModified() > prev.file.lastModified()) {
                            savedPagesByChapter[chIdx][meta.imgIdx] = meta
                            alreadyDoneBytes += (meta.file.length() - prev.file.length())
                            runCatching { prev.file.delete() }
                        } else {
                            runCatching { meta.file.delete() }
                        }
                    } else {
                        alreadyDoneCount++
                        alreadyDoneBytes += meta.file.length()
                    }
                }
            }
        }

        val remainingToDownload = (totalToDownload - alreadyDoneCount).coerceAtLeast(0)
        val estimatedRequiredBytes = (remainingToDownload * 500L * 1024L) + alreadyDoneBytes
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedRequiredBytes)
        if (!diskCheck.hasEnoughSpace) {
            throw IOException("Espacio insuficiente para guardar el manga (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
        }

        val concurrency = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context)
        val resourceProfile = AdaptiveResourceManager.recommendProfile(context)

        data class PipelinedPageTask(
            val chIdx: Int,
            val imgIdx: Int,
            val stagedCh: com.example.data.model.StagedWebChapter,
            val img: ExtractedWebImage
        )

        val pendingTasks = ArrayList<PipelinedPageTask>(remainingToDownload)
        for (chIdx in normalizedChapters.indices) {
            val stagedCh = normalizedChapters[chIdx]
            val existingForCh = savedPagesByChapter[chIdx]
            for (imgIdx in stagedCh.images.indices) {
                if (!existingForCh.containsKey(imgIdx)) {
                    pendingTasks.add(
                        PipelinedPageTask(
                            chIdx = chIdx,
                            imgIdx = imgIdx,
                            stagedCh = stagedCh,
                            img = stagedCh.images[imgIdx]
                        )
                    )
                }
            }
        }

        val processedCounter = AtomicInteger(alreadyDoneCount)
        val totalBytesCounter = AtomicLong(alreadyDoneBytes)
        val lastProgressEmitMono = AtomicLong(0L)
        val lastBytesEmitMono = AtomicLong(0L)
        if (alreadyDoneCount > 0) {
            onProgress(alreadyDoneCount, totalToDownload)
            onBytesProgress(alreadyDoneBytes)
        }

        var totalSaved = 0
        var originalResCount = 0
        var smallOnlyCount = 0
        var firstSavedImageFile: File? = null
        val builtChapters = mutableListOf<MangaChapter>()
        val failedImages = mutableListOf<ExtractedWebImage>()
        val diagnostics = mutableListOf<CapturedImageDiagnostic>()

        val maxWorkers = when {
            resourceProfile.isLowRamDevice -> 20
            totalToDownload >= 1500 -> 64
            else -> 56
        }
        val workerCount = concurrency.coerceIn(12, maxWorkers).coerceAtMost(pendingTasks.size.coerceAtLeast(1))

        val tempStagingCbz = File(filesDir, "${cbzFile.name}.${System.nanoTime()}.tmp")
        var packagingSucceeded = false
        try {
            if (pendingTasks.isNotEmpty()) {
                val inFlightByChapterUrl = ConcurrentHashMap<String, CompletableDeferred<StagedPageFileMeta?>>()
                val completedChapterUrlFiles = ConcurrentHashMap<String, StagedPageFileMeta>()
                val taskChannel = Channel<PipelinedPageTask>(capacity = 512)
                val activeHttpCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()

                coroutineScope {
                    val parentJob = coroutineContext[Job]
                    val isCancelledCheck = { parentJob?.isActive == false }
                    val cancelHandle = parentJob?.invokeOnCompletion { cause ->
                        if (cause != null) {
                            activeHttpCalls.toList().forEach { call -> runCatching { call.cancel() } }
                        }
                    }

                    val producerJob = launch(Dispatchers.IO) {
                        try {
                            for (t in pendingTasks) {
                                coroutineContext.ensureActive()
                                taskChannel.send(t)
                            }
                        } finally {
                            taskChannel.close()
                        }
                    }

                    val workers = (0 until workerCount).map {
                        launch(Dispatchers.IO) {
                            for (task in taskChannel) {
                                coroutineContext.ensureActive()
                                val chDir = File(stageDir, String.format(java.util.Locale.US, "ch_%04d", task.chIdx))
                                if (!chDir.exists()) chDir.mkdirs()

                                try {
                                    val cleanUa = HiddenWebViewHost.stripWebViewToken(task.stagedCh.userAgent)
                                    val chapterReferer = task.stagedCh.pageUrl.trim()

                                    suspend fun downloadOne(): FetchAttemptResult {
                                        var out = fetchBestImageBytes(
                                            image = task.img,
                                            referer = chapterReferer,
                                            userAgent = cleanUa,
                                            cookies = task.stagedCh.cookies,
                                            context = context,
                                            isCancelledOrPaused = isCancelledCheck,
                                            activeCalls = activeHttpCalls
                                        )
                                        coroutineContext.ensureActive()
                                        val resolvedHighAlreadyLoaded = !task.img.highResUrl.isNullOrBlank() &&
                                            !WebPageImageScanner.isLikelyThumbnailUrl(task.img.highResUrl) &&
                                            out.payload?.urlUsed == normalizeFetchUrl(task.img.highResUrl, chapterReferer)
                                        val hasVerifiedDirectHighUrl = !task.img.highResUrl.isNullOrBlank() &&
                                            !WebPageImageScanner.isLikelyThumbnailUrl(task.img.highResUrl) &&
                                            !OriginalQualityOracle.isThumbSubdomainUrl(task.img.highResUrl)
                                        // Defer failed downloads with an already-resolved high-res URL to Pass 2 (gentle HTTP/1.1) & Pass 3 (WebView)
                                        // instead of stampeding all 48 Pass-1 workers into HiddenWebView simultaneously.
                                        val shouldTryViewerInPass1 = if (out.payload == null) {
                                            !hasVerifiedDirectHighUrl
                                        } else {
                                            val isValidWideStrip = !out.payload.isThumbnailWarning &&
                                                out.payload.width >= 600 && out.payload.height >= 180
                                            out.payload.isThumbnailWarning || (!isValidWideStrip && maxOf(out.payload.width, out.payload.height) < 600)
                                        }
                                        if (!task.img.isCanvasDataUri && !isCancelledCheck() &&
                                            !task.img.viewerPageUrl.isNullOrBlank() &&
                                            !resolvedHighAlreadyLoaded &&
                                            shouldTryViewerInPass1
                                        ) {
                                            val viewerUrl = task.img.viewerPageUrl.trim()
                                            val nowMs = (System.nanoTime() / 1_000_000L)
                                            val cachedViewerImg = viewerUrlCache[viewerUrl]?.let { (ts, u) ->
                                                if (nowMs - ts < 60_000L && u.isNotBlank()) u else null
                                            }
                                            val resolvedViewer = if (cachedViewerImg != null) {
                                                if (out.payload == null || maxOf(out.payload.width, out.payload.height) < 600) {
                                                    WebSeriesCrawler.ResolvedViewerImage(
                                                        viewerUrl = viewerUrl,
                                                        imageUrl = cachedViewerImg,
                                                        candidates = deriveFullResolutionCandidates(cachedViewerImg, includeSpeculative = false)
                                                    )
                                                } else null
                                            } else {
                                                runCatching {
                                                    WebSeriesCrawler.resolveViewerPageViaHiddenWebViewCoalesced(
                                                        context = context,
                                                        viewerUrl = viewerUrl,
                                                        pageReferer = chapterReferer,
                                                        adGuardEnabled = true,
                                                        skipHttpBatch = true,
                                                        timeoutMs = 22_000L
                                                    )
                                                }.getOrNull()
                                            }
                                            if (resolvedViewer != null && resolvedViewer.imageUrl.isNotBlank()) {
                                                var resolvedOut = if (cachedViewerImg == null || resolvedViewer.imageUrl != out.payload?.urlUsed) {
                                                    val upgradedImg = task.img.copy(
                                                        url = resolvedViewer.imageUrl,
                                                        highResUrl = resolvedViewer.imageUrl,
                                                        candidateUrls = (listOf(resolvedViewer.imageUrl) + resolvedViewer.candidates + task.img.candidateUrls).distinct(),
                                                        viewerPageUrl = null
                                                    )
                                                    val viewerCookies = resolvedViewer.cookies.ifBlank { task.stagedCh.cookies }
                                                    fetchBestImageBytes(
                                                        image = upgradedImg,
                                                        referer = viewerUrl,
                                                        userAgent = cleanUa,
                                                        cookies = viewerCookies,
                                                        context = context,
                                                        isCancelledOrPaused = isCancelledCheck,
                                                        activeCalls = activeHttpCalls
                                                    )
                                                } else {
                                                    FetchAttemptResult()
                                                }
                                                if (resolvedOut.payload == null && !isCancelledCheck()) {
                                                    val viewerCands = (listOf(resolvedViewer.imageUrl) + resolvedViewer.candidates).distinct().take(3)
                                                    val fetched = runCatching {
                                                        WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                                            context = context,
                                                            candidateUrls = viewerCands,
                                                            pageReferer = chapterReferer.ifBlank { viewerUrl },
                                                            adGuardEnabled = true
                                                        )
                                                    }.getOrNull()
                                                    if (fetched != null) {
                                                        val usedUrl = viewerCands.firstOrNull() ?: resolvedViewer.imageUrl
                                                        val normalized = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, usedUrl)
                                                        if (normalized != null) {
                                                            val (finalBytes, finalExt, dims) = normalized
                                                            resolvedOut = FetchAttemptResult(
                                                                payload = VerifiedImagePayload(
                                                                    bytes = finalBytes,
                                                                    ext = finalExt,
                                                                    urlUsed = usedUrl,
                                                                    width = dims.first,
                                                                    height = dims.second,
                                                                    isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, usedUrl, task.img.width),
                                                                    candidatesTested = (out.payload?.candidatesTested ?: 1) + 1
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                                val candidatePayload = resolvedOut.payload
                                                if (candidatePayload != null) {
                                                    val oldArea = out.payload?.let { it.width.toLong() * it.height.toLong() } ?: -1L
                                                    val newArea = candidatePayload.width.toLong() * candidatePayload.height.toLong()
                                                    if (out.payload == null || newArea > oldArea) {
                                                        out = FetchAttemptResult(
                                                            payload = candidatePayload.copy(
                                                                candidatesTested = maxOf(candidatePayload.candidatesTested, (out.payload?.candidatesTested ?: 0) + 1)
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        coroutineContext.ensureActive()
                                        if (out.payload == null && !task.img.isCanvasDataUri && !isCancelledCheck()) {
                                            val errLower = out.error?.lowercase().orEmpty()
                                            // Defer 429/503/timeout/reset failures to the gentle HTTP rescue pass (Pass 2)
                                            // so we don't stampede HiddenWebView with dozens of simultaneous requests.
                                            val needsImmediateWebView = errLower.contains("blob")
                                            if (needsImmediateWebView) {
                                                val fallbackCandidates = (listOfNotNull(
                                                    task.img.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                                    task.img.url.trim().takeIf { it.isNotBlank() }
                                                ) + task.img.candidateUrls.map { it.trim() }.filter { it.isNotBlank() })
                                                    .filterNot { it.startsWith("data:", ignoreCase = true) || it.startsWith("file:", ignoreCase = true) }
                                                    .distinct()
                                                    .take(3)
                                                val webViewReferer = chapterReferer.ifBlank {
                                                    task.img.viewerPageUrl?.trim().orEmpty()
                                                }
                                                if (fallbackCandidates.isNotEmpty()) {
                                                    val fetched = runCatching {
                                                        WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                                            context = context,
                                                            candidateUrls = fallbackCandidates,
                                                            pageReferer = webViewReferer,
                                                            adGuardEnabled = true
                                                        )
                                                    }.getOrNull()
                                                    if (fetched != null) {
                                                        val usedUrl = fallbackCandidates.first()
                                                        val normalized = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, usedUrl)
                                                        if (normalized != null) {
                                                            val (finalBytes, finalExt, dims) = normalized
                                                            out = FetchAttemptResult(
                                                                payload = VerifiedImagePayload(
                                                                    bytes = finalBytes,
                                                                    ext = finalExt,
                                                                    urlUsed = usedUrl,
                                                                    width = dims.first,
                                                                    height = dims.second,
                                                                    isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, usedUrl, task.img.width),
                                                                    candidatesTested = (out.payload?.candidatesTested ?: 1) + 1
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        return out
                                    }

                                    fun writePayloadAtomicallyToChapterDir(
                                        targetImgIdx: Int,
                                        payload: VerifiedImagePayload
                                    ): StagedPageFileMeta {
                                        val fp = payload.visualFingerprint ?: if (totalToDownload <= MAX_PARSED_VISUAL_HASH_FULL_PACK) {
                                            ImageVisualHash.computeFromBytes(
                                                bytes = payload.bytes,
                                                crc32Hint = payload.crc32,
                                                knownWidth = payload.width,
                                                knownHeight = payload.height
                                            )
                                        } else null
                                        val dHash = fp?.dHash ?: 0L
                                        val spread = fp?.luminanceSpread ?: 0
                                        val optResult = optimizePreset?.let { preset ->
                                            MangaStorageOptimizer.optimizeImageBytes(
                                                origBytes = payload.bytes,
                                                origExt = payload.ext,
                                                preset = preset,
                                                heavyPagesOnly = true
                                            )
                                        }
                                        val bytesToWrite = optResult?.bytes ?: payload.bytes
                                        val extToWrite = optResult?.ext ?: payload.ext
                                        val crcToWrite = if (optResult != null && optResult.wasOptimized) {
                                            computeCrc32(bytesToWrite)
                                        } else {
                                            payload.crc32
                                        }
                                        val fileName = buildStagedPageFileName(
                                            imgIdx = targetImgIdx,
                                            width = payload.width,
                                            height = payload.height,
                                            isThumbnailWarning = payload.isThumbnailWarning,
                                            crc32 = crcToWrite,
                                            candidatesTested = payload.candidatesTested,
                                            dHash = dHash,
                                            luminanceSpread = spread,
                                            ext = extToWrite
                                        )
                                        val destFile = File(chDir, fileName)
                                        val tmpFile = File(chDir, "${fileName}.${System.nanoTime()}.tmp")
                                        try {
                                            FileOutputStream(tmpFile).use { fos ->
                                                fos.write(bytesToWrite)
                                            }
                                            if (destFile.exists()) destFile.delete()
                                            if (!tmpFile.renameTo(destFile)) {
                                                tmpFile.copyTo(destFile, overwrite = true)
                                                tmpFile.delete()
                                            }
                                        } catch (t: Throwable) {
                                            runCatching { if (tmpFile.exists()) tmpFile.delete() }
                                            throw t
                                        }
                                        return StagedPageFileMeta(
                                            file = destFile,
                                            imgIdx = targetImgIdx,
                                            width = payload.width,
                                            height = payload.height,
                                            isThumbnailWarning = payload.isThumbnailWarning,
                                            crc32 = crcToWrite,
                                            candidatesTested = payload.candidatesTested,
                                            dHash = dHash,
                                            luminanceSpread = spread,
                                            ext = extToWrite
                                        )
                                    }

                                    fun copyMetaAtomicallyForIndex(
                                        srcMeta: StagedPageFileMeta,
                                        targetImgIdx: Int
                                    ): StagedPageFileMeta? {
                                        if (!srcMeta.file.exists() || srcMeta.file.length() <= 0L) return null
                                        val fileName = buildStagedPageFileName(
                                            imgIdx = targetImgIdx,
                                            width = srcMeta.width,
                                            height = srcMeta.height,
                                            isThumbnailWarning = srcMeta.isThumbnailWarning,
                                            crc32 = srcMeta.crc32,
                                            candidatesTested = srcMeta.candidatesTested,
                                            dHash = srcMeta.dHash,
                                            luminanceSpread = srcMeta.luminanceSpread,
                                            ext = srcMeta.ext
                                        )
                                        val destFile = File(chDir, fileName)
                                        val tmpFile = File(chDir, "${fileName}.${System.nanoTime()}.tmp")
                                        return runCatching {
                                            srcMeta.file.copyTo(tmpFile, overwrite = true)
                                            if (destFile.exists()) destFile.delete()
                                            if (!tmpFile.renameTo(destFile)) {
                                                tmpFile.copyTo(destFile, overwrite = true)
                                                tmpFile.delete()
                                            }
                                            srcMeta.copy(file = destFile, imgIdx = targetImgIdx)
                                        }.getOrElse {
                                            runCatching { if (tmpFile.exists()) tmpFile.delete() }
                                            null
                                        }
                                    }

                                    val dedupeUrl = (task.img.highResUrl ?: task.img.url).trim()
                                        .takeIf { it.isNotBlank() && !task.img.isCanvasDataUri && !it.startsWith("data:", true) && !it.startsWith("file:", true) }
                                        ?.let { "${task.chIdx}|$it" }

                                    var lastErrMsg: String? = null
                                    var savedMeta: StagedPageFileMeta? = null

                                    if (dedupeUrl != null) {
                                        val existingMeta = completedChapterUrlFiles[dedupeUrl]
                                        val copiedFromCompleted = existingMeta?.let { copyMetaAtomicallyForIndex(it, task.imgIdx) }
                                        if (copiedFromCompleted != null) {
                                            savedMeta = copiedFromCompleted
                                        } else {
                                            val own = CompletableDeferred<StagedPageFileMeta?>()
                                            val prev = inFlightByChapterUrl.putIfAbsent(dedupeUrl, own)
                                            if (prev != null) {
                                                val firstMeta = runCatching { prev.await() }.getOrNull()
                                                savedMeta = firstMeta?.let { copyMetaAtomicallyForIndex(it, task.imgIdx) }
                                                if (savedMeta == null) {
                                                    val res = downloadOne()
                                                    val p = res.payload
                                                    if (p != null && p.bytes.isNotEmpty()) {
                                                        savedMeta = writePayloadAtomicallyToChapterDir(task.imgIdx, p)
                                                    } else {
                                                        lastErrMsg = res.error
                                                    }
                                                }
                                            } else {
                                                try {
                                                    val res = downloadOne()
                                                    val p = res.payload
                                                    if (p != null && p.bytes.isNotEmpty()) {
                                                        val createdMeta = writePayloadAtomicallyToChapterDir(task.imgIdx, p)
                                                        savedMeta = createdMeta
                                                        resolvedUrlByChapter[task.chIdx][task.imgIdx] = p.urlUsed
                                                        if (completedChapterUrlFiles.size > 256) {
                                                            completedChapterUrlFiles.clear()
                                                        }
                                                        completedChapterUrlFiles[dedupeUrl] = createdMeta
                                                    } else {
                                                        lastErrMsg = res.error
                                                    }
                                                    own.complete(savedMeta)
                                                } catch (t: Throwable) {
                                                    own.complete(null)
                                                    throw t
                                                } finally {
                                                    inFlightByChapterUrl.remove(dedupeUrl, own)
                                                }
                                            }
                                        }
                                    } else {
                                        val res = downloadOne()
                                        val p = res.payload
                                        if (p != null && p.bytes.isNotEmpty()) {
                                            savedMeta = writePayloadAtomicallyToChapterDir(task.imgIdx, p)
                                            resolvedUrlByChapter[task.chIdx][task.imgIdx] = p.urlUsed
                                        } else {
                                            lastErrMsg = res.error
                                        }
                                    }

                                    coroutineContext.ensureActive()
                                    if (savedMeta != null) {
                                        savedPagesByChapter[task.chIdx][task.imgIdx] = savedMeta
                                        val effectiveBaseUrl = (task.img.highResUrl ?: task.img.url).trim()
                                        if (effectiveBaseUrl.isNotBlank() && !resolvedUrlByChapter[task.chIdx].containsKey(task.imgIdx)) {
                                            resolvedUrlByChapter[task.chIdx][task.imgIdx] = effectiveBaseUrl
                                        }
                                        val sz = savedMeta.file.length()
                                        val totalNow = totalBytesCounter.addAndGet(sz)
                                        val nowMono = System.nanoTime() / 1_000_000L
                                        val prevBytesMono = lastBytesEmitMono.get()
                                        if (nowMono - prevBytesMono >= 120L && lastBytesEmitMono.compareAndSet(prevBytesMono, nowMono)) {
                                            onBytesProgress(totalNow)
                                        }
                                    } else {
                                        failedSlots[task.chIdx][task.imgIdx] = task.img.copy(
                                            lastError = lastErrMsg ?: "No se pudo descargar o validar la imagen"
                                        )
                                    }

                                    val done = processedCounter.incrementAndGet()
                                    val savedCountNow = savedPagesByChapter.sumOf { it.size }
                                    val displayDone = if (done >= totalToDownload && savedCountNow < totalToDownload) {
                                        (totalToDownload - 1).coerceAtLeast(0)
                                    } else {
                                        done
                                    }
                                    val nowMono = System.nanoTime() / 1_000_000L
                                    val prevProgressMono = lastProgressEmitMono.get()
                                    if (displayDone == totalToDownload || (nowMono - prevProgressMono >= 100L && lastProgressEmitMono.compareAndSet(prevProgressMono, nowMono))) {
                                        onProgress(displayDone, totalToDownload)
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    failedSlots[task.chIdx][task.imgIdx] = task.img.copy(
                                        lastError = t.message ?: "Error al descargar imagen"
                                    )
                                    val done = processedCounter.incrementAndGet()
                                    val savedCountNow = savedPagesByChapter.sumOf { it.size }
                                    val displayDone = if (done >= totalToDownload && savedCountNow < totalToDownload) {
                                        (totalToDownload - 1).coerceAtLeast(0)
                                    } else {
                                        done
                                    }
                                    val nowMono = System.nanoTime() / 1_000_000L
                                    val prevProgressMono = lastProgressEmitMono.get()
                                    if (displayDone == totalToDownload || (nowMono - prevProgressMono >= 100L && lastProgressEmitMono.compareAndSet(prevProgressMono, nowMono))) {
                                        onProgress(displayDone, totalToDownload)
                                    }
                                }
                            }
                        }
                    }

                    producerJob.join()
                    workers.forEach { it.join() }
                    cancelHandle?.dispose()
                }
            }
            coroutineContext.ensureActive()

            // Pass 2 & Pass 3: Zero-loss recovery for any pages that failed during the fast Pass 1 burst
            // (e.g. HTTP 429/503 cooldowns, connection resets, alternate CDN paths, fresh cookies, or Cloudflare WebView).
            run {
                data class FailedRescueSlot(
                    val chIdx: Int,
                    val imgIdx: Int,
                    val stagedCh: com.example.data.model.StagedWebChapter,
                    val img: ExtractedWebImage
                )

                fun collectFailedRescueSlots(): List<FailedRescueSlot> {
                    val outList = mutableListOf<FailedRescueSlot>()
                    for (chIdx in normalizedChapters.indices) {
                        val stagedCh = normalizedChapters[chIdx]
                        val chFailed = failedSlots[chIdx]
                        val chSaved = savedPagesByChapter[chIdx]
                        chFailed.entries.sortedBy { it.key }.forEach { (imgIdx, failedImg) ->
                            if (!chSaved.containsKey(imgIdx)) {
                                outList.add(FailedRescueSlot(chIdx, imgIdx, stagedCh, failedImg))
                            }
                        }
                    }
                    return outList
                }

                fun writeRescuedPayload(slot: FailedRescueSlot, payload: VerifiedImagePayload) {
                    val chDir = File(stageDir, String.format(java.util.Locale.US, "ch_%04d", slot.chIdx))
                    if (!chDir.exists()) chDir.mkdirs()
                    val fp = payload.visualFingerprint ?: if (totalToDownload <= MAX_PARSED_VISUAL_HASH_FULL_PACK) {
                        ImageVisualHash.computeFromBytes(
                            bytes = payload.bytes,
                            crc32Hint = payload.crc32,
                            knownWidth = payload.width,
                            knownHeight = payload.height
                        )
                    } else null
                    val optResult = optimizePreset?.let { preset ->
                        MangaStorageOptimizer.optimizeImageBytes(
                            origBytes = payload.bytes,
                            origExt = payload.ext,
                            preset = preset,
                            heavyPagesOnly = true
                        )
                    }
                    val bytesToWrite = optResult?.bytes ?: payload.bytes
                    val extToWrite = optResult?.ext ?: payload.ext
                    val crcToWrite = if (optResult != null && optResult.wasOptimized) {
                        computeCrc32(bytesToWrite)
                    } else {
                        payload.crc32
                    }
                    val fileName = buildStagedPageFileName(
                        imgIdx = slot.imgIdx,
                        width = payload.width,
                        height = payload.height,
                        isThumbnailWarning = payload.isThumbnailWarning,
                        crc32 = crcToWrite,
                        candidatesTested = payload.candidatesTested,
                        dHash = fp?.dHash ?: 0L,
                        luminanceSpread = fp?.luminanceSpread ?: 0,
                        ext = extToWrite
                    )
                    val destFile = File(chDir, fileName)
                    val tmpFile = File(chDir, "${fileName}.${System.nanoTime()}.tmp")
                    try {
                        FileOutputStream(tmpFile).use { it.write(bytesToWrite) }
                        if (destFile.exists()) destFile.delete()
                        if (!tmpFile.renameTo(destFile)) {
                            tmpFile.copyTo(destFile, overwrite = true)
                            tmpFile.delete()
                        }
                    } catch (t: Throwable) {
                        runCatching { if (tmpFile.exists()) tmpFile.delete() }
                        throw t
                    }
                    savedPagesByChapter[slot.chIdx][slot.imgIdx] = StagedPageFileMeta(
                        file = destFile,
                        imgIdx = slot.imgIdx,
                        width = payload.width,
                        height = payload.height,
                        isThumbnailWarning = payload.isThumbnailWarning,
                        crc32 = crcToWrite,
                        candidatesTested = payload.candidatesTested,
                        dHash = fp?.dHash ?: 0L,
                        luminanceSpread = fp?.luminanceSpread ?: 0,
                        ext = extToWrite
                    )
                    resolvedUrlByChapter[slot.chIdx][slot.imgIdx] = payload.urlUsed
                    failedSlots[slot.chIdx].remove(slot.imgIdx)
                    val totalNow = totalBytesCounter.addAndGet(destFile.length())
                    onBytesProgress(totalNow)
                    val savedNow = savedPagesByChapter.sumOf { it.size }
                    onProgress(savedNow, totalToDownload)
                }

                val prePipeSlots = collectFailedRescueSlots().filterNot {
                    it.img.isCanvasDataUri || it.img.url.startsWith("file:", ignoreCase = true) ||
                        it.img.url.startsWith("data:image/", ignoreCase = true)
                }
                if (prePipeSlots.isNotEmpty()) {
                    val samplePreUrls = prePipeSlots.mapNotNull { it.img.highResUrl ?: it.img.url }
                    val needsChromiumFirst = samplePreUrls.any {
                        isCloudflareSensitiveGalleryHost(extractHostKey(it))
                    } || prePipeSlots.any {
                        val err = it.img.lastError.orEmpty()
                        err.contains("403") || err.contains("429") || err.contains("503") ||
                            err.contains("cloudflare", ignoreCase = true) || err.contains("html", ignoreCase = true)
                    }
                    if (needsChromiumFirst) {
                        val pipeSlotByKey = LinkedHashMap<String, FailedRescueSlot>()
                        val pipeGroups = LinkedHashMap<String, MutableList<Pair<String, List<String>>>>()
                        for (slot in prePipeSlots) {
                            val key = "${slot.chIdx}_${slot.imgIdx}"
                            val cands = (
                                listOfNotNull(
                                    slot.img.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                    slot.img.url.trim().takeIf { it.isNotBlank() }
                                ) +
                                    deriveFullResolutionCandidates(slot.img.highResUrl ?: slot.img.url, includeSpeculative = true) +
                                    slot.img.candidateUrls
                                )
                                .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                                .distinct()
                                .sortedBy { WebPageImageScanner.isLikelyThumbnailUrl(it) }
                                .take(6)
                            if (cands.isEmpty()) continue
                            val primaryOrigin = runCatching {
                                val u = URL(cands.first())
                                "${u.protocol}://${u.authority}".lowercase()
                            }.getOrDefault("")
                            if (primaryOrigin.isBlank()) continue
                            pipeSlotByKey[key] = slot
                            val groupKey = "$primaryOrigin|${slot.stagedCh.pageUrl.trim()}"
                            pipeGroups.getOrPut(groupKey) { mutableListOf() }.add(key to cands)
                        }
                        for ((groupKey, groupItems) in pipeGroups) {
                            coroutineContext.ensureActive()
                            val refPage = groupKey.substringAfter('|', "")
                            val cdnOrigin = groupKey.substringBefore('|', "")
                            val pageOrigin = runCatching {
                                val u = URL(refPage)
                                "${u.protocol}://${u.authority}".lowercase()
                            }.getOrDefault("")
                            val anchorToCdn = cdnOrigin.isNotBlank() && cdnOrigin != pageOrigin
                            runCatching {
                                ChromiumManifestAndPipeEngine.streamImagesDirectToCallbacksViaChromium(
                                    context = context,
                                    items = groupItems,
                                    pageReferer = refPage,
                                    anchorToCdnOrigin = anchorToCdn,
                                    adGuardEnabled = true,
                                    jsConcurrency = 20,
                                    onImageFetched = { slotKey, fetched ->
                                        val slot = pipeSlotByKey[slotKey] ?: return@streamImagesDirectToCallbacksViaChromium
                                        val normalized = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, fetched.urlUsed)
                                        if (normalized != null) {
                                            val (finalBytes, finalExt, dims) = normalized
                                            if (isCloudflareSensitiveGalleryHost(extractHostKey(fetched.urlUsed))) {
                                                recordPredictableGalleryPattern(fetched.urlUsed)
                                            }
                                            if (slot.img.url.isNotBlank() && !slot.img.url.equals(fetched.urlUsed, true)) {
                                                OriginalQualityOracle.recordVerifiedPair(slot.img.url, fetched.urlUsed)
                                            }
                                            writeRescuedPayload(
                                                slot,
                                                VerifiedImagePayload(
                                                    bytes = finalBytes,
                                                    ext = finalExt,
                                                    urlUsed = fetched.urlUsed,
                                                    width = dims.first,
                                                    height = dims.second,
                                                    isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, fetched.urlUsed, slot.img.width),
                                                    candidatesTested = 2
                                                )
                                            )
                                        }
                                    },
                                    onImageFailed = { _, _ -> }
                                )
                            }.onFailure { err ->
                                if (err is kotlinx.coroutines.CancellationException) throw err
                            }
                        }
                    }
                }

                val pass2Slots = collectFailedRescueSlots()
                if (pass2Slots.isNotEmpty()) {
                    val sampleUrls = pass2Slots.mapNotNull { it.img.highResUrl ?: it.img.url }
                    val isCfGalleryBatch = sampleUrls.any { isCloudflareSensitiveGalleryHost(extractHostKey(it)) }
                    val settleMs = if (wasAnyHostRateLimited(sampleUrls)) 250L else 10L
                    resetHostTrafficBurstFlags(sampleUrls)
                    runCatching { android.webkit.CookieManager.getInstance()?.flush() }
                    sampleUrls.forEach { invalidateHostCookies(it) }
                    kotlinx.coroutines.delay(settleMs)
                    val initialSaved = savedPagesByChapter.sumOf { it.size }
                    onProgress(initialSaved, totalToDownload)

                    val pass2Calls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
                    val pass2Sem = Semaphore(if (isCfGalleryBatch) 12 else 20)
                    val urlConn403Count = AtomicInteger(0)
                    coroutineScope {
                        val rescueJob = coroutineContext[Job]
                        val isRescueCancelled = { rescueJob?.isActive == false }
                        val handle = rescueJob?.invokeOnCompletion { cause ->
                            if (cause != null) pass2Calls.toList().forEach { runCatching { it.cancel() } }
                        }
                        try {
                            pass2Slots.map { slot ->
                                async(Dispatchers.IO) {
                                    pass2Sem.withPermit {
                                        if (isRescueCancelled()) return@withPermit
                                        runCatching {
                                            val cleanUa = HiddenWebViewHost.stripWebViewToken(slot.stagedCh.userAgent)
                                            val chapterReferer = slot.stagedCh.pageUrl.trim()
                                            val freshCookies = runCatching {
                                                android.webkit.CookieManager.getInstance()?.getCookie(chapterReferer).orEmpty()
                                            }.getOrDefault("").ifBlank { slot.stagedCh.cookies }
                                            val expandedCandidates = (
                                                OriginalQualityOracle.predictCandidates(slot.img.highResUrl ?: slot.img.url) +
                                                    OriginalQualityOracle.predictCandidates(slot.img.url) +
                                                    slot.img.candidateUrls +
                                                    deriveFullResolutionCandidates(slot.img.highResUrl ?: slot.img.url, includeSpeculative = true) +
                                                    deriveFullResolutionCandidates(slot.img.url, includeSpeculative = true)
                                                ).distinct()
                                            val enriched = slot.img.copy(candidateUrls = expandedCandidates)
                                            val out = fetchBestImageBytes(
                                                image = enriched,
                                                referer = chapterReferer,
                                                userAgent = cleanUa,
                                                cookies = freshCookies,
                                                context = context,
                                                isCancelledOrPaused = isRescueCancelled,
                                                activeCalls = pass2Calls,
                                                forceCheckAllCandidates = true,
                                                maxRetriesOverride = 1,
                                                preferHttp1 = true
                                            )
                                            val payload = out.payload
                                            if (payload != null && payload.bytes.isNotEmpty()) {
                                                writeRescuedPayload(slot, payload)
                                            } else {
                                                // Extra native Android HttpURLConnection rescue (different TLS/ALPN stack from OkHttp)
                                                val urlConnHit = if (urlConn403Count.get() < 8) {
                                                    expandedCandidates
                                                        .filter { it.startsWith("http", ignoreCase = true) }
                                                        .distinct()
                                                        .take(3)
                                                        .firstNotNullOfOrNull { cand ->
                                                            if (isRescueCancelled() || urlConn403Count.get() >= 8) null
                                                            else fetchImageViaHttpUrlConnection(
                                                                rawUrl = cand,
                                                                referer = chapterReferer,
                                                                userAgent = cleanUa,
                                                                cookies = freshCookies,
                                                                isCancelledOrPaused = isRescueCancelled,
                                                                onHttp403 = { urlConn403Count.incrementAndGet() }
                                                            )
                                                        }
                                                } else null
                                                val urlConnNorm = urlConnHit?.let { (b, ct, finalU) ->
                                                    validateAndNormalizeImage(b, ct, finalU)?.let { norm ->
                                                        VerifiedImagePayload(
                                                            bytes = norm.first,
                                                            ext = norm.second,
                                                            urlUsed = finalU,
                                                            width = norm.third.first,
                                                            height = norm.third.second,
                                                            isThumbnailWarning = isLowResThumbnailDims(norm.third.first, norm.third.second, finalU, slot.img.width),
                                                            candidatesTested = 2
                                                        )
                                                    }
                                                }
                                                if (urlConnNorm != null && urlConnNorm.bytes.isNotEmpty()) {
                                                    writeRescuedPayload(slot, urlConnNorm)
                                                } else if (!out.error.isNullOrBlank()) {
                                                    failedSlots[slot.chIdx][slot.imgIdx] = slot.img.copy(lastError = out.error)
                                                }
                                            }
                                        }.onFailure { err ->
                                            if (err is kotlinx.coroutines.CancellationException) throw err
                                        }
                                    }
                                }
                            }.awaitAll()
                        } finally {
                            handle?.dispose()
                        }
                    }
                }

                // Pass 3A (Proven baseline): HiddenWebView viewer resolution + page-referer coalesced WebView fetch
                val pass3Slots = collectFailedRescueSlots().filterNot {
                    it.img.isCanvasDataUri || it.img.url.startsWith("file:", ignoreCase = true) ||
                        it.img.url.startsWith("data:image/", ignoreCase = true)
                }
                if (pass3Slots.isNotEmpty()) {
                    val pass3Calls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
                    val pass3Sem = Semaphore(8)
                    coroutineScope {
                        val rescueJob = coroutineContext[Job]
                        val isRescueCancelled = { rescueJob?.isActive == false }
                        val handle = rescueJob?.invokeOnCompletion { cause ->
                            if (cause != null) pass3Calls.toList().forEach { runCatching { it.cancel() } }
                        }
                        try {
                            pass3Slots.map { slot ->
                                async(Dispatchers.IO) {
                                    pass3Sem.withPermit {
                                        if (isRescueCancelled()) return@withPermit
                                        runCatching {
                                            val cleanUa = HiddenWebViewHost.stripWebViewToken(slot.stagedCh.userAgent)
                                            val chapterReferer = slot.stagedCh.pageUrl.trim()
                                            var candidateUrls = (
                                                listOfNotNull(
                                                    slot.img.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                                    slot.img.url.trim().takeIf { it.isNotBlank() }
                                                ) +
                                                    deriveFullResolutionCandidates(slot.img.highResUrl ?: slot.img.url, includeSpeculative = false) +
                                                    slot.img.candidateUrls
                                                )
                                                .filter { it.startsWith("http", ignoreCase = true) }
                                                .distinct()
                                                .take(5)
                                            val vUrl = slot.img.viewerPageUrl?.trim().orEmpty()
                                            if (vUrl.isNotBlank() && !isRescueCancelled()) {
                                                val resolved = runCatching {
                                                    WebSeriesCrawler.resolveViewerPageViaHiddenWebViewCoalesced(
                                                        context = context,
                                                        viewerUrl = vUrl,
                                                        pageReferer = chapterReferer,
                                                        adGuardEnabled = true,
                                                        skipHttpBatch = false,
                                                        timeoutMs = 14_000L
                                                    )
                                                }.getOrNull()
                                                if (resolved != null && resolved.imageUrl.isNotBlank()) {
                                                    candidateUrls = (listOf(resolved.imageUrl) + resolved.candidates + candidateUrls).distinct().take(5)
                                                    val httpTry = fetchBestImageBytes(
                                                        image = slot.img.copy(
                                                            url = resolved.imageUrl,
                                                            highResUrl = resolved.imageUrl,
                                                            candidateUrls = candidateUrls,
                                                            viewerPageUrl = null
                                                        ),
                                                        referer = vUrl,
                                                        userAgent = cleanUa,
                                                        cookies = resolved.cookies.ifBlank { slot.stagedCh.cookies },
                                                        context = context,
                                                        isCancelledOrPaused = isRescueCancelled,
                                                        activeCalls = pass3Calls,
                                                        maxRetriesOverride = 2
                                                    )
                                                    if (httpTry.payload != null && httpTry.payload.bytes.isNotEmpty()) {
                                                        writeRescuedPayload(slot, httpTry.payload)
                                                        return@withPermit
                                                    }
                                                }
                                            }
                                            if (candidateUrls.isNotEmpty() && !isRescueCancelled()) {
                                                val fetched = runCatching {
                                                    WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                                        context = context,
                                                        candidateUrls = candidateUrls,
                                                        pageReferer = chapterReferer.ifBlank { vUrl },
                                                        adGuardEnabled = true
                                                    )
                                                }.getOrNull()
                                                if (fetched != null) {
                                                    val usedUrl = candidateUrls.first()
                                                    val normalized = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, usedUrl)
                                                    if (normalized != null) {
                                                        val (finalBytes, finalExt, dims) = normalized
                                                        writeRescuedPayload(
                                                            slot,
                                                            VerifiedImagePayload(
                                                                bytes = finalBytes,
                                                                ext = finalExt,
                                                                urlUsed = usedUrl,
                                                                width = dims.first,
                                                                height = dims.second,
                                                                isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, usedUrl, slot.img.width),
                                                                candidatesTested = 2
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }.onFailure { err ->
                                            if (err is kotlinx.coroutines.CancellationException) throw err
                                        }
                                    }
                                }
                            }.awaitAll()
                        } finally {
                            handle?.dispose()
                        }
                    }
                }

                // Pass 3B (Additive fallback): Same-Origin Chromium CDN Batch Engine strictly for leftovers still failing after Pass 3A
                // (e.g. separate CDN origins blocking cross-origin fetch/canvas via CORS).
                val pass3BSlots = collectFailedRescueSlots().filterNot {
                    it.img.isCanvasDataUri || it.img.url.startsWith("file:", ignoreCase = true) ||
                        it.img.url.startsWith("data:image/", ignoreCase = true)
                }
                if (pass3BSlots.isNotEmpty()) {
                    val slotByKey = LinkedHashMap<String, FailedRescueSlot>()
                    val groupsByOrigin = LinkedHashMap<String, MutableList<Pair<String, List<String>>>>()
                    for (slot in pass3BSlots) {
                        val key = "${slot.chIdx}_${slot.imgIdx}"
                        val cands = (
                            listOfNotNull(
                                slot.img.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                slot.img.url.trim().takeIf { it.isNotBlank() }
                            ) +
                                deriveFullResolutionCandidates(slot.img.highResUrl ?: slot.img.url, includeSpeculative = true) +
                                slot.img.candidateUrls
                            )
                            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                            .distinct()
                            .sortedBy { WebPageImageScanner.isLikelyThumbnailUrl(it) }
                            .take(6)
                        if (cands.isEmpty()) continue
                        val primaryUrl = cands.first()
                        val originKey = runCatching {
                            val u = URL(primaryUrl)
                            "${u.protocol}://${u.authority}".lowercase()
                        }.getOrDefault("")
                        if (originKey.isBlank()) continue
                        slotByKey[key] = slot
                        val groupRefKey = "$originKey|${slot.stagedCh.pageUrl.trim()}"
                        groupsByOrigin.getOrPut(groupRefKey) { mutableListOf() }.add(key to cands)
                    }
                    for ((groupRefKey, groupItems) in groupsByOrigin) {
                        coroutineContext.ensureActive()
                        val originReferer = groupRefKey.substringAfter('|', "")
                        runCatching {
                            WebSeriesCrawler.fetchImagesSameOriginBatchViaCdnWebView(
                                context = context,
                                items = groupItems,
                                pageReferer = originReferer,
                                adGuardEnabled = true,
                                jsConcurrency = 8,
                                onImageFetched = { slotKey, urlUsed, fetched ->
                                    val slot = slotByKey[slotKey] ?: return@fetchImagesSameOriginBatchViaCdnWebView
                                    val normalized = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, urlUsed)
                                    if (normalized != null) {
                                        val (finalBytes, finalExt, dims) = normalized
                                        if (isCloudflareSensitiveGalleryHost(extractHostKey(urlUsed))) {
                                            recordPredictableGalleryPattern(urlUsed)
                                        }
                                        writeRescuedPayload(
                                            slot,
                                            VerifiedImagePayload(
                                                bytes = finalBytes,
                                                ext = finalExt,
                                                urlUsed = urlUsed,
                                                width = dims.first,
                                                height = dims.second,
                                                isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, urlUsed, slot.img.width),
                                                candidatesTested = 3
                                            )
                                        )
                                    } else {
                                        failedSlots[slot.chIdx][slot.imgIdx] = slot.img.copy(
                                            lastError = detectRejectionReason(fetched.bytes, fetched.mimeType)
                                        )
                                    }
                                },
                                onImageFailed = { slotKey, errMsg ->
                                    val slot = slotByKey[slotKey] ?: return@fetchImagesSameOriginBatchViaCdnWebView
                                    if (!savedPagesByChapter[slot.chIdx].containsKey(slot.imgIdx)) {
                                        failedSlots[slot.chIdx][slot.imgIdx] = slot.img.copy(lastError = errMsg)
                                    }
                                }
                            )
                        }.onFailure { err ->
                            if (err is kotlinx.coroutines.CancellationException) throw err
                        }
                    }
                }
            }
            coroutineContext.ensureActive()

            // ChapterQualityGuard: ZERO-COST peer-quality verification & parallel rescue pass.
            // If ALL pages match or exceed the chapter median baseline, this loop finishes in <1 ms with zero network calls.
            // Any statistical thumbnail/preview outlier is automatically rescued via learned transforms, full candidate scan,
            // viewer HTML, and hidden WebView fallback — replaced ONLY when strictly superior.
            run {
                data class RescueTask(
                    val chIdx: Int,
                    val imgIdx: Int,
                    val stagedCh: com.example.data.model.StagedWebChapter,
                    val origImg: ExtractedWebImage,
                    val currentMeta: StagedPageFileMeta,
                    val currentMetric: OriginalQualityOracle.PageQualityMetric,
                    val baseline: OriginalQualityOracle.ChapterBaseline,
                    val reason: String
                )

                val rescueTasks = mutableListOf<RescueTask>()
                for (chIdx in normalizedChapters.indices) {
                    val stagedCh = normalizedChapters[chIdx]
                    val chSaved = savedPagesByChapter[chIdx]
                    if (chSaved.isEmpty()) continue
                    val chMetrics = chSaved.entries.map { (imgIdx, meta) ->
                        val urlUsed = resolvedUrlByChapter[chIdx][imgIdx]
                            ?: stagedCh.images.getOrNull(imgIdx)?.let { it.highResUrl ?: it.url }.orEmpty()
                        imgIdx to OriginalQualityOracle.PageQualityMetric(
                            id = "${chIdx}_$imgIdx",
                            width = meta.width,
                            height = meta.height,
                            byteSize = meta.file.length(),
                            urlUsed = urlUsed,
                            isThumbnailFlagged = meta.isThumbnailWarning
                        )
                    }
                    val baseline = OriginalQualityOracle.computeChapterBaseline(chMetrics.map { it.second })
                    for ((imgIdx, metric) in chMetrics) {
                        val verdict = OriginalQualityOracle.evaluatePageQuality(metric, baseline)
                        if (verdict.needsRescue) {
                            val meta = chSaved[imgIdx] ?: continue
                            val origImg = stagedCh.images.getOrNull(imgIdx) ?: continue
                            if (origImg.isCanvasDataUri || origImg.url.startsWith("file:", ignoreCase = true) ||
                                origImg.url.startsWith("data:image/", ignoreCase = true)
                            ) continue
                            val usedHost = extractHostKey(metric.urlUsed)
                            val isDirectWebtoonStrip = !meta.isThumbnailWarning &&
                                meta.width >= 600 &&
                                (usedHost.contains("pstatic.net") || usedHost.contains("webtoons.com")) &&
                                !WebPageImageScanner.isLikelyThumbnailUrl(metric.urlUsed) &&
                                !OriginalQualityOracle.isThumbSubdomainUrl(metric.urlUsed)
                            if (isDirectWebtoonStrip) continue
                            rescueTasks.add(
                                RescueTask(
                                    chIdx = chIdx,
                                    imgIdx = imgIdx,
                                    stagedCh = stagedCh,
                                    origImg = origImg,
                                    currentMeta = meta,
                                    currentMetric = metric,
                                    baseline = baseline,
                                    reason = verdict.reason
                                )
                            )
                        }
                    }
                }

                if (rescueTasks.isNotEmpty()) {
                    val rescueCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
                    val rescueSem = Semaphore(16)
                    coroutineScope {
                        val rescueJob = coroutineContext[Job]
                        val isRescueCancelled = { rescueJob?.isActive == false }
                        val rescueCancelHandle = rescueJob?.invokeOnCompletion { cause ->
                            if (cause != null) rescueCalls.toList().forEach { runCatching { it.cancel() } }
                        }
                        try {
                            rescueTasks.map { rt ->
                                async(Dispatchers.IO) {
                                    rescueSem.withPermit {
                                        if (isRescueCancelled()) return@withPermit
                                        runCatching {
                                            val chDir = File(stageDir, String.format(java.util.Locale.US, "ch_%04d", rt.chIdx))
                                            val cleanUa = HiddenWebViewHost.stripWebViewToken(rt.stagedCh.userAgent)
                                            val chapterReferer = rt.stagedCh.pageUrl.trim()
                                            val predictedFromCurrent = OriginalQualityOracle.predictCandidates(rt.currentMetric.urlUsed)
                                            val predictedFromOrig = OriginalQualityOracle.predictCandidates(rt.origImg.url)
                                            val derivedSpeculative = deriveFullResolutionCandidates(rt.origImg.url, includeSpeculative = true) +
                                                (rt.origImg.highResUrl?.let { deriveFullResolutionCandidates(it, includeSpeculative = true) } ?: emptyList())
                                            val enrichedImg = rt.origImg.copy(
                                                candidateUrls = (predictedFromCurrent + predictedFromOrig + rt.origImg.candidateUrls + derivedSpeculative)
                                                    .distinct()
                                            )
                                            val targetLong = maxOf(1000, (rt.baseline.medianLongSide * 0.85f).toInt())
                                            var rescueOut = fetchBestImageBytes(
                                                image = enrichedImg,
                                                referer = chapterReferer,
                                                userAgent = cleanUa,
                                                cookies = rt.stagedCh.cookies,
                                                context = context,
                                                isCancelledOrPaused = isRescueCancelled,
                                                activeCalls = rescueCalls,
                                                forceCheckAllCandidates = true,
                                                targetMinLongestSide = targetLong
                                            )

                                            // If still not meeting chapter baseline and viewerPageUrl exists, try hidden WebView viewer resolution
                                            val firstPayload = rescueOut.payload
                                            val firstMetric = firstPayload?.let {
                                                OriginalQualityOracle.PageQualityMetric(
                                                    id = rt.currentMetric.id,
                                                    width = it.width,
                                                    height = it.height,
                                                    byteSize = it.bytes.size.toLong(),
                                                    urlUsed = it.urlUsed,
                                                    isThumbnailFlagged = it.isThumbnailWarning
                                                )
                                            }
                                            val stillWeak = firstMetric == null ||
                                                OriginalQualityOracle.evaluatePageQuality(firstMetric, rt.baseline).needsRescue
                                            val vUrl = rt.origImg.viewerPageUrl?.trim().orEmpty()
                                            if (stillWeak && vUrl.isNotBlank() && !isRescueCancelled()) {
                                                val hiddenRes = runCatching {
                                                    WebSeriesCrawler.resolveViewerPageViaHiddenWebViewCoalesced(
                                                        context = context,
                                                        viewerUrl = vUrl,
                                                        pageReferer = chapterReferer,
                                                        adGuardEnabled = true,
                                                        skipHttpBatch = false,
                                                        timeoutMs = 25_000L
                                                    )
                                                }.getOrNull()
                                                if (hiddenRes != null && hiddenRes.imageUrl.isNotBlank()) {
                                                    val viewerUpgraded = enrichedImg.copy(
                                                        url = hiddenRes.imageUrl,
                                                        highResUrl = hiddenRes.imageUrl,
                                                        candidateUrls = (listOf(hiddenRes.imageUrl) + hiddenRes.candidates + enrichedImg.candidateUrls).distinct(),
                                                        viewerPageUrl = null
                                                    )
                                                    val vOut = fetchBestImageBytes(
                                                        image = viewerUpgraded,
                                                        referer = vUrl,
                                                        userAgent = cleanUa,
                                                        cookies = hiddenRes.cookies.ifBlank { rt.stagedCh.cookies },
                                                        context = context,
                                                        isCancelledOrPaused = isRescueCancelled,
                                                        activeCalls = rescueCalls,
                                                        forceCheckAllCandidates = true,
                                                        targetMinLongestSide = targetLong
                                                    )
                                                    val vPayload = vOut.payload
                                                    if (vPayload != null && (firstMetric == null ||
                                                            OriginalQualityOracle.isStrictlyBetterCandidate(
                                                                OriginalQualityOracle.PageQualityMetric(
                                                                    id = rt.currentMetric.id,
                                                                    width = vPayload.width,
                                                                    height = vPayload.height,
                                                                    byteSize = vPayload.bytes.size.toLong(),
                                                                    urlUsed = vPayload.urlUsed,
                                                                    isThumbnailFlagged = vPayload.isThumbnailWarning
                                                                ),
                                                                firstMetric
                                                            ))
                                                    ) {
                                                        rescueOut = vOut
                                                    }
                                                }
                                            }

                                            val candidate = rescueOut.payload ?: return@runCatching
                                            val candidateMetric = OriginalQualityOracle.PageQualityMetric(
                                                id = rt.currentMetric.id,
                                                width = candidate.width,
                                                height = candidate.height,
                                                byteSize = candidate.bytes.size.toLong(),
                                                urlUsed = candidate.urlUsed,
                                                isThumbnailFlagged = candidate.isThumbnailWarning
                                            )
                                            if (OriginalQualityOracle.isStrictlyBetterCandidate(candidateMetric, rt.currentMetric)) {
                                                // Teach the oracle this winning upgrade pattern!
                                                OriginalQualityOracle.recordVerifiedPair(rt.currentMetric.urlUsed, candidate.urlUsed)
                                                OriginalQualityOracle.recordVerifiedPair(rt.origImg.url, candidate.urlUsed)

                                                val optRes = optimizePreset?.let { preset ->
                                                    MangaStorageOptimizer.optimizeImageBytes(
                                                        origBytes = candidate.bytes,
                                                        origExt = candidate.ext,
                                                        preset = preset,
                                                        heavyPagesOnly = true
                                                    )
                                                }
                                                val bytesToWrite = optRes?.bytes ?: candidate.bytes
                                                val extToWrite = optRes?.ext ?: candidate.ext
                                                val crcToWrite = if (optRes != null && optRes.wasOptimized) {
                                                    computeCrc32(bytesToWrite)
                                                } else {
                                                    candidate.crc32
                                                }
                                                val fp = if (totalToDownload <= MAX_PARSED_VISUAL_HASH_FULL_PACK) {
                                                    ImageVisualHash.computeFromBytes(
                                                        bytes = bytesToWrite,
                                                        crc32Hint = crcToWrite,
                                                        knownWidth = candidate.width,
                                                        knownHeight = candidate.height
                                                    )
                                                } else null
                                                val stillThumb = isLowResThumbnailDims(candidate.width, candidate.height, candidate.urlUsed, rt.origImg.width)
                                                val newFileName = buildStagedPageFileName(
                                                    imgIdx = rt.imgIdx,
                                                    width = candidate.width,
                                                    height = candidate.height,
                                                    isThumbnailWarning = stillThumb,
                                                    crc32 = crcToWrite,
                                                    candidatesTested = candidate.candidatesTested + rt.currentMeta.candidatesTested,
                                                    dHash = fp?.dHash ?: 0L,
                                                    luminanceSpread = fp?.luminanceSpread ?: 0,
                                                    ext = extToWrite
                                                )
                                                val destFile = File(chDir, newFileName)
                                                val tmpFile = File(chDir, "${newFileName}.${System.nanoTime()}.tmp")
                                                FileOutputStream(tmpFile).use { it.write(bytesToWrite) }
                                                if (destFile.exists()) destFile.delete()
                                                if (!tmpFile.renameTo(destFile)) {
                                                    tmpFile.copyTo(destFile, overwrite = true)
                                                    tmpFile.delete()
                                                }
                                                val oldBytesLen = rt.currentMeta.file.length()
                                                if (rt.currentMeta.file.absolutePath != destFile.absolutePath) {
                                                    runCatching { rt.currentMeta.file.delete() }
                                                }
                                                savedPagesByChapter[rt.chIdx][rt.imgIdx] = StagedPageFileMeta(
                                                    file = destFile,
                                                    imgIdx = rt.imgIdx,
                                                    width = candidate.width,
                                                    height = candidate.height,
                                                    isThumbnailWarning = stillThumb,
                                                    crc32 = crcToWrite,
                                                    candidatesTested = candidate.candidatesTested + rt.currentMeta.candidatesTested,
                                                    dHash = fp?.dHash ?: 0L,
                                                    luminanceSpread = fp?.luminanceSpread ?: 0,
                                                    ext = extToWrite
                                                )
                                                resolvedUrlByChapter[rt.chIdx][rt.imgIdx] = candidate.urlUsed
                                                totalBytesCounter.addAndGet(bytesToWrite.size.toLong() - oldBytesLen)
                                                KuroDiagnostics.record(
                                                    operation = "quality_oracle",
                                                    stage = "RESCUE_UPGRADED",
                                                    message = "Cap.${rt.chIdx + 1} Pág.${rt.imgIdx + 1}: ${rt.currentMeta.width}x${rt.currentMeta.height} -> ${candidate.width}x${candidate.height} (${rt.reason})"
                                                )
                                            }
                                        }
                                    }
                                }
                            }.awaitAll()
                        } finally {
                            rescueCancelHandle?.dispose()
                        }
                    }
                }
            }

            onBytesProgress(totalBytesCounter.get())
            onProgress(totalToDownload, totalToDownload)

            // Empaquetado paralelo (prefetch IO multi-hilo con RAM acotada + escritura secuencial STORED en ZIP)
            data class StagedZipSlot(
                val chIdx: Int,
                val imgIdx: Int,
                val origImg: ExtractedWebImage,
                val meta: StagedPageFileMeta?,
                val failedImg: ExtractedWebImage?,
                val deferred: CompletableDeferred<PrefetchedZipEntryData?>?
            )

            val prefetchWorkerCount = Runtime.getRuntime().availableProcessors().coerceIn(4, 8)
            val maxInFlightPrefetch = if (resourceProfile.isLowRamDevice) 16 else 40
            val prefetchSlotSem = Semaphore(maxInFlightPrefetch)
            val workChannel = Channel<StagedZipSlot>(Channel.UNLIMITED)
            val orderedChannel = Channel<StagedZipSlot>(Channel.UNLIMITED)

            val ioBuffer = ByteArray(512 * 1024)
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempStagingCbz), 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(Deflater.BEST_SPEED)
                coroutineScope {
                    val parentJob = coroutineContext[Job]
                    val producerJob = launch(Dispatchers.IO) {
                        try {
                            for (chIdx in normalizedChapters.indices) {
                                val stagedCh = normalizedChapters[chIdx]
                                val chSavedMap = savedPagesByChapter[chIdx]
                                val chFailedMap = failedSlots[chIdx]
                                for (imgIdx in stagedCh.images.indices) {
                                    coroutineContext.ensureActive()
                                    val origImg = stagedCh.images[imgIdx]
                                    val meta = chSavedMap[imgIdx]
                                    if (meta == null) {
                                        orderedChannel.send(
                                            StagedZipSlot(
                                                chIdx = chIdx,
                                                imgIdx = imgIdx,
                                                origImg = origImg,
                                                meta = null,
                                                failedImg = chFailedMap[imgIdx] ?: origImg.copy(lastError = "No se pudo descargar o validar la imagen"),
                                                deferred = null
                                            )
                                        )
                                    } else {
                                        prefetchSlotSem.acquire()
                                        val deferred = CompletableDeferred<PrefetchedZipEntryData?>()
                                        val slot = StagedZipSlot(
                                            chIdx = chIdx,
                                            imgIdx = imgIdx,
                                            origImg = origImg,
                                            meta = meta,
                                            failedImg = null,
                                            deferred = deferred
                                        )
                                        workChannel.send(slot)
                                        orderedChannel.send(slot)
                                    }
                                }
                            }
                        } finally {
                            workChannel.close()
                            orderedChannel.close()
                        }
                    }

                    val prefetchWorkers = (0 until prefetchWorkerCount).map {
                        launch(Dispatchers.IO) {
                            for (slot in workChannel) {
                                val meta = slot.meta
                                if (meta == null) {
                                    slot.deferred?.complete(null)
                                    continue
                                }
                                try {
                                    if (parentJob?.isActive == false) {
                                        slot.deferred?.cancel()
                                        continue
                                    }
                                    val data = runCatching {
                                        prefetchFileForZip(
                                            file = meta.file,
                                            precomputedCrc = meta.crc32,
                                            knownSize = -1L,
                                            knownWidth = meta.width,
                                            knownHeight = meta.height,
                                            existingDHash = meta.dHash,
                                            existingLuminanceSpread = meta.luminanceSpread,
                                            hasVisualHash = true,
                                            computeVisualHashIfMissing = false
                                        )
                                    }.getOrNull()
                                    slot.deferred?.complete(data)
                                } catch (t: Throwable) {
                                    slot.deferred?.completeExceptionally(t)
                                }
                            }
                        }
                    }

                    val seenExactKeys = HashSet<ImageVisualHash.ExactDuplicateKey>()
                    val recentVisualFingerprints = ArrayDeque<ImageVisualHash.VisualFingerprint>(MAX_CHAPTER_VISUAL_WINDOW)
                    var currentChIdx = -1
                    var currentChNum = 0
                    var currentChStartPage = 1
                    var currentChPageCount = 0
                    var currentFolderName = ""

                    fun finishCurrentChapter() {
                        if (currentChIdx >= 0 && currentChPageCount > 0) {
                            val stagedCh = normalizedChapters[currentChIdx]
                            builtChapters.add(
                                MangaChapter(
                                    id = "${id}_ch$currentChNum",
                                    mangaId = id,
                                    title = stagedCh.title.trim().ifBlank { "Capítulo $currentChNum" },
                                    chapterNumber = currentChNum,
                                    pageCount = currentChPageCount,
                                    currentPage = currentChStartPage,
                                    isRead = false,
                                    startPage = currentChStartPage,
                                    endPage = totalSaved
                                )
                            )
                        }
                    }

                    try {
                        for (slot in orderedChannel) {
                            coroutineContext.ensureActive()
                            if (slot.chIdx != currentChIdx) {
                                finishCurrentChapter()
                                currentChIdx = slot.chIdx
                                currentChNum = slot.chIdx + 1
                                currentChStartPage = totalSaved + 1
                                currentChPageCount = 0
                                currentFolderName = sanitizeCbzFolderName(normalizedChapters[slot.chIdx].title, currentChNum)
                                seenExactKeys.clear()
                                recentVisualFingerprints.clear()
                            }

                            val meta = slot.meta
                            val prefetched = try {
                                slot.deferred?.await()
                            } finally {
                                if (slot.deferred != null) prefetchSlotSem.release()
                            }

                            if (meta == null || prefetched == null || prefetched.fileSize <= 0L) {
                                failedImages.add(
                                    slot.failedImg ?: slot.origImg.copy(lastError = "No se pudo descargar o validar la imagen")
                                )
                                continue
                            }

                            val origImg = slot.origImg
                            val fileBytesLen = prefetched.fileSize
                            val fp = prefetched.visualFingerprint
                            var dupReason: String? = null
                            if (fp != null) {
                                if (fp.byteCrc32 >= 0L) {
                                    val exactKey = ImageVisualHash.ExactDuplicateKey(fp.byteCrc32, fp.byteSize, fp.width, fp.height)
                                    if (!seenExactKeys.add(exactKey)) {
                                        dupReason = "Duplicado técnico exacto (CRC32=${fp.byteCrc32}, ${fp.width}×${fp.height})"
                                    }
                                }
                                if (dupReason == null) {
                                    val visualDup = recentVisualFingerprints.firstNotNullOfOrNull { prevFp ->
                                        ImageVisualHash.isVisualDuplicateOnly(prevFp, fp).takeIf { it.isDuplicate }
                                    }
                                    if (visualDup != null) {
                                        dupReason = visualDup.reason
                                    } else {
                                        if (recentVisualFingerprints.size >= MAX_CHAPTER_VISUAL_WINDOW) {
                                            recentVisualFingerprints.removeFirst()
                                        }
                                        recentVisualFingerprints.addLast(fp)
                                    }
                                }
                            }
                            if (dupReason != null) {
                                KuroDiagnostics.record(
                                    operation = "image_dedup",
                                    stage = "VISUAL_DEDUP",
                                    message = "Descartado duplicado en Cap. $currentChNum: $dupReason (${KuroDiagnostics.sanitizeUrl(origImg.highResUrl ?: origImg.url)})"
                                )
                                continue
                            }

                            totalSaved++
                            currentChPageCount++
                            if (meta.isThumbnailWarning) smallOnlyCount++ else originalResCount++
                            if (firstSavedImageFile == null) {
                                firstSavedImageFile = meta.file
                            }

                            if (canAcceptDiagnostic(diagnostics, meta.isThumbnailWarning)) {
                                recordBoundedDiagnostic(
                                    diagnostics,
                                    CapturedImageDiagnostic(
                                        id = origImg.id,
                                        urlUsed = origImg.highResUrl ?: origImg.url,
                                        width = meta.width,
                                        height = meta.height,
                                        byteSize = fileBytesLen.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                        format = meta.ext.uppercase(),
                                        isThumbnailWarning = meta.isThumbnailWarning,
                                        candidatesTested = meta.candidatesTested,
                                        note = buildString {
                                            if (meta.isThumbnailWarning) {
                                                append("Solo disponible en baja resolución (${meta.width}x${meta.height} px · ${fileBytesLen / 1024} KB)")
                                            } else {
                                                append("${meta.width}x${meta.height} px · ${fileBytesLen / 1024} KB")
                                            }
                                            if (origImg.width >= 600 && meta.width > 0 && meta.width < origImg.width / 2) {
                                                append(" · Aviso: origen DOM declaraba ${origImg.width}x${origImg.height} px")
                                            }
                                        }
                                    )
                                )
                            }

                            val entryName = formatChapterPageEntryName(currentFolderName, currentChPageCount, meta.ext)
                            putCompressedZipEntryFromPrefetched(
                                zos = zos,
                                entryName = entryName,
                                data = prefetched,
                                ioBuffer = ioBuffer
                            )
                        }
                        finishCurrentChapter()
                    } finally {
                        producerJob.cancel()
                        prefetchWorkers.forEach { it.cancel() }
                    }
                }
            }
            coroutineContext.ensureActive()

            if (totalSaved == 0) {
                runCatching { tempStagingCbz.delete() }
                if (!isResumable || alreadyDoneCount == 0) {
                    deleteDirectoryAsyncBestEffort(stageDir)
                }
                return@withContext WebCaptureBuildResult(
                    manga = null,
                    savedCount = 0,
                    requestedCount = totalToDownload,
                    originalResCount = 0,
                    smallOnlyCount = 0,
                    diagnostics = diagnostics,
                    failedImages = failedImages
                )
            }

            val isValidZip = verifyZipHasCentralDirectory(tempStagingCbz)
            if (!isValidZip || !tempStagingCbz.renameTo(cbzFile)) {
                throw IOException("El archivo CBZ generado no superó la verificación final.")
            }
            packagingSucceeded = true

            firstSavedImageFile?.let { file ->
                runCatching {
                    FileInputStream(file).buffered().use { stream ->
                        FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                    }
                }
            }

            KuroDiagnostics.record(
                operation = "cbz_builder",
                stage = "GUARDADO_CBZ",
                message = "Manga CBZ guardado progresivamente ($totalSaved/$totalToDownload págs., conc=$workerCount, resumido=$alreadyDoneCount)"
            )
        } catch (t: Throwable) {
            runCatching { if (tempStagingCbz.exists()) tempStagingCbz.delete() }
            throw t
        } finally {
            if (packagingSucceeded || !isResumable) {
                deleteDirectoryAsyncBestEffort(stageDir)
            }
        }

        val manga = MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.cbz",
            author = cleanAuthor,
            description = buildString {
                append("Capturado desde $firstUrl ($totalSaved páginas · ${builtChapters.size} capítulo(s)).")
                if (smallOnlyCount > 0) {
                    append(" Aviso: $smallOnlyCount imagen(es) solo estaban disponibles en resolución baja/miniatura.")
                }
            },
            format = SupportedFormat.CBZ,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = totalSaved,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Web", "CBZ"),
            genre = "Web",
            readingDirection = readingDirection,
            fileSize = cbzFile.length(),
            isFavorite = false,
            chapters = builtChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = cbzFile.absolutePath
        )

        WebCaptureBuildResult(
            manga = manga,
            savedCount = totalSaved,
            requestedCount = totalToDownload,
            originalResCount = originalResCount,
            smallOnlyCount = smallOnlyCount,
            diagnostics = diagnostics,
            failedImages = failedImages
        )
    }

    suspend fun appendRecoveredImagesToCbz(
        context: Context,
        existingManga: MangaItem,
        imagesToRetry: List<ExtractedWebImage>,
        referer: String,
        userAgent: String,
        cookies: String,
        onProgress: (completed: Int, total: Int) -> Unit
    ): WebCaptureBuildResult = withContext(Dispatchers.IO) {
        val cbzPath = existingManga.internalFilePath
            ?: throw IllegalStateException("El archivo CBZ interno no existe.")
        val cbzFile = File(cbzPath)
        if (!cbzFile.exists()) {
            throw IllegalStateException("El archivo CBZ no fue encontrado en almacenamiento interno.")
        }

        val workerCount = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context)
            .coerceIn(24, 64)
            .coerceAtMost(imagesToRetry.size.coerceAtLeast(1))
        val doneCounter = AtomicInteger(0)
        val results = coroutineScope {
            val sem = Semaphore(workerCount)
            imagesToRetry.mapIndexed { idx, img ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        coroutineContext.ensureActive()
                        var outcome = fetchBestImageBytes(img, referer, userAgent, cookies, context = context)
                        if (!img.isCanvasDataUri && !img.viewerPageUrl.isNullOrBlank() &&
                            (outcome.payload == null || outcome.payload?.isThumbnailWarning == true)
                        ) {
                            val viewerUrl = img.viewerPageUrl.trim()
                            val resolvedViewer = runCatching {
                                WebSeriesCrawler.resolveViewerPageViaHiddenWebViewCoalesced(
                                    context = context,
                                    viewerUrl = viewerUrl,
                                    pageReferer = referer,
                                    adGuardEnabled = true
                                )
                            }.getOrNull()
                            if (resolvedViewer != null && resolvedViewer.imageUrl.isNotBlank()) {
                                val upgradedImg = img.copy(
                                    url = resolvedViewer.imageUrl,
                                    highResUrl = resolvedViewer.imageUrl,
                                    candidateUrls = (listOf(resolvedViewer.imageUrl) + resolvedViewer.candidates + img.candidateUrls).distinct(),
                                    viewerPageUrl = null
                                )
                                val resolvedOut = fetchBestImageBytes(
                                    image = upgradedImg,
                                    referer = viewerUrl,
                                    userAgent = userAgent,
                                    cookies = resolvedViewer.cookies.ifBlank { cookies },
                                    context = context
                                )
                                val candPayload = resolvedOut.payload
                                if (candPayload != null) {
                                    val oldArea = outcome.payload?.let { it.width.toLong() * it.height.toLong() } ?: -1L
                                    val newArea = candPayload.width.toLong() * candPayload.height.toLong()
                                    if (outcome.payload == null || newArea > oldArea) {
                                        outcome = resolvedOut
                                    }
                                }
                            }
                        }
                        if (outcome.payload == null && !img.isCanvasDataUri) {
                            val errLower = outcome.error?.lowercase().orEmpty()
                            val shouldTryWebView = errLower.contains("403") ||
                                errLower.contains("401") ||
                                errLower.contains("429") ||
                                errLower.contains("503") ||
                                errLower.contains("html") ||
                                errLower.contains("blob") ||
                                errLower.contains("sin respuesta") ||
                                errLower.contains("denegado") ||
                                errLower.contains("cloudflare")
                            if (shouldTryWebView) {
                                val fallbackCandidates = (listOfNotNull(
                                    img.highResUrl?.trim()?.takeIf { it.isNotBlank() },
                                    img.url.trim().takeIf { it.isNotBlank() }
                                ) + img.candidateUrls.map { it.trim() }.filter { it.isNotBlank() })
                                    .filterNot { it.startsWith("data:", true) || it.startsWith("file:", true) }
                                    .distinct()
                                    .take(3)
                                val webViewReferer = referer.trim().ifBlank { img.viewerPageUrl?.trim().orEmpty() }
                                if (fallbackCandidates.isNotEmpty()) {
                                    val fetched = runCatching {
                                        WebSeriesCrawler.fetchFirstValidImageViaWebViewCoalesced(
                                            context = context,
                                            candidateUrls = fallbackCandidates,
                                            pageReferer = webViewReferer,
                                            adGuardEnabled = true
                                        )
                                    }.getOrNull()
                                    if (fetched != null) {
                                        val usedUrl = fallbackCandidates.first()
                                        val norm = validateAndNormalizeImage(fetched.bytes, fetched.mimeType, usedUrl)
                                        if (norm != null) {
                                            val (finalBytes, finalExt, dims) = norm
                                            outcome = FetchAttemptResult(
                                                payload = VerifiedImagePayload(
                                                    bytes = finalBytes,
                                                    ext = finalExt,
                                                    urlUsed = usedUrl,
                                                    width = dims.first,
                                                    height = dims.second,
                                                    isThumbnailWarning = isLowResThumbnailDims(dims.first, dims.second, usedUrl, img.width),
                                                    candidatesTested = (outcome.payload?.candidatesTested ?: 1) + 1
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        onProgress(doneCounter.incrementAndGet(), imagesToRetry.size)
                        Triple(idx, img, outcome)
                    }
                }
            }.awaitAll().sortedBy { it.first }
        }

        val recovered = mutableListOf<VerifiedImagePayload>()
        val stillFailed = mutableListOf<ExtractedWebImage>()
        val diagnostics = mutableListOf<CapturedImageDiagnostic>()
        var originalResCount = 0
        var smallOnlyCount = 0

        results.forEach { (_, img, outcome) ->
            val data = outcome.payload
            if (data != null && data.bytes.isNotEmpty()) {
                recovered.add(data)
                if (data.isThumbnailWarning) smallOnlyCount++ else originalResCount++
                diagnostics.add(
                    CapturedImageDiagnostic(
                        id = img.id,
                        urlUsed = data.urlUsed,
                        width = data.width,
                        height = data.height,
                        byteSize = data.bytes.size,
                        format = data.ext.uppercase(),
                        isThumbnailWarning = data.isThumbnailWarning,
                        candidatesTested = data.candidatesTested
                    )
                )
            } else {
                stillFailed.add(img.copy(lastError = outcome.error ?: "Error persistente al descargar"))
            }
        }

        if (recovered.isEmpty()) {
            return@withContext WebCaptureBuildResult(
                manga = existingManga,
                savedCount = 0,
                requestedCount = imagesToRetry.size,
                originalResCount = 0,
                smallOnlyCount = 0,
                diagnostics = diagnostics,
                failedImages = stillFailed
            )
        }

        val tempOut = File(cbzFile.parentFile, "${cbzFile.nameWithoutExtension}_tmp_${System.currentTimeMillis()}.cbz")
        val existingCount = existingManga.pageCount
        val copyBuf = ByteArray(512 * 1024)
        ZipFile(cbzFile).use { zf ->
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempOut), 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(Deflater.BEST_SPEED)
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val outEntry = ZipEntry(entry.name)
                    val ext = entry.name.substringAfterLast('.', "").lowercase()
                    if (entry.method == ZipEntry.STORED && entry.crc >= 0L && entry.size >= 0L) {
                        outEntry.method = ZipEntry.STORED
                        outEntry.size = entry.size
                        outEntry.compressedSize = entry.size
                        outEntry.crc = entry.crc
                        zos.putNextEntry(outEntry)
                        zf.getInputStream(entry).use { inp ->
                            var n = inp.read(copyBuf)
                            while (n >= 0) {
                                if (n > 0) zos.write(copyBuf, 0, n)
                                n = inp.read(copyBuf)
                            }
                        }
                        zos.closeEntry()
                    } else if (ext in PRECOMPRESSED_ZIP_EXTS) {
                        val entryBytes = zf.getInputStream(entry).use { it.readBytes() }
                        putCompressedZipEntry(zos, entry.name, entryBytes)
                    } else {
                        outEntry.method = ZipEntry.DEFLATED
                        zos.putNextEntry(outEntry)
                        zf.getInputStream(entry).use { inp ->
                            var n = inp.read(copyBuf)
                            while (n >= 0) {
                                if (n > 0) zos.write(copyBuf, 0, n)
                                n = inp.read(copyBuf)
                            }
                        }
                        zos.closeEntry()
                    }
                }
                recovered.forEachIndexed { idx, item ->
                    val entryNum = existingCount + idx + 1
                    putCompressedZipEntry(
                        zos,
                        formatChapterPageEntryName("z_recovered", entryNum, item.ext),
                        item.bytes
                    )
                }
            }
        }
        if (cbzFile.delete()) {
            tempOut.renameTo(cbzFile)
        } else {
            tempOut.copyTo(cbzFile, overwrite = true)
            tempOut.delete()
        }

        val newTotal = existingCount + recovered.size
        val updatedChapters = if (existingManga.chapters.isNotEmpty()) {
            existingManga.chapters.mapIndexed { idx, ch ->
                if (idx == existingManga.chapters.lastIndex) {
                    ch.copy(
                        pageCount = ch.pageCount + recovered.size,
                        endPage = newTotal
                    )
                } else ch
            }
        } else {
            listOf(
                MangaChapter(
                    id = "${existingManga.id}_ch1",
                    mangaId = existingManga.id,
                    title = "Capítulo 1",
                    chapterNumber = 1,
                    pageCount = newTotal,
                    currentPage = 1,
                    startPage = 1,
                    endPage = newTotal
                )
            )
        }

        val updated = existingManga.copy(
            pageCount = newTotal,
            fileSize = cbzFile.length(),
            chapters = updatedChapters
        )
        WebCaptureBuildResult(
            manga = updated,
            savedCount = recovered.size,
            requestedCount = imagesToRetry.size,
            originalResCount = originalResCount,
            smallOnlyCount = smallOnlyCount,
            diagnostics = diagnostics,
            failedImages = stillFailed
        )
    }

    suspend fun createLocalMangaFromChapters(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        chapters: List<com.example.data.model.LocalMangaChapterDraft>,
        onProgress: (completed: Int, total: Int) -> Unit,
        optimizePreset: MangaCompressionPreset? = null
    ): MangaItem = withContext(Dispatchers.IO) {
        val validChapters = chapters.filter { it.imageUris.isNotEmpty() }
        if (validChapters.isEmpty()) {
            throw IllegalArgumentException("Agrega al menos un capítulo con imágenes.")
        }

        val totalImages = validChapters.sumOf { it.imageUris.size }
        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Manga Local" }
        val cleanAuthor = author.trim().ifBlank { "Autor desconocido" }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "local_manga" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val cbzFile = File(filesDir, "${id}_${safeBase}.cbz")
        val coverFile = File(coversDir, "${id}_cover.jpg")
        val stageDir = File(context.cacheDir, "kuro_local_stage_$id")

        data class LocalTask(val chIdx: Int, val uriStr: String)
        data class LocalResult(
            val chIdx: Int,
            val bytes: ByteArray? = null,
            val spillFile: File? = null,
            val ext: String = "",
            val byteSize: Long = 0L,
            val crc32: Long = -1L
        )

        val allLocalTasks = validChapters.flatMapIndexed { chIdx, draftCh ->
            draftCh.imageUris.map { uriStr -> LocalTask(chIdx, uriStr) }
        }

        var totalSaved = 0
        val processed = AtomicInteger(0)
        val heapBytesBudget = AtomicLong(0L)
        val maxLocalHeapBytes = 28L * 1024L * 1024L
        var firstImageBytes: ByteArray? = null
        val builtChapters = mutableListOf<MangaChapter>()
        val ioWorkerCount = Runtime.getRuntime().availableProcessors().coerceIn(4, 12).coerceAtMost(allLocalTasks.size.coerceAtLeast(1))
        val progressEmitStep = when {
            totalImages >= 1000 -> 25
            totalImages >= 200 -> 8
            else -> 1
        }

        try {
            val slots = Array(allLocalTasks.size) { CompletableDeferred<LocalResult>() }
            val channel = Channel<Pair<Int, LocalTask>>(Channel.UNLIMITED)
            allLocalTasks.forEachIndexed { i, t -> channel.trySend(i to t) }
            channel.close()

            coroutineScope {
                val workers = (0 until ioWorkerCount).map {
                    launch(Dispatchers.IO) {
                        for ((idx, task) in channel) {
                            coroutineContext.ensureActive()
                            val uri = android.net.Uri.parse(task.uriStr)
                            val rawBytes = runCatching {
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            }.getOrNull()
                            val validated = rawBytes?.let {
                                validateAndNormalizeImage(
                                    bytes = it,
                                    contentType = context.contentResolver.getType(uri).orEmpty(),
                                    url = task.uriStr
                                )
                            }
                            val doneNow = processed.incrementAndGet()
                            if (doneNow % progressEmitStep == 0 || doneNow == totalImages) {
                                onProgress(doneNow, totalImages)
                            }
                            if (validated != null) {
                                val optRes = optimizePreset?.let { preset ->
                                    MangaStorageOptimizer.optimizeImageBytes(validated.first, validated.second, preset)
                                }
                                val bytes = optRes?.bytes ?: validated.first
                                val ext = optRes?.ext ?: validated.second
                                val crc = computeCrc32(bytes)
                                val sz = bytes.size.toLong()
                                val curHeap = heapBytesBudget.addAndGet(sz)
                                val res = if (curHeap > maxLocalHeapBytes) {
                                    heapBytesBudget.addAndGet(-sz)
                                    val spill = runCatching {
                                        if (!stageDir.exists()) stageDir.mkdirs()
                                        File(stageDir, "l_$idx.$ext").apply {
                                            FileOutputStream(this).buffered(64 * 1024).use { it.write(bytes) }
                                        }
                                    }.getOrNull()
                                    if (spill != null) {
                                        LocalResult(task.chIdx, spillFile = spill, ext = ext, byteSize = sz, crc32 = crc)
                                    } else {
                                        LocalResult(task.chIdx, bytes = bytes, ext = ext, byteSize = sz, crc32 = crc)
                                    }
                                } else {
                                    LocalResult(task.chIdx, bytes = bytes, ext = ext, byteSize = sz, crc32 = crc)
                                }
                                slots[idx].complete(res)
                            } else {
                                slots[idx].complete(LocalResult(task.chIdx))
                            }
                        }
                    }
                }

                val writer = launch(Dispatchers.IO) {
                    val ioBuf = ByteArray(256 * 1024)
                    ZipOutputStream(BufferedOutputStream(FileOutputStream(cbzFile), 2 * 1024 * 1024)).use { zos ->
                        zos.setLevel(Deflater.BEST_SPEED)
                        var curChIdx = 0
                        var chStartPage = 1
                        var chPageCount = 0

                        fun flushCh(finishedChIdx: Int) {
                            if (chPageCount > 0 && finishedChIdx in validChapters.indices) {
                                val chNum = finishedChIdx + 1
                                val draftCh = validChapters[finishedChIdx]
                                builtChapters.add(
                                    MangaChapter(
                                        id = "${id}_ch$chNum",
                                        mangaId = id,
                                        title = draftCh.title.trim().ifBlank { "Capítulo $chNum" },
                                        chapterNumber = chNum,
                                        pageCount = chPageCount,
                                        currentPage = chStartPage,
                                        isRead = false,
                                        startPage = chStartPage,
                                        endPage = totalSaved
                                    )
                                )
                            }
                        }

                        for (idx in allLocalTasks.indices) {
                            val res = slots[idx].await()
                            if (res.chIdx != curChIdx) {
                                flushCh(curChIdx)
                                curChIdx = res.chIdx
                                chStartPage = totalSaved + 1
                                chPageCount = 0
                            }
                            val mem = res.bytes
                            val sf = res.spillFile
                            if (mem != null || (sf != null && sf.exists())) {
                                totalSaved++
                                chPageCount++
                                if (firstImageBytes == null) {
                                    firstImageBytes = mem ?: sf?.let { runCatching { it.readBytes() }.getOrNull() }
                                }
                                val entryName = if (validChapters.size > 1) {
                                    val prefix = StringBuilder(8).apply {
                                        append("ch_")
                                        appendZeroPadded(this, res.chIdx + 1, 3)
                                    }.toString()
                                    formatChapterPageEntryName(prefix, chPageCount, res.ext)
                                } else {
                                    formatChapterPageEntryName(null, chPageCount, res.ext)
                                }
                                if (mem != null) {
                                    putCompressedZipEntry(zos, entryName, mem, precomputedCrc = res.crc32)
                                    heapBytesBudget.addAndGet(-mem.size.toLong())
                                } else if (sf != null) {
                                    putCompressedZipEntryFromFile(
                                        zos = zos,
                                        entryName = entryName,
                                        file = sf,
                                        ioBuffer = ioBuf,
                                        precomputedCrc = res.crc32,
                                        fileSize = res.byteSize
                                    )
                                    runCatching { sf.delete() }
                                }
                            }
                        }
                        flushCh(curChIdx)
                    }
                }

                workers.forEach { it.join() }
                writer.join()
            }
        } finally {
            runCatching { if (stageDir.exists()) stageDir.deleteRecursively() }
        }

        if (totalSaved == 0) {
            runCatching { cbzFile.delete() }
            throw IllegalStateException("No se pudo leer ninguna de las imágenes seleccionadas.")
        }

        firstImageBytes?.let { bytes ->
            runCatching {
                ByteArrayInputStream(bytes).use { stream ->
                    FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                }
            }
        }

        MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.cbz",
            author = cleanAuthor,
            description = "Manga creado en Kuro ($totalSaved páginas · ${builtChapters.size} capítulo(s)).",
            format = SupportedFormat.CBZ,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = totalSaved,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Creado", "CBZ"),
            genre = "Manga",
            readingDirection = readingDirection,
            fileSize = cbzFile.length(),
            isFavorite = false,
            chapters = builtChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = cbzFile.absolutePath
        )
    }

    fun downloadImageToDiskStaged(
        image: ExtractedWebImage,
        baseFileWithoutExt: File,
        referer: String,
        userAgent: String,
        cookies: String,
        isCancelledOrPaused: () -> Boolean = { false },
        context: Context? = null,
        optimizePreset: MangaCompressionPreset? = null
    ): DiskStagedImageResult {
        if (isCancelledOrPaused()) {
            return DiskStagedImageResult(error = "Pausado")
        }
        val outcome = fetchBestImageBytes(
            image = image,
            referer = referer,
            userAgent = userAgent,
            cookies = cookies,
            context = context,
            isCancelledOrPaused = isCancelledOrPaused
        )
        if (isCancelledOrPaused()) {
            return DiskStagedImageResult(error = "Pausado")
        }
        val payload = outcome.payload
            ?: return DiskStagedImageResult(error = outcome.error ?: "No se pudo descargar la imagen")

        val optRes = optimizePreset?.let { preset ->
            MangaStorageOptimizer.optimizeImageBytes(
                origBytes = payload.bytes,
                origExt = payload.ext,
                preset = preset,
                heavyPagesOnly = true
            )
        }
        val bytesToWrite = optRes?.bytes ?: payload.bytes
        val extToWrite = optRes?.ext ?: payload.ext
        val crcToWrite = if (optRes != null && optRes.wasOptimized) computeCrc32(bytesToWrite) else payload.crc32

        baseFileWithoutExt.parentFile?.mkdirs()
        val destFile = File(baseFileWithoutExt.parentFile, "${baseFileWithoutExt.name}.$extToWrite")
        val tmpFile = File(baseFileWithoutExt.parentFile, "${destFile.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytesToWrite)
            }
            if (tmpFile.length() <= 0L) throw IOException("Imagen descargada vacía: ${destFile.name}")
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { if (tmpFile.exists()) tmpFile.delete() }
            throw t
        }
        return DiskStagedImageResult(
            file = destFile,
            ext = extToWrite,
            urlUsed = payload.urlUsed,
            width = payload.width,
            height = payload.height,
            byteSize = bytesToWrite.size.toLong(),
            isThumbnailWarning = payload.isThumbnailWarning,
            candidatesTested = payload.candidatesTested,
            crc32 = crcToWrite
        )
    }

    fun saveRawImageBytesToDiskStaged(
        bytes: ByteArray,
        contentType: String,
        urlUsed: String,
        baseFileWithoutExt: File,
        isCancelledOrPaused: () -> Boolean = { false },
        optimizePreset: MangaCompressionPreset? = null
    ): DiskStagedImageResult {
        if (isCancelledOrPaused()) {
            return DiskStagedImageResult(error = "Pausado")
        }
        val normalized = validateAndNormalizeImage(bytes, contentType, urlUsed)
            ?: return DiskStagedImageResult(error = detectRejectionReason(bytes, contentType))
        val (origBytes, origExt, dims) = normalized
        val (w, h) = dims
        if (w <= 4 || h <= 4) {
            return DiskStagedImageResult(error = "Imagen demasiado pequeña (${w}x${h})")
        }
        val optRes = optimizePreset?.let { preset ->
            MangaStorageOptimizer.optimizeImageBytes(
                origBytes = origBytes,
                origExt = origExt,
                preset = preset,
                heavyPagesOnly = true
            )
        }
        val finalBytes = optRes?.bytes ?: origBytes
        val finalExt = optRes?.ext ?: origExt
        val crc = computeCrc32(finalBytes)
        baseFileWithoutExt.parentFile?.mkdirs()
        val destFile = File(baseFileWithoutExt.parentFile, "${baseFileWithoutExt.name}.$finalExt")
        val tmpFile = File(baseFileWithoutExt.parentFile, "${destFile.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(finalBytes)
            }
            if (tmpFile.length() <= 0L) throw IOException("Imagen vacía al guardar: ${destFile.name}")
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { if (tmpFile.exists()) tmpFile.delete() }
            throw t
        }
        val isThumb = isLowResThumbnailDims(w, h, urlUsed)
        return DiskStagedImageResult(
            file = destFile,
            ext = finalExt,
            urlUsed = urlUsed,
            width = w,
            height = h,
            byteSize = finalBytes.size.toLong(),
            isThumbnailWarning = isThumb,
            candidatesTested = 1,
            crc32 = crc
        )
    }

    suspend fun packageDiskImagesToCbzAtomically(
        context: Context,
        title: String,
        author: String,
        readingDirection: ReadingDirection,
        seriesId: String?,
        sourceUrl: String,
        chapterSpecs: List<DiskCbzChapterSpec>,
        failedImages: List<ExtractedWebImage>,
        requestedCount: Int,
        onProgress: (packed: Int, total: Int) -> Unit = { _, _ -> },
        isCancelledOrPaused: () -> Boolean = { false }
    ): WebCaptureBuildResult = withContext(Dispatchers.IO) {
        val validChapters = chapterSpecs.filter { it.pages.isNotEmpty() }
        if (validChapters.isEmpty()) {
            return@withContext WebCaptureBuildResult(
                manga = null,
                savedCount = 0,
                requestedCount = requestedCount,
                originalResCount = 0,
                smallOnlyCount = 0,
                diagnostics = emptyList(),
                failedImages = failedImages
            )
        }

        val totalToPack = validChapters.sumOf { it.pages.size }
        val estimatedBytes = validChapters.sumOf { ch -> ch.pages.sumOf { it.byteSize.coerceAtLeast(it.imageFile.length()) } } + 4L * 1024L * 1024L
        val diskCheck = AdaptiveResourceManager.ensureFreeSpace(context, estimatedBytes)
        if (!diskCheck.hasEnoughSpace) {
            throw IOException("Espacio insuficiente para empaquetar CBZ (${diskCheck.availableBytes / (1024 * 1024)} MB libres).")
        }

        val id = "manga_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val cleanTitle = title.trim().ifBlank { "Manga Web" }
        val cleanAuthor = author.trim().ifBlank {
            runCatching { URL(sourceUrl).host.removePrefix("www.") }.getOrDefault("Web")
        }
        val safeBase = cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(48).ifBlank { "web_manga" }

        val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
        val coversDir = File(context.filesDir, "kuro_covers").apply { mkdirs() }
        val cbzFile = File(filesDir, "${id}_${safeBase}.cbz")
        val coverFile = File(coversDir, "${id}_cover.jpg")
        val tempStagingCbz = File(filesDir, "${cbzFile.name}.${System.nanoTime()}.tmp")

        var totalSaved = 0
        var originalResCount = 0
        var smallOnlyCount = 0
        var firstImageFile: File? = null
        val builtChapters = mutableListOf<MangaChapter>()
        val diagnostics = mutableListOf<CapturedImageDiagnostic>()
        val ioBuffer = ByteArray(512 * 1024)
        val computeVisualHashesOnDisk = totalToPack <= MAX_PARSED_VISUAL_HASH_FULL_PACK
        val progressEmitStep = when {
            totalToPack >= 1000 -> 100
            totalToPack >= 200 -> 20
            else -> 5
        }
        val resourceProfile = AdaptiveResourceManager.recommendProfile(context)
        val prefetchWorkerCount = Runtime.getRuntime().availableProcessors().coerceIn(4, 8)
        val maxInFlightPrefetch = if (resourceProfile.isLowRamDevice) 16 else 40

        data class DiskPrefetchSlot(
            val chIdx: Int,
            val page: DiskCbzPageSpec,
            val deferred: CompletableDeferred<PrefetchedZipEntryData?>
        )

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempStagingCbz), 2 * 1024 * 1024)).use { zos ->
                zos.setLevel(Deflater.BEST_SPEED)
                coroutineScope {
                    val prefetchSlotSem = Semaphore(maxInFlightPrefetch)
                    val workChannel = Channel<DiskPrefetchSlot>(Channel.UNLIMITED)
                    val orderedChannel = Channel<DiskPrefetchSlot>(Channel.UNLIMITED)

                    val producerJob = launch(Dispatchers.IO) {
                        try {
                            validChapters.forEachIndexed { chIdx, spec ->
                                spec.pages.forEach { page ->
                                    if (isCancelledOrPaused()) throw InterruptedException("Pausado o cancelado")
                                    prefetchSlotSem.acquire()
                                    val slot = DiskPrefetchSlot(
                                        chIdx = chIdx,
                                        page = page,
                                        deferred = CompletableDeferred()
                                    )
                                    workChannel.send(slot)
                                    orderedChannel.send(slot)
                                }
                            }
                        } finally {
                            workChannel.close()
                            orderedChannel.close()
                        }
                    }

                    val prefetchWorkers = (0 until prefetchWorkerCount).map {
                        launch(Dispatchers.IO) {
                            for (slot in workChannel) {
                                try {
                                    if (isCancelledOrPaused()) {
                                        slot.deferred.completeExceptionally(InterruptedException("Pausado o cancelado"))
                                        continue
                                    }
                                    val page = slot.page
                                    val data = runCatching {
                                        prefetchFileForZip(
                                            file = page.imageFile,
                                            precomputedCrc = page.precomputedCrc32,
                                            knownSize = page.byteSize,
                                            knownWidth = page.width,
                                            knownHeight = page.height,
                                            existingDHash = page.dHash,
                                            existingLuminanceSpread = page.luminanceSpread,
                                            hasVisualHash = page.hasVisualHash,
                                            computeVisualHashIfMissing = computeVisualHashesOnDisk
                                        )
                                    }.getOrNull()
                                    slot.deferred.complete(data)
                                } catch (t: Throwable) {
                                    slot.deferred.completeExceptionally(t)
                                }
                            }
                        }
                    }

                    val seenExactKeys = HashSet<ImageVisualHash.ExactDuplicateKey>()
                    val recentVisualFingerprints = ArrayDeque<ImageVisualHash.VisualFingerprint>(MAX_CHAPTER_VISUAL_WINDOW)
                    var currentChIdx = -1
                    var currentChNum = 0
                    var currentChStartPage = 1
                    var currentChPageCount = 0
                    var currentFolderPrefix = ""

                    fun finishCurrentDiskChapter() {
                        if (currentChIdx >= 0 && currentChPageCount > 0) {
                            val spec = validChapters[currentChIdx]
                            builtChapters.add(
                                MangaChapter(
                                    id = "${id}_ch$currentChNum",
                                    mangaId = id,
                                    title = spec.title.trim().ifBlank { "Capítulo $currentChNum" },
                                    chapterNumber = currentChNum,
                                    pageCount = currentChPageCount,
                                    currentPage = currentChStartPage,
                                    isRead = false,
                                    startPage = currentChStartPage,
                                    endPage = totalSaved
                                )
                            )
                        }
                    }

                    try {
                        for (slot in orderedChannel) {
                            if (isCancelledOrPaused()) throw InterruptedException("Pausado o cancelado")
                            if (slot.chIdx != currentChIdx) {
                                finishCurrentDiskChapter()
                                currentChIdx = slot.chIdx
                                currentChNum = slot.chIdx + 1
                                currentChStartPage = totalSaved + 1
                                currentChPageCount = 0
                                currentFolderPrefix = sanitizeCbzFolderName(validChapters[slot.chIdx].title, currentChNum)
                                seenExactKeys.clear()
                                recentVisualFingerprints.clear()
                            }

                            val page = slot.page
                            val prefetched = try {
                                slot.deferred.await()
                            } finally {
                                prefetchSlotSem.release()
                            }
                            if (prefetched == null || prefetched.fileSize <= 0L) continue

                            val fp = prefetched.visualFingerprint
                            var dupReason: String? = null
                            if (fp != null) {
                                if (fp.byteCrc32 >= 0L) {
                                    val exactKey = ImageVisualHash.ExactDuplicateKey(fp.byteCrc32, fp.byteSize, fp.width, fp.height)
                                    if (!seenExactKeys.add(exactKey)) {
                                        dupReason = "Duplicado técnico exacto (CRC32=${fp.byteCrc32}, ${fp.width}×${fp.height})"
                                    }
                                }
                                if (dupReason == null && (page.hasVisualHash || computeVisualHashesOnDisk)) {
                                    val visualDup = recentVisualFingerprints.firstNotNullOfOrNull { prevFp ->
                                        ImageVisualHash.isVisualDuplicateOnly(prevFp, fp).takeIf { it.isDuplicate }
                                    }
                                    if (visualDup != null) {
                                        dupReason = visualDup.reason
                                    } else {
                                        if (recentVisualFingerprints.size >= MAX_CHAPTER_VISUAL_WINDOW) {
                                            recentVisualFingerprints.removeFirst()
                                        }
                                        recentVisualFingerprints.addLast(fp)
                                    }
                                }
                            }
                            if (dupReason != null) {
                                KuroDiagnostics.record(
                                    operation = "image_dedup",
                                    stage = "DISK_CBZ_DEDUP",
                                    message = "Descartado duplicado en Cap. $currentChNum (${validChapters[slot.chIdx].title}): $dupReason (${KuroDiagnostics.sanitizeUrl(page.urlUsed)})"
                                )
                                continue
                            }

                            totalSaved++
                            currentChPageCount++
                            if (page.isThumbnailWarning) smallOnlyCount++ else originalResCount++
                            if (firstImageFile == null) firstImageFile = page.imageFile

                            if (canAcceptDiagnostic(diagnostics, page.isThumbnailWarning)) {
                                recordBoundedDiagnostic(
                                    diagnostics,
                                    CapturedImageDiagnostic(
                                        id = page.id,
                                        urlUsed = page.urlUsed,
                                        width = page.width,
                                        height = page.height,
                                        byteSize = prefetched.fileSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                        format = page.ext.uppercase(),
                                        isThumbnailWarning = page.isThumbnailWarning,
                                        candidatesTested = page.candidatesTested,
                                        note = if (page.isThumbnailWarning) {
                                            "Solo disponible en baja resolución (${page.width}x${page.height} px · ${prefetched.fileSize / 1024} KB)"
                                        } else {
                                            "${page.width}x${page.height} px · ${prefetched.fileSize / 1024} KB"
                                        }
                                    )
                                )
                            }

                            val entryName = formatChapterPageEntryName(currentFolderPrefix, currentChPageCount, page.ext)
                            putCompressedZipEntryFromPrefetched(
                                zos = zos,
                                entryName = entryName,
                                data = prefetched,
                                ioBuffer = ioBuffer
                            )
                            if (totalSaved % progressEmitStep == 0 || totalSaved == totalToPack) {
                                onProgress(totalSaved, totalToPack)
                            }
                        }
                        finishCurrentDiskChapter()
                    } finally {
                        producerJob.cancel()
                        prefetchWorkers.forEach { it.cancel() }
                    }
                }
            }

            if (totalSaved == 0) {
                runCatching { tempStagingCbz.delete() }
                return@withContext WebCaptureBuildResult(
                    manga = null,
                    savedCount = 0,
                    requestedCount = requestedCount,
                    originalResCount = 0,
                    smallOnlyCount = 0,
                    diagnostics = diagnostics,
                    failedImages = failedImages
                )
            }

            val isValidZip = verifyZipHasCentralDirectory(tempStagingCbz)
            if (!isValidZip || !tempStagingCbz.renameTo(cbzFile)) {
                throw IOException("El archivo CBZ generado no superó la verificación final.")
            }
        } catch (t: Throwable) {
            runCatching { if (tempStagingCbz.exists()) tempStagingCbz.delete() }
            throw t
        }

        firstImageFile?.let { file ->
            runCatching {
                FileInputStream(file).buffered().use { stream ->
                    FileParserService.saveBitmapStreamAsJpeg(stream, coverFile)
                }
            }
        }

        val manga = MangaItem(
            id = id,
            title = cleanTitle,
            originalFilename = "${safeBase}.cbz",
            author = cleanAuthor,
            description = buildString {
                append("Descargado en paralelo ($totalSaved páginas · ${builtChapters.size} capítulo(s)).")
                if (smallOnlyCount > 0) {
                    append(" Aviso: $smallOnlyCount imagen(es) solo estaban disponibles en baja resolución.")
                }
            },
            format = SupportedFormat.CBZ,
            coverPath = if (coverFile.exists()) coverFile.absolutePath else "",
            pageCount = totalSaved,
            currentPage = 1,
            addedDate = System.currentTimeMillis(),
            status = ReadingStatus.READING,
            collections = listOf("manga"),
            tags = listOf("Web", "CBZ"),
            genre = "Web",
            readingDirection = readingDirection,
            fileSize = cbzFile.length(),
            isFavorite = false,
            chapters = builtChapters,
            seriesId = seriesId,
            storageType = StorageType.INTERNAL,
            isAvailable = true,
            fileUri = null,
            internalFilePath = cbzFile.absolutePath
        )

        WebCaptureBuildResult(
            manga = manga,
            savedCount = totalSaved,
            requestedCount = requestedCount,
            originalResCount = originalResCount,
            smallOnlyCount = smallOnlyCount,
            diagnostics = diagnostics,
            failedImages = failedImages
        )
    }

    private data class CandidateSpec(
        val url: String,
        val referer: String,
        val isUpgrade: Boolean,
        val isSpeculativeDerived: Boolean = false
    )

    private fun fetchBestImageBytes(
        image: ExtractedWebImage,
        referer: String,
        userAgent: String,
        cookies: String,
        context: Context? = null,
        isCancelledOrPaused: () -> Boolean = { false },
        activeCalls: MutableSet<okhttp3.Call>? = null,
        forceCheckAllCandidates: Boolean = false,
        targetMinLongestSide: Int = 950,
        maxRetriesOverride: Int? = null,
        preferHttp1: Boolean = false
    ): FetchAttemptResult {
        val baseImageUrl = normalizeFetchUrl(image.url, referer)
        val baseHighResUrl = image.highResUrl?.let { normalizeFetchUrl(it, referer) }?.takeIf { it.isNotBlank() }
        val baseViewerUrl = image.viewerPageUrl?.let { normalizeFetchUrl(it, referer) }?.takeIf { it.isNotBlank() }

        val hostKey = runCatching { URL(baseImageUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        val isPredictableGalleryHost = hostKey.contains("3hentai.net") || hostKey.contains("nhentai.net")
        val skipSpeculativeForHost = !forceCheckAllCandidates &&
            !isPredictableGalleryHost &&
            hostKey.isNotBlank() &&
            (hostTransformMissCounts[hostKey]?.get() ?: 0) >= 8
        val isExplicitProxy = isExplicitResizeProxyOrParam(baseImageUrl)
        val isBaseThumb = WebPageImageScanner.isLikelyThumbnailUrl(baseImageUrl) || OriginalQualityOracle.isThumbSubdomainUrl(baseImageUrl)
        val derivedBaseCandidates = if (!skipSpeculativeForHost || isExplicitProxy || isBaseThumb || forceCheckAllCandidates) {
            deriveFullResolutionCandidates(baseImageUrl, includeSpeculative = forceCheckAllCandidates)
        } else emptyList()

        val nonSpeculativeSpecs = mutableListOf<CandidateSpec>()
        val speculativeSpecs = mutableListOf<CandidateSpec>()
        val seenUrls = hashSetOf<String>()
        fun addSpec(url: String?, reqReferer: String, isUpgrade: Boolean, isSpeculative: Boolean = false) {
            val clean = url?.trim().orEmpty()
            if (clean.isBlank() || !seenUrls.add(clean)) return
            val spec = CandidateSpec(
                url = clean,
                referer = reqReferer,
                isUpgrade = isUpgrade,
                isSpeculativeDerived = isSpeculative
            )
            if (isSpeculative) speculativeSpecs.add(spec) else nonSpeculativeSpecs.add(spec)
        }

        // 0. Instant local file / data URI first
        if (baseImageUrl.startsWith("file:", ignoreCase = true) || baseImageUrl.startsWith("data:image/", ignoreCase = true)) {
            addSpec(baseImageUrl, referer, isUpgrade = true)
        }

        // 0a. Learned predictable gallery CDN pattern (e.g. 3hentai/nhentai) -> hits full-res on request #1
        if (isPredictableGalleryHost) {
            predictGalleryCachedUrl(baseHighResUrl ?: baseImageUrl)?.let { cachedWin ->
                addSpec(cachedWin, referer, isUpgrade = true, isSpeculative = false)
            }
        }

        // 0b. Learned cross-page transforms from OriginalQualityOracle (highest priority for unknown sites!)
        if (!baseImageUrl.startsWith("file:", true) && !baseImageUrl.startsWith("data:", true)) {
            if (!baseHighResUrl.isNullOrBlank()) {
                OriginalQualityOracle.predictCandidates(baseHighResUrl).forEach { learned ->
                    addSpec(learned, referer, isUpgrade = true, isSpeculative = isPredictableGalleryHost)
                }
            }
            OriginalQualityOracle.predictCandidates(baseImageUrl).forEach { learned ->
                addSpec(learned, referer, isUpgrade = true, isSpeculative = isPredictableGalleryHost)
            }
        }

        val baseHighIsThumb = !baseHighResUrl.isNullOrBlank() && (
            WebPageImageScanner.isLikelyThumbnailUrl(baseHighResUrl) ||
                OriginalQualityOracle.isThumbSubdomainUrl(baseHighResUrl)
            )
        val hasCleanExplicitHighRes = !baseHighResUrl.isNullOrBlank() &&
            !baseHighIsThumb &&
            !isExplicitResizeProxyOrParam(baseHighResUrl)

        // 1. Explicit high-res URL from DOM (data-full, data-original, srcset max, <a href="...jpg">)
        if (!baseHighResUrl.isNullOrBlank()) {
            addSpec(baseHighResUrl, referer, isUpgrade = true)
            if (!skipSpeculativeForHost || baseHighIsThumb || isPredictableGalleryHost || forceCheckAllCandidates) {
                deriveFullResolutionCandidates(baseHighResUrl, includeSpeculative = forceCheckAllCandidates).forEach {
                    addSpec(it, referer, isUpgrade = true, isSpeculative = !forceCheckAllCandidates)
                }
            }
        }

        // 2. Direct base image URL when it is not a thumbnail and not an explicit proxy
        if (baseHighResUrl.isNullOrBlank() && !isExplicitProxy && !isBaseThumb) {
            addSpec(baseImageUrl, referer, isUpgrade = true, isSpeculative = false)
        }

        // 3. Deterministic CDN unwrap candidates directly from the base image URL
        derivedBaseCandidates.forEachIndexed { idx, derived ->
            val keepNonSpeculative = forceCheckAllCandidates || isExplicitProxy || (isPredictableGalleryHost && idx == 0)
            addSpec(derived, referer, isUpgrade = true, isSpeculative = !keepNonSpeculative)
        }

        // 4. Explicit DOM/srcset/picture/container candidates (non-thumbnails before thumbnails)
        image.candidateUrls.forEach { rawCand ->
            val normCand = normalizeFetchUrl(rawCand, referer)
            if (normCand.isNotBlank() && !normCand.equals(baseImageUrl, ignoreCase = true)) {
                val candIsThumb = WebPageImageScanner.isLikelyThumbnailUrl(normCand)
                if (!candIsThumb) {
                    val markSpeculative = !forceCheckAllCandidates && hasCleanExplicitHighRes
                    addSpec(normCand, referer, isUpgrade = true, isSpeculative = markSpeculative)
                    if (!skipSpeculativeForHost) {
                        deriveFullResolutionCandidates(normCand, includeSpeculative = false).forEach {
                            addSpec(it, referer, isUpgrade = true, isSpeculative = true)
                        }
                    }
                }
            }
        }
        image.candidateUrls.forEach { rawCand ->
            val normCand = normalizeFetchUrl(rawCand, referer)
            if (normCand.isNotBlank() && !normCand.equals(baseImageUrl, ignoreCase = true)) {
                val candIsThumb = WebPageImageScanner.isLikelyThumbnailUrl(normCand)
                if (candIsThumb) {
                    addSpec(normCand, referer, isUpgrade = false)
                }
            }
        }

        // 5. Base URL fallback (if not already added)
        addSpec(baseImageUrl, referer, isUpgrade = false)

        val combinedSpecs = (nonSpeculativeSpecs + speculativeSpecs).distinctBy { it.url }
        val maxCap = if (forceCheckAllCandidates) 22 else 18
        val candidatesToTest = if (combinedSpecs.size > maxCap) {
            (combinedSpecs.take(maxCap - 1) + CandidateSpec(baseImageUrl, referer, isUpgrade = false)).distinctBy { it.url }
        } else {
            combinedSpecs
        }

        var bestPayload: VerifiedImagePayload? = null
        var bestArea = -1L
        var lastErr: String? = null
        var testedCount = 0
        var speculativeFailed = false
        val cacheEvaluatedUrls = hashSetOf<String>()
        val host403Counts = HashMap<String, Int>()

        fun acceptCandidateOutcome(
            bytes: ByteArray,
            contentType: String,
            finalUrl: String,
            spec: CandidateSpec
        ): Boolean {
            val normalized = validateAndNormalizeImage(bytes, contentType, finalUrl)
            if (normalized == null) {
                if (spec.isSpeculativeDerived) speculativeFailed = true
                lastErr = detectRejectionReason(bytes, contentType)
                return false
            }
            if (spec.url == baseImageUrl && speculativeFailed && hostKey.isNotBlank()) {
                hostTransformMissCounts.getOrPut(hostKey) { AtomicInteger(0) }.incrementAndGet()
            } else if (spec.isUpgrade && hostKey.isNotBlank()) {
                hostTransformMissCounts[hostKey]?.set(0)
            }
            val (finalBytes, finalExt, dims) = normalized
            val (w, h) = dims
            if ((w <= 4 || h <= 4) && candidatesToTest.size > 1) {
                lastErr = "Pixel de seguimiento (${w}x${h})"
                return false
            }
            val area = w.toLong() * h.toLong()
            val maxDim = maxOf(w, h)
            val minDim = minOf(w, h)
            val isThumb = isLowResThumbnailDims(w, h, finalUrl, image.width)
            val candidatePayload = VerifiedImagePayload(
                bytes = finalBytes,
                ext = finalExt,
                urlUsed = finalUrl,
                width = w,
                height = h,
                isThumbnailWarning = isThumb,
                candidatesTested = testedCount
            )
            if (area > bestArea || (area == bestArea && finalBytes.size > (bestPayload?.bytes?.size ?: 0))) {
                bestArea = area
                bestPayload = candidatePayload
            }
            return !isThumb && ((maxDim >= 440 && minDim >= 220) || (w >= 440 && h >= 72))
        }

        fun testCandidateSpec(spec: CandidateSpec, maxRetries: Int): Boolean {
            if (!cacheEvaluatedUrls.add(spec.url)) return false
            val specHost = runCatching { URL(spec.url).host?.lowercase().orEmpty() }.getOrDefault("")
            if (spec.isSpeculativeDerived && specHost.isNotBlank() && (host403Counts[specHost] ?: 0) >= 3) {
                return false
            }
            testedCount++
            val attempt = runCatching {
                fetchImageBytesWithRetry(
                    rawUrl = spec.url,
                    referer = spec.referer,
                    userAgent = userAgent,
                    cookies = cookies,
                    isCancelledOrPaused = isCancelledOrPaused,
                    maxRetries = maxRetries,
                    activeCalls = activeCalls,
                    preferHttp1 = preferHttp1,
                    skipHostPenalty = spec.isSpeculativeDerived
                )
            }
            val rawOutcome = attempt.getOrNull()
            if (rawOutcome == null) {
                if (spec.isSpeculativeDerived) speculativeFailed = true
                val ex = attempt.exceptionOrNull()
                if (ex is InterruptedException) throw ex
                if (ex is HttpStatusException && (ex.code == 403 || ex.code == 401) && specHost.isNotBlank()) {
                    host403Counts[specHost] = (host403Counts[specHost] ?: 0) + 1
                }
                lastErr = ex?.message ?: "Sin respuesta del servidor"
                return false
            }
            return acceptCandidateOutcome(rawOutcome.first, rawOutcome.second, rawOutcome.third, spec)
        }

        // Phase 1: Direct-original fast path — stop immediately once a verified non-thumbnail original is secured
        for (i in candidatesToTest.indices) {
            if (isCancelledOrPaused()) {
                return FetchAttemptResult(error = "Pausado")
            }
            val spec = candidatesToTest[i]
            if (spec.url in cacheEvaluatedUrls) continue
            val retriesForSpec = maxRetriesOverride ?: when {
                bestPayload != null -> 0
                spec.isSpeculativeDerived -> 0
                else -> 1
            }
            val isFullQualityHit = try {
                testCandidateSpec(spec, maxRetries = retriesForSpec)
            } catch (_: InterruptedException) {
                return FetchAttemptResult(error = "Pausado")
            }
            val currentBest = bestPayload
            val currentMaxDim = currentBest?.let { maxOf(it.width, it.height) } ?: 0
            val currentMinDim = currentBest?.let { minOf(it.width, it.height) } ?: 0
            val isDirectCleanHit = !forceCheckAllCandidates &&
                baseViewerUrl == null &&
                !isBaseThumb &&
                !isExplicitProxy &&
                currentBest != null &&
                !currentBest.isThumbnailWarning &&
                !WebPageImageScanner.isLikelyThumbnailUrl(currentBest.urlUsed) &&
                !OriginalQualityOracle.isThumbSubdomainUrl(currentBest.urlUsed) &&
                !isExplicitResizeProxyOrParam(currentBest.urlUsed) &&
                ((currentMaxDim >= 440 && currentMinDim >= 220) || (currentBest.width >= 440 && currentBest.height >= 72))
            if (!forceCheckAllCandidates && !spec.isSpeculativeDerived && isDirectCleanHit) {
                break
            }
            val minPreferredLongestSide = if (baseViewerUrl != null || isBaseThumb || isExplicitProxy) {
                maxOf(1000, targetMinLongestSide)
            } else {
                minOf(targetMinLongestSide, 640)
            }
            val currentIsVerifiedOriginal = currentBest != null &&
                !currentBest.isThumbnailWarning &&
                !WebPageImageScanner.isLikelyThumbnailUrl(currentBest.urlUsed) &&
                !OriginalQualityOracle.isThumbSubdomainUrl(currentBest.urlUsed) &&
                (currentMaxDim >= minPreferredLongestSide || isDirectCleanHit)
            val isVerifiedPredictableOriginal = isPredictableGalleryHost &&
                currentBest != null &&
                !currentBest.isThumbnailWarning &&
                !WebPageImageScanner.isLikelyThumbnailUrl(currentBest.urlUsed) &&
                !OriginalQualityOracle.isThumbSubdomainUrl(currentBest.urlUsed) &&
                currentMaxDim >= 600
            val remainingNonSpeculativeUpgrades = (i + 1 until candidatesToTest.size).any { idx ->
                val rem = candidatesToTest[idx]
                rem.isUpgrade && !rem.isSpeculativeDerived && rem.url !in cacheEvaluatedUrls
            }
            val remainingHighPotentialUpgrades = (isBaseThumb || isExplicitProxy || (!isDirectCleanHit && currentMaxDim < minPreferredLongestSide)) &&
                (i + 1 until candidatesToTest.size).any { idx ->
                    val rem = candidatesToTest[idx]
                    rem.isUpgrade && rem.url !in cacheEvaluatedUrls
                }
            if (!forceCheckAllCandidates && (isVerifiedPredictableOriginal || (isFullQualityHit && currentIsVerifiedOriginal && !remainingNonSpeculativeUpgrades && !remainingHighPotentialUpgrades))) {
                break
            }
        }

        // Phase 2: Resolve viewer HTML page when direct candidates failed, only returned a thumbnail, or only yielded small/mid-size previews
        val bestMaxDim = bestPayload?.let { maxOf(it.width, it.height) } ?: 0
        val highResAlreadyVerified = !baseHighResUrl.isNullOrBlank() &&
            !WebPageImageScanner.isLikelyThumbnailUrl(baseHighResUrl) &&
            !OriginalQualityOracle.isThumbSubdomainUrl(baseHighResUrl) &&
            bestPayload?.urlUsed == baseHighResUrl &&
            bestMaxDim >= maxOf(850, targetMinLongestSide)
        if (!baseViewerUrl.isNullOrBlank() && !highResAlreadyVerified && (bestPayload == null || bestPayload!!.isThumbnailWarning || bestMaxDim < targetMinLongestSide || forceCheckAllCandidates) && !isCancelledOrPaused()) {
            val nowMs = (System.nanoTime() / 1_000_000L)
            val recentlyFailed = viewerFailCache[baseViewerUrl]?.let { nowMs - it < 20_000L } == true
            val resolvedFromViewer = if (!recentlyFailed || forceCheckAllCandidates) {
                runCatching {
                    resolveViewerPageImageUrl(baseViewerUrl, referer, userAgent, cookies, isCancelledOrPaused, activeCalls)
                }.getOrNull().also { res ->
                    if (res.isNullOrBlank() && !isCancelledOrPaused()) viewerFailCache[baseViewerUrl] = nowMs
                }
            } else null

            if (!resolvedFromViewer.isNullOrBlank()) {
                val normViewerImg = normalizeFetchUrl(resolvedFromViewer, baseViewerUrl)
                val viewerSpecs = (listOf(normViewerImg) + OriginalQualityOracle.predictCandidates(normViewerImg) + deriveFullResolutionCandidates(normViewerImg, includeSpeculative = forceCheckAllCandidates))
                    .distinct()
                    .filter { seenUrls.add(it) }
                for ((vIdx, vUrl) in viewerSpecs.withIndex()) {
                    if (isCancelledOrPaused()) return FetchAttemptResult(error = "Pausado")
                    val hit = try {
                        testCandidateSpec(
                            CandidateSpec(vUrl, baseViewerUrl, isUpgrade = true, isSpeculativeDerived = vIdx > 0),
                            maxRetries = if (vIdx == 0) 1 else 0
                        )
                    } catch (_: InterruptedException) {
                        return FetchAttemptResult(error = "Pausado")
                    }
                    if (hit && !forceCheckAllCandidates) break
                }
            }
        }

        val finalBest = bestPayload
        return if (finalBest != null) {
            if (!finalBest.isThumbnailWarning &&
                !WebPageImageScanner.isLikelyThumbnailUrl(finalBest.urlUsed) &&
                !OriginalQualityOracle.isThumbSubdomainUrl(finalBest.urlUsed)
            ) {
                if (isPredictableGalleryHost) {
                    recordPredictableGalleryPattern(finalBest.urlUsed)
                }
                // Teach OriginalQualityOracle whenever we upgraded from a lower-res base URL to a verified winner
                if (!finalBest.urlUsed.equals(baseImageUrl, ignoreCase = true)) {
                    OriginalQualityOracle.recordVerifiedPair(baseImageUrl, finalBest.urlUsed)
                }
            }
            if (finalBest.isThumbnailWarning) {
                KuroDiagnostics.record(
                    operation = "image_capture_dims",
                    stage = "LOW_RES_WARNING",
                    message = "DOM=${image.width}x${image.height} -> Descargado=${finalBest.width}x${finalBest.height} (${finalBest.bytes.size / 1024} KB, cand=$testedCount, src=${KuroDiagnostics.sanitizeUrl(finalBest.urlUsed)})"
                )
            }
            FetchAttemptResult(payload = finalBest.copy(candidatesTested = testedCount))
        } else {
            FetchAttemptResult(error = lastErr ?: "No se pudo descargar ni decodificar la imagen")
        }
    }

    private fun isExplicitResizeProxyOrParam(rawUrl: String): Boolean {
        val low = rawUrl.lowercase()
        return low.contains("/_next/image") ||
            low.contains("/cdn-cgi/image/") ||
            low.contains("wsrv.nl/") ||
            low.contains("images.weserv.nl/") ||
            low.contains("pbs.twimg.com/media/") ||
            low.contains("preview.redd.it/") ||
            low.contains("googleusercontent.com/") ||
            low.contains("bp.blogspot.com/") ||
            low.contains("ggpht.com/") ||
            low.contains("/images/thumb/") ||
            low.contains("/scale-to-width-down/") ||
            Regex("""[?&](?:w|width|h|height|resize|fit|thumb|size)=\d+""").containsMatchIn(low)
    }

    /**
     * Generates plausible original-resolution CDN candidates from thumbnail URLs while preserving
     * the original URL in the caller's fallback list.
     */
    internal fun normalizeFetchUrl(raw: String, baseReferer: String = ""): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank() ||
            trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("file:", ignoreCase = true)
        ) return trimmed
        val escaped = trimmed.replace(" ", "%20")
        val resolved = when {
            escaped.startsWith("http://", ignoreCase = true) ||
                escaped.startsWith("https://", ignoreCase = true) -> escaped
            escaped.startsWith("//") -> {
                val scheme = if (baseReferer.startsWith("http://", ignoreCase = true)) "http:" else "https:"
                "$scheme$escaped"
            }
            baseReferer.isNotBlank() -> runCatching { URL(URL(baseReferer), escaped).toString() }.getOrDefault(escaped)
            else -> escaped
        }
        return resolved
    }

    internal fun deriveFullResolutionCandidates(
        rawUrl: String,
        includeSpeculative: Boolean = true
    ): List<String> {
        if (rawUrl.isBlank() ||
            rawUrl.startsWith("data:", ignoreCase = true) ||
            rawUrl.startsWith("blob:", ignoreCase = true) ||
            rawUrl.startsWith("file:", ignoreCase = true)
        ) return emptyList()
        val out = linkedSetOf<String>()
        runCatching {
            val normalized = normalizeFetchUrl(rawUrl)
            val u = URL(normalized)
            val host = u.host.orEmpty().lowercase()
            val path = u.path.orEmpty()
            val q = u.query.orEmpty()
            val origin = "${u.protocol}://${u.authority}"

            // 0a. 3hentai: t.3hentai.net/d{id}/{page}t.{ext} OR cdn.3hentai.net/d/{id}/{page}t.{ext} -> cdn.3hentai.net/d/{id}/{page}.{ext} (with /data/ fallback)
            if (host.contains("3hentai.net")) {
                val match = threeHentaiPathRe.find(path)
                if (match != null) {
                    val rawDir = match.groupValues[1]
                    val pageNum = match.groupValues[2]
                    val hasT = match.groupValues[3].isNotEmpty()
                    val origExt = match.groupValues[4].lowercase()
                    val isThumbHost = Regex("""^t\d*\.""").containsMatchIn(host)
                    val idDigits = rawDir.replace(Regex("""^/(?:data|d)/?""", RegexOption.IGNORE_CASE), "")
                    predictableGalleryPatternCache["3h:$idDigits"]?.let { pat ->
                        out.add("${pat.origin}${pat.dirPrefix}/$pageNum.${pat.ext}")
                    }
                    if (hasT || isThumbHost || rawDir.startsWith("/d", ignoreCase = true) || includeSpeculative) {
                        val cdnOrigin = if (isThumbHost) "${u.protocol}://cdn.3hentai.net" else origin
                        val dDir = rawDir.replace(Regex("""^/data(/|\d)""", RegexOption.IGNORE_CASE), "/d$1")
                        val dataDir = rawDir.replace(Regex("""^/d(/|\d)""", RegexOption.IGNORE_CASE), "/data$1")
                        if (!hasT && !isThumbHost) {
                            out.add("$origin$rawDir/$pageNum.$origExt")
                        }
                        out.add("$cdnOrigin$dDir/$pageNum.$origExt")
                        out.add("$cdnOrigin$dataDir/$pageNum.$origExt")
                        out.add("$cdnOrigin$dDir/$pageNum.jpg")
                        out.add("$cdnOrigin$dDir/$pageNum.png")
                        out.add("$cdnOrigin$dDir/$pageNum.webp")
                        out.add("$cdnOrigin$dataDir/$pageNum.jpg")
                        out.add("$cdnOrigin$dataDir/$pageNum.png")
                        out.add("$cdnOrigin$dataDir/$pageNum.webp")
                        if (origin != cdnOrigin) {
                            out.add("$origin$dDir/$pageNum.$origExt")
                            out.add("$origin$dataDir/$pageNum.$origExt")
                        }
                    }
                }
            }

            // 0b. nhentai: t[0-9]?.nhentai.net/galleries/{id}/{page}t.{ext}(.{ext2})? -> i[0-9]?.nhentai.net/galleries/{id}/{page}.{ext}
            if (host.contains("nhentai.net") && path.contains("/galleries/")) {
                val targetHost = if (host.startsWith("t")) "i" + host.substring(1) else "i.nhentai.net"
                val match = nHentaiPathRe.find(path)
                if (match != null) {
                    val basePath = match.groupValues[1]
                    val pageNum = match.groupValues[2]
                    val origExt = match.groupValues[4].lowercase()
                    val idDigits = basePath.substringAfterLast('/')
                    val mirrorHosts = linkedSetOf(targetHost, "i.nhentai.net", "i1.nhentai.net", "i2.nhentai.net", "i3.nhentai.net", "i4.nhentai.net", "i5.nhentai.net", "i7.nhentai.net", "i9.nhentai.net")
                    predictableGalleryPatternCache["nh:$idDigits"]?.let { pat ->
                        out.add("${pat.origin}${pat.dirPrefix}/$pageNum.$origExt")
                        if (pat.ext != origExt) out.add("${pat.origin}${pat.dirPrefix}/$pageNum.${pat.ext}")
                    }
                    out.add("https://$targetHost$basePath/$pageNum.$origExt")
                    if (origExt != "webp") out.add("https://$targetHost$basePath/$pageNum.webp")
                    if (origExt != "jpg" && origExt != "jpeg") out.add("https://$targetHost$basePath/$pageNum.jpg")
                    if (origExt != "png") out.add("https://$targetHost$basePath/$pageNum.png")
                    if (origExt != "gif") out.add("https://$targetHost$basePath/$pageNum.gif")
                    for (mh in mirrorHosts) {
                        if (mh != targetHost) {
                            out.add("https://$mh$basePath/$pageNum.$origExt")
                        }
                    }
                }
            }

            // 0c. Generic manga gallery / {page}t.{ext} -> /{page}.{ext}
            val genericMangaThumb = Regex("""/(\d+)t\.(jpe?g|png|webp|avif)($|[?#])""", RegexOption.IGNORE_CASE)
            if (genericMangaThumb.containsMatchIn(normalized)) {
                val upgraded = genericMangaThumb.replace(normalized, "/$1.$2$3")
                out.add(upgraded)
                if (host.startsWith("t.") || host.startsWith("thumbs.") || host.startsWith("thumb.")) {
                    val directHost = host.replaceFirst(Regex("""^(t|thumbs?)\."""), "i.")
                    out.add(upgraded.replace(host, directHost))
                }
            }

            // 1. Next.js image optimizer: /_next/image?url=<encoded>&w=384&q=75
            if (path.endsWith("/_next/image") && q.isNotBlank()) {
                val targetParam = q.split('&')
                    .firstOrNull { it.substringBefore('=').equals("url", ignoreCase = true) }
                    ?.substringAfter('=', "")
                    ?.takeIf { it.isNotBlank() }
                if (targetParam != null) {
                    val decoded = runCatching { java.net.URLDecoder.decode(targetParam, "UTF-8") }.getOrDefault(targetParam)
                    val resolvedNext = normalizeFetchUrl(decoded, origin)
                    if (resolvedNext.startsWith("http", ignoreCase = true)) {
                        out.add(resolvedNext)
                        // Recursively unwrap if Next.js wraps another resized CDN URL
                        deriveFullResolutionCandidates(resolvedNext, includeSpeculative = false)
                            .forEach { out.add(it) }
                    }
                }
            }

            // 2. Cloudflare Image Resizing: /cdn-cgi/image/<opts>/<target>
            val cfIdx = path.indexOf("/cdn-cgi/image/")
            if (cfIdx >= 0) {
                val afterCf = path.substring(cfIdx + "/cdn-cgi/image/".length)
                val slashIdx = afterCf.indexOf('/')
                if (slashIdx > 0 && slashIdx + 1 < afterCf.length) {
                    val rawTarget = afterCf.substring(slashIdx + 1)
                    val decodedTarget = if (rawTarget.startsWith("http%3A", true) || rawTarget.startsWith("https%3A", true)) {
                        runCatching { java.net.URLDecoder.decode(rawTarget, "UTF-8") }.getOrDefault(rawTarget)
                    } else rawTarget
                    val rebuilt = when {
                        decodedTarget.startsWith("http://", true) || decodedTarget.startsWith("https://", true) ->
                            if (q.isNotBlank() && !decodedTarget.contains('?')) "$decodedTarget?$q" else decodedTarget
                        else -> {
                            val cleanPath = if (decodedTarget.startsWith("/")) decodedTarget else "/$decodedTarget"
                            if (q.isNotBlank()) "$origin$cleanPath?$q" else "$origin$cleanPath"
                        }
                    }
                    out.add(rebuilt)
                }
            }

            // 3. Image proxy services: wsrv.nl / images.weserv.nl
            if ((host == "wsrv.nl" || host.endsWith(".wsrv.nl") || host.contains("weserv.nl")) && q.isNotBlank()) {
                val targetParam = q.split('&')
                    .firstOrNull { it.substringBefore('=').lowercase() in setOf("url", "src") }
                    ?.substringAfter('=', "")
                    ?.takeIf { it.isNotBlank() }
                if (targetParam != null) {
                    val decoded = runCatching { java.net.URLDecoder.decode(targetParam, "UTF-8") }.getOrDefault(targetParam)
                    val withScheme = if (decoded.startsWith("http", true)) decoded else "https://${decoded.trimStart('/')}"
                    out.add(withScheme)
                }
            }

            // 4. Twitter / X media: ?format=jpg&name=small -> name=orig
            if (host.contains("twimg.com") && path.contains("/media/")) {
                if (q.isNotBlank() && Regex("""(?:^|&)name=(?!orig(?:&|$))[^&]+""", RegexOption.IGNORE_CASE).containsMatchIn(q)) {
                    val upgradedQ = Regex("""(^|&)name=[^&]+""", RegexOption.IGNORE_CASE).replace(q, "$1name=orig")
                    out.add("$origin$path?$upgradedQ")
                } else if (Regex(""":(?:small|medium|large|thumb)$""", RegexOption.IGNORE_CASE).containsMatchIn(path)) {
                    val upgradedPath = Regex(""":(?:small|medium|large|thumb)$""", RegexOption.IGNORE_CASE).replace(path, ":orig")
                    out.add(if (q.isNotBlank()) "$origin$upgradedPath?$q" else "$origin$upgradedPath")
                } else if (q.isBlank() && !path.endsWith(":orig", ignoreCase = true)) {
                    out.add("$origin$path?name=orig")
                }
            }

            // 5. Reddit preview.redd.it -> direct i.redd.it
            if (host == "preview.redd.it" && path.length > 1) {
                out.add("https://i.redd.it$path")
            }

            // 6. WordPress Jetpack Photon: i0.wp.com/example.com/wp-content/... -> direct origin + param-free
            if (Regex("""^i[0-3]\.wp\.com$""").matches(host) && path.count { it == '/' } >= 2) {
                val strippedOrigin = "https:/${path}"
                out.add(strippedOrigin)
            }

            // 7. Wikimedia Commons / MediaWiki thumbnails: /images/thumb/a/ab/File.jpg/400px-File.jpg -> /images/a/ab/File.jpg
            val wikiThumb = Regex("""^(.*?/images)/thumb/([^/]+/[^/]+/[^/]+)/[^/]+$""", RegexOption.IGNORE_CASE).find(path)
            if (wikiThumb != null) {
                out.add("$origin${wikiThumb.groupValues[1]}/${wikiThumb.groupValues[2]}")
            }

            // 8. Fandom / Wikia: /revision/latest/scale-to-width-down/400 -> /revision/latest
            val fandomThumb = Regex("""^(.*?/revision/latest)/scale-to-width-down/\d+(?:/.*)?$""", RegexOption.IGNORE_CASE).find(path)
            if (fandomThumb != null) {
                val base = "$origin${fandomThumb.groupValues[1]}"
                out.add(if (q.isNotBlank()) "$base?$q" else base)
            }

            // 9. Cloudinary transforms: /image/upload/w_400,c_limit,q_auto/v123/img.jpg -> /image/upload/v123/img.jpg
            val cloudMatch = Regex("""^(.*?/(?:image|video)/upload)/([^/]+)/(.+)$""", RegexOption.IGNORE_CASE).find(path)
            if (cloudMatch != null) {
                val transformSeg = cloudMatch.groupValues[2]
                if (Regex("""(?:^|,)(?:w|h|c|q|f|dpr|e|ar)_[^,]+""").containsMatchIn(transformSeg)) {
                    val rebuilt = "$origin${cloudMatch.groupValues[1]}/${cloudMatch.groupValues[3]}"
                    out.add(if (q.isNotBlank()) "$rebuilt?$q" else rebuilt)
                }
            }

            // Check for signed/tokenized URLs so query authentication parameters are NEVER stripped
            val hasSignedAuthParam = q.isNotBlank() && q.split('&').any { param ->
                val key = param.substringBefore('=').lowercase()
                key in setOf(
                    "sig", "signature", "token", "auth", "expires", "exp",
                    "hmac", "policy", "key-pair-id", "hdnea", "st", "hash"
                ) || key.startsWith("x-amz-") || key.startsWith("x-goog-")
            }

            // 10. Google / Blogger / Googleusercontent size segments (/s400/, /w600-h800/, =s400, =w600-h800-rw)
            val googleSizeSeg = Regex("""/(?:s|w|h)\d{2,4}(?:-[a-z0-9_-]+)?/""", RegexOption.IGNORE_CASE)
            if (!hasSignedAuthParam && googleSizeSeg.containsMatchIn(normalized) && !normalized.contains("/s0/")) {
                out.add(googleSizeSeg.replace(normalized, "/s0/"))
            }
            val googleEqualsSuffix = Regex("""=(?:s|w|h)\d{2,4}(?:-[^/?&#]+)?(?=$|[?&#])""", RegexOption.IGNORE_CASE)
            if (!hasSignedAuthParam && googleEqualsSuffix.containsMatchIn(normalized) && !normalized.contains("=s0")) {
                out.add(googleEqualsSuffix.replace(normalized, "=s0"))
            }

            // 11. Strip small width/resize/thumb/quality query parameters (?w=300&resize=300%2C450...) only when URL is NOT cryptographically signed
            if (q.isNotBlank() && !hasSignedAuthParam) {
                val sizingRe = Regex(
                    """(?:^|&)(?:w|width|h|height|resize|fit|thumb|size|sz|maxw|maxwidth|maxheight)=(\d{2,4})(?:&|%2c|,|x|$)""",
                    RegexOption.IGNORE_CASE
                )
                val hasSmallSizing = sizingRe.findAll(q).any {
                    (it.groupValues.getOrNull(1)?.toIntOrNull() ?: 9999) < 1200
                }
                val hasLowQualityParam = Regex("""(?:^|&)(?:q|quality)=([1-8]\d)(?:&|$)""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(q)
                if (hasSmallSizing || hasLowQualityParam) {
                    val filteredParams = q.split('&')
                        .filterNot { p ->
                            val k = p.substringBefore('=').lowercase()
                            k in setOf(
                                "w", "width", "h", "height", "resize", "fit",
                                "quality", "q", "thumb", "crop", "dpr", "maxwidth", "maxheight"
                            )
                        }
                    val base = "$origin$path"
                    out.add(if (filteredParams.isEmpty()) base else "$base?${filteredParams.joinToString("&")}")
                }
            }

            // 12. WordPress -WxH.ext, -scaled.ext, Shopify _medium/_400x, and generic thumb filename/directory patterns
            val wpThumb = Regex("""(-\d{2,4}x\d{2,4}|-scaled)(\.(?:jpe?g|png|webp|avif))""", RegexOption.IGNORE_CASE)
            if (wpThumb.containsMatchIn(normalized)) {
                out.add(wpThumb.replace(normalized) { m -> m.groupValues[2] })
            }
            val shopifyThumb = Regex(
                """(_(?:pico|icon|thumb|small|compact|medium|large|grande)|_\d{2,4}x(?:\d{2,4})?)(\.(?:jpe?g|png|webp|avif))""",
                RegexOption.IGNORE_CASE
            )
            if (shopifyThumb.containsMatchIn(normalized)) {
                out.add(shopifyThumb.replace(normalized) { m -> m.groupValues[2] })
            }
            val thumbSuffix = Regex("""([_-](?:thumb|thumbnail|small|medium|mini|preview|low))(\.(?:jpe?g|png|webp|avif))""", RegexOption.IGNORE_CASE)
            if (thumbSuffix.containsMatchIn(normalized)) {
                out.add(thumbSuffix.replace(normalized) { m -> m.groupValues[2] })
            }
            if (includeSpeculative) {
                val thumbDirSeg = Regex("""/(?:thumbs?|thumbnails?|small|preview|sample)/""", RegexOption.IGNORE_CASE)
                if (thumbDirSeg.containsMatchIn(normalized)) {
                    out.add(thumbDirSeg.replace(normalized, "/original/"))
                    out.add(thumbDirSeg.replace(normalized, "/images/"))
                    out.add(thumbDirSeg.replace(normalized, "/"))
                }
            }
        }
        out.remove(rawUrl)
        return out.toList().take(12)
    }

    data class FastViewerResolution(
        val viewerPageUrl: String,
        val imageUrl: String,
        val candidates: List<String> = emptyList()
    )

    private fun readHtmlUpTo(reader: java.io.Reader, maxChars: Int = 300_000): String {
        val sb = StringBuilder(16 * 1024)
        val buf = CharArray(16 * 1024)
        while (sb.length < maxChars) {
            val toRead = minOf(buf.size, maxChars - sb.length)
            val n = reader.read(buf, 0, toRead)
            if (n < 0) break
            if (n > 0) sb.append(buf, 0, n)
        }
        return sb.toString()
    }

    /**
     * Ultra-fast parallel HEAD (with lightweight Range GET fallback) check for predictable
     * CDN candidates (e.g. 3hentai / nhentai / unwrapped resize proxies). Confirms which
     * candidate URL returns a real >=4 KB image without fetching or rendering HTML viewer pages.
     */
    suspend fun probeDirectHighResCandidatesFast(
        context: Context?,
        items: List<Pair<String, List<String>>>,
        pageReferer: String,
        userAgent: String,
        cookies: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val cleanItems = items.mapNotNull { (id, urls) ->
            val filtered = urls.asSequence()
                .map { normalizeFetchUrl(it, pageReferer) }
                .filter { (it.startsWith("http://", true) || it.startsWith("https://", true)) && !WebPageImageScanner.isLikelyThumbnailUrl(it) }
                .distinct()
                .toList()
            if (id.isNotBlank() && filtered.isNotEmpty()) id to filtered else null
        }
        if (cleanItems.isEmpty()) return@withContext emptyMap()

        val total = cleanItems.size
        val results = ConcurrentHashMap<String, String>()
        val doneCounter = AtomicInteger(0)
        val cleanUa = HiddenWebViewHost.stripWebViewToken(userAgent)
        val activeCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val parentJob = coroutineContext[Job]
        val isCancelled = { parentJob?.isActive == false }
        val cancelHandle = parentJob?.invokeOnCompletion { cause ->
            if (cause != null) activeCalls.toList().forEach { runCatching { it.cancel() } }
        }
        val originRef = extractOriginReferer(pageReferer)
        val pageApexSite = extractRegistrableSite(extractHostKey(pageReferer))
        val apexRef = if (pageApexSite.contains("3hentai.net") || pageApexSite.contains("nhentai.net")) {
            "https://$pageApexSite/"
        } else ""
        val rawRefModes = buildList {
            if (pageReferer.isNotBlank()) add(0 to pageReferer)
            if (originRef.isNotBlank() && originRef != pageReferer) add(1 to originRef)
            if (apexRef.isNotBlank() && apexRef != originRef && apexRef != pageReferer) add(3 to apexRef)
            add(2 to "")
        }.distinctBy { it.second }
        val imageExtPathRe = Regex("""\.(?:jpe?g|png|webp|avif|gif|bmp)(?:[?#]|$)""", RegexOption.IGNORE_CASE)
        val workerCount = (if (context != null) AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context) else 24)
            .coerceIn(12, 40)
            .coerceAtMost(total)

        fun buildProbeRequest(urlStr: String, activeReferer: String, useHead: Boolean): Request {
            val reqBuilder = Request.Builder()
                .url(urlStr)
                .header("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.9,*/*;q=0.5")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Site", computeSecFetchSite(urlStr, activeReferer))
            if (useHead) {
                reqBuilder.head()
            } else {
                reqBuilder.get().header("Range", "bytes=0-1023")
            }
            val mergedCookies = getMergedCookieHeader(urlStr, cookies)
            if (cleanUa.isNotBlank()) reqBuilder.header("User-Agent", cleanUa)
            if (activeReferer.isNotBlank()) reqBuilder.header("Referer", activeReferer)
            if (mergedCookies.isNotBlank()) reqBuilder.header("Cookie", mergedCookies)
            return reqBuilder.build()
        }

        fun checkResponseValid(resp: okhttp3.Response, isRangeProbe: Boolean, candUrl: String): Pair<Boolean, String?> {
            val code = resp.code
            if (code == 429 || code == 503) {
                val retryAfterMs = (resp.header("Retry-After")?.trim()?.toLongOrNull() ?: 1L) * 1000L
                recordHostOutcome(candUrl, statusCode = code, isRateLimited = true, retryAfterMs = retryAfterMs)
                return false to "RATE_LIMIT"
            }
            if (code !in 200..299) {
                if (code in setOf(408, 500, 502, 504)) {
                    recordHostOutcome(candUrl, statusCode = code, isTransientError = true)
                }
                return false to "HTTP_$code"
            }
            val ct = resp.header("Content-Type")?.lowercase().orEmpty()
            val isImageCt = (ct.startsWith("image/") && !ct.contains("svg")) ||
                ((ct.contains("octet-stream") || ct.isBlank()) && imageExtPathRe.containsMatchIn(candUrl))
            if (!isImageCt) {
                return false to (if (!isRangeProbe && (ct.isBlank() || ct.contains("octet-stream"))) "NEED_RANGE" else null)
            }
            val totalLen = resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                ?: resp.header("Content-Length")?.toLongOrNull()
                ?: -1L
            if (totalLen in 0L until 4096L) return false to null
            if (isRangeProbe) {
                val headBytes = runCatching {
                    val inp = resp.body?.byteStream() ?: return@runCatching ByteArray(0)
                    val buf = ByteArray(1024)
                    var off = 0
                    while (off < buf.size) {
                        val n = inp.read(buf, off, buf.size - off)
                        if (n <= 0) break
                        off += n
                    }
                    buf.copyOf(off)
                }.getOrDefault(ByteArray(0))
                if (headBytes.size >= 16) {
                    val dims = runCatching { parseRasterHeaderDimensions(headBytes) }.getOrNull()
                    if (dims != null && maxOf(dims.first, dims.second) < 500) {
                        return false to null
                    }
                }
            }
            recordHostOutcome(candUrl, isSuccess = true)
            return true to resp.request.url.toString()
        }

        fun probeOneItem(itemId: String, candList: List<String>) {
            val preferredCached = candList.firstNotNullOfOrNull { predictGalleryCachedUrl(it) }
            val orderedCands = if (!preferredCached.isNullOrBlank()) {
                (listOf(preferredCached) + candList).distinct()
            } else {
                candList
            }
            for (candUrl in orderedCands.take(8)) {
                if (isCancelled()) break
                val hostKey = extractHostKey(candUrl)
                val preferredMode = if (hostKey.isNotBlank()) hostWorkingRefererMode[hostKey] else null
                val refModes = if (preferredMode != null) {
                    rawRefModes.filter { it.first == preferredMode } + rawRefModes.filterNot { it.first == preferredMode }
                } else {
                    rawRefModes
                }
                val hit = runCatching {
                    var resolved: String? = null
                    var saw403AllModes = false
                    for ((modeId, activeRef) in refModes) {
                        if (isCancelled() || resolved != null) break
                        var tries = 0
                        var shouldSwitchRef = false
                        while (tries < 2 && resolved == null && !isCancelled()) {
                            tries++
                            val (okHead, headInfo) = withHostConcurrencyPermit(candUrl, isCancelled) {
                                executeCallInterruptibly(
                                    probeHttpClient,
                                    buildProbeRequest(candUrl, activeRef, useHead = true),
                                    isCancelled,
                                    activeCalls
                                ).use { checkResponseValid(it, isRangeProbe = false, candUrl = candUrl) }
                            }
                            if (okHead && headInfo != null) {
                                if (hostKey.isNotBlank()) hostWorkingRefererMode[hostKey] = modeId
                                resolved = headInfo
                                break
                            }
                            if (headInfo == "RATE_LIMIT" && tries < 2) {
                                continue
                            }
                            if (headInfo == "HTTP_405" || headInfo == "HTTP_403" || headInfo == "HTTP_501" ||
                                headInfo == "HTTP_400" || headInfo == "NEED_RANGE"
                            ) {
                                var rangeTries = 0
                                while (rangeTries < 2 && resolved == null && !isCancelled()) {
                                    rangeTries++
                                    val (okRange, rangeInfo) = withHostConcurrencyPermit(candUrl, isCancelled) {
                                        executeCallInterruptibly(
                                            probeHttpClient,
                                            buildProbeRequest(candUrl, activeRef, useHead = false),
                                            isCancelled,
                                            activeCalls
                                        ).use { checkResponseValid(it, isRangeProbe = true, candUrl = candUrl) }
                                    }
                                    if (okRange && rangeInfo != null) {
                                        if (hostKey.isNotBlank()) hostWorkingRefererMode[hostKey] = modeId
                                        resolved = rangeInfo
                                        break
                                    }
                                    if (rangeInfo == "RATE_LIMIT" && rangeTries < 2) {
                                        continue
                                    }
                                    if (rangeInfo == "HTTP_403" || rangeInfo == "HTTP_401" || headInfo == "HTTP_403") {
                                        saw403AllModes = true
                                        shouldSwitchRef = true
                                    }
                                    break
                                }
                                if (resolved != null || shouldSwitchRef) break
                            }
                            break
                        }
                        if (!shouldSwitchRef && resolved == null) break
                    }
                    if (resolved == null && saw403AllModes) {
                        recordHostOutcome(candUrl, statusCode = 403)
                    }
                    resolved
                }.onFailure { err ->
                    if (err is kotlinx.coroutines.CancellationException) throw err
                    if (err is IOException && !isCancelled()) {
                        recordHostOutcome(candUrl, isTransientError = true)
                    }
                }.getOrNull()
                if (!hit.isNullOrBlank()) {
                    recordPredictableGalleryPattern(hit)
                    results[itemId] = hit
                    break
                }
            }
            onProgress(doneCounter.incrementAndGet(), total)
        }

        // Probe-1, Fly-All: discover exact CDN origin + /d/ vs /data/ + extension + Referer with 1 sample per gallery first
        val seenGalleryKeys = hashSetOf<String>()
        val seedItems = mutableListOf<Pair<String, List<String>>>()
        val remainingItems = mutableListOf<Pair<String, List<String>>>()
        for (item in cleanItems) {
            val gKey = item.second.firstNotNullOfOrNull { extractGalleryCacheKey(it) }
            if (gKey != null && seenGalleryKeys.add(gKey)) {
                seedItems.add(item)
            } else {
                remainingItems.add(item)
            }
        }

        try {
            if (seedItems.isNotEmpty() && !isCancelled()) {
                val seedSem = Semaphore(workerCount.coerceIn(1, 16))
                coroutineScope {
                    seedItems.map { (itemId, candList) ->
                        launch(Dispatchers.IO) {
                            seedSem.withPermit {
                                coroutineContext.ensureActive()
                                probeOneItem(itemId, candList)
                            }
                        }
                    }.forEach { it.join() }
                }
            }
            if (remainingItems.isNotEmpty() && !isCancelled()) {
                val channel = Channel<Pair<String, List<String>>>(Channel.UNLIMITED)
                remainingItems.forEach { channel.trySend(it) }
                channel.close()
                val remWorkers = workerCount.coerceAtMost(remainingItems.size)
                coroutineScope {
                    (0 until remWorkers).map {
                        launch(Dispatchers.IO) {
                            for ((itemId, candList) in channel) {
                                coroutineContext.ensureActive()
                                probeOneItem(itemId, candList)
                            }
                        }
                    }.forEach { it.join() }
                }
            }
        } finally {
            cancelHandle?.dispose()
        }
        results.toMap()
    }

    suspend fun resolveViewerPagesBatchFast(
        context: Context,
        viewerUrls: List<String>,
        pageReferer: String,
        userAgent: String,
        cookies: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, FastViewerResolution> = withContext(Dispatchers.IO) {
        val cleanUrls = viewerUrls.asSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
            .toList()
        if (cleanUrls.isEmpty()) return@withContext emptyMap()

        val total = cleanUrls.size
        val results = ConcurrentHashMap<String, FastViewerResolution>()
        val doneCounter = AtomicInteger(0)
        val cleanUa = HiddenWebViewHost.stripWebViewToken(userAgent)
        val coverUrlRe = Regex("""/cover\.(?:jpe?g|png|webp|avif)(?:[?#]|$)""", RegexOption.IGNORE_CASE)
        val activeCalls = ConcurrentHashMap.newKeySet<okhttp3.Call>()
        val parentJob = coroutineContext[Job]
        val isCancelled = { parentJob?.isActive == false }
        val cancelHandle = parentJob?.invokeOnCompletion { cause ->
            if (cause != null) activeCalls.toList().forEach { runCatching { it.cancel() } }
        }

        // Cap HTML viewer concurrency to 12 so origins don't trigger mass 429 rate-limits
        val workerCount = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context)
            .coerceIn(4, 12)
            .coerceAtMost(cleanUrls.size.coerceAtLeast(1))
        val channel = Channel<String>(Channel.UNLIMITED)
        cleanUrls.forEach { channel.trySend(it) }
        channel.close()

        try {
            coroutineScope {
                (0 until workerCount).map {
                    launch(Dispatchers.IO) {
                        for (vUrl in channel) {
                            coroutineContext.ensureActive()
                            val resolved = runCatching {
                                val now = (System.nanoTime() / 1_000_000L)
                                val cached = viewerUrlCache[vUrl]?.let { (ts, cachedUrl) ->
                                    if (now - ts < 60_000L && cachedUrl.isNotBlank()) cachedUrl else null
                                }
                                if (cached != null) {
                                    val cands = (deriveFullResolutionCandidates(cached, includeSpeculative = false) + cached).distinct()
                                    return@runCatching FastViewerResolution(vUrl, cached, cands)
                                }
                                val reqBuilder = Request.Builder()
                                    .url(vUrl)
                                    .get()
                                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                                    .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                                val mergedCookies = getMergedCookieHeader(vUrl, cookies)
                                if (cleanUa.isNotBlank()) reqBuilder.header("User-Agent", cleanUa)
                                if (pageReferer.isNotBlank()) reqBuilder.header("Referer", pageReferer)
                                if (mergedCookies.isNotBlank()) reqBuilder.header("Cookie", mergedCookies)

                                var finalUrlStr = vUrl
                                var directImageUrl: String? = null
                                var html = ""
                                var attempts = 0
                                while (attempts < 2 && !isCancelled()) {
                                    attempts++
                                    var shouldRetry429 = false
                                    var retryWaitMs = 550L
                                    var okResp = false
                                    withHostConcurrencyPermit(vUrl, isCancelled, maxOverride = 6) {
                                        executeCallInterruptibly(
                                            viewerHttpClient,
                                            reqBuilder.build(),
                                            isCancelled,
                                            activeCalls
                                        ).use { resp ->
                                            val setCookies = resp.headers("Set-Cookie")
                                            if (setCookies.isNotEmpty()) {
                                                runCatching {
                                                    val cm = android.webkit.CookieManager.getInstance()
                                                    setCookies.forEach { hdr -> cm?.setCookie(vUrl, hdr) }
                                                }
                                                invalidateHostCookies(vUrl)
                                            }
                                            if (resp.code == 429 || resp.code == 503) {
                                                val retryHdr = resp.header("Retry-After")?.trim()?.toLongOrNull()
                                                retryWaitMs = ((retryHdr ?: 1L) * 700L).coerceIn(500L, 3_000L)
                                                recordHostOutcome(vUrl, statusCode = resp.code, isRateLimited = true, retryAfterMs = retryWaitMs)
                                                shouldRetry429 = true
                                            } else if (resp.code == 403) {
                                                recordHostOutcome(vUrl, statusCode = 403)
                                            } else if (resp.code in setOf(408, 500, 502, 504)) {
                                                recordHostOutcome(vUrl, statusCode = resp.code, isTransientError = true)
                                            } else if (resp.isSuccessful) {
                                                okResp = true
                                                recordHostOutcome(vUrl, isSuccess = true)
                                                val ct = resp.header("Content-Type")?.lowercase().orEmpty()
                                                finalUrlStr = resp.request.url.toString()
                                                if (ct.startsWith("image/")) {
                                                    directImageUrl = finalUrlStr
                                                } else {
                                                    html = resp.body?.charStream()?.buffered()?.use { r ->
                                                        readHtmlUpTo(r, 300_000)
                                                    }.orEmpty()
                                                }
                                            }
                                        }
                                    }
                                    if (okResp) break
                                    if (shouldRetry429 && attempts < 2) {
                                        sleepInterruptibly(retryWaitMs, isCancelled)
                                        continue
                                    }
                                    return@runCatching null
                                }
                                if (!directImageUrl.isNullOrBlank()) {
                                    val img = directImageUrl!!
                                    if (!WebPageImageScanner.isLikelyThumbnailUrl(img) && !coverUrlRe.containsMatchIn(img)) {
                                        viewerUrlCache[vUrl] = now to img
                                        val cands = (deriveFullResolutionCandidates(img, includeSpeculative = false) + img).distinct()
                                        return@runCatching FastViewerResolution(vUrl, img, cands)
                                    }
                                    return@runCatching null
                                }
                                if (html.length < 80) return@runCatching null
                                val headLow = html.substring(0, minOf(html.length, 4000)).lowercase()
                                val isCf = headLow.contains("cf-browser-verification") ||
                                    headLow.contains("challenge-platform") ||
                                    headLow.contains("just a moment") ||
                                    headLow.contains("checking your browser") ||
                                    headLow.contains("cf-turnstile")
                                if (isCf) {
                                    return@runCatching null
                                }

                                val bestUrl = extractBestViewerImageUrlFromHtml(
                                    html = html,
                                    viewerUrl = finalUrlStr,
                                    allowMetaPreviewFallback = false
                                )?.takeIf {
                                    !WebPageImageScanner.isLikelyThumbnailUrl(it) && !coverUrlRe.containsMatchIn(it)
                                } ?: return@runCatching null

                                val normBest = normalizeFetchUrl(bestUrl, finalUrlStr)
                                viewerUrlCache[vUrl] = now to normBest
                                val cands = (deriveFullResolutionCandidates(normBest, includeSpeculative = false) + normBest).distinct()
                                FastViewerResolution(vUrl, normBest, cands)
                            }.onFailure { err ->
                                if (err is kotlinx.coroutines.CancellationException) throw err
                                if (err is IOException && !isCancelled()) {
                                    recordHostOutcome(vUrl, isTransientError = true)
                                }
                            }.getOrNull()

                            if (resolved != null && resolved.imageUrl.isNotBlank()) {
                                results[vUrl] = resolved
                            }
                            onProgress(doneCounter.incrementAndGet(), total)
                        }
                    }
                }.forEach { it.join() }
            }
        } finally {
            cancelHandle?.dispose()
        }
        results.toMap()
    }

    private fun resolveViewerPageImageUrl(
        viewerUrl: String,
        referer: String,
        userAgent: String,
        cookies: String,
        isCancelledOrPaused: () -> Boolean = { false },
        activeCalls: MutableSet<okhttp3.Call>? = null
    ): String? {
        if (isCancelledOrPaused()) return null
        val now = (System.nanoTime() / 1_000_000L)
        viewerUrlCache[viewerUrl]?.let { (ts, cachedUrl) ->
            if (now - ts < 60_000L && cachedUrl.isNotBlank()) return cachedUrl
        }
        val reqBuilder = Request.Builder()
            .url(viewerUrl)
            .get()
            .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
        if (userAgent.isNotBlank()) reqBuilder.header("User-Agent", userAgent)
        if (referer.isNotBlank()) reqBuilder.header("Referer", referer)
        if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)

        val html = executeCallInterruptibly(viewerHttpClient, reqBuilder.build(), isCancelledOrPaused, activeCalls).use { resp ->
            if (!resp.isSuccessful) return null
            val ct = resp.header("Content-Type")?.lowercase().orEmpty()
            val finalUrlStr = resp.request.url.toString()
            if (ct.startsWith("image/")) {
                viewerUrlCache[viewerUrl] = now to finalUrlStr
                return finalUrlStr
            }
            resp.body?.charStream()?.buffered()?.use { r ->
                readHtmlUpTo(r, 300_000)
            }.orEmpty()
        }
        if (html.isBlank()) return null
        return extractBestViewerImageUrlFromHtml(html, viewerUrl)?.also { resolved ->
            viewerUrlCache[viewerUrl] = now to resolved
        }
    }

    internal fun extractBestViewerImageUrlFromHtml(
        html: String,
        viewerUrl: String,
        allowMetaPreviewFallback: Boolean = true
    ): String? {
        val url = runCatching { URL(viewerUrl) }.getOrNull() ?: return null
        val coverUrlRe = Regex("""/cover\.(?:jpe?g|png|webp|avif)(?:[?#]|$)""", RegexOption.IGNORE_CASE)
        val junkImgRe = Regex("""(avatar|icon|logo|favicon|sprite|blank|spinner|loader)""", RegexOption.IGNORE_CASE)
        fun resolveUrl(raw: String?): String? {
            val clean = raw?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("data:image/svg", true) } ?: return null
            return runCatching { URL(url, clean).toString() }.getOrNull()
        }
        fun isThumbOrCover(u: String): Boolean =
            WebPageImageScanner.isLikelyThumbnailUrl(u) || coverUrlRe.containsMatchIn(u)

        // 1. Explicit download / original / full-resolution links on the viewer page
        val explicitDlMatch = Regex(
            """<a[^>]+(?:download|id=["'][^"']*(?:download|original|full|highres|high-res)[^"']*["']|class=["'][^"']*(?:download|original|full|highres|high-res)[^"']*["'])[^>]+href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
            ?: Regex(
                """<a[^>]+href=["']([^"']+\.(?:jpe?g|png|webp|avif)(?:\?[^"']*)?)["'][^>]*>(?:[^<]*(?:original|full|download|descargar|raw|hd)[^<]*)</a>""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
        resolveUrl(explicitDlMatch)?.takeIf { !isThumbOrCover(it) }?.let { return it }

        val attrPriority = listOf(
            "data-full-url", "data-full", "data-orig-file", "data-original-src",
            "data-original", "data-hires", "data-hi-res", "data-raw", "data-zoom-image",
            "data-large-file", "data-large", "data-src", "src"
        )
        val pictureRe = Regex("""<picture\b[^>]*>([\s\S]*?)</picture>""", RegexOption.IGNORE_CASE)
        val srcsetRe = Regex("""\b(?:data-srcset|srcset)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val imgTagRe = Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE)

        // 1b. Primary viewer container block (#image-container, .image-container, #viewer, #reader, #main-image)
        val primaryViewerBlock = WebSeriesCrawler.extractBalancedBlockByMarker(
            html,
            listOf(
                "id=\"image-container\"", "id='image-container'",
                "class=\"image-container\"", "class='image-container'",
                "id=\"viewer\"", "id=\"reader\"", "id=\"main-image\"",
                "reading-content", "readerarea"
            )
        )
        if (!primaryViewerBlock.isNullOrBlank()) {
            for (pm in pictureRe.findAll(primaryViewerBlock)) {
                for (sm in srcsetRe.findAll(pm.groupValues[1])) {
                    val picked = WebPageImageScanner.pickHighestResolutionFromSrcset(sm.groupValues[1], viewerUrl) ?: continue
                    if (!junkImgRe.containsMatchIn(picked.first) && !isThumbOrCover(picked.first)) {
                        return picked.first
                    }
                }
            }
            for (im in imgTagRe.findAll(primaryViewerBlock)) {
                val attrs = im.groupValues[1]
                val ss = srcsetRe.find(attrs)?.groupValues?.getOrNull(1)?.let {
                    WebPageImageScanner.pickHighestResolutionFromSrcset(it, viewerUrl)
                }
                if (ss != null && !junkImgRe.containsMatchIn(ss.first) && !isThumbOrCover(ss.first)) {
                    return ss.first
                }
                for (attr in attrPriority) {
                    val candRaw = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1) ?: continue
                    val abs = resolveUrl(candRaw) ?: continue
                    if (!junkImgRe.containsMatchIn(abs) && !isThumbOrCover(abs)) {
                        return abs
                    }
                }
            }
        }

        // Strip chrome + related/thumb blocks before generic anchor/img scanning
        var cleanedHtml = html
            .replace(Regex("""<(?:header|nav|footer|aside)\b[\s\S]*?</(?:header|nav|footer|aside)>""", RegexOption.IGNORE_CASE), " ")
        listOf("related-container", "more-like-this", "similar-galleries", "thumbnail-container", "gallerythumbs").forEach { marker ->
            WebSeriesCrawler.extractBalancedBlockByMarker(cleanedHtml, listOf(marker))?.let { blk ->
                cleanedHtml = cleanedHtml.replace(blk, " ")
            }
        }

        // 2. Direct non-thumbnail/non-cover image hrefs in main viewer body
        val dlMatch = Regex(
            """<a[^>]+href=["']([^"']+\.(?:jpe?g|png|webp|avif)(?:\?[^"']*)?)["']""",
            RegexOption.IGNORE_CASE
        ).findAll(cleanedHtml)
            .mapNotNull { resolveUrl(it.groupValues[1]) }
            .firstOrNull { !isThumbOrCover(it) && !junkImgRe.containsMatchIn(it) && !it.contains("banner", ignoreCase = true) }
        if (dlMatch != null) return dlMatch

        // 3. Inspect <picture><source srcset|data-srcset> and scored <img> tags across cleaned HTML
        var bestCandidate: String? = null
        var bestScore = Int.MIN_VALUE

        for (pm in pictureRe.findAll(cleanedHtml)) {
            for (sm in srcsetRe.findAll(pm.groupValues[1])) {
                val picked = WebPageImageScanner.pickHighestResolutionFromSrcset(sm.groupValues[1], viewerUrl) ?: continue
                val abs = picked.first
                if (junkImgRe.containsMatchIn(abs)) continue
                val score = picked.second + 1200 + (if (isThumbOrCover(abs)) -2500 else 0)
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = abs
                }
            }
        }

        val mainIdOrClassRe = Regex("""\b(?:id|class)=["'][^"']*(?:image|main-img|main_image|full-image|wallpaper|photo|reader|viewer|page)[^"']*["']""", RegexOption.IGNORE_CASE)
        val noiseAttrRe = Regex("""\b(?:id|class)=["'][^"']*(?:thumb|avatar|icon|logo|related|recommend|sidebar|promo|banner)[^"']*["']""", RegexOption.IGNORE_CASE)
        for (im in imgTagRe.findAll(cleanedHtml)) {
            val attrs = im.groupValues[1]
            if (noiseAttrRe.containsMatchIn(attrs)) continue
            val isMainTarget = mainIdOrClassRe.containsMatchIn(attrs)
            val attrW = Regex("""\bwidth=["']?(\d{2,4})""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val attrH = Regex("""\bheight=["']?(\d{2,4})""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

            val imgSrcset = srcsetRe.find(attrs)?.groupValues?.getOrNull(1)?.let {
                WebPageImageScanner.pickHighestResolutionFromSrcset(it, viewerUrl)
            }
            if (imgSrcset != null && !junkImgRe.containsMatchIn(imgSrcset.first)) {
                val score = imgSrcset.second + (if (isMainTarget) 2000 else 600) + (if (isThumbOrCover(imgSrcset.first)) -2500 else 0)
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = imgSrcset.first
                }
            }

            for ((idx, attr) in attrPriority.withIndex()) {
                val candRaw = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1) ?: continue
                val abs = resolveUrl(candRaw) ?: continue
                if (junkImgRe.containsMatchIn(abs)) continue
                val explicitBonus = (attrPriority.size - idx) * 120
                val dimScore = if (attrW > 0 && attrH > 0) maxOf(attrW, attrH) else 0
                val mainBonus = if (isMainTarget) 2000 else 0
                val thumbPenalty = if (isThumbOrCover(abs) || (attrW in 1..300 && attrH in 1..380)) -2500 else 0
                val score = explicitBonus + dimScore + mainBonus + thumbPenalty
                if (score > bestScore) {
                    bestScore = score
                    bestCandidate = abs
                }
                break
            }
        }
        if (bestCandidate != null && bestScore > -1000) {
            return bestCandidate
        }

        // 4. <link rel="image_src">
        val linkImg = Regex(
            """<link[^>]+rel=["']image_src["'][^>]+href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        resolveUrl(linkImg)?.takeIf { !isThumbOrCover(it) }?.let { return it }

        // 5. Last resort: og:image / twitter:image (social preview)
        if (allowMetaPreviewFallback) {
            val ogMatch = Regex(
                """<meta[^>]+(?:property|name)=["'](?:og:image|twitter:image)["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:image|twitter:image)["']""",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
            resolveUrl(ogMatch)?.let { return it }
        }

        return bestCandidate
    }

    private class HttpRateLimitedException(val retryAfterMs: Long, msg: String) : IOException(msg)
    private class HttpStatusException(val code: Int, msg: String) : IOException(msg)

    private fun extractOriginReferer(referer: String): String {
        if (referer.isBlank()) return ""
        return runCatching {
            val u = URL(referer)
            "${u.protocol}://${u.authority}/"
        }.getOrDefault("")
    }

    private fun extractRegistrableSite(hostRaw: String): String {
        val h = hostRaw.lowercase().trimEnd('.')
        if (h.isBlank()) return ""
        val parts = h.split('.')
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else h
    }

    private fun computeSecFetchSite(targetUrl: String, referer: String): String {
        if (referer.isBlank()) return "none"
        return runCatching {
            val tu = URL(targetUrl)
            val ru = URL(referer)
            val tHost = tu.host.orEmpty().lowercase()
            val rHost = ru.host.orEmpty().lowercase()
            when {
                tu.protocol.equals(ru.protocol, ignoreCase = true) && tHost == rHost -> "same-origin"
                extractRegistrableSite(tHost).isNotEmpty() && extractRegistrableSite(tHost) == extractRegistrableSite(rHost) -> "same-site"
                else -> "cross-site"
            }
        }.getOrDefault("cross-site")
    }

    private fun mergeCookies(baseCookieHeader: String, setCookieHeaders: List<String>?): String {
        if (setCookieHeaders.isNullOrEmpty()) return baseCookieHeader
        val jar = linkedMapOf<String, String>()
        baseCookieHeader.split(';').forEach { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val k = trimmed.substring(0, eq).trim()
                if (k.isNotEmpty()) jar[k] = trimmed.substring(eq + 1).trim()
            }
        }
        setCookieHeaders.forEach { header ->
            val firstSeg = header.substringBefore(';').trim()
            val eq = firstSeg.indexOf('=')
            if (eq > 0) {
                val k = firstSeg.substring(0, eq).trim()
                if (k.isNotEmpty()) jar[k] = firstSeg.substring(eq + 1).trim()
            }
        }
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun sleepInterruptibly(totalMs: Long, isCancelledOrPaused: () -> Boolean) {
        val step = 100L
        var waited = 0L
        while (waited < totalMs) {
            if (isCancelledOrPaused()) throw InterruptedException("Pausado")
            Thread.sleep(minOf(step, totalMs - waited))
            waited += step
        }
    }

    private fun fetchImageViaHttpUrlConnection(
        rawUrl: String,
        referer: String,
        userAgent: String,
        cookies: String,
        isCancelledOrPaused: () -> Boolean = { false },
        onHttp403: () -> Unit = {}
    ): Triple<ByteArray, String, String>? {
        val originRef = extractOriginReferer(referer)
        val refTries = listOf(referer, originRef, "").distinct()
        var recorded403 = false
        for (ref in refTries) {
            if (isCancelledOrPaused()) return null
            var conn: java.net.HttpURLConnection? = null
            try {
                val opened = URL(rawUrl).openConnection() as? java.net.HttpURLConnection ?: continue
                conn = opened
                opened.instanceFollowRedirects = true
                opened.connectTimeout = 5_000
                opened.readTimeout = 8_000
                opened.requestMethod = "GET"
                opened.setRequestProperty("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.9,*/*;q=0.5")
                opened.setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                if (userAgent.isNotBlank()) opened.setRequestProperty("User-Agent", userAgent)
                if (ref.isNotBlank()) opened.setRequestProperty("Referer", ref)
                val merged = getMergedCookieHeader(rawUrl, cookies)
                if (merged.isNotBlank()) opened.setRequestProperty("Cookie", merged)
                val code = opened.responseCode
                if (code in 200..299) {
                    val ct = opened.contentType?.lowercase().orEmpty()
                    val bytes = opened.inputStream.use { it.readBytes() }
                    if (bytes.size >= 128 && !ct.contains("text/html")) {
                        return Triple(bytes, ct, opened.url?.toString() ?: rawUrl)
                    }
                } else if (code == 404 || code == 410) {
                    break
                } else if (code == 403 && !recorded403) {
                    recorded403 = true
                    onHttp403()
                }
            } catch (_: Throwable) {
                // try next referer
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return null
    }

    private fun fetchImageBytesWithRetry(
        rawUrl: String,
        referer: String,
        userAgent: String,
        cookies: String,
        isCancelledOrPaused: () -> Boolean = { false },
        maxRetries: Int = 1,
        activeCalls: MutableSet<okhttp3.Call>? = null,
        preferHttp1: Boolean = false,
        skipHostPenalty: Boolean = false
    ): Triple<ByteArray, String, String>? {
        val imgHostKey = runCatching { URL(rawUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        val originRef = extractOriginReferer(referer)
        val rawModes = buildList {
            if (referer.isNotBlank()) add(0 to referer)
            if (originRef.isNotBlank() && originRef != referer) add(1 to originRef)
            val apexSite = extractRegistrableSite(imgHostKey.ifBlank { extractHostKey(referer) })
            if (apexSite.isNotBlank() && (apexSite.contains("3hentai.net") || apexSite.contains("nhentai.net"))) {
                val apexRef = "https://$apexSite/"
                if (apexRef != originRef && apexRef != referer) add(3 to apexRef)
            }
            add(2 to "")
        }.distinctBy { it.second }
        val preferredMode = if (imgHostKey.isNotBlank()) hostWorkingRefererMode[imgHostKey] else null
        val refererCandidates = if (preferredMode != null) {
            val preferred = rawModes.filter { it.first == preferredMode }
            val others = rawModes.filterNot { it.first == preferredMode }
            preferred + others
        } else {
            rawModes
        }

        var lastError: Throwable? = null
        var refererIdx = 0
        var refererSwitches = 0
        var sleepRetriesUsed = 0
        var cookieRefreshedOn403 = false
        var useHttp1 = preferHttp1
        val maxSleepRetries = maxRetries.coerceIn(0, 3)

        while (true) {
            if (isCancelledOrPaused()) throw InterruptedException("Pausado")
            val (modeId, activeReferer) = refererCandidates[refererIdx.coerceAtMost(refererCandidates.lastIndex)]
            val t0 = System.nanoTime() / 1_000_000L
            val res = runCatching {
                fetchImageBytes(
                    rawUrl,
                    activeReferer,
                    userAgent,
                    cookies,
                    isCancelledOrPaused,
                    activeCalls,
                    useHttp1 = useHttp1,
                    skipHostPenalty = skipHostPenalty
                )
            }
            val elapsed = ((System.nanoTime() / 1_000_000L) - t0).coerceAtLeast(1L)
            val value = res.getOrNull()
            if (value != null && value.first.isNotEmpty()) {
                if (imgHostKey.isNotBlank() && (refererSwitches > 0 || preferredMode == null)) {
                    hostWorkingRefererMode[imgHostKey] = modeId
                }
                AdaptiveResourceManager.recordNetworkOutcome(elapsed, isRateLimited = false, isSuccess = true)
                return value
            }
            lastError = res.exceptionOrNull()
            if (lastError is InterruptedException || lastError is kotlinx.coroutines.CancellationException) throw lastError

            val statusCode = (lastError as? HttpStatusException)?.code
            val isRateLimited = lastError is HttpRateLimitedException
            AdaptiveResourceManager.recordNetworkOutcome(elapsed, isRateLimited = isRateLimited, isSuccess = false)

            // On 403/401 hotlink rejection, cycle cleanly through ALL referer modes (page -> origin -> empty)
            if ((statusCode == 403 || statusCode == 401) && refererIdx + 1 < refererCandidates.size && refererSwitches < refererCandidates.size - 1) {
                refererIdx++
                refererSwitches++
                if (!cookieRefreshedOn403) {
                    cookieRefreshedOn403 = true
                    invalidateHostCookies(rawUrl)
                }
                continue
            }
            if (statusCode == 404 || statusCode == 410 || statusCode == 403 || statusCode == 401) {
                break
            }

            val isHttp2OrStreamErr = lastError is java.net.ProtocolException ||
                lastError is javax.net.ssl.SSLException ||
                lastError is java.net.SocketException ||
                lastError is java.io.EOFException ||
                (lastError is IOException && lastError !is HttpStatusException && lastError !is HttpRateLimitedException)

            val isTransient = isRateLimited ||
                statusCode in setOf(408, 500, 502, 503, 504) ||
                lastError is java.net.SocketTimeoutException ||
                lastError is java.net.ConnectException ||
                isHttp2OrStreamErr

            if (sleepRetriesUsed < maxSleepRetries && isTransient) {
                if (isHttp2OrStreamErr && !useHttp1) {
                    // Automatically downgrade failing HTTP/2 streams (RST_STREAM / reset / incomplete read) to clean HTTP/1.1
                    useHttp1 = true
                }
                val jitter = java.util.concurrent.ThreadLocalRandom.current().nextLong(80L, 280L)
                val backoffMs = if (isRateLimited) {
                    ((lastError as HttpRateLimitedException).retryAfterMs + jitter).coerceIn(350L, 5_000L)
                } else {
                    (200L * (sleepRetriesUsed + 1) + jitter).coerceAtMost(2_000L)
                }
                sleepRetriesUsed++
                sleepInterruptibly(backoffMs, isCancelledOrPaused)
            } else {
                break
            }
        }
        if (lastError != null) throw lastError
        return null
    }

    private fun fetchImageBytes(
        rawUrl: String,
        referer: String,
        userAgent: String,
        cookies: String,
        isCancelledOrPaused: () -> Boolean = { false },
        activeCalls: MutableSet<okhttp3.Call>? = null,
        useHttp1: Boolean = false,
        skipHostPenalty: Boolean = false
    ): Triple<ByteArray, String, String>? {
        val normalizedRaw = normalizeFetchUrl(rawUrl, referer)
        if (normalizedRaw.startsWith("data:image/", ignoreCase = true)) {
            val commaIdx = normalizedRaw.indexOf(',')
            if (commaIdx <= 0) return null
            val header = normalizedRaw.substring(0, commaIdx).lowercase()
            val payload = normalizedRaw.substring(commaIdx + 1)
            val bytes = if (header.contains(";base64")) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
            }
            return Triple(bytes, header, normalizedRaw)
        }
        if (normalizedRaw.startsWith("blob:", ignoreCase = true)) {
            throw HttpStatusException(403, "Recurso blob requiere navegador WebView")
        }
        if (normalizedRaw.startsWith("file:", ignoreCase = true)) {
            val localFile = runCatching { java.io.File(java.net.URI(normalizedRaw)) }.getOrNull()
                ?: java.io.File(normalizedRaw.removePrefix("file://").removePrefix("file:"))
            if (!localFile.exists() || !localFile.isFile) {
                throw HttpStatusException(404, "Imagen local en caché no encontrada")
            }
            val extHint = localFile.extension.lowercase()
            val mime = when (extHint) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "avif" -> "image/avif"
                "gif" -> "image/gif"
                "bmp" -> "image/bmp"
                else -> "image/jpeg"
            }
            return Triple(localFile.readBytes(), mime, normalizedRaw)
        }

        val initialSite = extractRegistrableSite(extractHostKey(normalizedRaw))
        val clientToUse = if (useHttp1) http1Client else httpClient
        var currentUrl = normalizedRaw
        var effectiveCookies = cookies
        var redirects = 0
        val cleanUa = HiddenWebViewHost.stripWebViewToken(userAgent)
        while (redirects < 6) {
            if (isCancelledOrPaused()) throw InterruptedException("Pausado")
            val url = URL(currentUrl)
            val curSite = extractRegistrableSite(url.host.orEmpty())
            val reqCookiesSource = if (initialSite.isNotEmpty() && curSite == initialSite) effectiveCookies else ""
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .get()
                .header("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.9,*/*;q=0.5")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .header("Sec-Fetch-Dest", "image")
                .header("Sec-Fetch-Mode", "no-cors")
                .header("Sec-Fetch-Site", computeSecFetchSite(currentUrl, referer))
            val mergedReqCookies = getMergedCookieHeader(currentUrl, reqCookiesSource)
            if (cleanUa.isNotBlank()) reqBuilder.header("User-Agent", cleanUa)
            if (referer.isNotBlank()) reqBuilder.header("Referer", referer)
            if (mergedReqCookies.isNotBlank()) reqBuilder.header("Cookie", mergedReqCookies)

            var redirectedNextUrl: String? = null
            var updatedCookies = effectiveCookies
            var receivedSetCookies: List<String> = emptyList()
            val fetched: Triple<ByteArray, String, String>? = withHostConcurrencyPermit(currentUrl, isCancelledOrPaused) {
                try {
                    executeCallInterruptibly(clientToUse, reqBuilder.build(), isCancelledOrPaused, activeCalls).use { resp ->
                        val code = resp.code
                        val setCookies = resp.headers("Set-Cookie")
                        if (setCookies.isNotEmpty()) {
                            receivedSetCookies = setCookies
                        }
                        if (code in 300..399) {
                            val loc = resp.header("Location")
                            if (!loc.isNullOrBlank()) {
                                redirectedNextUrl = URL(url, loc).toString()
                            }
                            return@withHostConcurrencyPermit null
                        }
                        if (code == 429 || code == 503) {
                            val retryAfterMs = (resp.header("Retry-After")?.trim()?.toLongOrNull() ?: 2L) * 1000L
                            if (!skipHostPenalty) {
                                recordHostOutcome(currentUrl, statusCode = code, isRateLimited = true, retryAfterMs = retryAfterMs)
                            }
                            throw HttpRateLimitedException(retryAfterMs, "Límite temporal del servidor (HTTP $code)")
                        }
                        if (code !in 200..299) {
                            if (!skipHostPenalty) {
                                if (code == 403) {
                                    recordHostOutcome(currentUrl, statusCode = code)
                                } else if (code in setOf(408, 500, 502, 504)) {
                                    recordHostOutcome(currentUrl, statusCode = code, isTransientError = true)
                                }
                            }
                            val reason = when (code) {
                                403 -> "HTTP 403 Acceso denegado"
                                404 -> "HTTP 404 Imagen no encontrada"
                                410 -> "HTTP 410 Recurso expirado"
                                else -> "HTTP $code"
                            }
                            throw HttpStatusException(code, reason)
                        }
                        val body = resp.body ?: return@withHostConcurrencyPermit null
                        val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                        val rawContentLength = body.contentLength()
                        val expectedLen = rawContentLength.takeIf { it in 1024L..24_000_000L }?.toInt() ?: (256 * 1024)
                        val bytes = readImageResponseBytes(
                            inputStream = body.byteStream(),
                            expectedLength = expectedLen,
                            isCancelledOrPaused = isCancelledOrPaused
                        )
                        if (rawContentLength > 0L && bytes.size.toLong() < rawContentLength) {
                            if (!skipHostPenalty) {
                                recordHostOutcome(currentUrl, isTransientError = true)
                            }
                            throw IOException("Descarga de imagen incompleta (${bytes.size}/$rawContentLength bytes)")
                        }
                        recordHostOutcome(currentUrl, isSuccess = true)
                        Triple(bytes, contentType, currentUrl)
                    }
                } catch (ioe: IOException) {
                    if (!skipHostPenalty && ioe !is HttpStatusException && ioe !is HttpRateLimitedException) {
                        recordHostOutcome(currentUrl, isTransientError = true)
                    }
                    throw ioe
                }
            }
            if (receivedSetCookies.isNotEmpty()) {
                updatedCookies = mergeCookies(updatedCookies, receivedSetCookies)
                runCatching {
                    val cm = android.webkit.CookieManager.getInstance()
                    receivedSetCookies.forEach { hdr -> cm?.setCookie(currentUrl, hdr) }
                }
                invalidateHostCookies(currentUrl)
            }
            effectiveCookies = updatedCookies
            if (fetched != null) return fetched
            val nextUrl = redirectedNextUrl ?: return null
            currentUrl = nextUrl
            redirects++
        }
        return null
    }

    internal fun readImageResponseBytes(
        inputStream: InputStream,
        expectedLength: Int,
        isCancelledOrPaused: () -> Boolean,
        maxDurationMs: Long = 16_000L
    ): ByteArray {
        val deadlineNs = System.nanoTime() + (maxDurationMs.coerceAtLeast(1L) * 1_000_000L)
        return inputStream.use { stream ->
            val buf = readChunkBufferLocal.get() ?: ByteArray(64 * 1024)
            if (expectedLength in 1024..24_000_000 && maxDurationMs > 500L) {
                val exact = ByteArray(expectedLength)
                var offset = 0
                while (offset < expectedLength) {
                    if (isCancelledOrPaused()) throw InterruptedException("Pausado")
                    if (System.nanoTime() > deadlineNs) {
                        throw java.net.SocketTimeoutException("Tiempo de espera agotado leyendo imagen")
                    }
                    val n = stream.read(exact, offset, expectedLength - offset)
                    if (n < 0) return exact.copyOf(offset)
                    offset += n
                }
                val extra = stream.read(buf, 0, buf.size)
                if (extra < 0) {
                    return exact
                }
                val overflow = ByteArrayOutputStream(expectedLength + extra + 32_768)
                overflow.write(exact)
                overflow.write(buf, 0, extra)
                while (true) {
                    if (isCancelledOrPaused()) throw InterruptedException("Pausado")
                    if (System.nanoTime() > deadlineNs) {
                        throw java.net.SocketTimeoutException("Tiempo de espera agotado leyendo imagen")
                    }
                    val n = stream.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n > 0) overflow.write(buf, 0, n)
                }
                return overflow.toByteArray()
            }

            val initialCap = expectedLength.takeIf { it in 1024..24_000_000 } ?: (64 * 1024)
            val out = ByteArrayOutputStream(initialCap)
            val chunkLen = when {
                maxDurationMs <= 500L -> 1
                expectedLength in 1..4096 -> expectedLength
                else -> buf.size
            }
            while (true) {
                if (isCancelledOrPaused()) throw InterruptedException("Pausado")
                if (System.nanoTime() > deadlineNs) {
                    throw java.net.SocketTimeoutException("Tiempo de espera agotado leyendo imagen")
                }
                val n = stream.read(buf, 0, chunkLen)
                if (n < 0) break
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun readTrimmedAsciiHead(bytes: ByteArray, limit: Int = 96): String {
        val len = minOf(bytes.size, limit)
        var start = 0
        while (start < len && (bytes[start].toInt() and 0xFF) <= 0x20) start++
        return if (start >= len) "" else String(bytes, start, len - start, Charsets.ISO_8859_1).lowercase()
    }

    private fun detectRejectionReason(bytes: ByteArray, contentType: String): String {
        if (bytes.isEmpty()) return "Archivo vacío (0 bytes)"
        val head = readTrimmedAsciiHead(bytes, 120)
        return when {
            head.startsWith("<!doctype") || head.startsWith("<html") -> "El enlace devolvió HTML en lugar de imagen (protección o viewer)"
            head.startsWith("<svg") -> "Imagen vectorial SVG no compatible con visor raster"
            head.startsWith("{") -> "El servidor devolvió JSON en vez de imagen"
            contentType.contains("html") -> "Content-Type text/html inesperado"
            else -> "Formato de imagen no válido o corrupto (${bytes.size / 1024} KB)"
        }
    }

    /**
     * Validates magic bytes + real pixel dimensions via BitmapFactory, pure header parsing, or API 28+ ImageDecoder.
     * NEVER recompresses or resizes downloaded chapter images so 100% original quality and format
     * (JPEG, PNG, WebP, AVIF, HEIC, GIF, BMP) are preserved untouched on disk.
     */
    private fun validateAndNormalizeImage(
        bytes: ByteArray,
        contentType: String,
        url: String
    ): Triple<ByteArray, String, Pair<Int, Int>>? {
        if (bytes.size < 16) return null
        val head = readTrimmedAsciiHead(bytes, 96)
        if (head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("<svg") || head.startsWith("<?xml") || head.startsWith("{")) {
            return null
        }

        val realExt = detectImageExtension(bytes, contentType, url) ?: return null
        if (!isRasterContainerComplete(bytes, realExt)) {
            return null
        }
        val headerBounds = parseRasterHeaderDimensions(bytes)
        if (headerBounds != null) {
            return Triple(bytes, realExt, headerBounds)
        }

        val bitmapBounds = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        }.getOrNull()
        if (bitmapBounds != null) {
            return Triple(bytes, realExt, bitmapBounds)
        }

        // Validate AVIF, HEIC, extended WebP via Android P+ ImageDecoder WITHOUT recompressing bytes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val verifiedDims = runCatching {
                val src = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                var w = 0
                var h = 0
                val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    w = info.size.width
                    h = info.size.height
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    if (w > 256 && h > 256) {
                        decoder.setTargetSize(64, (h * 64f / w).toInt().coerceAtLeast(1))
                    }
                }
                bmp.recycle()
                if (w > 0 && h > 0) w to h else null
            }.getOrNull()
            if (verifiedDims != null) {
                return Triple(bytes, realExt, verifiedDims)
            }
        }

        return null
    }

    internal fun isRasterContainerComplete(bytes: ByteArray, ext: String): Boolean {
        if (bytes.size < 32) return false
        return when (ext.lowercase()) {
            "jpg", "jpeg" -> {
                if (bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return false
                val scanStart = (bytes.size - 16_384).coerceAtLeast(2)
                var hasEoi = false
                for (i in bytes.size - 2 downTo scanStart) {
                    if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xD9.toByte()) {
                        hasEoi = true
                        break
                    }
                }
                hasEoi
            }
            "png" -> {
                if (bytes[0] != 0x89.toByte() || bytes[1] != 0x50.toByte() || bytes[2] != 0x4E.toByte() || bytes[3] != 0x47.toByte()) {
                    return false
                }
                val tailStart = (bytes.size - 256).coerceAtLeast(8)
                var hasIend = false
                for (i in bytes.size - 8 downTo tailStart) {
                    if (bytes[i] == 0x49.toByte() && bytes[i + 1] == 0x45.toByte() &&
                        bytes[i + 2] == 0x4E.toByte() && bytes[i + 3] == 0x44.toByte()
                    ) {
                        hasIend = true
                        break
                    }
                }
                hasIend
            }
            "webp" -> {
                if (bytes[0] != 0x52.toByte() || bytes[1] != 0x49.toByte() || bytes[2] != 0x46.toByte() || bytes[3] != 0x46.toByte()) {
                    return false
                }
                val riffLenUnsigned = ((bytes[4].toLong() and 0xFFL)) or
                    ((bytes[5].toLong() and 0xFFL) shl 8) or
                    ((bytes[6].toLong() and 0xFFL) shl 16) or
                    ((bytes[7].toLong() and 0xFFL) shl 24)
                riffLenUnsigned < 12L || (riffLenUnsigned + 8L) <= bytes.size.toLong()
            }
            else -> true
        }
    }

    internal fun parseRasterHeaderDimensions(bytes: ByteArray): Pair<Int, Int>? {
        fun u16Be(off: Int): Int = ((bytes[off].toInt() and 0xFF) shl 8) or (bytes[off + 1].toInt() and 0xFF)
        fun u16Le(off: Int): Int = (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
        fun u32Be(off: Int): Int = ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

        // PNG IHDR
        if (bytes.size >= 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
            bytes[12] == 0x49.toByte() && bytes[13] == 0x48.toByte() &&
            bytes[14] == 0x44.toByte() && bytes[15] == 0x52.toByte()
        ) {
            val w = u32Be(16)
            val h = u32Be(20)
            if (w > 0 && h > 0) return w to h
        }

        // GIF87a / GIF89a
        if (bytes.size >= 10 && bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()) {
            val w = u16Le(6)
            val h = u16Le(8)
            if (w > 0 && h > 0) return w to h
        }

        // JPEG SOFn marker
        if (bytes.size >= 12 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            var pos = 2
            while (pos + 4 < bytes.size) {
                while (pos < bytes.size && bytes[pos] != 0xFF.toByte()) pos++
                while (pos < bytes.size && bytes[pos] == 0xFF.toByte()) pos++
                if (pos >= bytes.size) break
                val marker = bytes[pos].toInt() and 0xFF
                pos++
                if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker in 0xD0..0xD7)) continue
                if (pos + 2 > bytes.size) break
                val segLen = u16Be(pos)
                if (segLen < 2 || pos + segLen > bytes.size) break
                if (marker in listOf(0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF) && segLen >= 7) {
                    val h = u16Be(pos + 3)
                    val w = u16Be(pos + 5)
                    if (w > 0 && h > 0) return w to h
                }
                pos += segLen
            }
        }

        // WebP (VP8X / VP8 / VP8L)
        if (bytes.size >= 30 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() && bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
        ) {
            val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
            if (chunk == "VP8X" && bytes.size >= 30) {
                val w = 1 + ((bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or ((bytes[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((bytes[27].toInt() and 0xFF) or ((bytes[28].toInt() and 0xFF) shl 8) or ((bytes[29].toInt() and 0xFF) shl 16))
                if (w > 0 && h > 0) return w to h
            } else if (chunk == "VP8 " && bytes.size >= 30 &&
                bytes[23] == 0x9D.toByte() && bytes[24] == 0x01.toByte() && bytes[25] == 0x2A.toByte()
            ) {
                val w = u16Le(26) and 0x3FFF
                val h = u16Le(28) and 0x3FFF
                if (w > 0 && h > 0) return w to h
            } else if (chunk == "VP8L" && bytes.size >= 25) {
                val b0 = bytes[21].toInt() and 0xFF
                val b1 = bytes[22].toInt() and 0xFF
                val b2 = bytes[23].toInt() and 0xFF
                val b3 = bytes[24].toInt() and 0xFF
                val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                val w = (bits and 0x3FFF) + 1
                val h = ((bits ushr 14) and 0x3FFF) + 1
                if (w > 0 && h > 0) return w to h
            }
        }
        return null
    }

    private fun detectImageExtension(bytes: ByteArray, contentType: String, url: String): String? {
        if (bytes.size >= 12) {
            // PNG: 89 50 4E 47
            if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
                return "png"
            }
            // GIF: 47 49 46
            if (bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte()) {
                return "gif"
            }
            // WEBP: RIFF....WEBP
            if (bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() && bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
                bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() && bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
            ) {
                return "webp"
            }
            // JPEG: FF D8 FF
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
                return "jpg"
            }
            // BMP: 42 4D
            if (bytes[0] == 0x42.toByte() && bytes[1] == 0x4D.toByte()) {
                return "bmp"
            }
            // ISO BMFF (AVIF / HEIC): ....ftypavif / avis / heic
            if (bytes[4] == 0x66.toByte() && bytes[5] == 0x74.toByte() && bytes[6] == 0x79.toByte() && bytes[7] == 0x70.toByte()) {
                val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase()
                if (brand.startsWith("avi") || brand.startsWith("hei") || brand.startsWith("mif")) {
                    return "avif"
                }
            }
        }
        return when {
            contentType.contains("png") -> "png"
            contentType.contains("webp") -> "webp"
            contentType.contains("avif") -> "avif"
            contentType.contains("gif") -> "gif"
            contentType.contains("bmp") -> "bmp"
            contentType.contains("jpeg") || contentType.contains("jpg") -> "jpg"
            url.lowercase().contains(".png") -> "png"
            url.lowercase().contains(".webp") -> "webp"
            url.lowercase().contains(".avif") -> "avif"
            url.lowercase().contains(".gif") -> "gif"
            else -> "jpg"
        }
    }
}

