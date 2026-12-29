package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume

/**
 * Experimental high-speed persistent image downloader into a single `.cbz`.
 *
 * Stacks four orthogonal speed mechanisms while keeping exact selection order (0001..NNNN)
 * and atomic per-image crash-resume (`session.json` + `pages/XXXX.ext`):
 *  1. **Isolated `HttpEngine` Chromium Lanes (`setTrafficStatsTag`)**: Uses a fixed ring of 12
 *     socket tags on the singleton `HttpEngine` (Android 14+). Distinct tags prevent HTTP/2 and
 *     HTTP/3 QUIC connection sharing, opening up to 12 truly independent BoringSSL/QUIC sockets
 *     that all pass Cloudflare `cf_clearance` without JA3 403s.
 *  2. **Multi-Socket `Protocol.HTTP_1_1` TCP Pool**: Escapes ISP/carrier UDP-443 QUIC throttling
 *     by automatically measuring EWMA throughput (`QUIC_LANE` vs `H1_TCP`) per host and steering
 *     all subsequent images onto whichever transport runs fastest.
 *  3. **CDN Mirror `Range` Striping**: When `MaxUrlResolver` provides sibling mirrors sharing the
 *     exact same URI path & query (e.g. `i1..i9.nhentai.net`, `m1..m9.imhentai.xxx`), byte-range
 *     chunks stripe across different CDN edge hosts AND different sockets simultaneously.
 *  4. **Adaptive 6-Worker Sliding-Window Pipeline + Batched WebView `fetch()` Pool**: Keeps up to
 *     6 images concurrently in flight (automatically backing off on 429/503), multiplying throughput
 *     even on servers that ignore `Range` (`200 OK`) and eliminating inter-image RTT/404 gaps.
 *     Hosts blocked behind Turnstile fall back to a 4-way concurrent WebView `fetch()` pool
 *     before touching live DOM viewer navigation.
 */
object AutoWebPageCbzPilot {

    private const val SESSION_DIR_NAME = "kuro_auto1_session"
    private const val SESSION_FILE_NAME = "session.json"
    private const val PAGES_DIR_NAME = "pages"
    private const val MIN_VALID_IMAGE_BYTES = 512
    private const val MAX_IMAGE_BYTES = 32 * 1024 * 1024

    // Fixed ring of 12 TrafficStats tags (safe app range, well below 0xFFFFFF00..0xFFFFFFFF).
    // Official Android docs guarantee HttpEngine never shares TCP/H2/QUIC sockets across tags.
    private const val LANE_TAG_BASE = 0x4B520001
    private const val LANE_TAG_COUNT = 12

    private const val PIPELINE_WORKERS = 6
    private const val WEBVIEW_FETCH_CONCURRENCY = 4
    private const val RANGE_PROBE_BYTES = 64 * 1024
    private const val MIN_CHUNK_BYTES = 32 * 1024
    private const val MAX_RANGE_SOCKETS_SOLO = 8
    private const val MAX_RANGE_SOCKETS_PIPELINED = 3
    private const val SLOW_TRANSPORT_THRESHOLD_BPS = 450.0 * 1024.0

    private const val DIRECT_TIMEOUT_MS = 14_000L
    private const val DOM_SRC_WAIT_MS = 4_500L
    private const val POLL_INTERVAL_MS = 40L
    private const val B64_CHUNK_SIZE = 1_048_576
    private const val CLOUDFLARE_HOST_SKIP_THRESHOLD = 3

    // Dedicated multi-socket HTTP/1.1 client: forces independent TCP congestion windows
    // (never multiplexed H2) and bypasses carrier UDP/443 QUIC throttling when allowed by host.
    private val rangeHttp1Client: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(48, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val htmlClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 12
            maxRequestsPerHost = 6
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(12, 3, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val contentRangeRegex = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

    data class SessionItem(
        val index: Int,
        val url: String,
        val highResUrl: String,
        val viewerPageUrl: String,
        val done: Boolean = false,
        val savedFileName: String = "",
        val ext: String = "jpg",
        val savedBytes: Long = 0L,
        val width: Int = 0,
        val height: Int = 0,
        val tgKey: String = "",
        val tgMid: String = "",
        val tgSubIdx: Int = 0,
        val tgScrollTop: Int = -1,
        val tgDistFromBottom: Int = -1,
        val tgShared: Boolean = false
    )

    data class SavedSession(
        val id: String,
        val title: String,
        val cbzName: String,
        val originalGalleryUrl: String,
        val items: List<SessionItem>,
        val lastError: String? = null,
        val destinationId: String = ExternalDownloadDestination.APP_ONLY.id,
        val saveSeparate: Boolean = false
    ) {
        val totalCount: Int get() = items.size
        val savedCount: Int get() = items.count { it.done }
        val totalSavedBytes: Long get() = items.sumOf { if (it.done) it.savedBytes else 0L }
        val isComplete: Boolean get() = totalCount > 0 && savedCount >= totalCount
        val destination: ExternalDownloadDestination
            get() = ExternalDownloadDestination.entries.firstOrNull { it.id == destinationId }
                ?: ExternalDownloadDestination.APP_ONLY
    }

    data class ProgressUpdate(
        val session: SavedSession,
        val currentIndex: Int,
        val phaseText: String,
        val resolutionText: String = ""
    )

    data class RunResult(
        val session: SavedSession,
        val savedCount: Int,
        val totalCount: Int,
        val elapsedMs: Long
    )

    data class PackResult(
        val savedCount: Int,
        val zipBytes: Long
    )

    private data class DirectAttempt(
        val bytes: ByteArray?,
        val mime: String,
        val statusCode: Int,
        val cfChallenged: Boolean,
        val winningUrl: String = ""
    )

    private fun sessionRootDir(context: Context): File =
        File(context.applicationContext.filesDir, SESSION_DIR_NAME)

    private fun pagesDir(context: Context): File =
        File(sessionRootDir(context), PAGES_DIR_NAME)

    private fun sessionJsonFile(context: Context): File =
        File(sessionRootDir(context), SESSION_FILE_NAME)

    fun createSession(
        context: Context,
        selectedItems: List<InteractiveSelectedImageItem>,
        title: String,
        cbzName: String,
        originalGalleryUrl: String,
        destination: ExternalDownloadDestination = ExternalDownloadDestination.APP_ONLY,
        saveSeparate: Boolean = false
    ): SavedSession {
        discardSession(context)
        pagesDir(context).mkdirs()
        val mapped = selectedItems.mapIndexed { idx, item ->
            SessionItem(
                index = idx,
                url = item.url.trim(),
                highResUrl = item.highResUrl?.trim().orEmpty(),
                viewerPageUrl = item.viewerPageUrl?.trim().orEmpty(),
                width = item.width,
                height = item.height,
                tgKey = item.key.trim(),
                tgMid = item.tgMid.trim(),
                tgSubIdx = item.tgSubIdx,
                tgScrollTop = item.tgScrollTop,
                tgDistFromBottom = item.tgDistFromBottom,
                tgShared = item.tgShared
            )
        }
        val session = SavedSession(
            id = "auto1_${System.currentTimeMillis()}",
            title = title.ifBlank { "Manga Web" },
            cbzName = cbzName,
            originalGalleryUrl = originalGalleryUrl,
            items = mapped,
            destinationId = destination.id,
            saveSeparate = saveSeparate
        )
        persistSession(context, session)
        return session
    }

    fun loadActiveSession(context: Context): SavedSession? {
        val file = sessionJsonFile(context)
        if (!file.exists()) return null
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val arr = obj.optJSONArray("items") ?: return null
            val pDir = pagesDir(context)
            val items = ArrayList<SessionItem>(arr.length())
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val savedName = it.optString("savedFileName", "")
                val diskFile = if (savedName.isNotBlank()) File(pDir, savedName) else null
                val existsOnDisk = diskFile != null && diskFile.exists() && diskFile.length() >= MIN_VALID_IMAGE_BYTES
                val flaggedDone = it.optBoolean("done", false) && existsOnDisk
                items.add(
                    SessionItem(
                        index = it.optInt("index", i),
                        url = it.optString("url", ""),
                        highResUrl = it.optString("highResUrl", ""),
                        viewerPageUrl = it.optString("viewerPageUrl", ""),
                        done = flaggedDone,
                        savedFileName = if (flaggedDone) savedName else "",
                        ext = it.optString("ext", "jpg").ifBlank { "jpg" },
                        savedBytes = if (flaggedDone) diskFile?.length() ?: 0L else 0L,
                        width = it.optInt("width", 0),
                        height = it.optInt("height", 0),
                        tgKey = it.optString("tgKey", ""),
                        tgMid = it.optString("tgMid", ""),
                        tgSubIdx = it.optInt("tgSubIdx", 0),
                        tgScrollTop = it.optInt("tgScrollTop", -1),
                        tgDistFromBottom = it.optInt("tgDistFromBottom", -1),
                        tgShared = it.optBoolean("tgShared", false)
                    )
                )
            }
            if (items.isEmpty()) {
                discardSession(context)
                return null
            }
            SavedSession(
                id = obj.optString("id", "auto1"),
                title = obj.optString("title", "Manga Web"),
                cbzName = obj.optString("cbzName", "imagenes_kuro.cbz"),
                originalGalleryUrl = obj.optString("originalGalleryUrl", ""),
                items = items,
                lastError = obj.optString("lastError", "").takeIf { it.isNotBlank() },
                destinationId = obj.optString("destinationId", ExternalDownloadDestination.APP_ONLY.id)
                    .ifBlank { ExternalDownloadDestination.APP_ONLY.id },
                saveSeparate = obj.optBoolean("saveSeparate", false)
            )
        }.getOrNull()
    }

    fun persistSession(context: Context, session: SavedSession) {
        runCatching {
            val root = sessionRootDir(context)
            root.mkdirs()
            val arr = JSONArray()
            session.items.forEach { item ->
                arr.put(JSONObject().apply {
                    put("index", item.index)
                    put("url", item.url)
                    put("highResUrl", item.highResUrl)
                    put("viewerPageUrl", item.viewerPageUrl)
                    put("done", item.done)
                    put("savedFileName", item.savedFileName)
                    put("ext", item.ext)
                    put("savedBytes", item.savedBytes)
                    put("width", item.width)
                    put("height", item.height)
                    if (item.tgKey.isNotBlank()) put("tgKey", item.tgKey)
                    if (item.tgMid.isNotBlank()) put("tgMid", item.tgMid)
                    if (item.tgSubIdx != 0) put("tgSubIdx", item.tgSubIdx)
                    if (item.tgScrollTop != -1) put("tgScrollTop", item.tgScrollTop)
                    if (item.tgDistFromBottom != -1) put("tgDistFromBottom", item.tgDistFromBottom)
                    if (item.tgShared) put("tgShared", true)
                })
            }
            val rootObj = JSONObject().apply {
                put("id", session.id)
                put("title", session.title)
                put("cbzName", session.cbzName)
                put("originalGalleryUrl", session.originalGalleryUrl)
                put("lastError", session.lastError.orEmpty())
                put("destinationId", session.destinationId)
                put("saveSeparate", session.saveSeparate)
                put("items", arr)
            }
            val target = sessionJsonFile(context)
            val tmp = File(root, "$SESSION_FILE_NAME.tmp")
            tmp.writeText(rootObj.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun discardSession(context: Context) {
        runCatching {
            val root = sessionRootDir(context)
            if (root.exists()) root.deleteRecursively()
        }
    }

    fun packSessionToCbz(context: Context, session: SavedSession, destZip: File): PackResult {
        val pDir = pagesDir(context)
        var writtenCount = 0
        ZipOutputStream(BufferedOutputStream(FileOutputStream(destZip), 256 * 1024)).use { zos ->
            session.items.forEachIndexed { idx, item ->
                if (!item.done || item.savedFileName.isBlank()) return@forEachIndexed
                val src = File(pDir, item.savedFileName)
                if (!src.exists() || src.length() < MIN_VALID_IMAGE_BYTES) return@forEachIndexed
                val bytes = src.readBytes()
                if (bytes.size < MIN_VALID_IMAGE_BYTES) return@forEachIndexed
                val cleanExt = item.ext.lowercase(Locale.ROOT)
                    .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp") }
                    ?.let { if (it == "jpeg") "jpg" else it }
                    ?: "jpg"
                val entryName = String.format(Locale.ROOT, "%04d.%s", idx + 1, cleanExt)
                val crc = CRC32().apply { update(bytes) }.value
                val entry = ZipEntry(entryName).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    this.crc = crc
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
                writtenCount++
            }
            zos.flush()
        }
        return PackResult(
            savedCount = writtenCount,
            zipBytes = if (destZip.exists()) destZip.length() else 0L
        )
    }

    fun listSavedSessionFiles(context: Context, session: SavedSession): List<Pair<SessionItem, File>> {
        val pDir = pagesDir(context)
        val out = ArrayList<Pair<SessionItem, File>>(session.items.size)
        session.items.forEach { item ->
            if (!item.done || item.savedFileName.isBlank()) return@forEach
            val f = File(pDir, item.savedFileName)
            if (f.exists() && f.length() >= MIN_VALID_IMAGE_BYTES) {
                out.add(item to f)
            }
        }
        return out
    }

    suspend fun runSession(
        context: Context,
        webView: WebView,
        initialSession: SavedSession,
        userAgent: String,
        onProgress: (ProgressUpdate) -> Unit,
        onPreviewBitmap: (bitmap: Bitmap, pageNumber: Int) -> Unit
    ): RunResult = withContext(Dispatchers.IO) {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()

        val startMs = SystemClock.elapsedRealtime()
        val mainHandler = Handler(Looper.getMainLooper())
        val pDir = pagesDir(context).apply { mkdirs() }
        val stateLock = Any()
        val mutableItems = initialSession.items.toMutableList()
        var curSession = initialSession.copy(lastError = null)

        // Adaptive transport, mirror, cookie & rate-limit state (scoped to this run)
        val laneCounter = AtomicInteger(0)
        val activeDirectImages = AtomicInteger(0)
        val learnedDirExt = ConcurrentHashMap<String, String>()
        val learnedWinHost = ConcurrentHashMap<String, Int>()
        val deadDirExtCounts = ConcurrentHashMap<String, AtomicInteger>()
        val hostCookieCache = ConcurrentHashMap<String, String>()
        val host403Streaks = ConcurrentHashMap<String, AtomicInteger>()
        val directBlockedHosts = ConcurrentHashMap.newKeySet<String>()
        val hostNoRange = ConcurrentHashMap.newKeySet<String>()
        val hostNoHttp1Range = ConcurrentHashMap.newKeySet<String>()
        val hostQuicBps = ConcurrentHashMap<String, Double>()
        val hostH1Bps = ConcurrentHashMap<String, Double>()
        val hostCooldownUntilMs = ConcurrentHashMap<String, AtomicLong>()
        val corsBlockedHosts = ConcurrentHashMap.newKeySet<String>()
        val deadMirrorHosts = ConcurrentHashMap.newKeySet<String>()
        val lastPreviewMs = AtomicLong(0L)
        persistSession(context, curSession)

        val effectiveUa = userAgent.ifBlank {
            withContext(Dispatchers.Main) {
                runCatching { webView.settings.userAgentString.orEmpty() }.getOrDefault("")
            }
        }.ifBlank {
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        }

        val chromeMajor = Regex("""Chrome/(\d+)\.""").find(effectiveUa)?.groupValues?.getOrNull(1)
        val isMobileUa = effectiveUa.contains("Mobile", ignoreCase = true) || effectiveUa.contains("Android", ignoreCase = true)
        val isWebViewUa = effectiveUa.contains("; wv", ignoreCase = true)
        val secChUa = chromeMajor?.let {
            val brand = if (isWebViewUa) "Android WebView" else "Google Chrome"
            "\"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"$it\", \"$brand\";v=\"$it\""
        }

        fun nextLaneTag(): Int = LANE_TAG_BASE + (Math.floorMod(laneCounter.getAndIncrement(), LANE_TAG_COUNT))

        fun currentRangeSocketCap(): Int {
            val inflight = activeDirectImages.get()
            return if (inflight <= 2) MAX_RANGE_SOCKETS_SOLO else MAX_RANGE_SOCKETS_PIPELINED
        }

        fun recordEwma(map: ConcurrentHashMap<String, Double>, host: String, bytes: Int, elapsedMs: Long) {
            if (host.isBlank() || bytes < 16 * 1024) return
            val bps = (bytes.toDouble() * 1000.0) / elapsedMs.coerceAtLeast(15L).toDouble()
            map.compute(host) { _, prev ->
                if (prev == null || prev <= 0.0) bps else (prev * 0.6 + bps * 0.4)
            }
        }

        fun markHostRateLimited(host: String) {
            if (host.isBlank()) return
            val until = SystemClock.elapsedRealtime() + 350L
            hostCooldownUntilMs.computeIfAbsent(host) { AtomicLong(0L) }
                .updateAndGet { prev -> maxOf(prev, until) }
        }

        suspend fun awaitHostCooldown(host: String) {
            if (host.isBlank()) return
            val until = hostCooldownUntilMs[host]?.get() ?: return
            val wait = until - SystemClock.elapsedRealtime()
            if (wait in 1L..2_000L) delay(wait)
        }

        fun cachedCookieForHost(url: String): String {
            val host = hostOf(url)
            if (host.isBlank()) return ""
            return hostCookieCache.computeIfAbsent(host) {
                runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
            }
        }

        fun mergedCookies(url: String, referer: String): String {
            val ck1 = cachedCookieForHost(url)
            val ck2 = if (referer.startsWith("http", true)) cachedCookieForHost(referer) else ""
            return when {
                ck1.isBlank() -> ck2
                ck2.isBlank() || ck1 == ck2 -> ck1
                else -> "$ck1; $ck2"
            }
        }

        fun buildHttp1Request(url: String, referer: String, rangeHeader: String?): Request {
            val cookie = mergedCookies(url, referer)
            val rb = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", effectiveUa)
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Accept-Encoding", "identity")
            if (secChUa != null) {
                rb.header("Sec-CH-UA", secChUa)
                rb.header("Sec-CH-UA-Mobile", if (isMobileUa) "?1" else "?0")
                if (effectiveUa.contains("Android", ignoreCase = true)) {
                    rb.header("Sec-CH-UA-Platform", "\"Android\"")
                }
            }
            rb.header("Sec-Fetch-Dest", "image")
            rb.header("Sec-Fetch-Mode", "no-cors")
            rb.header("Sec-Fetch-Site", secFetchSiteFor(url, referer))
            MaxUrlResolver.getRequiredHeaders(url, referer).forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) rb.header(k, v)
            }
            if (!rangeHeader.isNullOrBlank()) rb.header("Range", rangeHeader)
            if (cookie.isNotBlank()) rb.header("Cookie", cookie)
            return rb.build()
        }

        /**
         * Splits `[firstEnd + 1 .. totalSize - 1]` into balanced segments up to `maxSockets - 1`.
         */
        fun computeRemainingRanges(firstEnd: Int, totalSize: Int, maxSockets: Int): List<IntRange> {
            val startRem = firstEnd + 1
            val remLen = totalSize - startRem
            if (remLen <= 0) return emptyList()
            val maxParallel = (maxSockets - 1).coerceAtLeast(1)
            val chunkCount = (remLen / MIN_CHUNK_BYTES).coerceIn(1, maxParallel)
            val baseSize = remLen / chunkCount
            val ranges = ArrayList<IntRange>(chunkCount)
            var cursor = startRem
            for (c in 0 until chunkCount) {
                val end = if (c == chunkCount - 1) totalSize - 1 else (cursor + baseSize - 1)
                ranges.add(cursor..end)
                cursor = end + 1
            }
            return ranges
        }

        fun mirrorListFor(primaryUrl: String, siblings: List<String>): List<String> {
            val out = ArrayList<String>(siblings.size + 1)
            out.add(primaryUrl)
            siblings.forEach { s ->
                val h = hostOf(s)
                if (s != primaryUrl && h.isNotBlank() && h !in deadMirrorHosts && h !in directBlockedHosts) {
                    out.add(s)
                }
            }
            return out
        }

        fun fetchHttp1ChunkBytes(
            primaryUrl: String,
            mirrors: List<String>,
            chunkIdx: Int,
            referer: String,
            range: IntRange,
            isCancelled: () -> Boolean
        ): ByteArray? {
            val expected = range.last - range.first + 1
            val hdr = "bytes=${range.first}-${range.last}"
            val firstTarget = if (mirrors.size > 1) mirrors[chunkIdx % mirrors.size] else primaryUrl
            val attemptUrls = if (firstTarget == primaryUrl) listOf(primaryUrl, primaryUrl) else listOf(firstTarget, primaryUrl)

            for (targetUrl in attemptUrls) {
                if (isCancelled() || Thread.currentThread().isInterrupted) return null
                val got = runCatching {
                    rangeHttp1Client.newCall(buildHttp1Request(targetUrl, referer, hdr)).execute().use { resp ->
                        if (resp.code == 429 || resp.code == 503) {
                            markHostRateLimited(hostOf(targetUrl))
                            return@use null
                        }
                        if (resp.code != 206) {
                            if (targetUrl != primaryUrl && (resp.code == 403 || resp.code == 404)) {
                                deadMirrorHosts.add(hostOf(targetUrl))
                            }
                            return@use null
                        }
                        val body = resp.body ?: return@use null
                        val baos = ByteArrayOutputStream(expected)
                        val buf = ByteArray(64 * 1024)
                        body.byteStream().use { ins ->
                            while (true) {
                                if (isCancelled()) return@use null
                                val r = ins.read(buf)
                                if (r == -1) break
                                baos.write(buf, 0, r)
                            }
                        }
                        val arr = baos.toByteArray()
                        if (arr.size == expected) arr else null
                    }
                }.getOrNull()
                if (got != null) return got
            }
            return null
        }

        /**
         * Engine B: Multi-socket `Protocol.HTTP_1_1` segmented download (independent TCP sockets)
         * with optional CDN mirror striping. Ideal for non-Cloudflare hosts or carriers that
         * throttle UDP/443 QUIC.
         */
        suspend fun fetchSegmentedHttp1(
            imgUrl: String,
            mirrors: List<String>,
            referer: String
        ): DirectAttempt? = coroutineScope {
            val host = hostOf(imgUrl)
            if (host.isBlank() || host in hostNoHttp1Range || host in directBlockedHosts) {
                return@coroutineScope null
            }
            val t0 = SystemClock.elapsedRealtime()
            val probeRange = if (host in hostNoRange) null else "bytes=0-${RANGE_PROBE_BYTES - 1}"
            val req = buildHttp1Request(imgUrl, referer, probeRange)
            var activeRemJobs: List<Deferred<Pair<IntRange, ByteArray?>>> = emptyList()

            try {
                rangeHttp1Client.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val mime = resp.header("Content-Type").orEmpty()
                    val cfMit = resp.header("cf-mitigated")
                    if (code == 429 || code == 503) {
                        markHostRateLimited(host)
                        return@use DirectAttempt(null, mime, code, false, imgUrl)
                    }
                    if (code == 403 || cfMit.equals("challenge", ignoreCase = true)) {
                        hostNoHttp1Range.add(host)
                        return@use DirectAttempt(null, mime, code, true, imgUrl)
                    }
                    if (code == 404) {
                        val key = dirExtKeyOf(imgUrl)
                        if (key != null) deadDirExtCounts.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
                        return@use DirectAttempt(null, mime, 404, false, imgUrl)
                    }
                    if (code == 200) {
                        if (probeRange != null) hostNoRange.add(host)
                        val body = resp.body?.bytes() ?: return@use DirectAttempt(null, mime, 200, false, imgUrl)
                        if (isValidImage(body, mime)) {
                            recordEwma(hostH1Bps, host, body.size, SystemClock.elapsedRealtime() - t0)
                            learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                            return@use DirectAttempt(body, mime, 200, false, imgUrl)
                        }
                        return@use DirectAttempt(null, mime, 200, false, imgUrl)
                    }
                    if (code != 206) {
                        return@use DirectAttempt(null, mime, code, false, imgUrl)
                    }

                    val cr = parseContentRange(resp.header("Content-Range")) ?: return@use null
                    val (firstStart, firstEnd, totalSize) = cr
                    if (firstStart != 0 || totalSize <= 0 || totalSize > MAX_IMAGE_BYTES) return@use null
                    val firstExpected = firstEnd - firstStart + 1
                    val remRanges = computeRemainingRanges(firstEnd, totalSize, currentRangeSocketCap())
                    val mirrorPool = mirrorListFor(imgUrl, mirrors)

                    // Fire remaining TCP sockets (+ sibling mirrors) immediately while socket #1 streams!
                    val remJobs = remRanges.mapIndexed { cIdx, range ->
                        async(Dispatchers.IO) {
                            range to fetchHttp1ChunkBytes(imgUrl, mirrorPool, cIdx + 1, referer, range) { !isActive }
                        }
                    }
                    activeRemJobs = remJobs

                    val assembled = ByteArray(totalSize)
                    var readTotal = 0
                    val ins = resp.body?.byteStream() ?: run {
                        remJobs.forEach { it.cancel() }
                        return@use null
                    }
                    val buf = ByteArray(64 * 1024)
                    ins.use { stream ->
                        while (readTotal < firstExpected) {
                            if (!isActive) throw CancellationException()
                            val r = stream.read(buf, 0, minOf(buf.size, firstExpected - readTotal))
                            if (r == -1) break
                            System.arraycopy(buf, 0, assembled, readTotal, r)
                            readTotal += r
                        }
                    }
                    if (readTotal != firstExpected) {
                        remJobs.forEach { it.cancel() }
                        return@use null
                    }

                    val remResults = remJobs.awaitAll()
                    for ((range, chunk) in remResults) {
                        if (chunk == null) return@use null
                        System.arraycopy(chunk, 0, assembled, range.first, chunk.size)
                    }

                    if (isValidImage(assembled, mime)) {
                        recordEwma(hostH1Bps, host, assembled.size, SystemClock.elapsedRealtime() - t0)
                        learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                        DirectAttempt(assembled, mime, 200, false, imgUrl)
                    } else null
                }
            } catch (ce: CancellationException) {
                activeRemJobs.forEach { it.cancel() }
                throw ce
            } catch (_: Throwable) {
                activeRemJobs.forEach { it.cancel() }
                null
            }
        }

        /**
         * Engine A: Isolated-lane Chromium `HttpEngine` HTTP/3 QUIC / HTTP/2 downloader.
         * Every Range chunk receives its own `TrafficStatsTag` (preventing socket sharing!)
         * AND stripes across sibling CDN mirrors when available.
         */
        suspend fun fetchSegmentedQuicMultiLane(
            imgUrl: String,
            mirrors: List<String>,
            referer: String
        ): DirectAttempt? = coroutineScope {
            val host = hostOf(imgUrl)
            if (host.isBlank() || host in directBlockedHosts) return@coroutineScope null
            val t0 = SystemClock.elapsedRealtime()
            val cookie = mergedCookies(imgUrl, referer)
            val useRange = host !in hostNoRange
            val probeRange = if (useRange) "bytes=0-${RANGE_PROBE_BYTES - 1}" else null
            val probeTag = nextLaneTag()
            val metaReady = CompletableDeferred<Pair<Int, String?>?>()

            val probeJob = async(Dispatchers.IO) {
                try {
                    FastGalleryCbzEngine.fetchOriginalImage(
                        context = context,
                        url = imgUrl,
                        referer = referer,
                        cookies = cookie,
                        userAgent = effectiveUa,
                        originOf = { originOf(it) },
                        timeoutMs = DIRECT_TIMEOUT_MS,
                        rangeHeader = probeRange,
                        onResponseMeta = { code, cr -> metaReady.complete(code to cr) },
                        trafficStatsTag = probeTag
                    )
                } finally {
                    if (!metaReady.isCompleted) metaReady.complete(null)
                }
            }

            if (useRange) {
                val meta = withTimeoutOrNull(4_000L) { metaReady.await() }
                if (meta != null && meta.first == 206) {
                    val parsed = parseContentRange(meta.second)
                    if (parsed != null && parsed.first == 0 && parsed.third in 1..MAX_IMAGE_BYTES) {
                        val (_, firstEnd, totalSize) = parsed
                        val remRanges = computeRemainingRanges(firstEnd, totalSize, currentRangeSocketCap())
                        val mirrorPool = mirrorListFor(imgUrl, mirrors)

                        val remJobs = remRanges.mapIndexed { cIdx, range ->
                            async(Dispatchers.IO) {
                                val expected = range.last - range.first + 1
                                val hdr = "bytes=${range.first}-${range.last}"
                                val firstTarget = if (mirrorPool.size > 1) mirrorPool[(cIdx + 1) % mirrorPool.size] else imgUrl
                                val targets = if (firstTarget == imgUrl) listOf(imgUrl, imgUrl) else listOf(firstTarget, imgUrl)
                                var chunkBytes: ByteArray? = null
                                for (tUrl in targets) {
                                    if (!isActive) throw CancellationException()
                                    val r = FastGalleryCbzEngine.fetchOriginalImage(
                                        context = context,
                                        url = tUrl,
                                        referer = referer,
                                        cookies = if (tUrl == imgUrl) cookie else mergedCookies(tUrl, referer),
                                        userAgent = effectiveUa,
                                        originOf = { originOf(it) },
                                        timeoutMs = DIRECT_TIMEOUT_MS,
                                        rangeHeader = hdr,
                                        trafficStatsTag = nextLaneTag()
                                    )
                                    if (r.statusCode == 429 || r.statusCode == 503) {
                                        markHostRateLimited(hostOf(tUrl))
                                    } else if (tUrl != imgUrl && (r.statusCode == 403 || r.statusCode == 404)) {
                                        deadMirrorHosts.add(hostOf(tUrl))
                                    }
                                    if (r.statusCode == 206 && r.bytes.size == expected) {
                                        chunkBytes = r.bytes
                                        break
                                    }
                                }
                                range to chunkBytes
                            }
                        }

                        val probeRes = probeJob.await()
                        val firstExpected = firstEnd + 1
                        if (probeRes.bytes.size != firstExpected) {
                            remJobs.forEach { it.cancel() }
                            return@coroutineScope null
                        }
                        val assembled = ByteArray(totalSize)
                        System.arraycopy(probeRes.bytes, 0, assembled, 0, firstExpected)
                        val remResults = remJobs.awaitAll()
                        for ((range, chunk) in remResults) {
                            if (chunk == null) return@coroutineScope null
                            System.arraycopy(chunk, 0, assembled, range.first, chunk.size)
                        }
                        val mime = probeRes.contentType.orEmpty()
                        if (isValidImage(assembled, mime)) {
                            host403Streaks.remove(host)
                            recordEwma(hostQuicBps, host, assembled.size, SystemClock.elapsedRealtime() - t0)
                            learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                            return@coroutineScope DirectAttempt(assembled, mime, 200, false, imgUrl)
                        }
                        return@coroutineScope null
                    }
                }
            }

            val probeRes = probeJob.await()
            if (probeRes.statusCode == 429 || probeRes.statusCode == 503) {
                markHostRateLimited(host)
                return@coroutineScope DirectAttempt(null, probeRes.contentType.orEmpty(), probeRes.statusCode, false, imgUrl)
            }
            if (probeRes.statusCode == 200 && probeRes.bytes.isNotEmpty()) {
                if (useRange) hostNoRange.add(host)
                val mime = probeRes.contentType.orEmpty()
                return@coroutineScope if (isValidImage(probeRes.bytes, mime)) {
                    host403Streaks.remove(host)
                    recordEwma(hostQuicBps, host, probeRes.bytes.size, SystemClock.elapsedRealtime() - t0)
                    learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                    DirectAttempt(probeRes.bytes, mime, 200, false, imgUrl)
                } else null
            }
            if (probeRes.cfChallenged) {
                val streak = host403Streaks.computeIfAbsent(host) { AtomicInteger(0) }.incrementAndGet()
                if (streak >= CLOUDFLARE_HOST_SKIP_THRESHOLD) {
                    directBlockedHosts.add(host)
                }
                return@coroutineScope DirectAttempt(null, probeRes.contentType.orEmpty(), probeRes.statusCode, true, imgUrl)
            }
            if (probeRes.statusCode == 404) {
                val key = dirExtKeyOf(imgUrl)
                if (key != null) deadDirExtCounts.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
                return@coroutineScope DirectAttempt(null, probeRes.contentType.orEmpty(), 404, false, imgUrl)
            }
            null
        }

        fun shouldPreferHttp1(host: String): Boolean {
            if (host.isBlank() || host in hostNoHttp1Range) return false
            val qBps = hostQuicBps[host] ?: 0.0
            val hBps = hostH1Bps[host] ?: 0.0
            if (hBps > 0.0 && qBps > 0.0) return hBps >= qBps * 1.05
            // If QUIC was measured slow (< 450 KB/s), try TCP HTTP/1.1 to bypass possible UDP-443 throttling!
            if (qBps in 1.0..SLOW_TRANSPORT_THRESHOLD_BPS) return true
            // Known Cloudflare-strict hosts start on QUIC lanes to avoid JA3 403 handshake overhead
            val isCfLikely = host.endsWith("3hentai.net") ||
                host.endsWith("nhentai.net") ||
                host.endsWith("imhentai.xxx") ||
                host.endsWith("hentaifox.com") ||
                host.endsWith("mangadex.org")
            return !isCfLikely
        }

        suspend fun fetchImageDirect(imgUrl: String, mirrors: List<String>, referer: String): DirectAttempt {
            if (!imgUrl.startsWith("http", true)) return DirectAttempt(null, "", 0, false, imgUrl)
            val host = hostOf(imgUrl)
            if (host.isNotBlank() && host in directBlockedHosts) {
                return DirectAttempt(null, "", 403, true, imgUrl)
            }
            awaitHostCooldown(host)

            val preferH1 = shouldPreferHttp1(host)
            if (preferH1) {
                val h1 = fetchSegmentedHttp1(imgUrl, mirrors, referer)
                if (h1 != null && (h1.bytes != null || h1.statusCode == 404)) return h1
                val quic = fetchSegmentedQuicMultiLane(imgUrl, mirrors, referer)
                if (quic != null && (quic.bytes != null || quic.statusCode == 404 || quic.cfChallenged)) return quic
            } else {
                val quic = fetchSegmentedQuicMultiLane(imgUrl, mirrors, referer)
                if (quic != null && (quic.bytes != null || quic.statusCode == 404 || quic.cfChallenged)) return quic
                val h1 = fetchSegmentedHttp1(imgUrl, mirrors, referer)
                if (h1 != null && (h1.bytes != null || h1.statusCode == 404)) return h1
            }

            // Last-resort single full GET on an isolated Chromium lane (handles edge cases where Range probe failed)
            val cookie = mergedCookies(imgUrl, referer)
            val t0 = SystemClock.elapsedRealtime()
            val res = FastGalleryCbzEngine.fetchOriginalImage(
                context = context,
                url = imgUrl,
                referer = referer,
                cookies = cookie,
                userAgent = effectiveUa,
                originOf = { originOf(it) },
                timeoutMs = DIRECT_TIMEOUT_MS,
                trafficStatsTag = nextLaneTag()
            )
            if (res.bytes.isNotEmpty() && isValidImage(res.bytes, res.contentType)) {
                if (host.isNotBlank()) {
                    host403Streaks.remove(host)
                    recordEwma(hostQuicBps, host, res.bytes.size, SystemClock.elapsedRealtime() - t0)
                    learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                }
                return DirectAttempt(res.bytes, res.contentType.orEmpty(), res.statusCode, false, imgUrl)
            }
            if (host.isNotBlank()) {
                if (res.statusCode == 429 || res.statusCode == 503) {
                    markHostRateLimited(host)
                } else if (res.cfChallenged) {
                    val streak = host403Streaks.computeIfAbsent(host) { AtomicInteger(0) }.incrementAndGet()
                    if (streak >= CLOUDFLARE_HOST_SKIP_THRESHOLD) {
                        directBlockedHosts.add(host)
                    }
                } else if (res.statusCode == 404) {
                    val key = dirExtKeyOf(imgUrl)
                    if (key != null) deadDirExtCounts.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
                }
            }
            return DirectAttempt(null, res.contentType.orEmpty(), res.statusCode, res.cfChallenged, imgUrl)
        }

        fun fetchImageUrlFromViewerHtml(viewerUrl: String, referer: String): String? {
            if (!viewerUrl.startsWith("http", true)) return null
            val host = hostOf(viewerUrl)
            if (host.isNotBlank() && host in directBlockedHosts) return null
            return runCatching {
                val cookie = mergedCookies(viewerUrl, referer)
                val reqBuilder = Request.Builder()
                    .url(viewerUrl)
                    .get()
                    .header("User-Agent", effectiveUa)
                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                    .header("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
                if (secChUa != null) {
                    reqBuilder.header("Sec-CH-UA", secChUa)
                    reqBuilder.header("Sec-CH-UA-Mobile", if (isMobileUa) "?1" else "?0")
                    if (effectiveUa.contains("Android", ignoreCase = true)) {
                        reqBuilder.header("Sec-CH-UA-Platform", "\"Android\"")
                    }
                }
                if (referer.startsWith("http", true)) reqBuilder.header("Referer", referer)
                if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)

                htmlClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val html = resp.body?.string().orEmpty()
                    if (html.length < 64) return@use null
                    extractMainImageUrlFromHtml(html, viewerUrl)
                }
            }.getOrNull()
        }

        fun saveImageToDisk(idx: Int, bytes: ByteArray, ext: String): File? {
            val cleanExt = ext.lowercase(Locale.ROOT)
                .takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp") }
                ?.let { if (it == "jpeg") "jpg" else it }
                ?: "jpg"
            val name = String.format(Locale.ROOT, "%04d.%s", idx + 1, cleanExt)
            val dest = File(pDir, name)
            val tmp = File(pDir, "$name.tmp")
            return runCatching {
                FileOutputStream(tmp).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                dest
            }.getOrNull()
        }

        fun emitPreviewThrottled(pageNum: Int, bytes: ByteArray) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastPreviewMs.get()
            if (prev != 0L && now - prev < 180L) return
            lastPreviewMs.set(now)
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                var sample = 1
                while (maxDim / sample > 200) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
                )
                if (bmp != null) mainHandler.post { onPreviewBitmap(bmp, pageNum) }
            }
        }

        fun commitSavedImage(idx: Int, bytes: ByteArray, imgUrl: String, mime: String): Boolean {
            val ext = extFromUrlOrMime(imgUrl, mime, bytes)
            val savedFile = saveImageToDisk(idx, bytes, ext) ?: return false
            val dims = probeDims(bytes)
            rememberLearnedExt(imgUrl, ext, learnedDirExt)
            val snapshot: SavedSession
            val total: Int
            synchronized(stateLock) {
                val item = mutableItems[idx]
                mutableItems[idx] = item.copy(
                    done = true,
                    savedFileName = savedFile.name,
                    ext = ext,
                    savedBytes = savedFile.length(),
                    width = if (dims.first > 0) dims.first else item.width,
                    height = if (dims.second > 0) dims.second else item.height
                )
                curSession = curSession.copy(items = mutableItems.toList(), lastError = null)
                snapshot = curSession
                total = mutableItems.size
                persistSession(context, snapshot)
            }
            emitPreviewThrottled(idx + 1, bytes)
            val resTxt = if (dims.first > 0 && dims.second > 0) "${dims.first}×${dims.second}" else ""
            onProgress(
                ProgressUpdate(
                    session = snapshot,
                    currentIndex = idx + 1,
                    phaseText = "Descargando ${snapshot.savedCount}/$total…",
                    resolutionText = resTxt
                )
            )
            return true
        }

        fun buildCandidates(item: SessionItem): List<String> {
            val pageRef = item.viewerPageUrl.ifBlank { curSession.originalGalleryUrl }
            val resolved = MaxUrlResolver.resolve(
                rawUrl = item.url,
                preferredHighResUrl = item.highResUrl.ifBlank { null },
                pageUrl = pageRef
            ).candidates
            val base = (listOfNotNull(item.highResUrl.takeIf { it.startsWith("http", true) }) +
                resolved +
                listOfNotNull(item.url.takeIf { it.startsWith("http", true) })).distinct()

            val alive = base.filter { u ->
                val key = dirExtKeyOf(u) ?: return@filter true
                val misses = deadDirExtCounts[key]?.get() ?: 0
                misses < 2
            }.ifEmpty { base }

            return prioritizeCandidates(alive, learnedDirExt, learnedWinHost)
        }

        fun siblingsOf(targetUrl: String, allCands: List<String>): List<String> {
            val targetPath = pathAndQueryOf(targetUrl) ?: return emptyList()
            return allCands.filter { u -> u != targetUrl && pathAndQueryOf(u) == targetPath }
        }

        suspend fun tryDirectDownloadItem(idx: Int): Boolean {
            val item = synchronized(stateLock) { mutableItems[idx] }
            if (item.done) return true

            if (item.viewerPageUrl.isBlank() && item.url.startsWith("data:image/", true)) {
                val decoded = decodeDataUri(item.url)
                if (decoded != null && isValidImage(decoded.first, decoded.second)) {
                    return commitSavedImage(idx, decoded.first, "", decoded.second)
                }
            }

            if (item.url.startsWith("file://", true)) {
                val localFile = runCatching { Uri.parse(item.url).path?.let { File(it) } }.getOrNull()
                if (localFile != null && localFile.exists() && localFile.length() >= MIN_VALID_IMAGE_BYTES) {
                    val bytes = runCatching { localFile.readBytes() }.getOrNull()
                    if (bytes != null && isValidImage(bytes, "")) {
                        return commitSavedImage(idx, bytes, localFile.name, "")
                    }
                }
            }

            val ref = item.viewerPageUrl.ifBlank { curSession.originalGalleryUrl }
            val cands = buildCandidates(item)
            val nonThumbFirst = cands.sortedBy { if (WebPageImageScanner.isLikelyThumbnailUrl(it)) 1 else 0 }

            // Deduplicate by path+query so sibling CDN mirrors stripe inside Range instead of wasting serial loops!
            val seenPaths = HashSet<String>()
            val uniquePathCands = ArrayList<String>(nonThumbFirst.size)
            for (c in nonThumbFirst) {
                val pq = pathAndQueryOf(c) ?: c
                if (seenPaths.add(pq)) uniquePathCands.add(c)
            }

            activeDirectImages.incrementAndGet()
            try {
                for (cand in uniquePathCands.take(5)) {
                    if (!isActive) throw CancellationException()
                    val isThumb = WebPageImageScanner.isLikelyThumbnailUrl(cand)
                    if (isThumb && item.viewerPageUrl.isNotBlank()) continue
                    val siblings = siblingsOf(cand, nonThumbFirst)
                    val attempt = fetchImageDirect(cand, siblings, ref)
                    if (attempt.bytes != null) {
                        if (commitSavedImage(idx, attempt.bytes, attempt.winningUrl.ifBlank { cand }, attempt.mime)) return true
                    }
                    if ((attempt.statusCode == 401 || attempt.statusCode == 403) &&
                        !attempt.cfChallenged &&
                        ref != curSession.originalGalleryUrl
                    ) {
                        val alt = fetchImageDirect(cand, siblings, curSession.originalGalleryUrl)
                        if (alt.bytes != null) {
                            if (commitSavedImage(idx, alt.bytes, alt.winningUrl.ifBlank { cand }, alt.mime)) return true
                        }
                    }
                    if (attempt.cfChallenged && hostOf(cand) in directBlockedHosts) break
                }

                if (item.viewerPageUrl.startsWith("http", true)) {
                    val htmlImgUrl = fetchImageUrlFromViewerHtml(item.viewerPageUrl, curSession.originalGalleryUrl)
                    if (!htmlImgUrl.isNullOrBlank()) {
                        val attempt = fetchImageDirect(htmlImgUrl, emptyList(), item.viewerPageUrl)
                        if (attempt.bytes != null) {
                            if (commitSavedImage(idx, attempt.bytes, htmlImgUrl, attempt.mime)) return true
                        }
                    }
                }
            } finally {
                activeDirectImages.decrementAndGet()
            }

            return false
        }

        // --- WebView helpers ONLY when direct HTTP was blocked/missed ---
        suspend fun evalJs(script: String, timeoutMs: Long = 3_000L): String? {
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    mainHandler.post {
                        runCatching {
                            webView.evaluateJavascript(script) { value ->
                                if (cont.isActive) cont.resume(value)
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            }
        }

        suspend fun loadInWebView(url: String, referer: String) {
            withContext(Dispatchers.Main) {
                runCatching {
                    val hdrs = if (referer.startsWith("http", true)) mapOf("Referer" to referer) else emptyMap()
                    if (hdrs.isNotEmpty()) webView.loadUrl(url, hdrs) else webView.loadUrl(url)
                }
            }
        }

        suspend fun getWebViewUrl(): String = withContext(Dispatchers.Main) {
            runCatching { webView.url.orEmpty() }.getOrDefault("")
        }

        /**
         * Batched concurrent WebView `fetch()` pool: runs up to `WEBVIEW_FETCH_CONCURRENCY` (4)
         * parallel `fetch()` requests inside the live WebView (inheriting Turnstile/cf_clearance
         * cookies & TLS fingerprint) without navigating pages!
         */
        suspend fun rescueBatchViaWebViewFetch(indices: List<Int>) {
            val jobs = indices.mapNotNull { idx ->
                val item = synchronized(stateLock) { mutableItems[idx] }
                if (item.done) return@mapNotNull null
                val url = buildCandidates(item).firstOrNull {
                    it.startsWith("http", true) && !WebPageImageScanner.isLikelyThumbnailUrl(it)
                } ?: return@mapNotNull null
                val host = hostOf(url)
                if (host.isNotBlank() && host in corsBlockedHosts) return@mapNotNull null
                idx to url
            }
            if (jobs.isEmpty()) return

            var pos = 0
            while (pos < jobs.size && isActive) {
                val slice = jobs.subList(pos, minOf(pos + WEBVIEW_FETCH_CONCURRENCY, jobs.size))
                pos += slice.size

                // Kick off all slice fetches concurrently inside JS
                val entriesJson = JSONArray().apply {
                    slice.forEach { (idx, url) ->
                        put(JSONObject().apply {
                            put("id", idx.toString())
                            put("url", url)
                        })
                    }
                }.toString()

                val startJs = """
                    (function() {
                      if (!window.__kuroA1Map) window.__kuroA1Map = {};
                      var list = $entriesJson;
                      for (var i = 0; i < list.length; i++) {
                        (function(entry) {
                          window.__kuroA1Map[entry.id] = { state: 'loading', mime: '', b64: '' };
                          fetch(entry.url, { credentials: 'include', cache: 'force-cache' })
                            .then(function(r) {
                              if (!r.ok) { window.__kuroA1Map[entry.id].state = 'err:' + r.status; return null; }
                              window.__kuroA1Map[entry.id].mime = r.headers.get('content-type') || '';
                              return r.blob();
                            })
                            .then(function(b) {
                              if (!b) return;
                              if (!window.__kuroA1Map[entry.id].mime) window.__kuroA1Map[entry.id].mime = b.type || '';
                              var fr = new FileReader();
                              fr.onloadend = function() {
                                var res = String(fr.result || '');
                                var comma = res.indexOf(',');
                                window.__kuroA1Map[entry.id].b64 = comma >= 0 ? res.slice(comma + 1) : res;
                                window.__kuroA1Map[entry.id].state = 'done';
                              };
                              fr.onerror = function() { window.__kuroA1Map[entry.id].state = 'err:fr'; };
                              fr.readAsDataURL(b);
                            })
                            .catch(function() { window.__kuroA1Map[entry.id].state = 'err:cors'; });
                        })(list[i]);
                      }
                      return 'ok';
                    })();
                """.trimIndent()
                if (evalJs(startJs, 2_500L) == null) return

                val pendingIds = slice.map { it.first to it.second }.toMutableList()
                val curWvOrigin = originOf(getWebViewUrl())
                val deadline = SystemClock.elapsedRealtime() + 14_000L
                while (pendingIds.isNotEmpty() && SystemClock.elapsedRealtime() < deadline) {
                    if (!isActive) throw CancellationException()
                    val statusKeys = JSONArray(pendingIds.map { it.first.toString() }).toString()
                    val pollRaw = decodeJsString(
                        evalJs(
                            "(function(){var m=window.__kuroA1Map||{};var ks=$statusKeys;var o={};for(var i=0;i<ks.length;i++){var e=m[ks[i]];if(e)o[ks[i]]={s:e.state,l:(e.b64||'').length,t:e.mime||''};}return JSON.stringify(o);})();",
                            1_800L
                        )
                    )
                    val pollObj = if (pollRaw.startsWith("{")) runCatching { JSONObject(pollRaw) }.getOrNull() else null
                    val finished = ArrayList<Pair<Int, String>>()
                    if (pollObj != null) {
                        for (pair in pendingIds) {
                            val idStr = pair.first.toString()
                            val info = pollObj.optJSONObject(idStr) ?: continue
                            val st = info.optString("s", "loading")
                            if (st == "done") {
                                val totalLen = info.optInt("l", 0)
                                val mime = info.optString("t", "")
                                if (totalLen in 1..45_000_000) {
                                    val sb = StringBuilder(totalLen)
                                    var offset = 0
                                    while (offset < totalLen) {
                                        if (!isActive) throw CancellationException()
                                        val end = (offset + B64_CHUNK_SIZE).coerceAtMost(totalLen)
                                        val chunk = decodeJsString(
                                            evalJs("((window.__kuroA1Map||{})['$idStr']||{b64:''}).b64.slice($offset,$end)", 3_000L)
                                        )
                                        if (chunk.isEmpty()) break
                                        sb.append(chunk)
                                        offset = end
                                    }
                                    val bytes = runCatching { Base64.decode(sb.toString(), Base64.DEFAULT) }.getOrNull()
                                    if (bytes != null && isValidImage(bytes, mime)) {
                                        commitSavedImage(pair.first, bytes, pair.second, mime)
                                    }
                                }
                                evalJs("if(window.__kuroA1Map) delete window.__kuroA1Map['$idStr'];", 800L)
                                finished.add(pair)
                            } else if (st.startsWith("err:")) {
                                if (st == "err:cors") {
                                    val h = hostOf(pair.second)
                                    if (h.isNotBlank() && originOf(pair.second) != curWvOrigin) {
                                        corsBlockedHosts.add(h)
                                    }
                                }
                                evalJs("if(window.__kuroA1Map) delete window.__kuroA1Map['$idStr'];", 800L)
                                finished.add(pair)
                            }
                        }
                    }
                    pendingIds.removeAll(finished.toSet())
                    if (pendingIds.isNotEmpty()) delay(60L)
                }
                evalJs("window.__kuroA1Map={};", 800L)
            }
        }

        suspend fun grabDomImageSrcFast(targetUrl: String, referer: String, prevUrl: String): String? {
            loadInWebView(targetUrl, referer)
            val deadline = SystemClock.elapsedRealtime() + DOM_SRC_WAIT_MS
            val targetNorm = targetUrl.substringBefore('#').trimEnd('/')
            val prevNorm = prevUrl.substringBefore('#').trimEnd('/')
            var sawNav = (prevNorm == targetNorm)

            val probeJs = """
                (function() {
                  var href = location.href || '';
                  var imgs = Array.prototype.slice.call(document.querySelectorAll('img'));
                  var best = '';
                  var bestScore = 0;
                  for (var i = 0; i < imgs.length; i++) {
                    var im = imgs[i];
                    var src = im.getAttribute('data-original') || im.getAttribute('data-full') || im.currentSrc || im.getAttribute('src') || '';
                    if (!src || src.indexOf('data:image/svg') === 0 || src.indexOf('blank.') !== -1) continue;
                    var cls = ((im.className || '') + ' ' + (im.alt || '')).toLowerCase();
                    if (imgs.length > 1 && (cls.indexOf('avatar') !== -1 || cls.indexOf('logo') !== -1 || cls.indexOf('icon') !== -1)) continue;
                    if (src.indexOf('http') !== 0 && src.indexOf('//') === 0) src = location.protocol + src;
                    else if (src.indexOf('http') !== 0 && src.indexOf('data:') !== 0 && src.indexOf('blob:') !== 0) {
                      try { src = new URL(src, location.href).href; } catch (e) {}
                    }
                    var r = im.getBoundingClientRect();
                    var score = Math.max((im.naturalWidth || 0) * (im.naturalHeight || 0), (r.width || 0) * (r.height || 0), imgs.length === 1 ? 100000 : 1000);
                    if (score > bestScore) { bestScore = score; best = src; }
                  }
                  return JSON.stringify({ href: href, src: best });
                })();
            """.trimIndent()

            while (SystemClock.elapsedRealtime() < deadline) {
                if (!isActive) throw CancellationException()
                val raw = decodeJsString(evalJs(probeJs, 1_800L))
                if (raw.startsWith("{")) {
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    if (obj != null) {
                        val curNorm = obj.optString("href").substringBefore('#').trimEnd('/')
                        if (!sawNav && curNorm.isNotBlank() && curNorm != prevNorm) {
                            sawNav = true
                        }
                        val src = obj.optString("src").trim()
                        if (sawNav && src.isNotBlank()) return src
                    }
                }
                delay(POLL_INTERVAL_MS)
            }
            return null
        }

        suspend fun fetchViaWebViewSingle(imgUrl: String, forceSameOrigin: Boolean = false): Pair<ByteArray, String>? {
            val host = hostOf(imgUrl)
            if (!forceSameOrigin && host.isNotBlank() && host in corsBlockedHosts) return null
            val startJs = """
                (function() {
                  window.__kuroA1State = 'loading';
                  window.__kuroA1B64 = '';
                  window.__kuroA1Mime = '';
                  fetch(${JSONObject.quote(imgUrl)}, { credentials: 'include', cache: 'force-cache' })
                    .then(function(r) {
                      if (!r.ok) { window.__kuroA1State = 'err:' + r.status; return null; }
                      window.__kuroA1Mime = r.headers.get('content-type') || '';
                      return r.blob();
                    })
                    .then(function(b) {
                      if (!b) return;
                      if (!window.__kuroA1Mime) window.__kuroA1Mime = b.type || '';
                      var fr = new FileReader();
                      fr.onloadend = function() {
                        var res = String(fr.result || '');
                        var comma = res.indexOf(',');
                        window.__kuroA1B64 = comma >= 0 ? res.slice(comma + 1) : res;
                        window.__kuroA1State = 'done';
                      };
                      fr.onerror = function() { window.__kuroA1State = 'err:fr'; };
                      fr.readAsDataURL(b);
                    })
                    .catch(function() { window.__kuroA1State = 'err:cors'; });
                  return 'ok';
                })();
            """.trimIndent()
            if (evalJs(startJs, 2_000L) == null) return null

            val waitEnd = SystemClock.elapsedRealtime() + 10_000L
            var state = "loading"
            while (SystemClock.elapsedRealtime() < waitEnd) {
                if (!isActive) throw CancellationException()
                state = decodeJsString(evalJs("window.__kuroA1State || ''", 1_500L))
                if (state == "done" || state.startsWith("err:")) break
                delay(50L)
            }
            if (state != "done") {
                if (state == "err:cors" && !forceSameOrigin && host.isNotBlank() && originOf(imgUrl) != originOf(getWebViewUrl())) {
                    corsBlockedHosts.add(host)
                }
                evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 800L)
                return null
            }
            val metaRaw = decodeJsString(
                evalJs("JSON.stringify({len:(window.__kuroA1B64||'').length,mime:window.__kuroA1Mime||''})", 1_500L)
            )
            val meta = runCatching { JSONObject(metaRaw) }.getOrNull() ?: return null
            val totalLen = meta.optInt("len", 0)
            val mime = meta.optString("mime", "")
            if (totalLen <= 0 || totalLen > 45_000_000) {
                evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 800L)
                return null
            }
            val sb = StringBuilder(totalLen)
            var offset = 0
            while (offset < totalLen) {
                if (!isActive) throw CancellationException()
                val end = (offset + B64_CHUNK_SIZE).coerceAtMost(totalLen)
                val chunk = decodeJsString(evalJs("(window.__kuroA1B64||'').slice($offset,$end)", 3_000L))
                if (chunk.isEmpty()) break
                sb.append(chunk)
                offset = end
            }
            evalJs("window.__kuroA1B64='';window.__kuroA1State='';", 800L)
            val bytes = runCatching { Base64.decode(sb.toString(), Base64.DEFAULT) }.getOrNull() ?: return null
            return if (isValidImage(bytes, mime)) bytes to mime else null
        }

        suspend fun rescueViaWebView(idx: Int): Boolean {
            if (!isActive) throw CancellationException()
            val item = synchronized(stateLock) { mutableItems[idx] }
            if (item.done) return true

            val directNonThumb = buildCandidates(item).firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
            if (directNonThumb != null && hostOf(directNonThumb) in directBlockedHosts) {
                loadInWebView(directNonThumb, item.viewerPageUrl.ifBlank { curSession.originalGalleryUrl })
                delay(120L)
                val sameOrig = fetchViaWebViewSingle(directNonThumb, forceSameOrigin = true)
                if (sameOrig != null) {
                    return commitSavedImage(idx, sameOrig.first, directNonThumb, sameOrig.second)
                }
            }

            val openUrl = item.viewerPageUrl.ifBlank { item.highResUrl.ifBlank { item.url } }
            if (!openUrl.startsWith("http", true)) return false

            val prevUrl = getWebViewUrl()
            val domSrc = grabDomImageSrcFast(openUrl, curSession.originalGalleryUrl, prevUrl)
                ?: directNonThumb
                ?: item.highResUrl.ifBlank { item.url }

            val domHost = hostOf(domSrc)
            if (domHost.isNotBlank()) hostCookieCache.remove(domHost)

            if (domSrc.startsWith("data:image/", true)) {
                val decoded = decodeDataUri(domSrc)
                if (decoded != null && isValidImage(decoded.first, decoded.second)) {
                    return commitSavedImage(idx, decoded.first, "", decoded.second)
                }
            }

            if (domSrc.startsWith("http", true) && domHost !in directBlockedHosts) {
                val attempt = fetchImageDirect(domSrc, emptyList(), openUrl)
                if (attempt.bytes != null) {
                    return commitSavedImage(idx, attempt.bytes, domSrc, attempt.mime)
                }
            }

            if (domSrc.startsWith("http", true) || domSrc.startsWith("blob:", true)) {
                val wvGot = fetchViaWebViewSingle(domSrc, forceSameOrigin = false)
                if (wvGot != null) {
                    return commitSavedImage(idx, wvGot.first, domSrc, wvGot.second)
                }
            }

            if (domSrc.startsWith("http", true) && domSrc != openUrl) {
                loadInWebView(domSrc, openUrl)
                delay(150L)
                val wvSame = fetchViaWebViewSingle(domSrc, forceSameOrigin = true)
                if (wvSame != null) {
                    return commitSavedImage(idx, wvSame.first, domSrc, wvSame.second)
                }
            }
            return false
        }

        var navigatedWebView = false
        try {
            val total = mutableItems.size
            val isTelegramSession = TelegramWebVideoEngine.isTelegramWebAppUrl(curSession.originalGalleryUrl) ||
                synchronized(stateLock) {
                    mutableItems.any { !it.done && (it.tgMid.isNotBlank() || it.url.startsWith("blob:", true) && TelegramWebVideoEngine.isTelegramPageUrl(curSession.originalGalleryUrl)) }
                }

            // Phase 0 (Telegram Web only): resolve selected chat / Shared Media photos via live MediaViewer
            // so original full-resolution blobs are captured directly instead of failing with OkHttp on blob: URLs.
            if (isTelegramSession && isActive) {
                suspend fun runTelegramPass(indices: List<Int>) {
                    if (indices.isEmpty()) return
                    val targets = ArrayList<TelegramWebPhotoEngine.PhotoTarget>(indices.size)
                    val keyToIndices = HashMap<String, MutableList<Int>>()
                    synchronized(stateLock) {
                        for (idx in indices) {
                            val it = mutableItems[idx]
                            if (it.done) continue
                            val tKey = it.tgKey.ifBlank { "${it.url}||$idx" }
                            targets.add(
                                TelegramWebPhotoEngine.PhotoTarget(
                                    key = tKey,
                                    url = it.highResUrl.ifBlank { it.url },
                                    mid = it.tgMid,
                                    subIdx = it.tgSubIdx,
                                    scrollTop = it.tgScrollTop,
                                    distFromBottom = it.tgDistFromBottom,
                                    shared = it.tgShared
                                )
                            )
                            keyToIndices.getOrPut(tKey) { mutableListOf() }.add(idx)
                        }
                    }
                    if (targets.isEmpty()) return

                    val commitResolvedPhoto: (String, TelegramWebPhotoEngine.ResolvedTelegramPhoto) -> Unit = { key, photo ->
                        val matchIndices = synchronized(stateLock) { keyToIndices[key]?.toList().orEmpty() }
                        val localFile = runCatching { Uri.parse(photo.fileUri).path?.let { File(it) } }.getOrNull()
                        if (matchIndices.isNotEmpty() && localFile != null && localFile.exists() && localFile.length() >= MIN_VALID_IMAGE_BYTES) {
                            val bytes = runCatching { localFile.readBytes() }.getOrNull()
                            if (bytes != null && bytes.size >= MIN_VALID_IMAGE_BYTES) {
                                for (mIdx in matchIndices) {
                                    val alreadyDone = synchronized(stateLock) { mutableItems[mIdx].done }
                                    if (!alreadyDone) {
                                        commitSavedImage(mIdx, bytes, localFile.name, "")
                                    }
                                }
                            }
                            runCatching { localFile.delete() }
                        }
                    }

                    onProgress(
                        ProgressUpdate(
                            session = synchronized(stateLock) { curSession },
                            currentIndex = indices.first() + 1,
                            phaseText = "Descargando de Telegram ${synchronized(stateLock) { curSession.savedCount }}/$total…"
                        )
                    )
                    TelegramWebPhotoEngine.resolveSelectedPhotosToLocalFiles(
                        context = context,
                        webView = webView,
                        targets = targets,
                        onProgress = { done, tgtTotal ->
                            val snap = synchronized(stateLock) { curSession }
                            onProgress(
                                ProgressUpdate(
                                    session = snap,
                                    currentIndex = done.coerceAtLeast(1),
                                    phaseText = "Resolviendo fotos de Telegram (${snap.savedCount}/$total · $done/$tgtTotal)…"
                                )
                            )
                        },
                        onPhotoReady = commitResolvedPhoto
                    )
                }

                val pendingTg = synchronized(stateLock) {
                    mutableItems.indices.filter { !mutableItems[it].done && !mutableItems[it].url.startsWith("http", true) }
                }
                if (pendingTg.isNotEmpty()) {
                    runTelegramPass(pendingTg)
                    // One quick retry pass for any virtualized photo that missed while scrolling
                    val missedTg = synchronized(stateLock) {
                        mutableItems.indices.filter { !mutableItems[it].done && !mutableItems[it].url.startsWith("http", true) }
                    }
                    if (missedTg.isNotEmpty() && isActive) {
                        delay(250L)
                        runTelegramPass(missedTg)
                    }
                }
            }

            val pendingDirect = synchronized(stateLock) {
                mutableItems.indices.filter {
                    val item = mutableItems[it]
                    !item.done && (!isTelegramSession || item.url.startsWith("http", true) || item.url.startsWith("file://", true) || item.url.startsWith("data:image/", true))
                }
            }

            // Phase 1: Experimental 6-worker sliding-window pipeline over isolated QUIC lanes,
            // multi-socket HTTP/1.1 TCP, and CDN mirror striping! Saves strictly by index `idx`.
            if (pendingDirect.isNotEmpty()) {
                val cursor = AtomicInteger(0)
                val workerCount = minOf(PIPELINE_WORKERS, pendingDirect.size)
                onProgress(
                    ProgressUpdate(
                        session = synchronized(stateLock) { curSession },
                        currentIndex = pendingDirect.first() + 1,
                        phaseText = "Descargando ${synchronized(stateLock) { curSession.savedCount }}/$total…"
                    )
                )
                coroutineScope {
                    val jobs = (0 until workerCount).map {
                        launch(Dispatchers.IO) {
                            while (isActive) {
                                val pos = cursor.getAndIncrement()
                                if (pos >= pendingDirect.size) break
                                val idx = pendingDirect[pos]
                                tryDirectDownloadItem(idx)
                            }
                        }
                    }
                    jobs.forEach { it.join() }
                }
            }

            // Phase 2A: Batched 4-way concurrent WebView fetch() rescue for missed HTTP items (never navigate away from Telegram)
            if (!isTelegramSession) {
                val afterPhase1 = synchronized(stateLock) {
                    mutableItems.indices.filter { !mutableItems[it].done }
                }
                if (afterPhase1.isNotEmpty() && isActive) {
                    rescueBatchViaWebViewFetch(afterPhase1)
                }

                // Phase 2B: Live WebView navigation rescue ONLY for items still missing
                val afterPhase2A = synchronized(stateLock) {
                    mutableItems.indices.filter { !mutableItems[it].done }
                }
                if (afterPhase2A.isNotEmpty() && isActive) {
                    for (idx in afterPhase2A) {
                        if (!isActive) throw CancellationException()
                        val already = synchronized(stateLock) { mutableItems[idx].done }
                        if (already) continue
                        onProgress(
                            ProgressUpdate(
                                session = synchronized(stateLock) { curSession },
                                currentIndex = idx + 1,
                                phaseText = "Descargando ${synchronized(stateLock) { curSession.savedCount }}/$total…"
                            )
                        )
                        navigatedWebView = true
                        rescueViaWebView(idx)
                    }
                }

                // Final quick retry pass (parallel direct) for any transient drop
                val stillMissing = synchronized(stateLock) {
                    mutableItems.indices.filter { !mutableItems[it].done }
                }
                if (stillMissing.isNotEmpty() && isActive) {
                    val cursor = AtomicInteger(0)
                    val retryWorkers = minOf(3, stillMissing.size)
                    coroutineScope {
                        val jobs = (0 until retryWorkers).map {
                            launch(Dispatchers.IO) {
                                while (isActive) {
                                    val pos = cursor.getAndIncrement()
                                    if (pos >= stillMissing.size) break
                                    tryDirectDownloadItem(stillMissing[pos])
                                }
                            }
                        }
                        jobs.forEach { it.join() }
                    }
                }
            }

            synchronized(stateLock) {
                val remaining = mutableItems.count { !it.done }
                curSession = curSession.copy(
                    items = mutableItems.toList(),
                    lastError = if (remaining > 0) "Faltaron $remaining por descargar" else null
                )
                persistSession(context, curSession)
            }
        } catch (ce: CancellationException) {
            synchronized(stateLock) {
                curSession = curSession.copy(items = mutableItems.toList(), lastError = "Pausado")
                persistSession(context, curSession)
            }
            throw ce
        } catch (e: Throwable) {
            synchronized(stateLock) {
                curSession = curSession.copy(
                    items = mutableItems.toList(),
                    lastError = e.message ?: "Error al descargar"
                )
                persistSession(context, curSession)
            }
        } finally {
            if (navigatedWebView) {
                withContext(NonCancellable + Dispatchers.Main) {
                    runCatching {
                        val orig = curSession.originalGalleryUrl.substringBefore('#').trimEnd('/')
                        val cur = webView.url.orEmpty().substringBefore('#').trimEnd('/')
                        if (orig.startsWith("http", true) && cur.isNotBlank() && cur != orig) {
                            webView.loadUrl(curSession.originalGalleryUrl)
                        }
                    }
                }
            }
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        RunResult(
            session = curSession,
            savedCount = curSession.savedCount,
            totalCount = curSession.totalCount,
            elapsedMs = elapsed
        )
    }

    private fun parseContentRange(header: String?): Triple<Int, Int, Int>? {
        if (header.isNullOrBlank()) return null
        val m = contentRangeRegex.find(header) ?: return null
        val start = m.groupValues[1].toIntOrNull() ?: return null
        val end = m.groupValues[2].toIntOrNull() ?: return null
        val total = m.groupValues[3].toIntOrNull() ?: return null
        if (start < 0 || end < start || total <= end) return null
        return Triple(start, end, total)
    }

    private fun pathAndQueryOf(url: String): String? {
        return runCatching {
            val u = URI(url)
            val p = u.rawPath.orEmpty()
            if (p.isBlank()) return null
            val q = u.rawQuery?.let { "?$it" }.orEmpty()
            "$p$q"
        }.getOrNull()
    }

    private fun secFetchSiteFor(targetUrl: String, referer: String): String {
        if (referer.isBlank()) return "none"
        val refOrigin = originOf(referer)
        val tgtOrigin = originOf(targetUrl)
        if (refOrigin.isNotBlank() && refOrigin.equals(tgtOrigin, ignoreCase = true)) return "same-origin"
        val refRoot = hostOf(referer).split('.').takeLast(2).joinToString(".")
        val tgtRoot = hostOf(targetUrl).split('.').takeLast(2).joinToString(".")
        return if (refRoot.isNotBlank() && refRoot == tgtRoot) "same-site" else "cross-site"
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")

    private fun originOf(url: String): String {
        return runCatching {
            val u = URI(url)
            val scheme = u.scheme?.lowercase(Locale.ROOT) ?: return ""
            val host = u.host?.lowercase(Locale.ROOT) ?: return ""
            val port = if (u.port > 0 && u.port != 80 && u.port != 443) ":${u.port}" else ""
            "$scheme://$host$port"
        }.getOrDefault("")
    }

    private fun dirExtKeyOf(url: String): String? {
        val clean = url.substringBefore('?').substringBefore('#')
        val dir = clean.substringBeforeLast('/', "")
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
        return if (dir.isNotBlank() && ext in setOf("jpg", "png", "webp", "avif", "gif")) "$dir|$ext" else null
    }

    private fun extractMainImageUrlFromHtml(html: String, baseUrl: String): String? {
        val patterns = listOf(
            Regex("""<img[^>]+(?:data-original|data-full|data-lazy-src|src)\s*=\s*["']([^"']+\.(?:jpg|jpeg|png|webp|avif|gif)(?:\?[^"']*)?)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        )
        val candidates = mutableListOf<String>()
        for (rx in patterns) {
            rx.findAll(html).forEach { m ->
                val raw = m.groupValues[1].trim()
                val low = raw.lowercase(Locale.ROOT)
                if (low.contains("avatar") || low.contains("logo") || low.contains("favicon") ||
                    low.contains("sprite") || low.contains("banner") || low.contains("icon") ||
                    WebPageImageScanner.isLikelyThumbnailUrl(raw)
                ) return@forEach
                val abs = WebMangaCreator.normalizeFetchUrl(raw, baseUrl)
                if (abs.startsWith("http", true)) candidates.add(abs)
            }
        }
        return candidates.firstOrNull()
    }

    private fun rememberLearnedExt(url: String, ext: String, map: ConcurrentHashMap<String, String>) {
        val dir = url.substringBefore('?').substringBefore('#').substringBeforeLast('/', "")
        val clean = if (ext == "jpeg") "jpg" else ext.lowercase(Locale.ROOT)
        if (dir.isNotBlank() && clean in setOf("jpg", "png", "webp", "avif", "gif")) {
            map[dir] = clean
        }
    }

    private fun prioritizeCandidates(
        candidates: List<String>,
        learnedDirExt: ConcurrentHashMap<String, String>,
        learnedWinHost: ConcurrentHashMap<String, Int>
    ): List<String> {
        if (candidates.size <= 1) return candidates
        return candidates.sortedByDescending { u ->
            val clean = u.substringBefore('?').substringBefore('#')
            val dir = clean.substringBeforeLast('/', "")
            val ext = clean.substringAfterLast('.', "").lowercase(Locale.ROOT).let { if (it == "jpeg") "jpg" else it }
            val extScore = if (learnedDirExt[dir] == ext) 1000 else 0
            val hostScore = (learnedWinHost[hostOf(u)] ?: 0).coerceAtMost(50)
            extScore + hostScore
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            if (raw.startsWith("\"") && raw.endsWith("\"")) {
                JSONArray("[$raw]").getString(0)
            } else raw
        }.getOrDefault(raw.trim('"'))
    }

    private fun decodeDataUri(dataUri: String): Pair<ByteArray, String>? {
        return runCatching {
            val header = dataUri.substringBefore(',')
            val payload = dataUri.substringAfter(',', "")
            if (payload.isBlank() || !header.contains(";base64", true)) return null
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val mime = header.removePrefix("data:").substringBefore(';')
            if (bytes.isEmpty()) null else bytes to mime
        }.getOrNull()
    }

    private fun isValidImage(bytes: ByteArray, mime: String?): Boolean {
        if (bytes.size < MIN_VALID_IMAGE_BYTES) return false
        val m = mime.orEmpty().lowercase(Locale.ROOT)
        if (m.startsWith("text/") || m.contains("html") || m.contains("json")) return false
        if (sniffExt(bytes) != null) return true
        return m.startsWith("image/") && !m.contains("svg")
    }

    private fun sniffExt(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return "jpg"
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return "png"
        if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return "gif"
        if (b0 == 0x42 && b1 == 0x4D) return "bmp"
        if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "webp"
        if (bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
        ) {
            val brand = String(bytes, 8, 4, Charsets.ISO_8859_1).lowercase(Locale.ROOT)
            if (brand.startsWith("avi") || brand.startsWith("hei") || brand.startsWith("mif")) return "avif"
        }
        return null
    }

    private fun extFromUrlOrMime(url: String, mime: String?, bytes: ByteArray): String {
        sniffExt(bytes)?.let { return it }
        val m = mime.orEmpty().lowercase(Locale.ROOT)
        when {
            m.contains("webp") -> return "webp"
            m.contains("png") -> return "png"
            m.contains("gif") -> return "gif"
            m.contains("avif") -> return "avif"
            m.contains("bmp") -> return "bmp"
            m.contains("jpeg") || m.contains("jpg") -> return "jpg"
        }
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val dot = clean.substringAfterLast('.', "")
        return if (dot in setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")) {
            if (dot == "jpeg") "jpg" else dot
        } else "jpg"
    }

    private fun probeDims(bytes: ByteArray): Pair<Int, Int> {
        if (bytes.size < 32) return 0 to 0
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
        }.getOrDefault(0 to 0)
    }
}
