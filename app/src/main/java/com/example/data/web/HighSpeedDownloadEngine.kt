package com.example.data.web

import android.webkit.CookieManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val resolvedCookies: String
)

/**
 * Motor de descarga sin límites artificiales de velocidad.
 * - Habilita hasta 128 conexiones HTTP persistentes (`http.maxConnections = 128`).
 * - Usa búferes de E/S de 512 KB - 1 MB para saturar conexiones de 300+ Mbps (~40 MB/s).
 * - Divide descargas compatibles con `Accept-Ranges: bytes` en hasta 16 flujos paralelos
 *   escribiendo directamente por offset mediante `FileChannel`.
 * - Descarga flujos HLS (`.m3u8`) con hasta 16 segmentos simultáneos en paralelo.
 */
object HighSpeedDownloadEngine {

    const val STREAM_BUFFER_BYTES = 512 * 1024
    const val COPY_BUFFER_BYTES = 1024 * 1024
    const val DEFAULT_MAX_PARALLEL_SEGMENTS = 12
    const val DEFAULT_HLS_CONCURRENCY = 16
    private const val MULTI_STREAM_MIN_BYTES = 1_048_576L // 1 MB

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
                System.setProperty("http.maxConnections", "128")
            }
            poolConfigured = true
        }
    }

    init {
        configureUnlimitedNetworking()
    }

    fun computeChunkRanges(totalBytes: Long, segmentCount: Int): List<LongRange> {
        if (totalBytes <= 0L) return emptyList()
        val count = segmentCount.coerceIn(1, 16)
        if (count == 1 || totalBytes < count * 64L * 1024L) {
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
        extraHeaders: Map<String, String> = emptyMap()
    ): RemoteResourceProbe = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        val ua = userAgent.ifBlank { DEFAULT_UA }
        var currentUrl = urlStr.trim()
        var currentReferer = referer

        // 1. Try HEAD with redirect resolution
        var hop = 0
        while (hop < 8) {
            hop++
            val parsed = URL(currentUrl)
            val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                requestMethod = "HEAD"
                applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
            }
            try {
                val code = conn.responseCode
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
                    if (len > 0L && acceptRanges.contains("bytes")) {
                        return@withContext RemoteResourceProbe(
                            finalUrl = currentUrl,
                            contentLength = len,
                            supportsRanges = true,
                            mimeType = mime,
                            contentDisposition = disp,
                            resolvedCookies = resolveCookiesForUrl(currentUrl, jar)
                        )
                    }
                }
                break
            } finally {
                conn.disconnect()
            }
        }

        // 2. Probe via GET Range: bytes=0-0 (handles servers blocking HEAD or omitting Accept-Ranges on HEAD)
        hop = 0
        currentUrl = urlStr.trim()
        currentReferer = referer
        while (hop < 8) {
            hop++
            val parsed = URL(currentUrl)
            val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 20_000
                requestMethod = "GET"
                applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                setRequestProperty("Range", "bytes=0-0")
            }
            try {
                val code = conn.responseCode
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
                        resolvedCookies = resolveCookiesForUrl(currentUrl, jar)
                    )
                }
                val len = conn.contentLengthLong
                return@withContext RemoteResourceProbe(
                    finalUrl = currentUrl,
                    contentLength = len,
                    supportsRanges = false,
                    mimeType = mime,
                    contentDisposition = disp,
                    resolvedCookies = resolveCookiesForUrl(currentUrl, jar)
                )
            } finally {
                conn.disconnect()
            }
        }

        RemoteResourceProbe(
            finalUrl = currentUrl,
            contentLength = -1L,
            supportsRanges = false,
            mimeType = null,
            contentDisposition = null,
            resolvedCookies = resolveCookiesForUrl(currentUrl, jar)
        )
    }

    suspend fun downloadToFileFast(
        urlStr: String,
        destFile: File,
        initialCookies: String = "",
        userAgent: String = "",
        referer: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        maxParallelSegments: Int = DEFAULT_MAX_PARALLEL_SEGMENTS,
        isCancelled: () -> Boolean = { false },
        onProgress: (DownloadProgressSnapshot) -> Unit = {}
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
        val ua = userAgent.ifBlank { DEFAULT_UA }
        val probe = runCatching {
            probeRemoteResource(
                urlStr = urlStr,
                initialCookies = initialCookies,
                userAgent = ua,
                referer = referer,
                extraHeaders = extraHeaders
            )
        }.getOrNull()

        val targetUrl = probe?.finalUrl?.ifBlank { urlStr.trim() } ?: urlStr.trim()
        val effectiveCookies = probe?.resolvedCookies?.ifBlank { initialCookies } ?: initialCookies
        val totalBytes = probe?.contentLength ?: -1L

        if (probe != null && probe.supportsRanges && totalBytes >= MULTI_STREAM_MIN_BYTES && maxParallelSegments > 1) {
            val segmentCount = when {
                totalBytes >= 24L * 1024L * 1024L -> maxParallelSegments.coerceIn(4, 16)
                totalBytes >= 6L * 1024L * 1024L -> maxParallelSegments.coerceIn(4, 10)
                else -> maxParallelSegments.coerceIn(2, 6)
            }
            val multiResult = runCatching {
                downloadSegmentedRangesToFile(
                    urlStr = targetUrl,
                    totalBytes = totalBytes,
                    segmentCount = segmentCount,
                    destFile = destFile,
                    cookies = effectiveCookies,
                    userAgent = ua,
                    referer = referer,
                    extraHeaders = extraHeaders,
                    hintMime = probe.mimeType,
                    hintDisposition = probe.contentDisposition,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }
            val ok = multiResult.getOrNull()
            if (ok != null) return@withContext ok
            val err = multiResult.exceptionOrNull()
            if (err is CancellationException) throw err
        }

        downloadSingleStreamToFile(
            urlStr = targetUrl,
            destFile = destFile,
            initialCookies = effectiveCookies,
            userAgent = ua,
            referer = referer,
            extraHeaders = extraHeaders,
            isCancelled = isCancelled,
            onProgress = onProgress
        )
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
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        val ranges = computeChunkRanges(totalBytes, segmentCount)
        if (ranges.size <= 1) error("Segmentación no aplicable")

        destFile.parentFile?.mkdirs()
        val tmpPart = File(destFile.parentFile, "${destFile.name}.multi.${System.nanoTime()}.part")
        val downloadedCounter = AtomicLong(0L)
        val activeConnections = AtomicInteger(0)
        val peakSpeed = AtomicLong(0L)
        val speedLock = Any()
        var lastTickMono = monoMs()
        var lastTickBytes = 0L
        var smoothedSpeed = 0L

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

        try {
            RandomAccessFile(tmpPart, "rw").use { raf ->
                raf.setLength(totalBytes)
                val channel: FileChannel = raf.channel
                coroutineScope {
                    ranges.forEach { range ->
                        launch(Dispatchers.IO) {
                            var remainingStart = range.first
                            val rangeEnd = range.last
                            var attempt = 0
                            while (remainingStart <= rangeEnd) {
                                if (isCancelled()) throw CancellationException("Descarga cancelada")
                                attempt++
                                activeConnections.incrementAndGet()
                                var conn: HttpURLConnection? = null
                                try {
                                    conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                                        instanceFollowRedirects = true
                                        connectTimeout = 20_000
                                        readTimeout = 45_000
                                        requestMethod = "GET"
                                        applyHeaders(this, userAgent, referer, cookies, extraHeaders)
                                        setRequestProperty("Range", "bytes=$remainingStart-$rangeEnd")
                                    }
                                    val code = conn.responseCode
                                    if (code != 206 && !(code == 200 && remainingStart == 0L && rangeEnd == totalBytes - 1L)) {
                                        throw IOException("Rango rechazado (HTTP $code)")
                                    }
                                    val expectedForSegment = (rangeEnd - remainingStart) + 1L
                                    var writtenInAttempt = 0L
                                    BufferedInputStream(conn.inputStream, STREAM_BUFFER_BYTES).use { bis ->
                                        val buf = ByteArray(STREAM_BUFFER_BYTES)
                                        while (writtenInAttempt < expectedForSegment) {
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
                                            downloadedCounter.addAndGet(n.toLong())
                                            emitSpeedProgress()
                                        }
                                    }
                                    remainingStart += writtenInAttempt
                                    if (remainingStart <= rangeEnd) {
                                        throw IOException("Segmento incompleto ($remainingStart/$rangeEnd)")
                                    }
                                } catch (e: Throwable) {
                                    if (e is CancellationException || isCancelled()) throw CancellationException("Descarga cancelada")
                                    if (attempt >= 3) throw e
                                } finally {
                                    activeConnections.decrementAndGet()
                                    conn?.disconnect()
                                }
                            }
                        }
                    }
                }
                channel.force(false)
            }

            if (!tmpPart.exists() || tmpPart.length() < totalBytes) {
                throw IOException("El archivo segmentado quedó incompleto (${tmpPart.length()}/$totalBytes)")
            }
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
        } catch (t: Throwable) {
            runCatching { tmpPart.delete() }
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
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        var currentUrl = urlStr.trim()
        var currentReferer = referer
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, initialCookies)
        val ua = userAgent.ifBlank { DEFAULT_UA }

        var hop = 0
        while (hop < 10) {
            if (isCancelled()) throw CancellationException("Descarga cancelada")
            hop++
            val parsedUrl = URL(currentUrl)
            val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 25_000
                readTimeout = 90_000
                requestMethod = "GET"
                applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
            }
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
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("El servidor respondió HTTP $code al descargar.")
                }

                val contentDisposition = conn.getHeaderField("Content-Disposition")
                val mime = conn.contentType?.substringBefore(';')?.trim()
                val totalLen = conn.contentLengthLong

                destFile.parentFile?.mkdirs()
                val tmp = File(destFile.parentFile, "${destFile.name}.${System.nanoTime()}.part")
                var bytesWritten = 0L
                var lastTickMono = monoMs()
                var lastTickBytes = 0L
                var smoothedSpeed = 0L
                var peakSpeed = 0L

                val rawIn: InputStream = when (conn.contentEncoding?.lowercase(Locale.ROOT).orEmpty()) {
                    "gzip" -> GZIPInputStream(conn.inputStream)
                    "deflate" -> InflaterInputStream(conn.inputStream)
                    else -> conn.inputStream
                }

                BufferedInputStream(rawIn, STREAM_BUFFER_BYTES).use { inp ->
                    BufferedOutputStream(FileOutputStream(tmp), COPY_BUFFER_BYTES).use { out ->
                        val buf = ByteArray(STREAM_BUFFER_BYTES)
                        while (true) {
                            if (isCancelled()) throw CancellationException("Descarga cancelada")
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            bytesWritten += n
                            val now = monoMs()
                            val dt = now - lastTickMono
                            if (dt >= 160L) {
                                val delta = (bytesWritten - lastTickBytes).coerceAtLeast(0L)
                                val inst = (delta * 1000L) / dt.coerceAtLeast(1L)
                                smoothedSpeed = if (smoothedSpeed == 0L) inst else ((smoothedSpeed * 3L + inst * 7L) / 10L)
                                if (smoothedSpeed > peakSpeed) peakSpeed = smoothedSpeed
                                lastTickMono = now
                                lastTickBytes = bytesWritten
                                onProgress(
                                    DownloadProgressSnapshot(
                                        downloadedBytes = bytesWritten,
                                        totalBytes = totalLen,
                                        speedBytesPerSec = smoothedSpeed,
                                        activeConnections = 1
                                    )
                                )
                            }
                        }
                        out.flush()
                    }
                }

                if (!tmp.exists() || tmp.length() <= 0L) {
                    runCatching { tmp.delete() }
                    throw IOException("El archivo descargado está vacío (0 bytes).")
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

                val urlPathName = runCatching {
                    URLDecoder.decode(parsedUrl.path.substringAfterLast('/'), "UTF-8").substringBefore('?')
                }.getOrDefault("")
                val rawName = DeviceDownloadExporter.extractFilenameFromDisposition(contentDisposition)
                    ?: urlPathName.takeIf { it.isNotBlank() }
                    ?: "descarga_kuro"
                val finalName = DeviceDownloadExporter.resolveFilenameWithExtension(rawName, mime, destFile)

                return@withContext FastDownloadResult(
                    file = destFile,
                    filename = finalName,
                    mimeType = mime,
                    byteCount = destFile.length(),
                    usedMultiStream = false,
                    peakSpeedBytesPerSec = peakSpeed
                )
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Demasiadas redirecciones al descargar el archivo.")
    }

    private data class HlsKeySpec(
        val keyBytes: ByteArray,
        val ivBytes: ByteArray?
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
        onProgress: (DownloadProgressSnapshot) -> Unit = {}
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        configureUnlimitedNetworking()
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
        var initMapUrl: String? = null
        var keyUrl: String? = null
        var keyIvHex: String? = null
        val segmentUrls = ArrayList<String>()

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val uri = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) initMapUrl = URL(baseUrl, uri).toString()
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) -> {
                    if (line.contains("METHOD=AES-128", ignoreCase = true)) {
                        val uri = Regex("""URI=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                        keyIvHex = Regex("""IV=0x([0-9a-fA-F]+)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
                        if (!uri.isNullOrBlank()) keyUrl = URL(baseUrl, uri).toString()
                    }
                }
                !line.startsWith("#") -> {
                    val abs = runCatching { URL(baseUrl, line).toString() }.getOrNull()
                    if (!abs.isNullOrBlank()) segmentUrls.add(abs)
                }
            }
        }
        if (segmentUrls.isEmpty()) {
            throw IOException("El flujo HLS no contiene segmentos de vídeo descargables.")
        }

        val aesKeyBytes: ByteArray? = keyUrl?.let { ku ->
            fetchBytesFast(ku, referer.ifBlank { resolvedMediaUrl }, ua, initialCookies, extraHeaders)
                ?.takeIf { it.size == 16 }
        }

        val stageDir = File(destFile.parentFile ?: File("."), "hls_stage_${System.nanoTime()}").apply { mkdirs() }
        val totalSegments = segmentUrls.size
        val downloadedBytes = AtomicLong(0L)
        val doneSegments = AtomicInteger(0)
        val peakSpeed = AtomicLong(0L)
        val speedLock = Any()
        var lastMono = monoMs()
        var lastBytes = 0L
        var smoothedSpeed = 0L
        val workerCount = concurrency.coerceIn(4, 20).coerceAtMost(totalSegments)

        try {
            val initBytes: ByteArray? = initMapUrl?.let { mapU ->
                fetchBytesFast(mapU, referer.ifBlank { resolvedMediaUrl }, ua, initialCookies, extraHeaders)
            }

            val channel = Channel<Pair<Int, String>>(totalSegments)
            segmentUrls.forEachIndexed { idx, segUrl -> channel.trySend(idx to segUrl) }
            channel.close()

            val segmentFiles = arrayOfNulls<File>(totalSegments)
            coroutineScope {
                repeat(workerCount) {
                    launch(Dispatchers.IO) {
                        for ((idx, segUrl) in channel) {
                            if (isCancelled()) throw CancellationException("Descarga cancelada")
                            var rawSeg: ByteArray? = null
                            for (attempt in 1..3) {
                                if (isCancelled()) throw CancellationException("Descarga cancelada")
                                rawSeg = fetchBytesFast(segUrl, referer.ifBlank { resolvedMediaUrl }, ua, initialCookies, extraHeaders)
                                if (rawSeg != null && rawSeg.isNotEmpty()) break
                            }
                            val bytes = rawSeg ?: throw IOException("Falló el segmento HLS #${idx + 1}")
                            val plainBytes = if (aesKeyBytes != null) {
                                decryptHlsSegment(bytes, HlsKeySpec(aesKeyBytes, parseHlsIv(keyIvHex, idx)))
                            } else bytes

                            val segFile = File(stageDir, String.format(Locale.US, "seg_%05d.bin", idx))
                            FileOutputStream(segFile).use { it.write(plainBytes) }
                            segmentFiles[idx] = segFile

                            val totalNow = downloadedBytes.addAndGet(plainBytes.size.toLong())
                            val finishedSegs = doneSegments.incrementAndGet()
                            val estimatedTotal = if (finishedSegs > 0) (totalNow * totalSegments) / finishedSegs else -1L
                            val now = monoMs()
                            synchronized(speedLock) {
                                val dt = now - lastMono
                                if (dt >= 160L || finishedSegs == totalSegments) {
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
                }
                bos.flush()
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
        } finally {
            runCatching { stageDir.deleteRecursively() }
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
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
        val bytes = fetchBytesFast(
            urlStr = urlStr,
            referer = referer,
            userAgent = userAgent,
            cookies = cookies,
            extraHeaders = extraHeaders,
            maxBytes = 8 * 1024 * 1024
        ) ?: return null
        return runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
    }

    fun fetchBytesFast(
        urlStr: String,
        referer: String = "",
        userAgent: String = "",
        cookies: String = "",
        extraHeaders: Map<String, String> = emptyMap(),
        maxBytes: Int = -1
    ): ByteArray? = runCatching {
        configureUnlimitedNetworking()
        var currentUrl = urlStr.trim()
        if (!currentUrl.startsWith("http://", ignoreCase = true) &&
            !currentUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@runCatching null
        }
        var currentReferer = referer
        val jar = LinkedHashMap<String, String>()
        absorbCookieHeader(jar, cookies)
        val ua = userAgent.ifBlank { DEFAULT_UA }

        var hop = 0
        while (hop < 8) {
            hop++
            val parsed = URL(currentUrl)
            val cookieHeader = resolveCookiesForUrl(currentUrl, jar)
            val conn = (parsed.openConnection() as? HttpURLConnection ?: return@runCatching null).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                applyHeaders(this, ua, currentReferer, cookieHeader, extraHeaders)
                setRequestProperty("Accept-Encoding", "gzip, deflate")
            }
            try {
                val code = conn.responseCode
                conn.headerFields?.forEach { (k, vals) ->
                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                        vals.forEach { sc -> absorbCookieHeader(jar, sc.substringBefore(';')) }
                    }
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return@runCatching null
                    val nextUrl = runCatching { URL(parsed, loc).toString() }.getOrNull() ?: return@runCatching null
                    if (!nextUrl.startsWith("http://", ignoreCase = true) &&
                        !nextUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        return@runCatching null
                    }
                    currentReferer = currentUrl
                    currentUrl = nextUrl
                    continue
                }
                if (code !in 200..299) return@runCatching null
                val rawIn: InputStream = when (conn.contentEncoding?.lowercase(Locale.ROOT).orEmpty()) {
                    "gzip" -> GZIPInputStream(conn.inputStream)
                    "deflate" -> InflaterInputStream(conn.inputStream)
                    else -> conn.inputStream
                }
                return@runCatching BufferedInputStream(rawIn, STREAM_BUFFER_BYTES).use { inp ->
                    if (maxBytes <= 0) {
                        inp.readBytes()
                    } else {
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (total < maxBytes) {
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
                runCatching { conn.disconnect() }
            }
        }
        null
    }.getOrNull()
}
