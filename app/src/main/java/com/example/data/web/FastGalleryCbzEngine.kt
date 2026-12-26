package com.example.data.web

import android.content.Context
import android.graphics.BitmapFactory
import android.net.http.HttpEngine
import android.net.http.HttpException
import android.net.http.UrlRequest
import android.net.http.UrlResponseInfo
import android.os.Build
import android.os.SystemClock
import android.webkit.CookieManager
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.CRC32

/**
 * High-speed batch gallery image downloader for Kuro's fast CBZ builder.
 *
 * Architecture:
 *  - Tier 1 (Android 14+ / API 34+): Process-wide singleton `android.net.http.HttpEngine`
 *    (native platform Chromium Cronet stack: HTTP/3 QUIC, 0-RTT, HTTP/2, BoringSSL/Chromium TLS,
 *    persistent `HTTP_CACHE_DISK_NO_HTTP` for QUIC/Alt-Svc hints without disk bloat, direct ByteBuffer I/O).
 *  - Tier 2 (Android 8–13 or fallback): Process-wide singleton multi-socket `Protocol.HTTP_1_1`
 *    OkHttpClient (24 independent TCP congestion windows per host, bypassing single-socket HTTP/2
 *    packet-loss throttling that collapses throughput to 200–400 KB/s).
 *  - Tail-at-Scale Hedged Mirror Racing: Races next healthy mirror if headers stall >320ms
 *    (or immediately on 404/429/503/failure); first valid full-res image wins and cancels losers.
 *  - EWMA Fastest-Mirror Ranking: Tracks per-host bytes/sec & cooldowns so later pages pick the
 *    fastest healthy CDN mirrors automatically.
 *  - Early Cloudflare 403 Short-Circuit: After 3 consecutive 403s with 0 successes, immediately
 *    hands remaining pages off to the live WebView fallback instead of timing out all pages.
 */
object FastGalleryCbzEngine {

    private const val MAX_ACTIVE_PAGES = 4
    private const val MAX_HEDGES_PER_PAGE = 2
    private const val HEDGE_DELAY_MS = 2500L
    private const val ATTEMPT_TIMEOUT_MS = 22_000L
    private const val CONNECT_TIMEOUT_MS = 6_000L
    private const val READ_TIMEOUT_MS = 15_000L
    private const val DEFAULT_COOLDOWN_MS = 1500L
    private const val CLOUDFLARE_SHORT_CIRCUIT_403_THRESHOLD = 3
    private const val READ_BUF_BYTES = 256 * 1024
    private const val QUIC_DIRECT_BUF_BYTES = 256 * 1024
    private const val QUIC_CACHE_MAX_BYTES = 16L * 1024L * 1024L

    data class BatchResult(
        val blockedForWebView: List<Pair<Int, List<String>>>,
        val bestFallbackByIdx: Map<Int, Triple<Int, String, ByteArray>>,
        val engineTag: String,
        val shortCircuitedCloudflare: Boolean
    )

    private class MirrorStats {
        @Volatile var ewmaBps: Double = 0.0
        val okCount = AtomicInteger(0)
        val failCount = AtomicInteger(0)
        val streak403 = AtomicInteger(0)
        @Volatile var cooldownUntilMs: Long = 0L

        fun recordSuccess(bytes: Int, elapsedMs: Long) {
            okCount.incrementAndGet()
            streak403.set(0)
            if (bytes > 0) {
                val bps = (bytes.toDouble() * 1000.0) / elapsedMs.coerceAtLeast(15L).toDouble()
                val prev = ewmaBps
                ewmaBps = if (prev <= 0.0) bps else (prev * 0.65 + bps * 0.35)
            }
        }

        fun recordFailure(is403: Boolean = false) {
            failCount.incrementAndGet()
            if (is403) {
                if (streak403.incrementAndGet() >= 4) {
                    cooldownUntilMs = SystemClock.elapsedRealtime() + 2500L
                }
            }
        }

        fun setCooldown(ms: Long) {
            val clamped = ms.coerceIn(500L, 3500L)
            cooldownUntilMs = maxOf(cooldownUntilMs, SystemClock.elapsedRealtime() + clamped)
        }

        fun isCooling(nowMs: Long): Boolean = nowMs < cooldownUntilMs

        fun scoreBonus(): Double {
            val oks = okCount.get()
            val fails = failCount.get()
            var bonus = 0.0
            if (ewmaBps > 0.0) {
                // Convert MB/s into a bounded score bonus (0..+40) so fast mirrors rise cleanly
                val mbps = ewmaBps / (1024.0 * 1024.0)
                bonus += (mbps * 6.0).coerceIn(0.0, 40.0)
            }
            if (oks + fails >= 3) {
                val successRate = oks.toDouble() / (oks + fails).toDouble()
                if (successRate < 0.4) bonus -= 25.0
                else if (successRate > 0.85) bonus += 8.0
            }
            return bonus
        }
    }

    private interface CancellableHandle {
        fun cancel()
        fun isCancelled(): Boolean
    }

    private val hostStatsMap = ConcurrentHashMap<String, MirrorStats>()

    private val hedgeScheduler: ScheduledExecutorService by lazy {
        Executors.newScheduledThreadPool(2) { r ->
            Thread(r, "kuro-cbz-hedge").apply { isDaemon = true }
        }
    }

    // Persistent singleton multi-socket HTTP/1.1 OkHttpClient (bypasses single-TCP H2 bottleneck!)
    private val multiSocketHttp1Client: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(128, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(ATTEMPT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val readBufLocal = ThreadLocal.withInitial { ByteArray(READ_BUF_BYTES) }

    @Volatile
    private var httpEngineDisabled = false

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private object Api34HttpEngineHolder {
        @Volatile private var cachedEngine: HttpEngine? = null
        private val initLock = Any()
        val callbackExecutor = Executors.newFixedThreadPool(16) { r ->
            Thread(r, "kuro-quic-cb").apply { isDaemon = true }
        }

        fun getOrCreate(context: Context): HttpEngine? {
            cachedEngine?.let { return it }
            return synchronized(initLock) {
                cachedEngine?.let { return it }
                runCatching {
                    val dir = File(context.applicationContext.cacheDir, "kuro_http_engine_quic")
                    if (!dir.exists()) dir.mkdirs()
                    val builder = HttpEngine.Builder(context.applicationContext)
                        .setStoragePath(dir.absolutePath)
                        .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISK_NO_HTTP, QUIC_CACHE_MAX_BYTES)
                        .setEnableHttp2(true)
                        .setEnableQuic(true)
                    // Pre-seed QUIC hints so Cloudflare-protected hosts start on HTTP/3 immediately
                    // (prevents cf_clearance HTTP/3 cookie mismatch -> 403 cf-mitigated: challenge!)
                    listOf(
                        "3hentai.net",
                        "es.3hentai.net",
                        "cdn.3hentai.net",
                        "nhentai.net",
                        "i.nhentai.net",
                        "mangadex.org",
                        "imhentai.xxx",
                        "hentaifox.com"
                    ).forEach { host ->
                        runCatching { builder.addQuicHint(host, 443, 443) }
                    }
                    builder.build()
                }.getOrNull().also { cachedEngine = it }
            }
        }

        fun startGet(
            engine: HttpEngine,
            url: String,
            headers: Map<String, String>,
            onHeaders200: () -> Unit,
            onChunk: (ByteArray, Int) -> Unit,
            onComplete: (statusCode: Int, contentType: String?, retryAfter: String?, cfMitigated: String?, negotiatedProtocol: String, bodyBytes: ByteArray?, failed: Boolean) -> Unit,
            onContentRange: (statusCode: Int, contentRange: String?) -> Unit = { _, _ -> },
            trafficStatsTag: Int = 0
        ): CancellableHandle {
            val cancelled = AtomicBoolean(false)
            val finished = AtomicBoolean(false)
            val requestRef = AtomicReference<UrlRequest?>(null)
            var baos = ByteArrayOutputStream(128 * 1024)
            var statusCode = 0
            var contentType: String? = null
            var retryAfter: String? = null
            var cfMitigated: String? = null
            var negotiated = ""
            var headersNotified = false

            fun finishOnce(bytes: ByteArray?, failed: Boolean) {
                if (finished.compareAndSet(false, true)) {
                    onComplete(statusCode, contentType, retryAfter, cfMitigated, negotiated, bytes, failed)
                }
            }

            val callback = object : UrlRequest.Callback {
                override fun onRedirectReceived(
                    request: UrlRequest,
                    info: UrlResponseInfo,
                    newLocationUrl: String
                ) {
                    if (cancelled.get()) {
                        request.cancel()
                        return
                    }
                    request.followRedirect()
                }

                override fun onResponseStarted(request: UrlRequest, info: UrlResponseInfo) {
                    if (cancelled.get()) {
                        request.cancel()
                        return
                    }
                    statusCode = info.httpStatusCode
                    negotiated = info.negotiatedProtocol.orEmpty()
                    val hdrMap = info.headers.asMap
                    contentType = findHeaderIgnoreCase(hdrMap, "content-type")
                    retryAfter = findHeaderIgnoreCase(hdrMap, "retry-after")
                    cfMitigated = findHeaderIgnoreCase(hdrMap, "cf-mitigated")
                    val contentRange = findHeaderIgnoreCase(hdrMap, "content-range")
                    val contentLen = findHeaderIgnoreCase(hdrMap, "content-length")?.toLongOrNull() ?: 0L
                    if (statusCode in 200..299) {
                        if (!headersNotified) {
                            headersNotified = true
                            onContentRange(statusCode, contentRange)
                            onHeaders200()
                        }
                        if (contentLen in (128L * 1024L + 1L)..(4L * 1024L * 1024L) && baos.size() == 0) {
                            baos = ByteArrayOutputStream(contentLen.toInt())
                        }
                        val buf = ByteBuffer.allocateDirect(QUIC_DIRECT_BUF_BYTES)
                        request.read(buf)
                    } else {
                        // Non-2xx: cancel immediately so we don't waste bandwidth reading error HTML
                        request.cancel()
                        finishOnce(null, false)
                    }
                }

                override fun onReadCompleted(
                    request: UrlRequest,
                    info: UrlResponseInfo,
                    byteBuffer: ByteBuffer
                ) {
                    if (cancelled.get()) {
                        request.cancel()
                        return
                    }
                    byteBuffer.flip()
                    val remaining = byteBuffer.remaining()
                    if (remaining > 0) {
                        val tmp = readBufLocal.get() ?: ByteArray(READ_BUF_BYTES)
                        var left = remaining
                        while (left > 0) {
                            val chunk = minOf(left, tmp.size)
                            byteBuffer.get(tmp, 0, chunk)
                            baos.write(tmp, 0, chunk)
                            onChunk(tmp, chunk)
                            left -= chunk
                        }
                    }
                    byteBuffer.clear()
                    request.read(byteBuffer)
                }

                override fun onSucceeded(request: UrlRequest, info: UrlResponseInfo) {
                    if (cancelled.get()) {
                        finishOnce(null, true)
                        return
                    }
                    finishOnce(baos.toByteArray(), false)
                }

                override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: HttpException) {
                    if (info != null && statusCode == 0) statusCode = info.httpStatusCode
                    finishOnce(null, true)
                }

                override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                    finishOnce(null, true)
                }
            }

            val builder = engine.newUrlRequestBuilder(url, callbackExecutor, callback)
                .setHttpMethod("GET")
                .setPriority(UrlRequest.REQUEST_PRIORITY_HIGHEST)
            if (trafficStatsTag != 0) {
                runCatching { builder.setTrafficStatsTag(trafficStatsTag) }
            }
            headers.forEach { (k, v) ->
                val kl = k.trim().lowercase(Locale.ROOT)
                if (kl.isNotBlank() && v.isNotBlank() &&
                    kl != "host" && kl != "connection" && kl != "content-length" &&
                    kl != "transfer-encoding" && kl != "keep-alive" && !v.contains('\r') && !v.contains('\n')
                ) {
                    runCatching { builder.addHeader(k, v) }
                }
            }
            val req = builder.build()
            requestRef.set(req)
            if (!cancelled.get()) {
                req.start()
            } else {
                finishOnce(null, true)
            }
            return object : CancellableHandle {
                override fun cancel() {
                    if (cancelled.compareAndSet(false, true)) {
                        runCatching { requestRef.get()?.cancel() }
                    }
                }
                override fun isCancelled(): Boolean = cancelled.get()
            }
        }

        private fun findHeaderIgnoreCase(map: Map<String, List<String>>, name: String): String? {
            map[name]?.firstOrNull()?.let { return it }
            for ((k, v) in map) {
                if (k.equals(name, ignoreCase = true)) return v.firstOrNull()
            }
            return null
        }
    }

    data class SingleFetchResult(
        val bytes: ByteArray,
        val contentType: String?,
        val protocol: String,
        val statusCode: Int,
        val cfChallenged: Boolean = false,
        val contentRange: String? = null
    )

    /**
     * Fetches a single original full-res image using the process-wide singleton HTTP/3 QUIC
     * `HttpEngine` (Android 14+) or multi-socket HTTP/1.1 OkHttp client, inheriting live cookies,
     * dynamic Chromium `Sec-CH-UA*` headers, exact `Referer`, optional HTTP `Range`, and
     * Cloudflare `cf-mitigated` detection.
     */
    suspend fun fetchOriginalImage(
        context: Context,
        url: String,
        referer: String,
        cookies: String,
        userAgent: String,
        originOf: (String) -> String,
        timeoutMs: Long = 16_000L,
        rangeHeader: String? = null,
        onResponseMeta: (statusCode: Int, contentRange: String?) -> Unit = { _, _ -> },
        trafficStatsTag: Int = 0,
        onChunkBytes: (Int) -> Unit = {}
    ): SingleFetchResult = withContext(Dispatchers.IO) {
        val host = runCatching { URI(url).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
        val refOrigin = originOf(referer)
        val tgtOrigin = originOf(url)
        val refHost = runCatching { URI(referer).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")
        val secFetchSite = when {
            referer.isBlank() -> "none"
            refOrigin.isNotBlank() && refOrigin.equals(tgtOrigin, ignoreCase = true) -> "same-origin"
            refHost.split('.').takeLast(2).joinToString(".") == host.split('.').takeLast(2).joinToString(".") && host.isNotBlank() -> "same-site"
            else -> "cross-site"
        }

        val liveHostCookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        val mergedCookies = when {
            cookies.isBlank() -> liveHostCookies
            liveHostCookies.isBlank() || liveHostCookies == cookies -> cookies
            else -> "$cookies; $liveHostCookies"
        }

        val chromeMajor = Regex("""Chrome/(\d+)\.""").find(userAgent)?.groupValues?.getOrNull(1)
        val isMobileUa = userAgent.contains("Mobile", ignoreCase = true) || userAgent.contains("Android", ignoreCase = true)
        val isWebViewUa = userAgent.contains("; wv", ignoreCase = true)
        val headers = LinkedHashMap<String, String>(16).apply {
            if (userAgent.isNotBlank()) put("User-Agent", userAgent)
            put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            put("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
            put("Accept-Encoding", "identity")
            if (chromeMajor != null) {
                val brand = if (isWebViewUa) "Android WebView" else "Google Chrome"
                put("Sec-CH-UA", "\"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"$chromeMajor\", \"$brand\";v=\"$chromeMajor\"")
                put("Sec-CH-UA-Mobile", if (isMobileUa) "?1" else "?0")
                if (userAgent.contains("Android", ignoreCase = true)) {
                    put("Sec-CH-UA-Platform", "\"Android\"")
                }
            }
            put("Sec-Fetch-Dest", "image")
            put("Sec-Fetch-Mode", "no-cors")
            put("Sec-Fetch-Site", secFetchSite)
            MaxUrlResolver.getRequiredHeaders(url, referer).forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
            }
            if (!rangeHeader.isNullOrBlank()) put("Range", rangeHeader)
            if (mergedCookies.isNotBlank()) put("Cookie", mergedCookies)
        }

        val resultDef = CompletableDeferred<SingleFetchResult>()
        val contentRangeRef = AtomicReference<String?>(null)
        val useHttpEngine = !httpEngineDisabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { Api34HttpEngineHolder.getOrCreate(context) != null }.getOrDefault(false)

        var handle: CancellableHandle? = null
        val timeoutTask = hedgeScheduler.schedule({
            handle?.cancel()
            resultDef.complete(SingleFetchResult(ByteArray(0), null, "timeout", 0, false, null))
        }, timeoutMs.coerceIn(4_000L, 45_000L), TimeUnit.MILLISECONDS)

        val onDone: (Int, String?, String?, String?, String, ByteArray?, Boolean) -> Unit =
            { code, cType, _, cfMit, proto, bytes, failed ->
                timeoutTask.cancel(false)
                val challenged = cfMit.equals("challenge", ignoreCase = true) || code == 403
                if (!failed && code in 200..299 && bytes != null && bytes.isNotEmpty()) {
                    resultDef.complete(SingleFetchResult(bytes, cType, proto.ifBlank { "ok" }, code, false, contentRangeRef.get()))
                } else {
                    resultDef.complete(SingleFetchResult(ByteArray(0), cType, proto, code, challenged, contentRangeRef.get()))
                }
            }

        val metaCb: (Int, String?) -> Unit = { code, cr ->
            contentRangeRef.set(cr)
            onResponseMeta(code, cr)
        }

        try {
            handle = if (useHttpEngine && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val engine = Api34HttpEngineHolder.getOrCreate(context)
                if (engine != null) {
                    Api34HttpEngineHolder.startGet(
                        engine = engine,
                        url = url,
                        headers = headers,
                        onHeaders200 = {},
                        onChunk = { _, n -> if (n > 0) onChunkBytes(n) },
                        onComplete = onDone,
                        onContentRange = metaCb,
                        trafficStatsTag = trafficStatsTag
                    )
                } else {
                    startOkHttp1Get(
                        url = url,
                        headers = headers,
                        onHeaders200 = {},
                        onChunkBytes = { n -> if (n > 0) onChunkBytes(n) },
                        onComplete = onDone,
                        onContentRange = metaCb
                    )
                }
            } else {
                startOkHttp1Get(
                    url = url,
                    headers = headers,
                    onHeaders200 = {},
                    onChunkBytes = { n -> if (n > 0) onChunkBytes(n) },
                    onComplete = onDone,
                    onContentRange = metaCb
                )
            }
            resultDef.await()
        } catch (ce: CancellationException) {
            timeoutTask.cancel(false)
            handle?.cancel()
            throw ce
        } catch (_: Throwable) {
            timeoutTask.cancel(false)
            handle?.cancel()
            SingleFetchResult(ByteArray(0), null, "err", 0, false)
        }
    }

    suspend fun downloadBatch(
        context: Context,
        httpEntries: List<Pair<Int, String>>,
        candidateChains: List<List<String>>,
        referer: String,
        cookies: String,
        userAgent: String,
        totalPages: Int,
        totalBytesCounter: AtomicLong,
        isThumbnailUrl: (String) -> Boolean,
        extFromUrlOrMime: (url: String, mime: String?) -> String,
        dirKeyOf: (String) -> String,
        originOf: (String) -> String,
        shortLabelOf: (String) -> String,
        onWriteEntry: (idx: Int, ext: String, bytes: ByteArray, crc: Long) -> Unit,
        onPreview: (idx: Int, bytes: ByteArray, force: Boolean) -> Unit,
        onResolution: (String) -> Unit,
        onEngineTag: (String) -> Unit,
        onPageDone: (idx: Int, label: String) -> Unit
    ): BatchResult = withContext(Dispatchers.IO) {
        if (httpEntries.isEmpty()) {
            return@withContext BatchResult(emptyList(), emptyMap(), "", false)
        }

        val useHttpEngine = !httpEngineDisabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            runCatching { Api34HttpEngineHolder.getOrCreate(context) != null }.getOrDefault(false)

        val currentEngineTag = AtomicReference(if (useHttpEngine) "QUIC/H2" else "H1×24")
        onEngineTag(currentEngineTag.get())

        val failedForWebView = Collections.synchronizedList(mutableListOf<Pair<Int, List<String>>>())
        val bestFallbackByIdx = ConcurrentHashMap<Int, Triple<Int, String, ByteArray>>()
        val lastResReported = AtomicLong(0L)
        val hostCookieCache = ConcurrentHashMap<String, String>()
        val learnedDirExtCounts = ConcurrentHashMap<String, ConcurrentHashMap<String, AtomicInteger>>()

        val globalConsecutive403 = AtomicInteger(0)
        val savedDirectCount = AtomicInteger(0)
        val shortCircuited = AtomicBoolean(false)

        fun hostOf(url: String): String =
            runCatching { URI(url).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")

        fun statsFor(host: String): MirrorStats =
            hostStatsMap.computeIfAbsent(host) { MirrorStats() }

        fun secFetchSiteFor(targetUrl: String): String {
            if (referer.isBlank()) return "none"
            val refOrigin = originOf(referer)
            val tgtOrigin = originOf(targetUrl)
            if (refOrigin.isNotBlank() && refOrigin.equals(tgtOrigin, ignoreCase = true)) return "same-origin"
            val refHost = hostOf(referer)
            val tgtHost = hostOf(targetUrl)
            val refRoot = refHost.split('.').takeLast(2).joinToString(".")
            val tgtRoot = tgtHost.split('.').takeLast(2).joinToString(".")
            return if (refRoot.isNotBlank() && refRoot == tgtRoot) "same-site" else "cross-site"
        }

        fun cookiesFor(url: String): String {
            val host = hostOf(url)
            val hostCk = if (host.isNotBlank()) {
                hostCookieCache.computeIfAbsent(host) {
                    runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                }
            } else ""
            return when {
                cookies.isBlank() -> hostCk
                hostCk.isBlank() || hostCk == cookies -> cookies
                else -> "$cookies; $hostCk"
            }
        }

        val chromeMajor = Regex("""Chrome/(\d+)\.""").find(userAgent)?.groupValues?.getOrNull(1)
        val isMobileUa = userAgent.contains("Mobile", ignoreCase = true) || userAgent.contains("Android", ignoreCase = true)
        val isWebViewUa = userAgent.contains("; wv", ignoreCase = true)
        val secChUaHeader = if (chromeMajor != null) {
            val brand = if (isWebViewUa) "Android WebView" else "Google Chrome"
            "\"Not/A)Brand\";v=\"8\", \"Chromium\";v=\"$chromeMajor\", \"$brand\";v=\"$chromeMajor\""
        } else null

        fun buildHeaders(pageUrl: String): Map<String, String> {
            val map = LinkedHashMap<String, String>(16)
            map["User-Agent"] = userAgent
            map["Accept"] = "image/avif,image/webp,image/apng,image/*,*/*;q=0.8"
            map["Accept-Language"] = "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7"
            map["Accept-Encoding"] = "identity"
            if (secChUaHeader != null) {
                map["Sec-CH-UA"] = secChUaHeader
                map["Sec-CH-UA-Mobile"] = if (isMobileUa) "?1" else "?0"
                if (userAgent.contains("Android", ignoreCase = true)) {
                    map["Sec-CH-UA-Platform"] = "\"Android\""
                }
            }
            map["Sec-Fetch-Dest"] = "image"
            map["Sec-Fetch-Mode"] = "no-cors"
            map["Sec-Fetch-Site"] = secFetchSiteFor(pageUrl)
            MaxUrlResolver.getRequiredHeaders(pageUrl, referer).forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) map[k] = v
            }
            val ck = cookiesFor(pageUrl)
            if (ck.isNotBlank()) map["Cookie"] = ck
            return map
        }

        fun probeDimensions(bytes: ByteArray): Pair<Int, Int> {
            if (bytes.size < 32) return 0 to 0
            return runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
            }.getOrDefault(0 to 0)
        }

        fun reportResolutionIfFresh(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val now = SystemClock.elapsedRealtime()
            val prev = lastResReported.get()
            if (now - prev < 180L && prev != 0L) return
            if (lastResReported.compareAndSet(prev, now)) {
                onResolution("${w}×${h}")
            }
        }

        fun updateTagFromNegotiated(negotiated: String) {
            if (negotiated.isBlank()) return
            val low = negotiated.lowercase(Locale.ROOT)
            val newTag = when {
                low.contains("h3") || low.contains("quic") -> "QUIC"
                low.contains("h2") -> "H2"
                low.contains("http/1") -> "H1×24"
                else -> return
            }
            val prev = currentEngineTag.get()
            if (prev != newTag && !(prev == "QUIC" && newTag == "H2")) {
                if (currentEngineTag.compareAndSet(prev, newTag)) {
                    onEngineTag(newTag)
                }
            }
        }

        fun recordExtWin(dir: String, ext: String) {
            if (dir.isBlank() || ext.isBlank()) return
            val m = learnedDirExtCounts.computeIfAbsent(dir) { ConcurrentHashMap() }
            m.computeIfAbsent(ext.lowercase(Locale.ROOT)) { AtomicInteger(0) }.incrementAndGet()
        }

        fun dominantExtFor(dir: String): String? {
            val m = learnedDirExtCounts[dir] ?: return null
            var bestExt: String? = null
            var bestCnt = 0
            for ((e, c) in m) {
                val v = c.get()
                if (v > bestCnt) {
                    bestCnt = v
                    bestExt = e
                }
            }
            return if (bestCnt >= 2) bestExt else null
        }

        fun orderedChainFor(idx: Int, primaryUrl: String): List<String> {
            val base = candidateChains.getOrNull(idx)?.takeIf { it.isNotEmpty() } ?: listOf(primaryUrl)
            val fullOnly = base.filter { !isThumbnailUrl(it) }
            val active = if (fullOnly.isNotEmpty()) fullOnly else base
            if (active.size <= 1) return active
            val dir = dirKeyOf(primaryUrl)
            val prefExt = if (dir.isNotBlank()) dominantExtFor(dir) else null
            val now = SystemClock.elapsedRealtime()
            return active.sortedByDescending { u ->
                val h = hostOf(u)
                val st = if (h.isNotBlank()) hostStatsMap[h] else null
                var score = if (!isThumbnailUrl(u)) 100.0 else 0.0
                if (prefExt != null && extFromUrlOrMime(u, null).equals(prefExt, ignoreCase = true)) {
                    score += 12.0
                }
                if (st != null) {
                    if (st.isCooling(now)) score -= 80.0
                    score += st.scoreBonus()
                }
                score
            }
        }

        val queue = java.util.concurrent.ConcurrentLinkedQueue<Pair<Int, String>>(httpEntries)
        val pendingRemaining = AtomicInteger(httpEntries.size)
        val activePages = AtomicInteger(0)
        val allDone = CompletableDeferred<Unit>()
        val activeHandles = Collections.newSetFromMap(ConcurrentHashMap<CancellableHandle, Boolean>())
        val activeTimers = Collections.newSetFromMap(ConcurrentHashMap<ScheduledFuture<*>, Boolean>())

        fun cancelAllInFlight() {
            activeTimers.forEach { runCatching { it.cancel(false) } }
            activeTimers.clear()
            activeHandles.forEach { runCatching { it.cancel() } }
            activeHandles.clear()
        }

        fun finishBatchIfNeeded() {
            if (pendingRemaining.get() <= 0 || (shortCircuited.get() && activePages.get() <= 0)) {
                allDone.complete(Unit)
            }
        }

        fun triggerCloudflareShortCircuit() {
            if (shortCircuited.compareAndSet(false, true)) {
                cancelAllInFlight()
                while (true) {
                    val left = queue.poll() ?: break
                    val full = candidateChains.getOrNull(left.first)?.takeIf { it.isNotEmpty() } ?: listOf(left.second)
                    failedForWebView.add(left.first to full)
                    pendingRemaining.decrementAndGet()
                }
                finishBatchIfNeeded()
            }
        }

        lateinit var pumpQueue: () -> Unit

        fun startPageRace(idx: Int, primaryUrl: String) {
            if (shortCircuited.get()) {
                val full = candidateChains.getOrNull(idx)?.takeIf { it.isNotEmpty() } ?: listOf(primaryUrl)
                failedForWebView.add(idx to full)
                pendingRemaining.decrementAndGet()
                finishBatchIfNeeded()
                return
            }

            val fullChain = candidateChains.getOrNull(idx)?.takeIf { it.isNotEmpty() } ?: listOf(primaryUrl)
            val chain = orderedChainFor(idx, primaryUrl)
            val pageWon = AtomicBoolean(false)
            val pageFinalized = AtomicBoolean(false)
            val nextCandidateIdx = AtomicInteger(0)
            val inFlightCount = AtomicInteger(0)
            val pageHandles = Collections.newSetFromMap(ConcurrentHashMap<CancellableHandle, Boolean>())
            val pageTimers = Collections.newSetFromMap(ConcurrentHashMap<ScheduledFuture<*>, Boolean>())

            fun cleanupPageHandles(except: CancellableHandle? = null) {
                pageTimers.forEach { t ->
                    runCatching { t.cancel(false) }
                    activeTimers.remove(t)
                }
                pageTimers.clear()
                pageHandles.forEach { h ->
                    if (h !== except) {
                        runCatching { h.cancel() }
                        activeHandles.remove(h)
                    }
                }
                if (except != null) {
                    pageHandles.clear()
                    activeHandles.remove(except)
                } else {
                    pageHandles.clear()
                }
            }

            fun finalizePage(won: Boolean, label: String, sendToWebView: Boolean) {
                if (!pageFinalized.compareAndSet(false, true)) return
                cleanupPageHandles()
                if (!won && sendToWebView) {
                    failedForWebView.add(idx to fullChain)
                }
                if (won) {
                    onPageDone(idx, label)
                }
                activePages.decrementAndGet()
                pendingRemaining.decrementAndGet()
                finishBatchIfNeeded()
                if (!shortCircuited.get()) {
                    pumpQueue()
                }
            }

            fun maybeLaunchNextAttempt() {
                if (pageWon.get() || pageFinalized.get() || shortCircuited.get()) return
                if (inFlightCount.get() >= MAX_HEDGES_PER_PAGE) return

                val pos = nextCandidateIdx.getAndIncrement()
                if (pos >= chain.size) {
                    if (inFlightCount.get() <= 0) {
                        finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                    }
                    return
                }

                val pageUrl = chain[pos]
                val reqHost = hostOf(pageUrl)
                val headers = buildHeaders(pageUrl)
                val startMs = SystemClock.elapsedRealtime()
                val attemptClosed = AtomicBoolean(false)
                val headers200Seen = AtomicBoolean(false)
                val attemptBytes = AtomicLong(0L)
                val handleRef = AtomicReference<CancellableHandle?>(null)
                var timeoutFuture: ScheduledFuture<*>? = null
                var hedgeFuture: ScheduledFuture<*>? = null

                inFlightCount.incrementAndGet()

                fun clearAttemptTimers() {
                    timeoutFuture?.let {
                        runCatching { it.cancel(false) }
                        pageTimers.remove(it)
                        activeTimers.remove(it)
                    }
                    hedgeFuture?.let {
                        runCatching { it.cancel(false) }
                        pageTimers.remove(it)
                        activeTimers.remove(it)
                    }
                }

                fun rollbackAttemptBytes() {
                    val lost = attemptBytes.getAndSet(0L)
                    if (lost > 0L) {
                        totalBytesCounter.updateAndGet { cur -> (cur - lost).coerceAtLeast(0L) }
                    }
                }

                fun onAttemptDone(
                    statusCode: Int,
                    contentType: String?,
                    retryAfter: String?,
                    cfMitigated: String?,
                    negotiatedProtocol: String,
                    bytes: ByteArray?,
                    failed: Boolean
                ) {
                    if (!attemptClosed.compareAndSet(false, true)) return
                    clearAttemptTimers()
                    val h = handleRef.get()
                    if (h != null) {
                        pageHandles.remove(h)
                        activeHandles.remove(h)
                    }
                    val remainingInFlight = inFlightCount.decrementAndGet()

                    if (pageWon.get() || pageFinalized.get()) {
                        rollbackAttemptBytes()
                        return
                    }

                    if (shortCircuited.get()) {
                        rollbackAttemptBytes()
                        if (remainingInFlight <= 0) {
                            finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                        }
                        return
                    }

                    val elapsedMs = SystemClock.elapsedRealtime() - startMs
                    val st = if (reqHost.isNotBlank()) statsFor(reqHost) else null

                    if (statusCode in 200..299 && !failed && bytes != null && bytes.isNotEmpty()) {
                        val cTypeLow = contentType.orEmpty().lowercase(Locale.ROOT)
                        val looksLikeHtml = cTypeLow.contains("text/html") || cTypeLow.contains("application/json")
                        if (!looksLikeHtml) {
                            val ext = extFromUrlOrMime(pageUrl, cTypeLow)
                            val (w, hPx) = probeDimensions(bytes)
                            val area = if (w > 0 && hPx > 0) w * hPx else bytes.size
                            val isTiny = bytes.size < 2048 || (w > 0 && hPx > 0 && maxOf(w, hPx) < 480)
                            val hasMore = nextCandidateIdx.get() < chain.size || remainingInFlight > 0
                            if (isTiny && hasMore) {
                                rollbackAttemptBytes()
                                val prevBest = bestFallbackByIdx[idx]
                                if (prevBest == null || area > prevBest.first) {
                                    bestFallbackByIdx[idx] = Triple(area, ext, bytes)
                                }
                                maybeLaunchNextAttempt()
                                return
                            }
                            if (pageWon.compareAndSet(false, true)) {
                                // Keep winning bytes in totalBytesCounter (adjust exact delta vs streamed chunks)
                                val streamed = attemptBytes.getAndSet(0L)
                                val delta = bytes.size.toLong() - streamed
                                if (delta != 0L) {
                                    totalBytesCounter.updateAndGet { cur -> (cur + delta).coerceAtLeast(0L) }
                                }
                                globalConsecutive403.set(0)
                                savedDirectCount.incrementAndGet()
                                st?.recordSuccess(bytes.size, elapsedMs)
                                updateTagFromNegotiated(negotiatedProtocol)
                                cleanupPageHandles(except = h)
                                val crc = CRC32().apply { update(bytes) }.value
                                onWriteEntry(idx, ext, bytes, crc)
                                onPreview(idx, bytes, idx == totalPages - 1)
                                val dimText = if (w > 0 && hPx > 0) "${w}×${hPx}" else ""
                                if (dimText.isNotBlank()) reportResolutionIfFresh(w, hPx)
                                if (!isThumbnailUrl(pageUrl)) {
                                    recordExtWin(dirKeyOf(fullChain.first()), ext)
                                    MaxUrlResolver.recordSuccessfulCdnHost(pageUrl)
                                }
                                val lbl = if (dimText.isNotBlank()) "${shortLabelOf(pageUrl)} ($dimText)" else shortLabelOf(pageUrl)
                                finalizePage(won = true, label = lbl, sendToWebView = false)
                                return
                            } else {
                                rollbackAttemptBytes()
                                return
                            }
                        } else {
                            rollbackAttemptBytes()
                        }
                    } else {
                        rollbackAttemptBytes()
                        // Record health / rate limits / Cloudflare 403 short-circuit (only when zero data is streaming!)
                        if (statusCode == 429 || statusCode == 503) {
                            val retrySec = retryAfter?.trim()?.toLongOrNull()
                            val coolMs = if (retrySec != null) retrySec * 1000L else DEFAULT_COOLDOWN_MS
                            st?.setCooldown(coolMs)
                            st?.recordFailure(is403 = false)
                        } else if (statusCode == 403) {
                            val isCfChallenge = cfMitigated.equals("challenge", ignoreCase = true)
                            st?.recordFailure(is403 = true)
                            if (isCfChallenge && savedDirectCount.get() == 0 && totalBytesCounter.get() < 32_768L) {
                                // Official Cloudflare challenge header: escalate to live WebView immediately!
                                triggerCloudflareShortCircuit()
                                if (remainingInFlight <= 0) {
                                    finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                                }
                                return
                            }
                            if (isCfChallenge) {
                                val c403 = globalConsecutive403.incrementAndGet()
                                if (c403 >= CLOUDFLARE_SHORT_CIRCUIT_403_THRESHOLD) {
                                    triggerCloudflareShortCircuit()
                                    if (remainingInFlight <= 0) {
                                        finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                                    }
                                    return
                                }
                            } else {
                                // Non-challenge 403 (e.g. bad ext/mirror hotlink): only short-circuit if many in a row with 0 data
                                val c403 = globalConsecutive403.incrementAndGet()
                                if (c403 >= 6 && savedDirectCount.get() == 0 && totalBytesCounter.get() < 32_768L) {
                                    triggerCloudflareShortCircuit()
                                    if (remainingInFlight <= 0) {
                                        finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                                    }
                                    return
                                }
                            }
                        } else if (statusCode != 404) {
                            st?.recordFailure(is403 = false)
                        }
                    }

                    // Launch next mirror candidate if any remain
                    if (nextCandidateIdx.get() < chain.size) {
                        maybeLaunchNextAttempt()
                    } else if (remainingInFlight <= 0) {
                        finalizePage(won = false, label = shortLabelOf(primaryUrl), sendToWebView = true)
                    }
                }

                // Schedule Tail-at-Scale hedge timer only if headers stall >2.5s and another mirror exists
                if (pos + 1 < chain.size) {
                    hedgeFuture = runCatching {
                        hedgeScheduler.schedule({
                            if (!pageWon.get() && !headers200Seen.get() && !attemptClosed.get() && !shortCircuited.get()) {
                                maybeLaunchNextAttempt()
                            }
                        }, HEDGE_DELAY_MS, TimeUnit.MILLISECONDS)
                    }.getOrNull()
                    hedgeFuture?.let {
                        pageTimers.add(it)
                        activeTimers.add(it)
                    }
                }

                // Schedule hard per-attempt watchdog timeout
                timeoutFuture = runCatching {
                    hedgeScheduler.schedule({
                        if (!attemptClosed.get()) {
                            handleRef.get()?.cancel()
                            onAttemptDone(0, null, null, null, "", null, true)
                        }
                    }, ATTEMPT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                }.getOrNull()
                timeoutFuture?.let {
                    pageTimers.add(it)
                    activeTimers.add(it)
                }

                val handle: CancellableHandle? = if (useHttpEngine && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val engine = Api34HttpEngineHolder.getOrCreate(context)
                    if (engine != null) {
                        runCatching {
                            Api34HttpEngineHolder.startGet(
                                engine = engine,
                                url = pageUrl,
                                headers = headers,
                                onHeaders200 = {
                                    headers200Seen.set(true)
                                    hedgeFuture?.let { runCatching { it.cancel(false) } }
                                },
                                onChunk = { _, len ->
                                    if (!attemptClosed.get() && !pageWon.get()) {
                                        attemptBytes.addAndGet(len.toLong())
                                        totalBytesCounter.addAndGet(len.toLong())
                                    }
                                },
                                onComplete = { code, cType, rAfter, cfMit, proto, bytes, failed ->
                                    onAttemptDone(code, cType, rAfter, cfMit, proto, bytes, failed)
                                }
                            )
                        }.getOrElse {
                            httpEngineDisabled = true
                            null
                        }
                    } else null
                } else null

                val finalHandle = handle ?: startOkHttp1Get(
                    url = pageUrl,
                    headers = headers,
                    onHeaders200 = {
                        headers200Seen.set(true)
                        hedgeFuture?.let { runCatching { it.cancel(false) } }
                    },
                    onChunkBytes = { len ->
                        if (!attemptClosed.get() && !pageWon.get()) {
                            attemptBytes.addAndGet(len.toLong())
                            totalBytesCounter.addAndGet(len.toLong())
                        }
                    },
                    onComplete = { code, cType, rAfter, cfMit, proto, bytes, failed ->
                        onAttemptDone(code, cType, rAfter, cfMit, proto, bytes, failed)
                    }
                )

                handleRef.set(finalHandle)
                if (pageWon.get() || pageFinalized.get() || shortCircuited.get()) {
                    finalHandle.cancel()
                } else {
                    pageHandles.add(finalHandle)
                    activeHandles.add(finalHandle)
                }
            }

            maybeLaunchNextAttempt()
        }

        pumpQueue = {
            while (!shortCircuited.get() && activePages.get() < MAX_ACTIVE_PAGES) {
                val next = queue.poll() ?: break
                activePages.incrementAndGet()
                startPageRace(next.first, next.second)
            }
            finishBatchIfNeeded()
        }

        pumpQueue()

        // Safety watchdog loop ensures cancellation propagates cleanly immediately
        val cancelWatcher = launch {
            try {
                while (!allDone.isCompleted) {
                    delay(200L)
                }
            } catch (ce: CancellationException) {
                cancelAllInFlight()
                throw ce
            }
        }

        try {
            allDone.await()
        } finally {
            cancelWatcher.cancel()
            cancelAllInFlight()
        }

        BatchResult(
            blockedForWebView = failedForWebView.toList(),
            bestFallbackByIdx = bestFallbackByIdx,
            engineTag = currentEngineTag.get(),
            shortCircuitedCloudflare = shortCircuited.get()
        )
    }

    private fun startOkHttp1Get(
        url: String,
        headers: Map<String, String>,
        onHeaders200: () -> Unit,
        onChunkBytes: (Int) -> Unit,
        onComplete: (statusCode: Int, contentType: String?, retryAfter: String?, cfMitigated: String?, negotiatedProtocol: String, bodyBytes: ByteArray?, failed: Boolean) -> Unit,
        onContentRange: (statusCode: Int, contentRange: String?) -> Unit = { _, _ -> }
    ): CancellableHandle {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        val call = multiSocketHttp1Client.newCall(reqBuilder.build())
        val finished = AtomicBoolean(false)

        fun finishOnce(code: Int, cType: String?, rAfter: String?, cfMit: String?, proto: String, bytes: ByteArray?, failed: Boolean) {
            if (finished.compareAndSet(false, true)) {
                onComplete(code, cType, rAfter, cfMit, proto, bytes, failed)
            }
        }

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                finishOnce(0, null, null, null, "http/1.1", null, true)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val code = resp.code
                    val cType = resp.header("Content-Type")
                    val rAfter = resp.header("Retry-After")
                    val cfMit = resp.header("cf-mitigated")
                    val contentRange = resp.header("Content-Range")
                    val proto = resp.protocol.toString()
                    if (!resp.isSuccessful) {
                        finishOnce(code, cType, rAfter, cfMit, proto, null, false)
                        return@use
                    }
                    onContentRange(code, contentRange)
                    onHeaders200()
                    val body = resp.body ?: run {
                        finishOnce(code, cType, rAfter, cfMit, proto, null, true)
                        return@use
                    }
                    val estLen = body.contentLength().coerceIn(0L, 16L * 1024L * 1024L).toInt()
                    val baos = if (estLen > 0) ByteArrayOutputStream(estLen) else ByteArrayOutputStream(128 * 1024)
                    val buf = readBufLocal.get() ?: ByteArray(READ_BUF_BYTES)
                    try {
                        body.byteStream().use { ins ->
                            while (!call.isCanceled()) {
                                val read = ins.read(buf)
                                if (read == -1) break
                                baos.write(buf, 0, read)
                                onChunkBytes(read)
                            }
                        }
                        if (call.isCanceled()) {
                            finishOnce(code, cType, rAfter, cfMit, proto, null, true)
                        } else {
                            finishOnce(code, cType, rAfter, cfMit, proto, baos.toByteArray(), false)
                        }
                    } catch (_: Throwable) {
                        finishOnce(code, cType, rAfter, cfMit, proto, null, true)
                    }
                }
            }
        })

        return object : CancellableHandle {
            override fun cancel() {
                runCatching { call.cancel() }
            }
            override fun isCancelled(): Boolean = call.isCanceled()
        }
    }
}
