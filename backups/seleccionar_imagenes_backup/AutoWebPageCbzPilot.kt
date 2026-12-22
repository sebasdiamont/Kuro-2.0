package com.example.data.web

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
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
 * Sequential 1-by-1 persistent image downloader into a single `.cbz`.
 *
 * Speed optimizations (strictly 1 image at a time, zero parallel image downloads):
 *  1. Uses `FastGalleryCbzEngine.fetchOriginalImage` (Android 14+ native Chromium `HttpEngine`
 *     HTTP/3 QUIC + dynamic `Sec-CH-UA*` + `Sec-Fetch-*` + persistent `Alt-Svc` cache) so
 *     Cloudflare-protected CDNs don't reject requests with 403 and force slow WebView fallbacks.
 *  2. Tracks `statusCode`: only retries with gallery `Referer` on 401/403 (never wastes a second
 *     round-trip on 404).
 *  3. Learns winning `(dir -> ext)` and dead `(dir|ext)` 404 patterns after the first image so
 *     subsequent images hit the exact right URL on the very first attempt.
 *  4. Caches cookies per host instead of calling `CookieManager` Binder IPC on every candidate.
 *  5. Fast-skips doomed direct HTTP on hosts that return `cf-mitigated: challenge` / 3× 403, and
 *     fast-skips CORS-blocked CDN hosts in JS `fetch()` so no wasted timeouts occur.
 *  6. Uses 1 MB Base64 IPC chunks (most images transfer in 1 single `evaluateJavascript` call)
 *     and 40 ms DOM-src polling (never waits for `im.complete`).
 *  7. Persists `session.json` immediately after every saved image so closing the app or losing
 *     network never loses progress; clears session only once the `.cbz` is saved cleanly in Kuro.
 */
object AutoWebPageCbzPilot {

    private const val SESSION_DIR_NAME = "kuro_auto1_session"
    private const val SESSION_FILE_NAME = "session.json"
    private const val PAGES_DIR_NAME = "pages"
    private const val MIN_VALID_IMAGE_BYTES = 512
    private const val DIRECT_TIMEOUT_MS = 14_000L
    private const val DOM_SRC_WAIT_MS = 4_500L
    private const val POLL_INTERVAL_MS = 40L
    private const val B64_CHUNK_SIZE = 1_048_576
    private const val CLOUDFLARE_HOST_SKIP_THRESHOLD = 3

    private val htmlClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 8
            maxRequestsPerHost = 4
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 3, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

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
        val height: Int = 0
    )

    data class SavedSession(
        val id: String,
        val title: String,
        val cbzName: String,
        val originalGalleryUrl: String,
        val items: List<SessionItem>,
        val lastError: String? = null
    ) {
        val totalCount: Int get() = items.size
        val savedCount: Int get() = items.count { it.done }
        val totalSavedBytes: Long get() = items.sumOf { if (it.done) it.savedBytes else 0L }
        val isComplete: Boolean get() = totalCount > 0 && savedCount >= totalCount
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
        val cfChallenged: Boolean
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
        originalGalleryUrl: String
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
                height = item.height
            )
        }
        val session = SavedSession(
            id = "auto1_${System.currentTimeMillis()}",
            title = title.ifBlank { "Manga Web" },
            cbzName = cbzName,
            originalGalleryUrl = originalGalleryUrl,
            items = mapped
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
                        height = it.optInt("height", 0)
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
                lastError = obj.optString("lastError", "").takeIf { it.isNotBlank() }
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
                })
            }
            val rootObj = JSONObject().apply {
                put("id", session.id)
                put("title", session.title)
                put("cbzName", session.cbzName)
                put("originalGalleryUrl", session.originalGalleryUrl)
                put("lastError", session.lastError.orEmpty())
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

    suspend fun runSession(
        context: Context,
        webView: WebView,
        initialSession: SavedSession,
        userAgent: String,
        onProgress: (ProgressUpdate) -> Unit,
        onPreviewBitmap: (bitmap: Bitmap, pageNumber: Int) -> Unit
    ): RunResult = withContext(Dispatchers.IO) {
        val startMs = SystemClock.elapsedRealtime()
        val mainHandler = Handler(Looper.getMainLooper())
        val pDir = pagesDir(context).apply { mkdirs() }
        val stateLock = Any()
        val mutableItems = initialSession.items.toMutableList()
        var curSession = initialSession.copy(lastError = null)

        // Speed caches (scoped strictly to this run so nothing goes stale)
        val learnedDirExt = ConcurrentHashMap<String, String>()
        val learnedWinHost = ConcurrentHashMap<String, Int>()
        val deadDirExtCounts = ConcurrentHashMap<String, AtomicInteger>()
        val hostCookieCache = ConcurrentHashMap<String, String>()
        val host403Streaks = ConcurrentHashMap<String, AtomicInteger>()
        val directBlockedHosts = ConcurrentHashMap.newKeySet<String>()
        val corsBlockedHosts = ConcurrentHashMap.newKeySet<String>()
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

        suspend fun fetchImageDirect(imgUrl: String, referer: String): DirectAttempt {
            if (!imgUrl.startsWith("http", true)) return DirectAttempt(null, "", 0, false)
            val host = hostOf(imgUrl)
            if (host.isNotBlank() && host in directBlockedHosts) {
                return DirectAttempt(null, "", 403, true)
            }
            val cookie = mergedCookies(imgUrl, referer)
            val res = FastGalleryCbzEngine.fetchOriginalImage(
                context = context,
                url = imgUrl,
                referer = referer,
                cookies = cookie,
                userAgent = effectiveUa,
                originOf = { originOf(it) },
                timeoutMs = DIRECT_TIMEOUT_MS
            )
            if (res.bytes.isNotEmpty() && isValidImage(res.bytes, res.contentType)) {
                if (host.isNotBlank()) {
                    host403Streaks.remove(host)
                    learnedWinHost[host] = (learnedWinHost[host] ?: 0) + 1
                }
                return DirectAttempt(res.bytes, res.contentType.orEmpty(), res.statusCode, false)
            }
            if (host.isNotBlank()) {
                if (res.cfChallenged) {
                    val streak = host403Streaks.computeIfAbsent(host) { AtomicInteger(0) }.incrementAndGet()
                    if (streak >= CLOUDFLARE_HOST_SKIP_THRESHOLD) {
                        directBlockedHosts.add(host)
                    }
                } else if (res.statusCode == 404) {
                    val key = dirExtKeyOf(imgUrl)
                    if (key != null) {
                        deadDirExtCounts.computeIfAbsent(key) { AtomicInteger(0) }.incrementAndGet()
                    }
                }
            }
            return DirectAttempt(null, res.contentType.orEmpty(), res.statusCode, res.cfChallenged)
        }

        /**
         * Fetches only the tiny HTML of a viewer page (no images/CSS/JS downloaded) to extract
         * the real full-res `<img src>` URL in milliseconds.
         */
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
            if (prev != 0L && now - prev < 160L) return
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

            // Filter out (dir|ext) patterns that already 404'd ≥ 2 times (unless it's the only candidate)
            val alive = base.filter { u ->
                val key = dirExtKeyOf(u) ?: return@filter true
                val misses = deadDirExtCounts[key]?.get() ?: 0
                misses < 2
            }.ifEmpty { base }

            return prioritizeCandidates(alive, learnedDirExt, learnedWinHost)
        }

        /**
         * Fast 1-by-1 direct download (HTTP/3 QUIC via HttpEngine when API 34+, zero WebView wait,
         * zero wasted 404 double-Referer retries, skips learned dead extensions immediately).
         */
        suspend fun tryDirectDownloadItem(idx: Int): Boolean {
            val item = synchronized(stateLock) { mutableItems[idx] }
            if (item.done) return true

            // Inline data URI -> save immediately
            if (item.viewerPageUrl.isBlank() && item.url.startsWith("data:image/", true)) {
                val decoded = decodeDataUri(item.url)
                if (decoded != null && isValidImage(decoded.first, decoded.second)) {
                    return commitSavedImage(idx, decoded.first, "", decoded.second)
                }
            }

            val ref = item.viewerPageUrl.ifBlank { curSession.originalGalleryUrl }
            val cands = buildCandidates(item)
            val nonThumbFirst = cands.sortedBy { if (WebPageImageScanner.isLikelyThumbnailUrl(it)) 1 else 0 }

            for (cand in nonThumbFirst.take(5)) {
                if (!isActive) throw CancellationException()
                val isThumb = WebPageImageScanner.isLikelyThumbnailUrl(cand)
                if (isThumb && item.viewerPageUrl.isNotBlank()) continue
                val attempt = fetchImageDirect(cand, ref)
                if (attempt.bytes != null) {
                    if (commitSavedImage(idx, attempt.bytes, cand, attempt.mime)) return true
                }
                // Only retry alternate Referer on 401/403 (hotlink check), NEVER waste an RTT on 404!
                if ((attempt.statusCode == 401 || attempt.statusCode == 403) &&
                    !attempt.cfChallenged &&
                    ref != curSession.originalGalleryUrl
                ) {
                    val alt = fetchImageDirect(cand, curSession.originalGalleryUrl)
                    if (alt.bytes != null) {
                        if (commitSavedImage(idx, alt.bytes, cand, alt.mime)) return true
                    }
                }
                // If this host actively challenged Cloudflare, stop burning time on other candidates on same host
                if (attempt.cfChallenged && hostOf(cand) in directBlockedHosts) break
            }

            // If viewerPageUrl exists, fetch ONLY the tiny HTML text to grab the exact <img src> URL
            if (item.viewerPageUrl.startsWith("http", true)) {
                val htmlImgUrl = fetchImageUrlFromViewerHtml(item.viewerPageUrl, curSession.originalGalleryUrl)
                if (!htmlImgUrl.isNullOrBlank()) {
                    val attempt = fetchImageDirect(htmlImgUrl, item.viewerPageUrl)
                    if (attempt.bytes != null) {
                        if (commitSavedImage(idx, attempt.bytes, htmlImgUrl, attempt.mime)) return true
                    }
                }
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

        suspend fun fetchViaWebView(imgUrl: String, forceSameOrigin: Boolean = false): Pair<ByteArray, String>? {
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

            val total = mutableItems.size
            onProgress(
                ProgressUpdate(
                    session = synchronized(stateLock) { curSession },
                    currentIndex = idx + 1,
                    phaseText = "Descargando ${idx + 1}/$total…"
                )
            )

            // If we already know the direct host is Cloudflare-blocked & we have a direct non-thumb URL,
            // jump straight to loading that image origin so fetch() is 100% same-origin (no wasted viewer hop!)
            val directNonThumb = buildCandidates(item).firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
            if (directNonThumb != null && hostOf(directNonThumb) in directBlockedHosts) {
                loadInWebView(directNonThumb, item.viewerPageUrl.ifBlank { curSession.originalGalleryUrl })
                val sameOrig = fetchViaWebView(directNonThumb, forceSameOrigin = true)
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

            // Refresh cookie cache for newly visited host (Cloudflare may have refreshed cf_clearance)
            val domHost = hostOf(domSrc)
            if (domHost.isNotBlank()) hostCookieCache.remove(domHost)

            if (domSrc.startsWith("data:image/", true)) {
                val decoded = decodeDataUri(domSrc)
                if (decoded != null && isValidImage(decoded.first, decoded.second)) {
                    return commitSavedImage(idx, decoded.first, "", decoded.second)
                }
            }

            // Try fast direct HTTP immediately if host isn't known Cloudflare-blocked
            if (domSrc.startsWith("http", true) && domHost !in directBlockedHosts) {
                val attempt = fetchImageDirect(domSrc, openUrl)
                if (attempt.bytes != null) {
                    return commitSavedImage(idx, attempt.bytes, domSrc, attempt.mime)
                }
            }

            // Try WebView fetch (skips automatically if host was marked CORS-blocked)
            if (domSrc.startsWith("http", true) || domSrc.startsWith("blob:", true)) {
                val wvGot = fetchViaWebView(domSrc, forceSameOrigin = false)
                if (wvGot != null) {
                    return commitSavedImage(idx, wvGot.first, domSrc, wvGot.second)
                }
            }

            // Last resort: navigate straight to image URL for guaranteed same-origin cache read
            if (domSrc.startsWith("http", true) && domSrc != openUrl) {
                loadInWebView(domSrc, openUrl)
                delay(150L)
                val wvSame = fetchViaWebView(domSrc, forceSameOrigin = true)
                if (wvSame != null) {
                    return commitSavedImage(idx, wvSame.first, domSrc, wvSame.second)
                }
            }
            return false
        }

        var navigatedWebView = false
        try {
            // Pass 1: strictly ONE BY ONE in exact selection order, zero parallel downloads
            val total = mutableItems.size
            val missed = mutableListOf<Int>()
            for (idx in mutableItems.indices) {
                if (!isActive) throw CancellationException()
                if (mutableItems[idx].done) continue

                onProgress(
                    ProgressUpdate(
                        session = synchronized(stateLock) { curSession },
                        currentIndex = idx + 1,
                        phaseText = "Descargando ${idx + 1}/$total…"
                    )
                )

                var ok = tryDirectDownloadItem(idx)
                if (!ok && isActive) {
                    navigatedWebView = true
                    ok = rescueViaWebView(idx)
                }
                if (!ok) missed.add(idx)
            }

            // Pass 2: single sequential retry for any missed image
            if (missed.isNotEmpty() && isActive) {
                for (idx in missed) {
                    if (!isActive) throw CancellationException()
                    if (mutableItems[idx].done) continue
                    onProgress(
                        ProgressUpdate(
                            session = synchronized(stateLock) { curSession },
                            currentIndex = idx + 1,
                            phaseText = "Reintentando ${idx + 1}/$total…"
                        )
                    )
                    var ok = tryDirectDownloadItem(idx)
                    if (!ok && isActive) {
                        navigatedWebView = true
                        rescueViaWebView(idx)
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
