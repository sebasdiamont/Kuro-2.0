package com.example.data.web

import android.webkit.CookieManager
import com.example.data.music.bitchord.BitChordHttp
import com.example.data.music.bitchord.BitChordPlayerClient
import com.example.data.music.bitchord.YouTubeAddressFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class DownloadProgressSnapshot(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val activeConnections: Int
)

data class FastDownloadResult(
    val file: File,
    val filename: String,
    val mimeType: String?,
    val byteCount: Long,
    val usedMultiStream: Boolean,
    val peakSpeedBytesPerSec: Long
)

data class RemoteResourceProbe(
    val finalUrl: String,
    val contentLength: Long,
    val supportsRanges: Boolean,
    val mimeType: String?,
    val contentDisposition: String?,
    val resolvedCookies: String,
    val httpStatusCode: Int = 0
)

private class PermanentHttpStatusException(
    val statusCode: Int,
    message: String
) : IOException(message)

class DownloadPausedException(
    val downloadedBytes: Long = 0L
) : CancellationException("Descarga en pausa")

/**
 * Motor de descarga sin límites artificiales de velocidad.
 * - Habilita hasta 256 conexiones HTTP persistentes (`http.maxConnections = 256`).
 * - Usa búferes de E/S de 1 MB - 2 MB para saturar conexiones de alta velocidad.
 * - Divide descargas compatibles con `Accept-Ranges: bytes` en hasta 32 flujos paralelos
 *   escribiendo directamente por offset mediante `FileChannel`.
 * - Descarga flujos HLS (`.m3u8`) con hasta 32 segmentos simultáneos en paralelo.
 * - Valida encabezados MIME y firmas binarias para evitar guardar páginas HTML como vídeos,
 *   y soporta pausa y reanudación por rangos HTTP.
 */
object HighSpeedDownloadEngine {

    const val STREAM_BUFFER_BYTES = 1024 * 1024
    const val COPY_BUFFER_BYTES = 2 * 1024 * 1024
    const val DEFAULT_MAX_PARALLEL_SEGMENTS = 32
    const val DEFAULT_HLS_CONCURRENCY = 32
    private const val MULTI_STREAM_MIN_BYTES = 512 * 1024L // 512 KB
    private const val YOUTUBE_CHUNK_BYTES = 4L * 1024L * 1024L // 4 MB fresh chunks stay below YouTube's 6-10 MB cutoff

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @Volatile
    private var poolConfigured = false

    fun configureUnlimitedNetworking() {
        if (poolConfigured) return
        synchronized(this) {
            if (poolConfigured) return
            runCatching {
                System.setProperty("http.keepAlive", "true")
                System.setProperty("http.maxConnections", "256")
            }
            poolConfigured = true
        }
    }

    init {
        configureUnlimitedNetworking()
    }

    fun computeChunkRanges(totalBytes: Long, segmentCount: Int): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        val count = segmentCount.coerceIn(1, 32)
        if (count == 1 || totalBytes < count * 32L * 1024L) {
            return listOf(0L until totalBytes)
        }
        val chunkSize = totalBytes / count
        val ranges = ArrayList<LongRange>(count)
        var start = 0L
        for (i in 0 until count) {
            val end = if (i == count - 1) totalBytes - 1L else (start + chunkSize - 1L)
            ranges.add(start..end)
            start = end + 1L
        }
        return ranges
    }

    private fun computeLargeFileChunkRanges(totalBytes: Long, minChunkBytes: Long = 16L * 1024L * 1024L): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        val maxChunks = 256L
        val chunkSize = maxOf(minChunkBytes, (totalBytes + maxChunks - 1L) / maxChunks)
        val ranges = ArrayList<LongRange>()
        var start = 0L
        while (start < totalBytes) {
            val end = minOf(totalBytes - 1L, start + chunkSize - 1L)
            ranges.add(start..end)
            start = end + 1L
        }
        return ranges
    }

    private fun isOutOfSpaceError(t: Throwable?): Boolean {
        var cur = t
        var depth = 0
        while (cur != null && depth < 6) {
            val msg = cur.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) ||
                msg.contains("No space left", ignoreCase = true) ||
                msg.contains("espacio suficiente", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun formatSpeedLabel(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        val mbps = (bytesPerSec * 8.0) / 1_000_000.0
        return when {
            mbPerSec >= 1.0 -> String.format(Locale.US, "%.1f MB/s (%.0f Mbps)", mbPerSec, mbps)
            else -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    private fun monoMs(): Long = System.nanoTime() / 1_000_000L

    private const val MIN_VALID_MEDIA_BYTES = 2048L

    internal fun isRejectedNonMediaMime(mimeType: String?): Boolean {
        val m = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (m.isBlank()) return false
        return m.startsWith("text/") ||
            m.contains("html") ||
            m.contains("xhtml") ||
            m.contains("json") ||
            m.contains("xml") ||
            m.startsWith("image/")
    }

    internal fun isLikelyValidMediaFile(file: File, mimeType: String? = null): Boolean {
        if (!file.exists() || file.length() < MIN_VALID_MEDIA_BYTES) return false
        if (isRejectedNonMediaMime(mimeType)) return false
        val head = ByteArray(512)
        val readCount = runCatching {
            file.inputStream().use { inp -> inp.read(head) }
        }.getOrDefault(0)
        if (readCount < 16) return false

        // Reject image signatures
        if (readCount >= 4 && head[0] == 0x89.toByte() && head[1] == 0x50.toByte() &&
            head[2] == 0x4E.toByte() && head[3] == 0x47.toByte()
        ) return false // PNG
        if (readCount >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() &&
            head[2] == 0xFF.toByte()
        ) return false // JPEG
        if (readCount >= 4 && head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() &&
            head[2] == 'F'.code.toByte() && head[3] == '8'.code.toByte()
        ) return false // GIF

        val asciiTrimmed = String(head, 0, minOf(readCount, 256), Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .lowercase(Locale.ROOT)
        if (asciiTrimmed.startsWith("<!doctype") ||
            asciiTrimmed.startsWith("<html") ||
            asciiTrimmed.startsWith("<head") ||
            asciiTrimmed.startsWith("<body") ||
            asciiTrimmed.startsWith("<script") ||
            asciiTrimmed.startsWith("<?xml") ||
            asciiTrimmed.startsWith("<svg") ||
            asciiTrimmed.startsWith("{") ||
            asciiTrimmed.startsWith("[{")
        ) {
            return false
        }
        return true
    }

    fun cleanupPartialDownloadArtifacts(destFile: File) {
        val parent = destFile.parentFile ?: return
        runCatching { File(parent, "${destFile.name}.kuro.part").delete() }
        runCatching { File(parent, "${destFile.name}.kuro.part.meta").delete() }
        TurboChunkMeshEngine.cleanupMeshArtifacts(destFile)
        runCatching { File(parent, "${destFile.name}.mux.tmp").delete() }
        runCatching { File(parent, "${destFile.name}.hls_stage").deleteRecursively() }
        runCatching {
            parent.listFiles()?.forEach { f ->
                val n = f.name
                if (n.startsWith("${destFile.name}.multi.") ||
                    n.startsWith("${destFile.name}.part") ||
                    (n.startsWith("${destFile.name}.") && (n.endsWith(".part") || n.endsWith(".tmp")))
                ) {
                    f.delete()
                }
            }
        }
    }

    private val youtubeStreamClient by lazy {
        BitChordHttp.client.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun isYouTubeCdnUrl(urlStr: String): Boolean {
        val lower = urlStr.lowercase(Locale.ROOT)
        return lower.contains("googlevideo.com") ||
            lower.contains("youtube.com") ||
            lower.contains("youtu.be")
    }

    private fun buildYouTubeClientHeaders(
        urlStr: String,
        rawUserAgent: String,
        referer: String,
        extraHeaders: Map<String, String>
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        if (urlStr.contains("googlevideo.com", ignoreCase = true)) {
            out.putAll(BitChordPlayerClient.forStreamUrl(urlStr).mediaHeaders())
        }
        val cleanUa = rawUserAgent.trim()
        val isGenericBrowserUa = cleanUa.contains("Mozilla/", ignoreCase = true) &&
            !cleanUa.contains("SMART-TV", ignoreCase = true)
        if (cleanUa.isNotBlank() && (!urlStr.contains("googlevideo.com", ignoreCase = true) || !isGenericBrowserUa)) {
            out["User-Agent"] = cleanUa
        }
        if (referer.isNotBlank() && !out.containsKey("Referer")) {
            out["Referer"] = referer
        }
        extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) out[k] = v
        }
        if (out["User-Agent"].isNullOrBlank()) {
            out["User-Agent"] = DEFAULT_UA
        }
        return out
    }

    private fun normalizeUserAgentForUrl(urlStr: String, rawUserAgent: String): String {
        val fallback = rawUserAgent.ifBlank { DEFAULT_UA }
        val lower = urlStr.lowercase(Locale.ROOT)
        if (!lower.contains("googlevideo.com")) return fallback
        val matched = BitChordPlayerClient.forStreamUrl(urlStr)
        val isGenericBrowserUa = fallback.contains("Mozilla/", ignoreCase = true) &&
            !fallback.contains("SMART-TV", ignoreCase = true)
        return if (isGenericBrowserUa) matched.userAgent else fallback
    }

    private fun appendQueryRangeParam(urlStr: String, start: Long, end: Long, requestNum: Int): String {
        val sep = if (urlStr.contains('?')) '&' else '?'
        return "$urlStr${sep}range=$start-$end&rn=$requestNum"
    }

    private fun absorbCookieHeader(jar: LinkedHashMap<String, String>, header: String?) {
        header?.split(';')?.forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val k = part.substring(0, eq).trim()
                val v = part.substring(eq + 1).trim()
                if (k.isNotEmpty()) jar[k] = v
            }
        }
    }

    private fun resolveCookiesForUrl(urlStr: String, jar: LinkedHashMap<String, String>): String {
        val webViewCookies = runCatching {
            CookieManager.getInstance().getCookie(urlStr).orEmpty()
        }.getOrDefault("")
        absorbCookieHeader(jar, webViewCookies)
        return jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun applyHeaders(
        conn: HttpURLConnection,
        userAgent: String,
        referer: String,
        cookieHeader: String,
        extraHeaders: Map<String, String>
    ) {
        conn.setRequestProperty("User-Agent", userAgent.ifBlank { DEFAULT_UA })
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty("Connection", "keep-alive")
        if (referer.isNotBlank()) conn.setRequestProperty("Referer", referer)
        if (cookieHeader.isNotBlank()) conn.setRequestProperty("Cookie", cookieHeader)
        extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) conn.setRequestProperty(k, v)
        }
    }

    suspend fun probeRemoteResource(
        urlStr: String,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 5_000,
        readTimeoutMs: Int = 6_000,
        isCancelled: () -> Boolean = { false }
    ): RemoteResourceProbe = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        val ua = userAgent.ifBlank { DEFAULT_UA }
        var currentUrl = urlStr.trim()
        var currentReferer = referer
        var shouldSkipHeadFallback = false
        var lastStatusCode = 0

        if (currentUrl.contains("googlevideo.com", ignoreCase = true)) {
            if (isCancelled()) throw CancellationException("Descarga cancelada")
            val merged = buildYouTubeClientHeaders(currentUrl, ua, currentReferer, extraHeaders)
            val clenHint = currentUrl.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull() ?: -1L
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .header("Range", "bytes=0-1023")
            merged.forEach { (k, v) -> reqBuilder.header(k, v) }
            val ck = resolveCookiesForUrl(currentUrl, jar)
            if (ck.isNotBlank()) reqBuilder.header("Cookie", ck)
            val okProbe = runCatching {
                youtubeStreamClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val code = resp.code
                    lastStatusCode = code
                    val finalU = resp.request.url.toString()
                    val mime = resp.header("Content-Type")?.substringBefore(';')?.trim()
                    val disp = resp.header("Content-Disposition")
                    val cr = resp.header("Content-Range").orEmpty()
                    val lenFromRange = cr.substringAfter('/', "").trim().toLongOrNull() ?: -1L
                    val len = when {
                        lenFromRange > 0L -> lenFromRange
                        clenHint > 0L -> clenHint
                        else -> resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    }
                    RemoteResourceProbe(
                        finalUrl = finalU,
                        contentLength = len,
                        supportsRanges = code == 206 && len > 0L,
                        mimeType = mime,
                        contentDisposition = disp,
                        resolvedCookies = ck,
                        httpStatusCode = code
                    )
                }
            }.getOrNull()
            if (okProbe != null) return@withContext okProbe
        }

        // 1. Probe via single-pass GET Range: bytes=0-0 (avoids HEAD rejections/stalls on CDNs like googlevideo.com)
        var hop = 0
        while (hop < 8) {
            if (isCancelled()) throw CancellationException("Descarga cancelada")
            hop++
            val parsed = URL(currentUrl)
            val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                setRequestProperty("Range", "bytes=0-0")
            }
            try {
                val code = conn.responseCode
                lastStatusCode = code
                conn.headerFields?.forEach { (k, vals) ->
                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                        vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                    }
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentReferer = currentUrl
                    currentUrl = URL(parsed, loc).toString()
                    continue
                }
                val mime = conn.contentType?.substringBefore(';')?.trim()
                val disp = conn.getHeaderField("Content-Disposition")
                if (code == 206) {
                    val contentRange = conn.getHeaderField("Content-Range").orEmpty()
                    val totalFromRange = contentRange.substringAfter('/', "").trim().toLongOrNull() ?: -1L
                    return@withContext RemoteResourceProbe(
                        finalUrl = currentUrl,
                        contentLength = totalFromRange,
                        supportsRanges = totalFromRange > 0L,
                        mimeType = mime,
                        contentDisposition = disp,
                        resolvedCookies = resolveCookiesForUrl(currentUrl, jar),
                        httpStatusCode = code
                    )
                }
                if (code in 200..299) {
                    val len = conn.contentLengthLong
                    val acceptRanges = conn.getHeaderField("Accept-Ranges")?.lowercase(Locale.ROOT).orEmpty()
                    return@withContext RemoteResourceProbe(
                        finalUrl = currentUrl,
                        contentLength = len,
                        supportsRanges = len > 0L && acceptRanges.contains("bytes"),
                        mimeType = mime,
                        contentDisposition = disp,
                        resolvedCookies = resolveCookiesForUrl(currentUrl, jar),
                        httpStatusCode = code
                    )
                }
                if (code in 401..404 || code == 410 || code == 429 || code == 451) {
                    shouldSkipHeadFallback = true
                }
                break
            } finally {
                runCatching { conn.disconnect() }
            }
        }

        // 2. Fallback to HEAD only if Range GET was rejected due to method/range (e.g. HTTP 416/405/400)
        if (!shouldSkipHeadFallback) {
            hop = 0
            currentUrl = urlStr.trim()
            currentReferer = referer
            while (hop < 8) {
                if (isCancelled()) throw CancellationException("Descarga cancelada")
                hop++
                val parsed = URL(currentUrl)
                val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    requestMethod = "HEAD"
                    applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                }
                try {
                    val code = conn.responseCode
                    lastStatusCode = code
                    conn.headerFields?.forEach { (k, vals) ->
                        if (k.equals("Set-Cookie", ignoreCase = true)) {
                            vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                        }
                    }
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: break
                        currentReferer = currentUrl
                        currentUrl = URL(parsed, loc).toString()
                        continue
                    }
                    if (code in 200..299) {
                        val len = conn.contentLengthLong
                        val acceptRanges = conn.getHeaderField("Accept-Ranges")?.lowercase(Locale.ROOT).orEmpty()
                        val mime = conn.contentType?.substringBefore(';')?.trim()
                        val disp = conn.getHeaderField("Content-Disposition")
                        return@withContext RemoteResourceProbe(
                            finalUrl = currentUrl,
                            contentLength = len,
                            supportsRanges = len > 0L && acceptRanges.contains("bytes"),
                            mimeType = mime,
                            contentDisposition = disp,
                            resolvedCookies = resolveCookiesForUrl(currentUrl, jar),
                            httpStatusCode = code
                        )
                    }
                    break
                } finally {
                    runCatching { conn.disconnect() }
                }
            }
        }

        RemoteResourceProbe(
            finalUrl = currentUrl,
            contentLength = -1L,
            supportsRanges = false,
            mimeType = null,
            contentDisposition = null,
            resolvedCookies = resolveCookiesForUrl(currentUrl, jar),
            httpStatusCode = lastStatusCode
        )
    }

    data class RefreshedStreamUrl(
        val url: String,
        val userAgent: String = "",
        val referer: String = "",
        val headers: Map<String, String> = emptyMap(),
        val cookies: String = ""
    )

    suspend fun downloadToFileFast(
        urlStr: String,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        maxParallelSegments: Int = DEFAULT_MAX_PARALLEL_SEGMENTS,
        isCancelled: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        allowResumeFromPart: Boolean = false,
        validateMediaPayload: Boolean = false,
        onRefreshStreamUrl: (suspend (failedUrl: String, byteOffset: Long, failedCode: Int) -> RefreshedStreamUrl?)? = null,
        onProgress: (DownloadProgressSnapshot) -> Unit = {}
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
        val ua = normalizeUserAgentForUrl(urlStr, userAgent)
        if (isCancelled()) throw CancellationException("Descarga cancelada")
        val probe = runCatching {
            probeRemoteResource(
                urlStr = urlStr,
                initialCookies = initialCookies,
                userAgent = ua,
                referer = referer,
                extraHeaders = extraHeaders,
                isCancelled = isCancelled
            )
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()

        if (validateMediaPayload && isRejectedNonMediaMime(probe?.mimeType)) {
            throw IOException(
                "El enlace devolvió contenido no multimedia (${probe?.mimeType ?: "desconocido"}) en lugar del archivo de vídeo."
            )
        }
        if (probe != null && (probe.httpStatusCode == 401 || probe.httpStatusCode == 404 || probe.httpStatusCode == 410)) {
            throw PermanentHttpStatusException(
                probe.httpStatusCode,
                "El servidor respondió HTTP ${probe.httpStatusCode} al comprobar el vídeo."
            )
        }

        val targetUrl = probe?.finalUrl?.ifBlank { urlStr.trim() } ?: urlStr.trim()
        val effectiveUa = normalizeUserAgentForUrl(targetUrl, ua)
        val effectiveCookies = probe?.resolvedCookies?.ifBlank { initialCookies } ?: initialCookies
        val totalBytes = probe?.contentLength ?: -1L
        val isYtCdn = isYouTubeCdnUrl(targetUrl)
        val singlePartFile = File(destFile.parentFile ?: File("."), "${destFile.name}.kuro.part")
        val multiMetaFile = File(destFile.parentFile ?: File("."), "${destFile.name}.kuro.part.meta")
        val hasResumableSinglePart = allowResumeFromPart &&
            singlePartFile.exists() &&
            singlePartFile.length() > 0L &&
            !multiMetaFile.exists()

        // YouTube CDN (googlevideo.com): NEW TurboChunkMeshEngine first (1 MB micro-chunks +
        // .kuro.cmap bitmap + proactive mirror pre-warming + hedged tail racing + adaptive 2..4 workers).
        // Cleanly falls back to downloadYoutubeCdnStreamToFile only if no .kuro.cmap mesh state exists.
        val meshCmapFile = TurboChunkMeshEngine.bitmapFileFor(destFile)
        if (isYtCdn && targetUrl.contains("googlevideo.com", ignoreCase = true)) {
            val ytClenHint = totalBytes.takeIf { it > 0L }
                ?: targetUrl.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
                ?: -1L
            val hasResumableMesh = allowResumeFromPart && meshCmapFile.exists() && singlePartFile.exists()
            if ((hasResumableMesh || (!hasResumableSinglePart && ytClenHint >= 4L * 1024L * 1024L)) && ytClenHint > 0L) {
                val ytMeshResult = runCatching {
                    TurboChunkMeshEngine.downloadSeekableMesh(
                        urlStr = targetUrl,
                        totalBytes = ytClenHint,
                        destFile = destFile,
                        initialCookies = effectiveCookies,
                        userAgent = effectiveUa,
                        referer = referer,
                        extraHeaders = extraHeaders,
                        hintMime = probe?.mimeType,
                        hintDisposition = probe?.contentDisposition,
                        isYouTubeCdn = true,
                        isCancelled = isCancelled,
                        isPaused = isPaused,
                        allowResumeFromPart = allowResumeFromPart,
                        validateMediaPayload = validateMediaPayload,
                        onRefreshStreamUrl = onRefreshStreamUrl,
                        onProgress = onProgress
                    )
                }
                val ytOk = ytMeshResult.getOrNull()
                if (ytOk != null) return@withContext ytOk
                val ytErr = ytMeshResult.exceptionOrNull()
                if (ytErr is DownloadPausedException || ytErr is CancellationException) throw ytErr
                if (isOutOfSpaceError(ytErr)) {
                    throw IOException("No hay espacio suficiente en el dispositivo para descargar este vídeo.", ytErr)
                }
                if (allowResumeFromPart && meshCmapFile.exists()) {
                    throw (ytErr ?: IOException("No se pudo completar la malla de descarga de YouTube."))
                }
            }
            return@withContext downloadYoutubeCdnStreamToFile(
                urlStr = targetUrl,
                destFile = destFile,
                initialCookies = effectiveCookies,
                userAgent = effectiveUa,
                referer = referer,
                extraHeaders = extraHeaders,
                hintTotalBytes = totalBytes,
                hintMime = probe?.mimeType,
                hintDisposition = probe?.contentDisposition,
                isCancelled = isCancelled,
                isPaused = isPaused,
                allowResumeFromPart = allowResumeFromPart,
                validateMediaPayload = validateMediaPayload,
                onRefreshStreamUrl = onRefreshStreamUrl,
                onProgress = onProgress
            )
        }
        if (isYtCdn) {
            return@withContext downloadSingleStreamToFile(
                urlStr = targetUrl,
                destFile = destFile,
                initialCookies = effectiveCookies,
                userAgent = effectiveUa,
                referer = referer,
                extraHeaders = extraHeaders,
                isCancelled = isCancelled,
                isPaused = isPaused,
                allowResumeFromPart = allowResumeFromPart,
                validateMediaPayload = validateMediaPayload,
                onProgress = onProgress
            )
        }

        val hasResumableMultiPart = allowResumeFromPart &&
            singlePartFile.exists() &&
            singlePartFile.length() > 0L &&
            multiMetaFile.exists()
        val hasResumableDirectMesh = allowResumeFromPart &&
            singlePartFile.exists() &&
            singlePartFile.length() > 0L &&
            meshCmapFile.exists()

        // Direct seekable files >= 8 MB: try NEW TurboChunkMeshEngine first (work-stealing +
        // .kuro.cmap bitmap + hedged tail racing + AIMD 8..32 HTTP/2 workers).
        if ((hasResumableDirectMesh || (!hasResumableSinglePart && !hasResumableMultiPart)) &&
            probe != null &&
            probe.supportsRanges &&
            totalBytes >= 8L * 1024L * 1024L &&
            maxParallelSegments > 1
        ) {
            val meshResult = runCatching {
                TurboChunkMeshEngine.downloadSeekableMesh(
                    urlStr = targetUrl,
                    totalBytes = totalBytes,
                    destFile = destFile,
                    initialCookies = effectiveCookies,
                    userAgent = effectiveUa,
                    referer = referer,
                    extraHeaders = extraHeaders,
                    hintMime = probe.mimeType,
                    hintDisposition = probe.contentDisposition,
                    isYouTubeCdn = false,
                    maxWorkersOverride = maxParallelSegments.coerceIn(4, 32),
                    isCancelled = isCancelled,
                    isPaused = isPaused,
                    allowResumeFromPart = allowResumeFromPart,
                    validateMediaPayload = validateMediaPayload,
                    onRefreshStreamUrl = onRefreshStreamUrl,
                    onProgress = onProgress
                )
            }
            val meshOk = meshResult.getOrNull()
            if (meshOk != null) return@withContext meshOk
            val meshErr = meshResult.exceptionOrNull()
            if (meshErr is DownloadPausedException || meshErr is CancellationException) throw meshErr
            if (isOutOfSpaceError(meshErr)) {
                throw IOException("No hay espacio suficiente en el dispositivo para descargar este vídeo.", meshErr)
            }
            if (allowResumeFromPart && meshCmapFile.exists()) {
                throw (meshErr ?: IOException("No se pudo completar la malla de fragmentos."))
            }
        }

        if ((!hasResumableSinglePart || hasResumableMultiPart) &&
            probe != null &&
            probe.supportsRanges &&
            totalBytes >= MULTI_STREAM_MIN_BYTES &&
            maxParallelSegments > 1
        ) {
            val baseSegmentCount = when {
                totalBytes >= 16L * 1024L * 1024L -> maxParallelSegments.coerceIn(4, 32)
                totalBytes >= 4L * 1024L * 1024L -> maxParallelSegments.coerceIn(4, 24)
                else -> maxParallelSegments.coerceIn(2, 12)
            }
            val maxMultiAttempts = if (totalBytes >= 64L * 1024L * 1024L) 3 else 2
            var lastMultiErr: Throwable? = null
            for (multiAttempt in 1..maxMultiAttempts) {
                val segCountForAttempt = if (multiAttempt == 1) {
                    baseSegmentCount
                } else {
                    (baseSegmentCount / multiAttempt).coerceAtLeast(2)
                }
                val multiResult = runCatching {
                    downloadSegmentedRangesToFile(
                        urlStr = targetUrl,
                        totalBytes = totalBytes,
                        segmentCount = segCountForAttempt,
                        destFile = destFile,
                        cookies = effectiveCookies,
                        userAgent = effectiveUa,
                        referer = referer,
                        extraHeaders = extraHeaders,
                        hintMime = probe.mimeType,
                        hintDisposition = probe.contentDisposition,
                        isCancelled = isCancelled,
                        isPaused = isPaused,
                        allowResumeFromPart = allowResumeFromPart,
                        validateMediaPayload = validateMediaPayload,
                        onProgress = onProgress
                    )
                }
                val ok = multiResult.getOrNull()
                if (ok != null) return@withContext ok
                val err = multiResult.exceptionOrNull()
                lastMultiErr = err
                if (err is DownloadPausedException || err is CancellationException) throw err
                if (isOutOfSpaceError(err)) {
                    throw IOException("No hay espacio suficiente en el dispositivo para descargar este vídeo.", err)
                }
                if (err is PermanentHttpStatusException &&
                    err.statusCode in setOf(401, 403, 404, 410, 416)
                ) {
                    break
                }
                if (multiAttempt < maxMultiAttempts && !isCancelled() && !isPaused()) {
                    delay(450L * multiAttempt)
                }
            }
            // Never append sequentially to a pre-allocated sparse multi-part file.
            if (allowResumeFromPart && multiMetaFile.exists()) {
                throw (lastMultiErr ?: IOException("No se pudo completar la descarga segmentada."))
            }
        }

        downloadSingleStreamToFile(
            urlStr = targetUrl,
            destFile = destFile,
            initialCookies = effectiveCookies,
            userAgent = effectiveUa,
            referer = referer,
            extraHeaders = extraHeaders,
            isCancelled = isCancelled,
            isPaused = isPaused,
            allowResumeFromPart = allowResumeFromPart,
            validateMediaPayload = validateMediaPayload,
            onProgress = onProgress
        )
    }

    private suspend fun downloadYouTubeChunkedSequential(
        urlStr: String,
        totalBytes: Long,
        destFile: File,
        initialCookies: String,
        userAgent: String,
        referer: String,
        extraHeaders: Map<String, String>,
        hintMime: String?,
        hintDisposition: String?,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean,
        allowResumeFromPart: Boolean,
        validateMediaPayload: Boolean,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val tmp = if (allowResumeFromPart) {
            File(destFile.parentFile, "${destFile.name}.kuro.part")
        } else {
            File(destFile.parentFile, "${destFile.name}.yt.${System.nanoTime()}.part")
        }
        var bytesWritten = if (allowResumeFromPart && tmp.exists()) tmp.length().coerceIn(0L, totalBytes) else 0L
        val activeSockets = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val lastActivityMono = AtomicLong(monoMs())
        val firstPayloadRead = AtomicBoolean(bytesWritten > 0L)
        val stalledTimedOut = AtomicBoolean(false)
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        val ua = normalizeUserAgentForUrl(urlStr, userAgent)

        fun abortActiveSockets() {
            activeSockets.toList().forEach { c -> runCatching { c.disconnect() } }
        }

        var lastTickMono = monoMs()
        var lastTickBytes = bytesWritten
        var smoothedSpeed = 0L
        var peakSpeed = 0L
        var resolvedMime = hintMime
        var resolvedDisp = hintDisposition

        onProgress(
            DownloadProgressSnapshot(
                downloadedBytes = bytesWritten,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                activeConnections = 1
            )
        )

        coroutineScope {
            val lastChunkProgressBytes = AtomicLong(bytesWritten)
            val lastChunkProgressMono = AtomicLong(monoMs())
            val watchdog = launch(Dispatchers.IO) {
                while (true) {
                    delay(400L)
                    if (isPaused() || isCancelled()) {
                        abortActiveSockets()
                        break
                    }
                    val now = monoMs()
                    val idleMs = now - lastActivityMono.get()
                    val sinceRealAdvanceMs = now - lastChunkProgressMono.get()
                    val stalled = (!firstPayloadRead.get() && idleMs > 7_500L) ||
                        (firstPayloadRead.get() && idleMs > 10_000L) ||
                        (firstPayloadRead.get() && sinceRealAdvanceMs > 16_000L)
                    if (stalled) {
                        stalledTimedOut.set(true)
                        abortActiveSockets()
                        break
                    }
                }
            }
            try {
                BufferedOutputStream(FileOutputStream(tmp, bytesWritten > 0L), COPY_BUFFER_BYTES).use { out ->
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var emittedFirstRead = false
                    var requestCounter = 0
                    var activeBaseUrl = urlStr
                    while (bytesWritten < totalBytes) {
                        if (isPaused()) {
                            out.flush()
                            throw DownloadPausedException(bytesWritten)
                        }
                        if (isCancelled()) throw CancellationException("Descarga cancelada")
                        val chunkStart = bytesWritten
                        val chunkEnd = minOf(totalBytes - 1L, chunkStart + YOUTUBE_CHUNK_BYTES - 1L)
                        val expectedChunk = (chunkEnd - chunkStart) + 1L
                        var chunkCompletedBytes = 0L
                        var chunkError: Throwable? = null

                        // Try query &range= first, then retry with HTTP Range header on a fresh socket
                        for (chunkAttempt in 0..2) {
                            if (isPaused()) {
                                out.flush()
                                throw DownloadPausedException(bytesWritten)
                            }
                            if (isCancelled()) throw CancellationException("Descarga cancelada")
                            requestCounter++
                            val useHeaderRange = chunkAttempt == 1
                            val reqStart = chunkStart + chunkCompletedBytes
                            if (reqStart > chunkEnd) break
                            val remainingExpected = (chunkEnd - reqStart) + 1L
                            val initialChunkUrl = if (useHeaderRange) {
                                activeBaseUrl
                            } else {
                                appendQueryRangeParam(activeBaseUrl, reqStart, chunkEnd, requestCounter)
                            }

                            var curUrl = initialChunkUrl
                            var curRef = referer
                            var conn: HttpURLConnection? = null
                            try {
                                var hop = 0
                                while (hop < 6) {
                                    hop++
                                    val parsed = URL(curUrl)
                                    val cookieHeader = resolveCookiesForUrl(curUrl, jar)
                                    val candidate = (parsed.openConnection() as HttpURLConnection).apply {
                                        instanceFollowRedirects = false
                                        connectTimeout = 8_000
                                        readTimeout = 10_000
                                        requestMethod = "GET"
                                        applyHeaders(this, ua, curRef, cookieHeader, extraHeaders)
                                        // Fresh TCP connection per chunk prevents Google CDN keep-alive stalls at ~9 MB
                                        setRequestProperty("Connection", "close")
                                        if (useHeaderRange) {
                                            setRequestProperty("Range", "bytes=$reqStart-$chunkEnd")
                                        }
                                    }
                                    activeSockets.add(candidate)
                                    val code = try {
                                        candidate.responseCode
                                    } catch (e: Throwable) {
                                        activeSockets.remove(candidate)
                                        runCatching { candidate.disconnect() }
                                        throw e
                                    }
                                    if (code in 300..399) {
                                        val loc = candidate.getHeaderField("Location")
                                        activeSockets.remove(candidate)
                                        runCatching { candidate.disconnect() }
                                        if (loc.isNullOrBlank()) throw IOException("Redirección sin destino (HTTP $code).")
                                        curRef = curUrl
                                        curUrl = URL(parsed, loc).toString()
                                        // Preserve resolved non-range CDN host for subsequent chunks
                                        if (useHeaderRange && !curUrl.contains("range=", ignoreCase = true)) {
                                            activeBaseUrl = curUrl
                                        }
                                        continue
                                    }
                                    conn = candidate
                                    break
                                }
                                val activeConn = conn ?: throw IOException("Demasiadas redirecciones en bloque de vídeo.")
                                val code = activeConn.responseCode
                                if (code == 401 || code == 403 || code == 404 || code == 410 || code == 429) {
                                    throw PermanentHttpStatusException(code, "YouTube rechazó la descarga (HTTP $code).")
                                }
                                if (code !in 200..299) {
                                    throw IOException("El servidor de vídeo respondió HTTP $code.")
                                }
                                // Guard against servers returning full 200 from byte 0 on mid-file Range header request
                                if (useHeaderRange && reqStart > 0L && code == 200) {
                                    throw IOException("El servidor ignoró el rango parcial (HTTP 200).")
                                }
                                if (resolvedMime.isNullOrBlank()) {
                                    resolvedMime = activeConn.contentType?.substringBefore(';')?.trim()
                                }
                                if (resolvedDisp.isNullOrBlank()) {
                                    resolvedDisp = activeConn.getHeaderField("Content-Disposition")
                                }
                                if (validateMediaPayload && isRejectedNonMediaMime(resolvedMime)) {
                                    throw PermanentHttpStatusException(code, "Respuesta no multimedia ($resolvedMime).")
                                }

                                var readInAttempt = 0L
                                BufferedInputStream(activeConn.inputStream, STREAM_BUFFER_BYTES).use { inp ->
                                    while (readInAttempt < remainingExpected) {
                                        if (isPaused()) {
                                            out.flush()
                                            throw DownloadPausedException(bytesWritten)
                                        }
                                        if (isCancelled()) throw CancellationException("Descarga cancelada")
                                        val toRead = minOf(buf.size.toLong(), remainingExpected - readInAttempt).toInt()
                                        val n = inp.read(buf, 0, toRead)
                                        if (n <= 0) break
                                        firstPayloadRead.set(true)
                                        lastActivityMono.set(monoMs())
                                        out.write(buf, 0, n)
                                        readInAttempt += n
                                        chunkCompletedBytes += n
                                        bytesWritten += n
                                        if (bytesWritten - lastChunkProgressBytes.get() >= 64L * 1024L) {
                                            lastChunkProgressBytes.set(bytesWritten)
                                            lastChunkProgressMono.set(monoMs())
                                        }
                                        val now = monoMs()
                                        val dt = now - lastTickMono
                                        if (!emittedFirstRead || dt >= 160L) {
                                            emittedFirstRead = true
                                            val delta = (bytesWritten - lastTickBytes).coerceAtLeast(0L)
                                            val inst = (delta * 1000L) / dt.coerceAtLeast(1L)
                                            smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 3L + inst * 7L) / 10L)
                                            if (smoothedSpeed > peakSpeed) peakSpeed = smoothedSpeed
                                            lastTickMono = now
                                            lastTickBytes = bytesWritten
                                            onProgress(
                                                DownloadProgressSnapshot(
                                                    downloadedBytes = bytesWritten.coerceAtMost(totalBytes),
                                                    totalBytes = totalBytes,
                                                    speedBytesPerSec = smoothedSpeed,
                                                    activeConnections = 1
                                                )
                                            )
                                        }
                                    }
                                }
                                chunkError = null
                                if (chunkCompletedBytes >= expectedChunk) break
                                if (readInAttempt <= 0L) {
                                    throw IOException("YouTube envió 0 bytes en el bloque actual.")
                                }
                            } catch (p: DownloadPausedException) {
                                throw p
                            } catch (c: CancellationException) {
                                throw c
                            } catch (perm: PermanentHttpStatusException) {
                                throw perm
                            } catch (t: Throwable) {
                                chunkError = t
                                if (stalledTimedOut.get()) {
                                    // Reset stall flag only if we still have a fallback attempt; escalate fast on final attempt
                                    if (chunkAttempt < 2) stalledTimedOut.set(false)
                                }
                                delay(250L)
                            } finally {
                                if (conn != null) {
                                    activeSockets.remove(conn)
                                    runCatching { conn.disconnect() }
                                }
                            }
                        }

                        if (chunkCompletedBytes < expectedChunk) {
                            val cause = chunkError ?: IOException("YouTube detuvo el envío tras ${bytesWritten / (1024L * 1024L)} MB.")
                            // If bytes were already received and chunking broke mid-file, escalate immediately to yt-dlp
                            if (bytesWritten > 0L) {
                                throw PermanentHttpStatusException(403, cause.message ?: "YouTube cortó la descarga a mitad del archivo.")
                            }
                            throw cause
                        }
                    }
                    out.flush()
                }
                if (stalledTimedOut.get()) {
                    throw PermanentHttpStatusException(408, "YouTube dejó de enviar datos.")
                }
                if (!tmp.exists() || tmp.length() <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado está vacío (0 bytes).")
                }
                if (validateMediaPayload && !isLikelyValidMediaFile(tmp, resolvedMime)) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado no corresponde a un vídeo válido.")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }
                onProgress(
                    DownloadProgressSnapshot(
                        downloadedBytes = destFile.length(),
                        totalBytes = destFile.length(),
                        speedBytesPerSec = smoothedSpeed,
                        activeConnections = 1
                    )
                )
                val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(
                    DeviceDownloadExporter.extractFilenameFromDisposition(resolvedDisp) ?: destFile.name,
                    resolvedMime,
                    destFile
                )
                FastDownloadResult(
                    file = destFile,
                    filename = finalName,
                    mimeType = resolvedMime,
                    byteCount = destFile.length(),
                    usedMultiStream = false,
                    peakSpeedBytesPerSec = peakSpeed
                )
            } catch (p: DownloadPausedException) {
                throw p
            } catch (t: Throwable) {
                if (!allowResumeFromPart || t !is CancellationException) {
                    runCatching { tmp.delete() }
                }
                if (stalledTimedOut.get() && t !is PermanentHttpStatusException) {
                    throw PermanentHttpStatusException(408, "YouTube dejó de enviar datos.")
                }
                throw t
            } finally {
                watchdog.cancel()
                abortActiveSockets()
            }
        }
    }

    private suspend fun downloadSegmentedRangesToFile(
        urlStr: String,
        totalBytes: Long,
        segmentCount: Int,
        destFile: File,
        cookies: String,
        userAgent: String,
        referer: String,
        extraHeaders: Map<String, String>,
        hintMime: String?,
        hintDisposition: String?,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean,
        allowResumeFromPart: Boolean,
        validateMediaPayload: Boolean,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val tmpPart = if (allowResumeFromPart) {
            File(destFile.parentFile, "${destFile.name}.kuro.part")
        } else {
            File(destFile.parentFile, "${destFile.name}.multi.${System.nanoTime()}.part")
        }
        val metaFile = File(destFile.parentFile, "${destFile.name}.kuro.part.meta")

        var initialDoneBytes = 0L
        val isLargeFile = totalBytes >= 64L * 1024L * 1024L
        val activeRanges: List<LongRange> = run {
            val savedLines = if (allowResumeFromPart && tmpPart.exists() && tmpPart.length() == totalBytes && metaFile.exists()) {
                runCatching { metaFile.readLines() }.getOrNull()
            } else null

            if (savedLines != null && savedLines.firstOrNull()?.toLongOrNull() == totalBytes) {
                val parsed = savedLines.drop(1).mapNotNull { line ->
                    val parts = line.split(',')
                    if (parts.size == 2) {
                        val s = parts[0].toLongOrNull()
                        val e = parts[1].toLongOrNull()
                        if (s != null && e != null) s to e else null
                    } else null
                }
                if (parsed.isNotEmpty()) {
                    val remainingTotal = parsed.sumOf { (s, e) -> if (s <= e) (e - s + 1L) else 0L }
                    initialDoneBytes = (totalBytes - remainingTotal).coerceAtLeast(0L)
                    parsed.filter { it.first <= it.second }.map { it.first..it.second }
                } else if (isLargeFile) {
                    computeLargeFileChunkRanges(totalBytes)
                } else {
                    computeChunkRanges(totalBytes, segmentCount)
                }
            } else if (isLargeFile) {
                computeLargeFileChunkRanges(totalBytes)
            } else {
                computeChunkRanges(totalBytes, segmentCount)
            }
        }
        if (activeRanges.isEmpty() && initialDoneBytes < totalBytes) error("Segmentación no aplicable")
        if (activeRanges.size <= 1 && initialDoneBytes == 0L) error("Segmentación no aplicable")

        val workerCount = segmentCount.coerceIn(2, 32).coerceAtMost(activeRanges.size)
        val downloadedCounter = AtomicLong(initialDoneBytes)
        val lastProgressMono = AtomicLong(monoMs())
        val rangeCursor = Array(activeRanges.size) { idx -> AtomicLong(activeRanges[idx].first) }
        val activeConnections = AtomicInteger(0)
        val peakSpeed = AtomicLong(0L)
        val speedLock = Any()
        var lastTickMono = monoMs()
        var lastTickBytes = initialDoneBytes
        var smoothedSpeed = 0L

        fun saveResumeMeta() {
            if (!allowResumeFromPart) return
            runCatching {
                val sb = StringBuilder().append(totalBytes).append('\n')
                activeRanges.forEachIndexed { idx, r ->
                    sb.append(rangeCursor[idx].get()).append(',').append(r.last).append('\n')
                }
                metaFile.writeText(sb.toString())
            }
        }

        fun emitSpeedProgress(force: Boolean = false) {
            val now = monoMs()
            val done = downloadedCounter.get()
            synchronized(speedLock) {
                val dt = now - lastTickMono
                if (force || dt >= 160L) {
                    val deltaBytes = (done - lastTickBytes).coerceAtLeast(0L)
                    val instantSpeed = if (dt > 0L) (deltaBytes * 1000L) / dt else 0L
                    smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed else ((smoothedSpeed * 3L + instantSpeed * 7L) / 10L)
                    if (smoothedSpeed > peakSpeed.get()) peakSpeed.set(smoothedSpeed)
                    lastTickMono = now
                    lastTickBytes = done
                    onProgress(
                        DownloadProgressSnapshot(
                            downloadedBytes = done.coerceAtMost(totalBytes),
                            totalBytes = totalBytes,
                            speedBytesPerSec = smoothedSpeed,
                            activeConnections = activeConnections.get().coerceAtLeast(1)
                        )
                    )
                }
            }
        }

        onProgress(
            DownloadProgressSnapshot(
                downloadedBytes = initialDoneBytes.coerceAtMost(totalBytes),
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                activeConnections = activeRanges.size.coerceAtLeast(1)
            )
        )

        val activeSockets = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        fun abortActiveSockets() {
            activeSockets.toList().forEach { c -> runCatching { c.disconnect() } }
        }

        try {
            val parentUsable = destFile.parentFile?.usableSpace ?: Long.MAX_VALUE
            val existingLen = if (tmpPart.exists()) tmpPart.length() else 0L
            val neededExtra = (totalBytes - existingLen).coerceAtLeast(0L)
            if (parentUsable in 1L until (neededExtra + 16L * 1024L * 1024L)) {
                throw IOException("No hay espacio suficiente en el dispositivo para este vídeo.")
            }
            val metaLock = Any()
            val lastMetaSaveMono = AtomicLong(monoMs())
            fun saveResumeMetaThrottled(force: Boolean = false) {
                if (!allowResumeFromPart || !isLargeFile) return
                val now = monoMs()
                if (!force && now - lastMetaSaveMono.get() < 2_500L) return
                synchronized(metaLock) {
                    if (!force && now - lastMetaSaveMono.get() < 2_500L) return
                    lastMetaSaveMono.set(now)
                    saveResumeMeta()
                }
            }

            RandomAccessFile(tmpPart, "rw").use { raf ->
                if (raf.length() != totalBytes) {
                    runCatching { raf.setLength(totalBytes) }.onFailure { err ->
                        if (isOutOfSpaceError(err)) {
                            throw IOException("No hay espacio suficiente en el dispositivo para este vídeo.", err)
                        }
                    }
                }
                val channel: FileChannel = raf.channel
                val zeroProgressTimeoutMs = if (isLargeFile) 12_000L else 9_000L
                val midIdleTimeoutMs = if (isLargeFile) 35_000L else 18_000L
                val segmentReadTimeoutMs = if (isLargeFile) 30_000 else 14_000
                val maxZeroProgressAttempts = if (isLargeFile) 6 else 2

                val workChannel = Channel<Int>(activeRanges.size)
                for (rIdx in activeRanges.indices) {
                    workChannel.trySend(rIdx)
                }
                workChannel.close()

                coroutineScope {
                    val watchdog = launch(Dispatchers.IO) {
                        while (true) {
                            delay(500L)
                            if (isPaused() || isCancelled()) {
                                abortActiveSockets()
                                break
                            }
                            val idleMs = monoMs() - lastProgressMono.get()
                            val madeZeroBytes = downloadedCounter.get() == initialDoneBytes
                            if ((madeZeroBytes && idleMs > zeroProgressTimeoutMs) || idleMs > midIdleTimeoutMs) {
                                abortActiveSockets()
                                throw IOException("La conexión paralela no recibe datos; cambiando de método.")
                            }
                        }
                    }
                    try {
                        repeat(workerCount) {
                            launch(Dispatchers.IO) {
                                for (rIdx in workChannel) {
                                    val range = activeRanges[rIdx]
                                    var remainingStart = range.first
                                    val rangeEnd = range.last
                                    var attempt = 0
                                    while (remainingStart <= rangeEnd) {
                                        if (isPaused()) {
                                            saveResumeMeta()
                                            throw DownloadPausedException(downloadedCounter.get())
                                        }
                                        if (isCancelled()) throw CancellationException("Descarga cancelada")
                                        attempt++
                                        var writtenInAttempt = 0L
                                        activeConnections.incrementAndGet()
                                        var conn: HttpURLConnection? = null
                                        try {
                                            var reqUrl = urlStr
                                            var reqRef = referer
                                            val jar = LinkedHashMap<String, String>()
                                            absorbCookieHeader(jar, cookies)
                                            var openedConn: HttpURLConnection? = null
                                            var hop = 0
                                            while (hop < 6) {
                                                if (isPaused()) {
                                                    saveResumeMeta()
                                                    throw DownloadPausedException(downloadedCounter.get())
                                                }
                                                if (isCancelled()) throw CancellationException("Descarga cancelada")
                                                hop++
                                                val parsed = URL(reqUrl)
                                                val cookieHeader = resolveCookiesForUrl(reqUrl, jar)
                                                val candidateConn = (parsed.openConnection() as HttpURLConnection).apply {
                                                    instanceFollowRedirects = false
                                                    connectTimeout = if (isLargeFile) 12_000 else 8_000
                                                    readTimeout = segmentReadTimeoutMs
                                                    requestMethod = "GET"
                                                    applyHeaders(this, userAgent, reqRef, cookieHeader, extraHeaders)
                                                    setRequestProperty("Range", "bytes=$remainingStart-$rangeEnd")
                                                }
                                                activeSockets.add(candidateConn)
                                                val code = candidateConn.responseCode
                                                candidateConn.headerFields?.forEach { (k, vals) ->
                                                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                                                        vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                                                    }
                                                }
                                                if (code in 300..399) {
                                                    val loc = candidateConn.getHeaderField("Location")
                                                    activeSockets.remove(candidateConn)
                                                    runCatching { candidateConn.disconnect() }
                                                    if (loc.isNullOrBlank()) throw IOException("Redirección sin destino (HTTP $code)")
                                                    reqRef = reqUrl
                                                    reqUrl = URL(parsed, loc).toString()
                                                    continue
                                                }
                                                openedConn = candidateConn
                                                break
                                            }
                                            conn = openedConn ?: throw IOException("Demasiadas redirecciones al descargar rango.")
                                            val code = conn.responseCode
                                            if (validateMediaPayload && isRejectedNonMediaMime(conn.contentType)) {
                                                throw PermanentHttpStatusException(code, "El servidor devolvió contenido no multimedia (${conn.contentType}).")
                                            }
                                            if (code == 401 || code == 403 || code == 404 || code == 410 || code == 429) {
                                                throw PermanentHttpStatusException(code, "Enlace temporal rechazado o caducado (HTTP $code)")
                                            }
                                            if (code != 206 && !(code == 200 && remainingStart == 0L && rangeEnd == totalBytes - 1L)) {
                                                throw IOException("Rango rechazado (HTTP $code)")
                                            }
                                            val expectedForSegment = (rangeEnd - remainingStart) + 1L
                                            conn.inputStream.use { bis ->
                                                val buf = ByteArray(STREAM_BUFFER_BYTES)
                                                while (writtenInAttempt < expectedForSegment) {
                                                    if (isPaused()) {
                                                        rangeCursor[rIdx].set(remainingStart + writtenInAttempt)
                                                        saveResumeMeta()
                                                        throw DownloadPausedException(downloadedCounter.get())
                                                    }
                                                    if (isCancelled()) throw CancellationException("Descarga cancelada")
                                                    val toRead = minOf(buf.size.toLong(), expectedForSegment - writtenInAttempt).toInt()
                                                    val n = bis.read(buf, 0, toRead)
                                                    if (n <= 0) break
                                                    val byteBuf = ByteBuffer.wrap(buf, 0, n)
                                                    var writePos = remainingStart + writtenInAttempt
                                                    while (byteBuf.hasRemaining()) {
                                                        val wrote = channel.write(byteBuf, writePos)
                                                        writePos += wrote
                                                    }
                                                    writtenInAttempt += n
                                                    rangeCursor[rIdx].set(remainingStart + writtenInAttempt)
                                                    val nowTotal = downloadedCounter.addAndGet(n.toLong())
                                                    lastProgressMono.set(monoMs())
                                                    emitSpeedProgress(force = (nowTotal == initialDoneBytes + n))
                                                    saveResumeMetaThrottled(force = false)
                                                }
                                            }
                                            remainingStart += writtenInAttempt
                                            rangeCursor[rIdx].set(remainingStart)
                                            if (writtenInAttempt > 0L && isLargeFile) {
                                                attempt = 0
                                            }
                                            if (remainingStart <= rangeEnd) {
                                                throw IOException("Segmento incompleto ($remainingStart/$rangeEnd)")
                                            }
                                            saveResumeMetaThrottled(force = true)
                                        } catch (e: Throwable) {
                                            if (e is DownloadPausedException || isPaused()) {
                                                saveResumeMeta()
                                                throw DownloadPausedException(downloadedCounter.get())
                                            }
                                            if (e is CancellationException || isCancelled()) throw CancellationException("Descarga cancelada")
                                            if (isOutOfSpaceError(e)) {
                                                throw IOException("No hay espacio suficiente en el dispositivo para este vídeo.", e)
                                            }
                                            if (e is PermanentHttpStatusException || attempt >= maxZeroProgressAttempts) {
                                                throw e
                                            }
                                            if (isLargeFile) {
                                                delay((250L * attempt).coerceAtMost(2_000L))
                                            }
                                        } finally {
                                            activeConnections.decrementAndGet()
                                            if (conn != null) {
                                                activeSockets.remove(conn)
                                                runCatching { conn.disconnect() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } finally {
                        watchdog.cancel()
                        abortActiveSockets()
                    }
                }
                channel.force(false)
            }

            if (!tmpPart.exists() || tmpPart.length() < totalBytes) {
                throw IOException("El archivo segmentado quedó incompleto (${tmpPart.length()}/$totalBytes)")
            }
            if (validateMediaPayload && !isLikelyValidMediaFile(tmpPart, hintMime)) {
                throw IOException("El archivo descargado no contiene un stream de vídeo válido (HTML o corrupto).")
            }
            runCatching { metaFile.delete() }
            if (destFile.exists()) destFile.delete()
            if (!tmpPart.renameTo(destFile)) {
                tmpPart.copyTo(destFile, overwrite = true)
                tmpPart.delete()
            }
            emitSpeedProgress(force = true)

            val urlTail = runCatching {
                URLDecoder.decode(URL(urlStr).path.substringAfterLast('/'), "UTF-8").substringBefore('?')
            }.getOrDefault("")
            val rawName = DeviceDownloadExporter.extractFilenameFromDisposition(hintDisposition)
                ?: urlTail.takeIf { it.isNotBlank() }
                ?: "descarga_kuro"
            val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(rawName, hintMime, destFile)

            FastDownloadResult(
                file = destFile,
                filename = finalName,
                mimeType = hintMime,
                byteCount = destFile.length(),
                usedMultiStream = true,
                peakSpeedBytesPerSec = peakSpeed.get()
            )
        } catch (p: DownloadPausedException) {
            saveResumeMeta()
            throw p
        } catch (t: Throwable) {
            val unrecoverable = t is CancellationException ||
                isCancelled() ||
                isOutOfSpaceError(t) ||
                (t is PermanentHttpStatusException && t.statusCode in setOf(401, 403, 404, 410, 416)) ||
                (t.message?.contains("no contiene un stream de vídeo válido", ignoreCase = true) == true)
            if (allowResumeFromPart && !unrecoverable) {
                saveResumeMeta()
            } else {
                runCatching { tmpPart.delete() }
                runCatching { metaFile.delete() }
            }
            throw t
        }
    }

    private suspend fun downloadSingleStreamToFile(
        urlStr: String,
        destFile: File,
        initialCookies: String,
        userAgent: String,
        referer: String,
        extraHeaders: Map<String, String>,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean = { false },
        allowResumeFromPart: Boolean = false,
        validateMediaPayload: Boolean = false,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        var currentUrl = urlStr.trim()
        var currentReferer = referer
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        val ua = userAgent.ifBlank { DEFAULT_UA }
        destFile.parentFile?.mkdirs()
        val tmp = if (allowResumeFromPart) {
            File(destFile.parentFile, "${destFile.name}.kuro.part")
        } else {
            File(destFile.parentFile, "${destFile.name}.${System.nanoTime()}.part")
        }
        var bytesWritten = if (allowResumeFromPart && tmp.exists()) tmp.length() else 0L
        var expectedTotalLen = -1L
        var resolvedMime: String? = null
        var resolvedDisposition: String? = null
        var resolvedParsedUrl: URL? = null
        var lastTickMono = monoMs()
        var lastTickBytes = bytesWritten
        var smoothedSpeed = 0L
        var peakSpeed = 0L
        var emittedFirstRead = false
        var resumeAttemptsWithoutGain = 0
        var totalResumeRounds = 0

        val activeSockets = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val lastActivityMono = AtomicLong(monoMs())
        val firstPayloadRead = AtomicBoolean(bytesWritten > 0L)
        val stalledTimedOut = AtomicBoolean(false)

        fun abortActiveSockets() {
            activeSockets.toList().forEach { c -> runCatching { c.disconnect() } }
        }

        val isYtStream = isYouTubeCdnUrl(currentUrl)
        val firstByteTimeoutMs = if (isYtStream) 8_500L else 14_000L
        coroutineScope {
            val watchdog = launch(Dispatchers.IO) {
                while (true) {
                    delay(450L)
                    if (isPaused() || isCancelled()) {
                        abortActiveSockets()
                        break
                    }
                    val idleMs = monoMs() - lastActivityMono.get()
                    val midIdleLimit = when {
                        isYtStream -> 22_000L
                        expectedTotalLen >= 64L * 1024L * 1024L || bytesWritten >= 64L * 1024L * 1024L -> 35_000L
                        else -> 22_000L
                    }
                    val stalled = (!firstPayloadRead.get() && idleMs > firstByteTimeoutMs) ||
                        (firstPayloadRead.get() && idleMs > midIdleLimit)
                    if (stalled) {
                        stalledTimedOut.set(true)
                        abortActiveSockets()
                        break
                    }
                }
            }
            try {
                var hop = 0
                while (hop < 10 && totalResumeRounds <= 64) {
                    if (isPaused()) throw DownloadPausedException(bytesWritten)
                    if (isCancelled()) throw CancellationException("Descarga cancelada")
                    hop++
                    stalledTimedOut.set(false)
                    lastActivityMono.set(monoMs())
                    val requestOffset = bytesWritten
                    val parsedUrl = URL(currentUrl)
                    val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
                    val isLargeSoFar = expectedTotalLen >= 64L * 1024L * 1024L || requestOffset >= 64L * 1024L * 1024L
                    val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = if (isLargeSoFar) 15_000 else 10_000
                        readTimeout = if (isLargeSoFar) 30_000 else 15_000
                        requestMethod = "GET"
                        applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                        if (requestOffset > 0L) {
                            setRequestProperty("Range", "bytes=$requestOffset-")
                        }
                    }
                    activeSockets.add(conn)
                    var bytesReadThisRound = 0L
                    try {
                        val code = conn.responseCode
                        conn.headerFields?.forEach { (k, vals) ->
                            if (k.equals("Set-Cookie", ignoreCase = true)) {
                                vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                            }
                        }
                        if (code in 300..399) {
                            val loc = conn.getHeaderField("Location")
                                ?: throw IOException("Redirección sin destino (HTTP $code)")
                            currentReferer = currentUrl
                            currentUrl = URL(parsedUrl, loc).toString()
                            lastActivityMono.set(monoMs())
                            continue
                        }
                        if (code == 416 && requestOffset > 0L) {
                            if (expectedTotalLen > 0L && requestOffset >= expectedTotalLen) {
                                break
                            }
                            runCatching { tmp.delete() }
                            throw IOException("El rango parcial ya no es válido; reintentando desde el inicio.")
                        }
                        if (code == 401 || code == 403 || code == 404 || code == 410 || code == 429) {
                            throw PermanentHttpStatusException(code, "El servidor respondió HTTP $code al descargar.")
                        }
                        if (code !in 200..299) {
                            throw IOException("El servidor respondió HTTP $code al descargar.")
                        }

                        if (requestOffset > 0L && code == 200 && expectedTotalLen > 0L && requestOffset < expectedTotalLen) {
                            // Server ignored Range mid-file after a drop; don't overwrite a partial large download silently.
                            throw IOException("El servidor reinició la descarga y no permitió reanudar en ${requestOffset / (1024L * 1024L)} MB.")
                        }

                        val contentDisposition = conn.getHeaderField("Content-Disposition")
                        val mime = conn.contentType?.substringBefore(';')?.trim()
                        if (validateMediaPayload && isRejectedNonMediaMime(mime)) {
                            throw IOException("El enlace devolvió contenido no multimedia ($mime) en lugar del vídeo.")
                        }
                        resolvedMime = mime ?: resolvedMime
                        resolvedDisposition = contentDisposition ?: resolvedDisposition
                        resolvedParsedUrl = parsedUrl

                        val isAppending = requestOffset > 0L && code == 206
                        val contentRangeTotal = if (isAppending) {
                            conn.getHeaderField("Content-Range")?.substringAfter('/', "")?.trim()?.toLongOrNull() ?: -1L
                        } else -1L
                        val roundTotalLen = when {
                            contentRangeTotal > 0L -> contentRangeTotal
                            conn.contentLengthLong > 0L -> if (isAppending) requestOffset + conn.contentLengthLong else conn.contentLengthLong
                            else -> -1L
                        }
                        if (roundTotalLen > 0L && (expectedTotalLen <= 0L || roundTotalLen > expectedTotalLen)) {
                            expectedTotalLen = roundTotalLen
                        }

                        if (!isAppending && requestOffset > 0L) {
                            bytesWritten = 0L
                            lastTickBytes = 0L
                        }

                        if (bytesReadThisRound == 0L && totalResumeRounds == 0) {
                            onProgress(
                                DownloadProgressSnapshot(
                                    downloadedBytes = bytesWritten,
                                    totalBytes = expectedTotalLen,
                                    speedBytesPerSec = 0L,
                                    activeConnections = 1
                                )
                            )
                        }

                        val rawIn: InputStream = when (conn.contentEncoding?.lowercase(Locale.ROOT).orEmpty()) {
                            "gzip" -> GZIPInputStream(conn.inputStream)
                            "deflate" -> InflaterInputStream(conn.inputStream)
                            else -> conn.inputStream
                        }

                        BufferedInputStream(rawIn, STREAM_BUFFER_BYTES).use { inp ->
                            BufferedOutputStream(FileOutputStream(tmp, isAppending), COPY_BUFFER_BYTES).use { out ->
                                val buf = ByteArray(STREAM_BUFFER_BYTES)
                                while (true) {
                                    if (isPaused()) {
                                        out.flush()
                                        throw DownloadPausedException(bytesWritten)
                                    }
                                    if (isCancelled()) throw CancellationException("Descarga cancelada")
                                    val n = inp.read(buf)
                                    if (n <= 0) break
                                    firstPayloadRead.set(true)
                                    lastActivityMono.set(monoMs())
                                    out.write(buf, 0, n)
                                    bytesReadThisRound += n
                                    bytesWritten += n
                                    val now = monoMs()
                                    val dt = now - lastTickMono
                                    if (!emittedFirstRead || dt >= 160L) {
                                        emittedFirstRead = true
                                        val delta = (bytesWritten - lastTickBytes).coerceAtLeast(0L)
                                        val inst = (delta * 1000L) / dt.coerceAtLeast(1L)
                                        smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 3L + inst * 7L) / 10L)
                                        if (smoothedSpeed > peakSpeed) peakSpeed = smoothedSpeed
                                        lastTickMono = now
                                        lastTickBytes = bytesWritten
                                        onProgress(
                                            DownloadProgressSnapshot(
                                                downloadedBytes = bytesWritten,
                                                totalBytes = expectedTotalLen,
                                                speedBytesPerSec = smoothedSpeed,
                                                activeConnections = 1
                                            )
                                        )
                                    }
                                }
                                out.flush()
                            }
                        }

                        if (expectedTotalLen <= 0L || bytesWritten >= expectedTotalLen) {
                            break
                        }
                        // Server closed connection early (e.g. ~250 MB cap) while totalLen is known -> resume via Range!
                        if (bytesReadThisRound >= 256L * 1024L) {
                            resumeAttemptsWithoutGain = 0
                        } else {
                            resumeAttemptsWithoutGain++
                        }
                        if (stalledTimedOut.get() && resumeAttemptsWithoutGain >= 4) {
                            throw IOException("La descarga se detuvo sin recibir datos del servidor.")
                        }
                        if (resumeAttemptsWithoutGain >= 6) {
                            throw IOException("El servidor cortó la descarga en ${bytesWritten / (1024L * 1024L)} MB de ${expectedTotalLen / (1024L * 1024L)} MB.")
                        }
                        totalResumeRounds++
                        hop = 0
                        delay((400L * (resumeAttemptsWithoutGain + 1)).coerceAtMost(2_500L))
                    } catch (p: DownloadPausedException) {
                        throw p
                    } catch (c: CancellationException) {
                        throw c
                    } catch (perm: PermanentHttpStatusException) {
                        if (!allowResumeFromPart) runCatching { tmp.delete() }
                        throw perm
                    } catch (t: Throwable) {
                        if (isOutOfSpaceError(t)) {
                            runCatching { tmp.delete() }
                            throw IOException("No hay espacio suficiente en el dispositivo para este vídeo.", t)
                        }
                        val canResumeDrop = bytesWritten > 0L && (expectedTotalLen <= 0L || bytesWritten < expectedTotalLen)
                        if (canResumeDrop && totalResumeRounds < 64 && resumeAttemptsWithoutGain < 6) {
                            if (bytesReadThisRound >= 256L * 1024L) {
                                resumeAttemptsWithoutGain = 0
                            } else {
                                resumeAttemptsWithoutGain++
                            }
                            totalResumeRounds++
                            hop = 0
                            delay((500L * (resumeAttemptsWithoutGain + 1)).coerceAtMost(3_000L))
                            continue
                        }
                        if (!allowResumeFromPart || t !is CancellationException) {
                            runCatching { tmp.delete() }
                        }
                        if (stalledTimedOut.get()) {
                            throw IOException("El servidor dejó de enviar datos.", t)
                        }
                        throw t
                    } finally {
                        activeSockets.remove(conn)
                        runCatching { conn.disconnect() }
                    }
                }

                if (expectedTotalLen > 0L && bytesWritten < expectedTotalLen) {
                    if (!allowResumeFromPart) runCatching { tmp.delete() }
                    throw IOException("El servidor interrumpió la descarga en ${bytesWritten / (1024L * 1024L)} MB de ${expectedTotalLen / (1024L * 1024L)} MB.")
                }
                if (!tmp.exists() || tmp.length() <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado está vacío (0 bytes).")
                }
                if (validateMediaPayload && !isLikelyValidMediaFile(tmp, resolvedMime)) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado no corresponde a un vídeo válido (HTML o dañado).")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }

                onProgress(
                    DownloadProgressSnapshot(
                        downloadedBytes = destFile.length(),
                        totalBytes = destFile.length(),
                        speedBytesPerSec = smoothedSpeed,
                        activeConnections = 1
                    )
                )

                val finalParsed = resolvedParsedUrl ?: URL(currentUrl)
                val urlPathName = runCatching {
                    URLDecoder.decode(finalParsed.path.substringAfterLast('/'), "UTF-8").substringBefore('?')
                }.getOrDefault("")
                val rawName = DeviceDownloadExporter.extractFilenameFromDisposition(resolvedDisposition)
                    ?: urlPathName.takeIf { it.isNotBlank() }
                    ?: "descarga_kuro"
                val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(rawName, resolvedMime, destFile)

                return@coroutineScope FastDownloadResult(
                    file = destFile,
                    filename = finalName,
                    mimeType = resolvedMime,
                    byteCount = destFile.length(),
                    usedMultiStream = false,
                    peakSpeedBytesPerSec = peakSpeed
                )
            } finally {
                watchdog.cancel()
                abortActiveSockets()
            }
        }
    }

    private suspend fun downloadYoutubeCdnStreamToFile(
        urlStr: String,
        destFile: File,
        initialCookies: String,
        userAgent: String,
        referer: String,
        extraHeaders: Map<String, String>,
        hintTotalBytes: Long,
        hintMime: String?,
        hintDisposition: String?,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean,
        allowResumeFromPart: Boolean,
        validateMediaPayload: Boolean,
        onRefreshStreamUrl: (suspend (failedUrl: String, byteOffset: Long, failedCode: Int) -> RefreshedStreamUrl?)? = null,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val tmp = if (allowResumeFromPart) {
            File(destFile.parentFile, "${destFile.name}.kuro.part")
        } else {
            File(destFile.parentFile, "${destFile.name}.ytok.${System.nanoTime()}.part")
        }
        var activeUrl = urlStr.trim()
        var activeUa = userAgent
        var activeReferer = referer
        var activeExtraHeaders = extraHeaders
        val clenFromUrl = activeUrl.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull() ?: -1L
        var expectedTotal = hintTotalBytes.takeIf { it > 0L } ?: clenFromUrl
        var bytesWritten = if (allowResumeFromPart && tmp.exists()) {
            val existing = tmp.length()
            if (expectedTotal > 0L && existing > expectedTotal) {
                runCatching { tmp.delete() }
                0L
            } else {
                existing
            }
        } else {
            runCatching { tmp.delete() }
            0L
        }
        val bytesWrittenRef = AtomicLong(bytesWritten)

        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        var mergedHeaders = buildYouTubeClientHeaders(activeUrl, activeUa, activeReferer, activeExtraHeaders)
        val activeCalls = ConcurrentHashMap.newKeySet<Call>()
        val lastActivityMono = AtomicLong(monoMs())
        val firstPayloadRead = AtomicBoolean(bytesWritten > 0L)
        val stalledTimedOut = AtomicBoolean(false)

        fun abortActiveCalls() {
            activeCalls.toList().forEach { c -> runCatching { c.cancel() } }
        }

        var lastTickMono = monoMs()
        var lastTickBytes = bytesWritten
        var smoothedSpeed = 0L
        var peakSpeed = 0L
        var resolvedMime = hintMime
        var resolvedDisp = hintDisposition
        var ipv4TrialKey: String? = null
        var ipv4TrialTried = false

        onProgress(
            DownloadProgressSnapshot(
                downloadedBytes = bytesWritten,
                totalBytes = expectedTotal,
                speedBytesPerSec = 0L,
                activeConnections = 1
            )
        )

        coroutineScope {
            val watchdog = launch(Dispatchers.IO) {
                while (true) {
                    delay(400L)
                    if (isPaused() || isCancelled()) {
                        abortActiveCalls()
                        break
                    }
                    val idleMs = monoMs() - lastActivityMono.get()
                    val writtenNow = bytesWrittenRef.get()
                    val midIdleLimit = if (expectedTotal >= 64L * 1024L * 1024L || writtenNow >= 64L * 1024L * 1024L) {
                        26_000L
                    } else {
                        14_000L
                    }
                    val stalled = (!firstPayloadRead.get() && idleMs > 10_000L) ||
                        (firstPayloadRead.get() && idleMs > midIdleLimit)
                    if (stalled) {
                        stalledTimedOut.set(true)
                        abortActiveCalls()
                        break
                    }
                }
            }
            try {
                BufferedOutputStream(FileOutputStream(tmp, bytesWritten > 0L), COPY_BUFFER_BYTES).use { out ->
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var emittedFirstRead = false
                    val rawBaseChunk = BitChordPlayerClient.rangeBytesFor(activeUrl)
                        .takeIf { it in (256L * 1024L)..(4L * 1024L * 1024L) }
                        ?: (1024L * 1024L)
                    // Keep large YouTube Range requests at <= 1 MB to stay safer under per-request CDN burst caps.
                    val baseRangeChunk = rawBaseChunk.coerceAtMost(1024L * 1024L)
                    var useQueryRange = false
                    var flippedOn416 = false
                    var consecutiveChunkErrors = 0
                    var requestSeq = 0
                    var lastHttpCode = 403
                    var refreshCount = 0
                    val maxRefreshes = if (expectedTotal >= 64L * 1024L * 1024L) 64 else 24
                    var lastRefreshAtOffset = -1L
                    var sameOffsetRefreshes = 0
                    var maxRequests = if (expectedTotal > 0L) {
                        ((expectedTotal / baseRangeChunk) + 64L).coerceIn(32L, 16_384L).toInt()
                    } else {
                        16_384
                    }

                    fun buildChunkUrl(start: Long, end: Long, seq: Int): String {
                        val parsed = activeUrl.toHttpUrlOrNull() ?: return appendQueryRangeParam(activeUrl, start, end, seq)
                        return parsed.newBuilder()
                            .removeAllQueryParameters("range")
                            .removeAllQueryParameters("rn")
                            .addQueryParameter("range", "$start-$end")
                            .addQueryParameter("rn", seq.toString())
                            .build()
                            .toString()
                    }

                    suspend fun tryRefreshActiveStream(failedCode: Int): Boolean {
                        val refresher = onRefreshStreamUrl ?: return false
                        if (isCancelled() || isPaused() || refreshCount >= maxRefreshes) return false
                        if (bytesWritten == lastRefreshAtOffset) {
                            if (sameOffsetRefreshes >= 8) return false
                            sameOffsetRefreshes++
                        } else {
                            lastRefreshAtOffset = bytesWritten
                            sameOffsetRefreshes = 1
                        }
                        refreshCount++
                        out.flush()
                        val failedNow = activeUrl
                        lastActivityMono.set(monoMs())
                        val refreshed = runCatching {
                            refresher(failedNow, bytesWritten, failedCode)
                        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                        if (refreshed == null || refreshed.url.isBlank()) return false
                        activeUrl = refreshed.url.trim()
                        if (refreshed.userAgent.isNotBlank()) activeUa = refreshed.userAgent
                        activeReferer = refreshed.referer
                        if (refreshed.headers.isNotEmpty()) activeExtraHeaders = refreshed.headers
                        if (refreshed.cookies.isNotBlank()) absorbCookieHeader(jar, refreshed.cookies)
                        mergedHeaders = buildYouTubeClientHeaders(activeUrl, activeUa, activeReferer, activeExtraHeaders)
                        useQueryRange = false
                        flippedOn416 = false
                        consecutiveChunkErrors = 0
                        ipv4TrialTried = false
                        ipv4TrialKey?.let {
                            YouTubeAddressFamily.endTrial(it, played = false)
                            ipv4TrialKey = null
                        }
                        stalledTimedOut.set(false)
                        firstPayloadRead.set(bytesWritten > 0L)
                        lastActivityMono.set(monoMs())
                        lastTickMono = monoMs()
                        lastTickBytes = bytesWritten
                        maxRequests = maxOf(maxRequests, requestSeq + 256)
                        onProgress(
                            DownloadProgressSnapshot(
                                downloadedBytes = bytesWritten,
                                totalBytes = expectedTotal,
                                speedBytesPerSec = 0L,
                                activeConnections = 1
                            )
                        )
                        return true
                    }

                    while (requestSeq < maxRequests) {
                        if (isPaused()) {
                            out.flush()
                            throw DownloadPausedException(bytesWritten)
                        }
                        if (isCancelled()) throw CancellationException("Descarga cancelada")
                        if (expectedTotal > 0L && bytesWritten >= expectedTotal) break

                        requestSeq++
                        stalledTimedOut.set(false)
                        lastActivityMono.set(monoMs())

                        val chunkStart = bytesWritten
                        val chunkEnd = if (expectedTotal > 0L) {
                            minOf(expectedTotal - 1L, chunkStart + baseRangeChunk - 1L)
                        } else {
                            chunkStart + baseRangeChunk - 1L
                        }
                        val targetReqUrl = if (useQueryRange) {
                            buildChunkUrl(chunkStart, chunkEnd, requestSeq)
                        } else {
                            activeUrl
                        }

                        val reqBuilder = Request.Builder().url(targetReqUrl)
                        mergedHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
                        val ck = resolveCookiesForUrl(activeUrl, jar)
                        if (ck.isNotBlank()) reqBuilder.header("Cookie", ck)
                        if (!useQueryRange) {
                            reqBuilder.header("Range", "bytes=$chunkStart-$chunkEnd")
                        }

                        var chunkBytesRead = 0L
                        var sawFull200Stream = false
                        var retryImmediately = false
                        var fatalPerm: PermanentHttpStatusException? = null

                        val call = youtubeStreamClient.newCall(reqBuilder.build())
                        activeCalls.add(call)
                        try {
                            call.execute().use { resp ->
                                val code = resp.code
                                lastHttpCode = code
                                if (code == 416 && bytesWritten > 0L && expectedTotal <= 0L) {
                                    expectedTotal = bytesWritten
                                    return@use
                                }
                                if (code == 416 && bytesWritten > 0L && bytesWritten < expectedTotal) {
                                    if (!flippedOn416) {
                                        flippedOn416 = true
                                        useQueryRange = !useQueryRange
                                        retryImmediately = true
                                        return@use
                                    }
                                    fatalPerm = PermanentHttpStatusException(416, "Rango parcial expirado en YouTube (HTTP 416).")
                                    return@use
                                }
                                if (code == 403 && !ipv4TrialTried && !YouTubeAddressFamily.ipv4Only()) {
                                    ipv4TrialTried = true
                                    ipv4TrialKey = YouTubeAddressFamily.beginTrial()
                                    if (ipv4TrialKey != null) {
                                        retryImmediately = true
                                        return@use
                                    }
                                }
                                if (code == 403 && !useQueryRange && consecutiveChunkErrors < 2) {
                                    useQueryRange = true
                                    consecutiveChunkErrors++
                                    retryImmediately = true
                                    return@use
                                }
                                if (code == 401 || code == 403 || code == 404 || code == 410 || code == 429) {
                                    ipv4TrialKey?.let {
                                        YouTubeAddressFamily.endTrial(it, played = false)
                                        ipv4TrialKey = null
                                    }
                                    fatalPerm = PermanentHttpStatusException(code, "YouTube rechazó la descarga (HTTP $code).")
                                    return@use
                                }
                                if (code !in 200..299) {
                                    throw IOException("YouTube respondió HTTP $code al descargar.")
                                }
                                if (!useQueryRange && chunkStart > 0L && code == 200) {
                                    useQueryRange = true
                                    consecutiveChunkErrors++
                                    retryImmediately = true
                                    return@use
                                }
                                if (chunkStart == 0L && code == 200 && !useQueryRange) {
                                    sawFull200Stream = true
                                }

                                ipv4TrialKey?.let {
                                    YouTubeAddressFamily.endTrial(it, played = true)
                                    ipv4TrialKey = null
                                }

                                if (resolvedMime.isNullOrBlank()) {
                                    resolvedMime = resp.header("Content-Type")?.substringBefore(';')?.trim()
                                }
                                if (resolvedDisp.isNullOrBlank()) {
                                    resolvedDisp = resp.header("Content-Disposition")
                                }
                                if (validateMediaPayload && isRejectedNonMediaMime(resolvedMime)) {
                                    fatalPerm = PermanentHttpStatusException(code, "Respuesta no multimedia ($resolvedMime).")
                                    return@use
                                }
                                val crTotal = resp.header("Content-Range")?.substringAfter('/', "")?.trim()?.toLongOrNull() ?: -1L
                                val contentLen = resp.body?.contentLength() ?: -1L
                                val derivedTotal = when {
                                    crTotal > 0L -> crTotal
                                    sawFull200Stream && contentLen > 0L -> contentLen
                                    else -> expectedTotal
                                }
                                if (derivedTotal > 0L && (expectedTotal <= 0L || derivedTotal > expectedTotal)) {
                                    expectedTotal = derivedTotal
                                    maxRequests = ((expectedTotal / baseRangeChunk) + 64L).coerceIn(32L, 16_384L).toInt()
                                }

                                val bodyStream = resp.body?.byteStream()
                                    ?: throw IOException("YouTube devolvió un cuerpo de vídeo vacío.")
                                BufferedInputStream(bodyStream, STREAM_BUFFER_BYTES).use { inp ->
                                    while (true) {
                                        if (isPaused()) {
                                            out.flush()
                                            throw DownloadPausedException(bytesWritten)
                                        }
                                        if (isCancelled()) throw CancellationException("Descarga cancelada")
                                        val n = inp.read(buf)
                                        if (n <= 0) break
                                        firstPayloadRead.set(true)
                                        lastActivityMono.set(monoMs())
                                        out.write(buf, 0, n)
                                        chunkBytesRead += n
                                        bytesWritten += n
                                        bytesWrittenRef.set(bytesWritten)
                                        val now = monoMs()
                                        val dt = now - lastTickMono
                                        if (!emittedFirstRead || dt >= 160L) {
                                            emittedFirstRead = true
                                            val delta = (bytesWritten - lastTickBytes).coerceAtLeast(0L)
                                            val inst = (delta * 1000L) / dt.coerceAtLeast(1L)
                                            smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 3L + inst * 7L) / 10L)
                                            if (smoothedSpeed > peakSpeed) peakSpeed = smoothedSpeed
                                            lastTickMono = now
                                            lastTickBytes = bytesWritten
                                            onProgress(
                                                DownloadProgressSnapshot(
                                                    downloadedBytes = bytesWritten,
                                                    totalBytes = expectedTotal,
                                                    speedBytesPerSec = smoothedSpeed,
                                                    activeConnections = 1
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        } catch (p: DownloadPausedException) {
                            throw p
                        } catch (c: CancellationException) {
                            throw c
                        } catch (io: Throwable) {
                            if (isOutOfSpaceError(io)) {
                                throw IOException("No hay espacio suficiente en el dispositivo para este vídeo.", io)
                            }
                            if (chunkBytesRead > 0L) {
                                consecutiveChunkErrors = 0
                                stalledTimedOut.set(false)
                            } else {
                                consecutiveChunkErrors++
                            }
                            val isLargeYt = expectedTotal >= 64L * 1024L * 1024L || bytesWritten >= 64L * 1024L * 1024L
                            val errLimit = if (isLargeYt) 8 else 3
                            val stallLimit = if (isLargeYt) 5 else 2
                            if (consecutiveChunkErrors >= errLimit || (stalledTimedOut.get() && chunkBytesRead == 0L && consecutiveChunkErrors >= stallLimit)) {
                                fatalPerm = PermanentHttpStatusException(
                                    if (stalledTimedOut.get()) 408 else lastHttpCode,
                                    io.message ?: "YouTube interrumpió la descarga."
                                )
                            } else {
                                useQueryRange = !useQueryRange
                                if (isLargeYt) {
                                    delay((200L * consecutiveChunkErrors).coerceAtMost(2_500L))
                                }
                                retryImmediately = true
                            }
                        } finally {
                            activeCalls.remove(call)
                        }

                        if (fatalPerm != null) {
                            val perm = fatalPerm!!
                            val canRefresh = (expectedTotal <= 0L || bytesWritten < expectedTotal) &&
                                (perm.statusCode in setOf(401, 403, 404, 408, 410, 416, 429, 500, 502, 503, 504) || bytesWritten > 0L)
                            if (canRefresh && tryRefreshActiveStream(perm.statusCode)) {
                                continue
                            }
                            throw perm
                        }

                        if (expectedTotal > 0L && bytesWritten >= expectedTotal) {
                            break
                        }
                        if (sawFull200Stream && (expectedTotal <= 0L || bytesWritten >= expectedTotal)) {
                            break
                        }
                        if (chunkBytesRead > 0L) {
                            consecutiveChunkErrors = 0
                            stalledTimedOut.set(false)
                            continue
                        }
                        if (retryImmediately) {
                            delay(180L)
                            continue
                        }
                        if (expectedTotal <= 0L) {
                            break
                        }
                        val isLargeYtLoop = expectedTotal >= 64L * 1024L * 1024L || bytesWritten >= 64L * 1024L * 1024L
                        consecutiveChunkErrors++
                        if (consecutiveChunkErrors >= (if (isLargeYtLoop) 8 else 3)) {
                            if (tryRefreshActiveStream(lastHttpCode)) {
                                continue
                            }
                            throw PermanentHttpStatusException(lastHttpCode, "YouTube dejó de enviar datos.")
                        }
                        useQueryRange = !useQueryRange
                        delay((180L * consecutiveChunkErrors).coerceAtMost(2_500L))
                    }
                    out.flush()
                }

                if (stalledTimedOut.get() && (expectedTotal <= 0L || bytesWritten < expectedTotal)) {
                    throw PermanentHttpStatusException(408, "YouTube dejó de enviar datos.")
                }
                if (expectedTotal > 0L && bytesWritten < expectedTotal) {
                    throw PermanentHttpStatusException(
                        403,
                        "YouTube interrumpió la descarga en ${bytesWritten / (1024L * 1024L)} MB."
                    )
                }
                if (!tmp.exists() || tmp.length() <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado está vacío (0 bytes).")
                }
                if (validateMediaPayload && !isLikelyValidMediaFile(tmp, resolvedMime)) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado no corresponde a un vídeo válido.")
                }
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }
                onProgress(
                    DownloadProgressSnapshot(
                        downloadedBytes = destFile.length(),
                        totalBytes = destFile.length(),
                        speedBytesPerSec = smoothedSpeed,
                        activeConnections = 1
                    )
                )
                val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(
                    DeviceDownloadExporter.extractFilenameFromDisposition(resolvedDisp) ?: destFile.name,
                    resolvedMime,
                    destFile
                )
                FastDownloadResult(
                    file = destFile,
                    filename = finalName,
                    mimeType = resolvedMime,
                    byteCount = destFile.length(),
                    usedMultiStream = false,
                    peakSpeedBytesPerSec = peakSpeed
                )
            } catch (p: DownloadPausedException) {
                throw p
            } catch (t: Throwable) {
                ipv4TrialKey?.let { YouTubeAddressFamily.endTrial(it, played = false) }
                val preservePartForRetry = allowResumeFromPart && !isCancelled()
                if (!preservePartForRetry) {
                    runCatching { tmp.delete() }
                }
                if (stalledTimedOut.get() && t !is PermanentHttpStatusException) {
                    throw PermanentHttpStatusException(408, "YouTube dejó de enviar datos.")
                }
                throw t
            } finally {
                watchdog.cancel()
                abortActiveCalls()
            }
        }
    }

    private data class HlsKeySpec(
        val keyBytes: ByteArray,
        val ivBytes: ByteArray?
    )

    private data class HlsSegmentSpec(
        val url: String,
        val rangeStart: Long = -1L,
        val rangeEnd: Long = -1L
    )

    suspend fun downloadHlsToFileFast(
        m3u8Url: String,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        concurrency: Int = DEFAULT_HLS_CONCURRENCY,
        isCancelled: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        allowResumeFromPart: Boolean = false,
        validateMediaPayload: Boolean = false,
        onProgress: (DownloadProgressSnapshot) -> Unit = {}
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
        if (isCancelled()) throw CancellationException("Descarga cancelada")
        val ua = userAgent.ifBlank { DEFAULT_UA }
        val playlistText = fetchTextFast(m3u8Url, referer, ua, initialCookies, extraHeaders)
            ?: throw IOException("No se pudo leer el manifiesto HLS (.m3u8)")

        val resolvedMediaUrl = if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val variants = WebPageVideoScanner.parseMasterM3u8Variants(playlistText, m3u8Url)
            variants.firstOrNull()?.downloadUrl ?: m3u8Url
        } else {
            m3u8Url
        }

        val mediaText = if (resolvedMediaUrl == m3u8Url) {
            playlistText
        } else {
            fetchTextFast(resolvedMediaUrl, referer.ifBlank { m3u8Url }, ua, initialCookies, extraHeaders)
                ?: throw IOException("No se pudo abrir la variante HLS seleccionada")
        }

        val baseUrl = URL(resolvedMediaUrl)
        val lines = mediaText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var initMapSpec: HlsSegmentSpec? = null
        var keyUrl: String? = null
        var keyIvHex: String? = null
        var pendingBrLen: Long? = null
        var pendingBrOffset: Long? = null
        val prevEndByUri = HashMap<String, Long>()
        val segmentSpecs = ArrayList<HlsSegmentSpec>()

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val uri = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) {
                        val absMap = URL(baseUrl, uri).toString()
                        val brMatch = Regex("""BYTERANGE=["'](\d+)(?:@(\d+))?["']""", RegexOption.IGNORE_CASE).find(line)
                        val brLen = brMatch?.groupValues?.getOrNull(1)?.toLongOrNull()
                        val brOff = brMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L
                        initMapSpec = if (brLen != null && brLen > 0L) {
                            HlsSegmentSpec(absMap, brOff, brOff + brLen - 1L)
                        } else {
                            HlsSegmentSpec(absMap)
                        }
                    }
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) -> {
                    if (line.contains("METHOD=AES-128", ignoreCase = true)) {
                        val uri = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                        keyIvHex = Regex("""IV=0x([0-9a-fA-F]+)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                        if (!uri.isNullOrBlank()) keyUrl = URL(baseUrl, uri).toString()
                    }
                }
                line.startsWith("#EXT-X-BYTERANGE:", ignoreCase = true) -> {
                    val spec = line.substringAfter(':').trim().removeSurrounding("\"")
                    pendingBrLen = spec.substringBefore('@').toLongOrNull()
                    pendingBrOffset = spec.substringAfter('@', "").toLongOrNull()
                }
                !line.startsWith("#") -> {
                    val abs = runCatching { URL(baseUrl, line).toString() }.getOrNull()
                    if (!abs.isNullOrBlank()) {
                        val brLen = pendingBrLen
                        if (brLen != null && brLen > 0L) {
                            val start = pendingBrOffset ?: (prevEndByUri[abs]?.plus(1L) ?: 0L)
                            val end = start + brLen - 1L
                            prevEndByUri[abs] = end
                            segmentSpecs.add(HlsSegmentSpec(abs, start, end))
                        } else {
                            segmentSpecs.add(HlsSegmentSpec(abs))
                        }
                    }
                    pendingBrLen = null
                    pendingBrOffset = null
                }
            }
        }
        if (segmentSpecs.isEmpty()) {
            throw IOException("El flujo HLS no contiene segmentos de vídeo descargables.")
        }

        val activeSockets = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        fun abortActiveSockets() {
            activeSockets.toList().forEach { c -> runCatching { c.disconnect() } }
        }

        val aesKeyBytes: ByteArray? = keyUrl?.let { ku ->
            fetchBytesFastInternal(
                urlStr = ku,
                referer = referer.ifBlank { resolvedMediaUrl },
                userAgent = ua,
                cookies = initialCookies,
                extraHeaders = extraHeaders,
                activeSockets = activeSockets,
                isCancelled = isCancelled,
                isPaused = isPaused
            )?.takeIf { it.size == 16 }
        }

        val stageDir = if (allowResumeFromPart) {
            File(destFile.parentFile ?: File("."), "${destFile.name}.hls_stage").apply { mkdirs() }
        } else {
            File(destFile.parentFile ?: File("."), "hls_stage_${System.nanoTime()}").apply { mkdirs() }
        }
        val totalSegments = segmentSpecs.size
        val downloadedBytes = AtomicLong(0L)
        val doneSegments = AtomicInteger(0)
        val lastProgressMono = AtomicLong(monoMs())
        val peakSpeed = AtomicLong(0L)
        val speedLock = Any()
        var lastMono = monoMs()
        var lastBytes = 0L
        var smoothedSpeed = 0L
        val workerCount = concurrency.coerceIn(4, 32).coerceAtMost(totalSegments)
        var keepStageOnPause = false

        try {
            val initRange = initMapSpec?.let { spec ->
                if (spec.rangeStart >= 0L && spec.rangeEnd >= spec.rangeStart) "bytes=${spec.rangeStart}-${spec.rangeEnd}" else null
            }
            val initBytes: ByteArray? = initMapSpec?.let { spec ->
                fetchBytesFastInternal(
                    urlStr = spec.url,
                    referer = referer.ifBlank { resolvedMediaUrl },
                    userAgent = ua,
                    cookies = initialCookies,
                    extraHeaders = extraHeaders,
                    rangeHeader = initRange,
                    activeSockets = activeSockets,
                    isCancelled = isCancelled,
                    isPaused = isPaused
                )
            }

            val segmentFiles = arrayOfNulls<File>(totalSegments)
            val channel = Channel<Pair<Int, HlsSegmentSpec>>(totalSegments)
            segmentSpecs.forEachIndexed { idx, spec ->
                val existingSeg = File(stageDir, String.format(Locale.US, "seg_%05d.bin", idx))
                if (allowResumeFromPart && existingSeg.exists() && existingSeg.length() > 0L) {
                    segmentFiles[idx] = existingSeg
                    downloadedBytes.addAndGet(existingSeg.length())
                    doneSegments.incrementAndGet()
                } else {
                    channel.trySend(idx to spec)
                }
            }
            channel.close()
            lastBytes = downloadedBytes.get()
            onProgress(
                DownloadProgressSnapshot(
                    downloadedBytes = lastBytes,
                    totalBytes = if (doneSegments.get() > 0) (lastBytes * totalSegments) / doneSegments.get() else -1L,
                    speedBytesPerSec = 0L,
                    activeConnections = workerCount
                )
            )

            coroutineScope {
                val watchdog = launch(Dispatchers.IO) {
                    while (doneSegments.get() < totalSegments) {
                        delay(500L)
                        if (isPaused() || isCancelled()) {
                            abortActiveSockets()
                            break
                        }
                        val idleMs = monoMs() - lastProgressMono.get()
                        val hlsIdleLimit = if (totalSegments > 120) 38_000L else 24_000L
                        if ((doneSegments.get() == 0 && idleMs > 14_000L) || idleMs > hlsIdleLimit) {
                            abortActiveSockets()
                            throw IOException("Los segmentos HLS dejaron de responder.")
                        }
                    }
                }
                try {
                    repeat(workerCount) {
                        launch(Dispatchers.IO) {
                            for ((idx, spec) in channel) {
                                if (isPaused()) {
                                    keepStageOnPause = true
                                    throw DownloadPausedException(downloadedBytes.get())
                                }
                                if (isCancelled()) throw CancellationException("Descarga cancelada")
                                val rangeHdr = if (spec.rangeStart >= 0L && spec.rangeEnd >= spec.rangeStart) {
                                    "bytes=${spec.rangeStart}-${spec.rangeEnd}"
                                } else null
                                var rawSeg: ByteArray? = null
                                var permErr: PermanentHttpStatusException? = null
                                val maxSegAttempts = if (totalSegments > 120) 6 else 3
                                for (attempt in 1..maxSegAttempts) {
                                    if (isPaused()) {
                                        keepStageOnPause = true
                                        throw DownloadPausedException(downloadedBytes.get())
                                    }
                                    if (isCancelled()) throw CancellationException("Descarga cancelada")
                                    try {
                                        rawSeg = fetchBytesFastInternal(
                                            urlStr = spec.url,
                                            referer = referer.ifBlank { resolvedMediaUrl },
                                            userAgent = ua,
                                            cookies = initialCookies,
                                            extraHeaders = extraHeaders,
                                            rangeHeader = rangeHdr,
                                            activeSockets = activeSockets,
                                            isCancelled = isCancelled,
                                            isPaused = isPaused,
                                            throwOnPermanentHttp = true
                                        )
                                        if (rawSeg != null && rawSeg.isNotEmpty()) break
                                    } catch (p: PermanentHttpStatusException) {
                                        permErr = p
                                        break
                                    }
                                    if (attempt < maxSegAttempts) {
                                        delay((250L * attempt).coerceAtMost(2_000L))
                                    }
                                }
                                if (permErr != null) throw permErr
                                val bytes = rawSeg ?: throw IOException("Falló el segmento HLS #${idx + 1}")
                                val plainBytes = if (aesKeyBytes != null) {
                                    decryptHlsSegment(bytes, HlsKeySpec(aesKeyBytes, parseHlsIv(keyIvHex, idx)))
                                } else bytes

                                val segFile = File(stageDir, String.format(Locale.US, "seg_%05d.bin", idx))
                                FileOutputStream(segFile).use { it.write(plainBytes) }
                                segmentFiles[idx] = segFile

                                val totalNow = downloadedBytes.addAndGet(plainBytes.size.toLong())
                                val finishedSegs = doneSegments.incrementAndGet()
                                lastProgressMono.set(monoMs())
                                val estimatedTotal = if (finishedSegs > 0) (totalNow * totalSegments) / finishedSegs else -1L
                                val now = monoMs()
                                synchronized(speedLock) {
                                    val dt = now - lastMono
                                    if (dt >= 160L || finishedSegs == 1 || finishedSegs == totalSegments) {
                                        val delta = (totalNow - lastBytes).coerceAtLeast(0L)
                                        val inst = if (dt > 0L) (delta * 1000L) / dt else 0L
                                        smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 3L + inst * 7L) / 10L)
                                        if (smoothedSpeed > peakSpeed.get()) peakSpeed.set(smoothedSpeed)
                                        lastMono = now
                                        lastBytes = totalNow
                                        onProgress(
                                            DownloadProgressSnapshot(
                                                downloadedBytes = totalNow,
                                                totalBytes = estimatedTotal,
                                                speedBytesPerSec = smoothedSpeed,
                                                activeConnections = workerCount
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    watchdog.cancel()
                    abortActiveSockets()
                }
            }

            destFile.parentFile?.mkdirs()
            val outPart = File(destFile.parentFile, "${destFile.name}.${System.nanoTime()}.part")
            val isFmp4 = initBytes != null
            BufferedOutputStream(FileOutputStream(outPart), COPY_BUFFER_BYTES).use { bos ->
                if (initBytes != null) bos.write(initBytes)
                val copyBuf = ByteArray(COPY_BUFFER_BYTES)
                for (i in 0 until totalSegments) {
                    val sf = segmentFiles[i] ?: throw IOException("Falta segmento HLS #$i")
                    sf.inputStream().use { inp ->
                        var n = inp.read(copyBuf)
                        while (n > 0) {
                            bos.write(copyBuf, 0, n)
                            n = inp.read(copyBuf)
                        }
                    }
                    // Free each staged segment immediately after copying so >1 GB HLS videos don't need 2x disk space.
                    runCatching { sf.delete() }
                }
                bos.flush()
            }
            if (validateMediaPayload && !isLikelyValidMediaFile(outPart, if (isFmp4) "video/mp4" else "video/mp2t")) {
                runCatching { outPart.delete() }
                throw IOException("El flujo HLS ensamblado no contiene segmentos de vídeo válidos.")
            }
            if (destFile.exists()) destFile.delete()
            if (!outPart.renameTo(destFile)) {
                outPart.copyTo(destFile, overwrite = true)
                outPart.delete()
            }

            val finalExt = if (isFmp4) "mp4" else "ts"
            val baseName = destFile.nameWithoutExtension.ifBlank { "video_hls" }
            val resolvedName = "$baseName.$finalExt"
            FastDownloadResult(
                file = destFile,
                filename = resolvedName,
                mimeType = if (isFmp4) "video/mp4" else "video/mp2t",
                byteCount = destFile.length(),
                usedMultiStream = true,
                peakSpeedBytesPerSec = peakSpeed.get()
            )
        } catch (p: DownloadPausedException) {
            keepStageOnPause = true
            throw p
        } finally {
            abortActiveSockets()
            if (!keepStageOnPause) {
                runCatching { stageDir.deleteRecursively() }
            }
        }
    }

    private fun parseHlsIv(ivHex: String?, seqIndex: Int): ByteArray {
        if (!ivHex.isNullOrBlank()) {
            val padded = ivHex.padStart(32, '0').takeLast(32)
            return ByteArray(16) { i ->
                padded.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
        val iv = ByteArray(16)
        val seq = seqIndex.toLong()
        for (i in 0..7) {
            iv[15 - i] = ((seq ushr (i * 8)) and 0xFFL).toByte()
        }
        return iv
    }

    private fun decryptHlsSegment(cipherBytes: ByteArray, spec: HlsKeySpec): ByteArray {
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(spec.keyBytes, "AES"),
                IvParameterSpec(spec.ivBytes ?: ByteArray(16))
            )
            cipher.doFinal(cipherBytes)
        }.getOrDefault(cipherBytes)
    }

    fun fetchTextFast(
        urlStr: String,
        referer: String = "",
        userAgent: String = "",
        cookies: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 6_000,
        readTimeoutMs: Int = 9_000
    ): String? {
        val bytes = fetchBytesFast(
            urlStr = urlStr,
            referer = referer,
            userAgent = userAgent,
            cookies = cookies,
            extraHeaders = extraHeaders,
            maxBytes = 8 * 1024 * 1024,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs
        ) ?: return null
        return runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
    }

    fun fetchBytesFast(
        urlStr: String,
        referer: String = "",
        userAgent: String = "",
        cookies: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        maxBytes: Int = -1,
        connectTimeoutMs: Int = 7_500,
        readTimeoutMs: Int = 12_000
    ): ByteArray? = fetchBytesFastInternal(
        urlStr = urlStr,
        referer = referer,
        userAgent = userAgent,
        cookies = cookies,
        extraHeaders = extraHeaders,
        maxBytes = maxBytes,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs
    )

    private fun fetchBytesFastInternal(
        urlStr: String,
        referer: String = "",
        userAgent: String = "",
        cookies: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        rangeHeader: String? = null,
        maxBytes: Int = -1,
        connectTimeoutMs: Int = 7_500,
        readTimeoutMs: Int = 12_000,
        activeSockets: MutableSet<HttpURLConnection>? = null,
        isCancelled: () -> Boolean = { false },
        isPaused: () -> Boolean = { false },
        throwOnPermanentHttp: Boolean = false
    ): ByteArray? {
        return try {
            configureUnlimitedNetworking()
            var currentUrl = urlStr.trim()
            if (!currentUrl.startsWith("http://", ignoreCase = true) &&
                !currentUrl.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }
            var currentReferer = referer
            val jar = LinkedHashMap<String, String>()
            absorbCookieHeader(jar, cookies)
            val ua = userAgent.ifBlank { DEFAULT_UA }

            var hop = 0
            while (hop < 8) {
                if (isPaused() || isCancelled()) return null
                hop++
                val parsed = URL(currentUrl)
                val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
                val conn = (parsed.openConnection() as? HttpURLConnection ?: return null).apply {
                    instanceFollowRedirects = false
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    requestMethod = "GET"
                    applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                    if (!rangeHeader.isNullOrBlank()) {
                        setRequestProperty("Range", rangeHeader)
                    } else {
                        setRequestProperty("Accept-Encoding", "gzip, deflate")
                    }
                }
                activeSockets?.add(conn)
                try {
                    val code = conn.responseCode
                    conn.headerFields?.forEach { (k, vals) ->
                        if (k.equals("Set-Cookie", ignoreCase = true)) {
                            vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                        }
                    }
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return null
                        val nextUrl = runCatching { URL(parsed, loc).toString() }.getOrNull() ?: return null
                        if (!nextUrl.startsWith("http://", ignoreCase = true) &&
                            !nextUrl.startsWith("https://", ignoreCase = true)
                        ) {
                            return null
                        }
                        currentReferer = currentUrl
                        currentUrl = nextUrl
                        continue
                    }
                    if (throwOnPermanentHttp && (code == 401 || code == 403 || code == 404 || code == 410)) {
                        throw PermanentHttpStatusException(code, "El servidor respondió HTTP $code al leer el segmento.")
                    }
                    if (code !in 200..299) return null
                    val rawIn: InputStream = when (conn.contentEncoding?.lowercase(Locale.ROOT).orEmpty()) {
                        "gzip" -> GZIPInputStream(conn.inputStream)
                        "deflate" -> InflaterInputStream(conn.inputStream)
                        else -> conn.inputStream
                    }
                    return BufferedInputStream(rawIn, STREAM_BUFFER_BYTES).use { inp ->
                        if (maxBytes <= 0) {
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(256 * 1024)
                            while (true) {
                                if (isPaused() || isCancelled()) return@use null
                                val n = inp.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        } else {
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(256 * 1024)
                            var total = 0
                            while (total < maxBytes) {
                                if (isPaused() || isCancelled()) return@use null
                                val toRead = minOf(buf.size, maxBytes - total)
                                val n = inp.read(buf, 0, toRead)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                total += n
                            }
                            out.toByteArray()
                        }
                    }
                } finally {
                    activeSockets?.remove(conn)
                    runCatching { conn.disconnect() }
                }
            }
            null
        } catch (p: PermanentHttpStatusException) {
            if (throwOnPermanentHttp) throw p else null
        } catch (_: Throwable) {
            null
        }
    }
}
