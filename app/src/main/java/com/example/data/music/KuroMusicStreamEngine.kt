/*
 * Contains stream client profiling, chunked range DataSource, and stream probing
 * architecture adapted from BitChord (https://github.com/kushagrasinghx/BitChord),
 * licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedMusicStream(
    val url: String,
    val codecLabel: String,
    val bitrateKbps: Int = 0,
    val clientName: String = "",
    val headers: Map<String, String> = emptyMap(),
    val expiresAtMs: Long = System.currentTimeMillis() + 40L * 60_000L
)

/**
 * Models the YouTube / YouTube Music client identity baked into googlevideo URLs (`c=` / `cver=`).
 * googlevideo rejects (HTTP 403) or paces to ~15 KB/s when media fetch headers mismatch the client
 * that minted the URL. Native app clients must NOT send Origin/Referer; web/embed clients MUST.
 */
data class MusicPlayerClient(
    val clientName: String,
    val clientVersion: String,
    val clientNameId: String,
    val userAgent: String,
    val origin: String? = null,
    val isNativeAppClient: Boolean = true
) {
    val referer: String? get() = origin?.let { "$it/" }

    fun mediaHeaders(): Map<String, String> = buildMap {
        put("User-Agent", userAgent)
        if (!isNativeAppClient) {
            origin?.let { put("Origin", it) }
            referer?.let { put("Referer", it) }
        }
    }

    companion object {
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

        val IOS = MusicPlayerClient(
            clientName = "IOS",
            clientVersion = "21.26.4",
            clientNameId = "5",
            userAgent = "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            isNativeAppClient = true
        )

        val IOS_RECENT = IOS.copy(
            clientVersion = "21.29.1",
            userAgent = "com.google.ios.youtube/21.29.1 (iPhone16,2; U; CPU iOS 18_5 like Mac OS X;)"
        )

        val IOS_PREV = IOS.copy(
            clientVersion = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        )

        val ANDROID = MusicPlayerClient(
            clientName = "ANDROID",
            clientVersion = "21.26.364",
            clientNameId = "3",
            userAgent = "com.google.android.youtube/21.26.364 " +
                "(Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002; Cronet/132.0.6834.79) gzip",
            isNativeAppClient = true
        )

        val ANDROID_ALT = ANDROID.copy(
            clientVersion = "20.10.38",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        )

        val ANDROID_MUSIC = MusicPlayerClient(
            clientName = "ANDROID_MUSIC",
            clientVersion = "8.39.42",
            clientNameId = "21",
            userAgent = "com.google.android.apps.youtube.music/8.39.42 " +
                "(Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002) gzip",
            isNativeAppClient = true
        )

        val ANDROID_VR = MusicPlayerClient(
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            clientNameId = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
                "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            isNativeAppClient = true
        )

        val ANDROID_VR_LEGACY = ANDROID_VR.copy(
            clientVersion = "1.43.32",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.43.32 " +
                "(Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)"
        )

        val WEB_REMIX = MusicPlayerClient(
            clientName = "WEB_REMIX",
            clientVersion = "1.20260707.12.00",
            clientNameId = "67",
            userAgent = WEB_USER_AGENT,
            origin = MUSIC_ORIGIN,
            isNativeAppClient = false
        )

        val WEB = MusicPlayerClient(
            clientName = "WEB",
            clientVersion = "2.20260708.00.00",
            clientNameId = "1",
            userAgent = WEB_USER_AGENT,
            origin = YOUTUBE_ORIGIN,
            isNativeAppClient = false
        )

        val TVHTML5 = MusicPlayerClient(
            clientName = "TVHTML5",
            clientVersion = "7.20260707.07.00",
            clientNameId = "7",
            userAgent = "Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 " +
                "(KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15",
            origin = YOUTUBE_ORIGIN,
            isNativeAppClient = false
        )

        val TVHTML5_SIMPLY = MusicPlayerClient(
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientNameId = "85",
            userAgent = "Mozilla/5.0 (SMART-TV; LINUX; Tizen 7.0) AppleWebKit/537.36 (KHTML, like Gecko) 94.0.4606.31/7.0 TV Safari/537.36",
            origin = YOUTUBE_ORIGIN,
            isNativeAppClient = false
        )

        fun forStreamUrl(url: String): MusicPlayerClient {
            val parsed = url.toHttpUrlOrNull() ?: return ANDROID_VR
            val name = parsed.queryParameter("c")?.uppercase(Locale.ROOT) ?: return ANDROID_VR
            val version = parsed.queryParameter("cver")
            return when {
                name.startsWith("IOS") -> when (version) {
                    IOS_RECENT.clientVersion -> IOS_RECENT
                    IOS_PREV.clientVersion -> IOS_PREV
                    else -> IOS
                }
                name == "ANDROID_VR" ->
                    if (version == ANDROID_VR_LEGACY.clientVersion) ANDROID_VR_LEGACY else ANDROID_VR
                name == "ANDROID_MUSIC" -> ANDROID_MUSIC
                name.startsWith("ANDROID") ->
                    if (version == ANDROID_ALT.clientVersion) ANDROID_ALT else ANDROID
                name == "TVHTML5_SIMPLY_EMBEDDED_PLAYER" -> TVHTML5_SIMPLY
                name.startsWith("TVHTML5") -> TVHTML5
                name == "WEB_REMIX" -> WEB_REMIX
                name.startsWith("WEB") || name == "MWEB" -> WEB
                else -> ANDROID_VR
            }
        }

        private const val RANGE_BYTES = 1024L * 1024L
        private const val NARROW_RANGE_BYTES = 512L * 1024L

        fun rangeBytesFor(url: String): Long {
            val parsed = url.toHttpUrlOrNull() ?: return Long.MAX_VALUE
            if (!parsed.host.endsWith("googlevideo.com", ignoreCase = true)) return Long.MAX_VALUE
            val name = parsed.queryParameter("c")?.uppercase(Locale.ROOT)
            return if (name == "ANDROID_VR" || name?.startsWith("TVHTML5") == true) {
                NARROW_RANGE_BYTES
            } else {
                RANGE_BYTES
            }
        }
    }
}

/**
 * Shared registry bridging live stream resolution with ExoPlayer's DataSource layer:
 * - supplies per-URL User-Agent/Origin/Referer headers
 * - evicts stale cached URLs when googlevideo answers HTTP 403/404/410 mid-playback
 * - benches refusing clients per videoId so retries immediately switch client
 */
object MusicStreamRegistry {
    private const val TAG = "KuroMusicStream"
    private const val EXCLUSION_TTL_MS = 5L * 60_000L
    private val REFUSAL_CODES = setOf(403, 404, 410)

    private val cachedByVideoId = ConcurrentHashMap<String, ResolvedMusicStream>()
    private val headersByUrl = ConcurrentHashMap<String, Map<String, String>>()
    private val videoIdByUrl = ConcurrentHashMap<String, String>()
    private val clientByUrl = ConcurrentHashMap<String, String>()
    private val excludedClients = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    val sharedStreamClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .build()
    }

    val probeClient: OkHttpClient by lazy {
        sharedStreamClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    val fastPlayerClient: OkHttpClient by lazy {
        sharedStreamClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    fun getCached(videoId: String): ResolvedMusicStream? {
        if (videoId.isBlank()) return null
        val hit = cachedByVideoId[videoId] ?: return null
        if (System.currentTimeMillis() >= hit.expiresAtMs) {
            cachedByVideoId.remove(videoId)
            return null
        }
        return hit
    }

    fun putResolved(videoId: String, stream: ResolvedMusicStream) {
        if (videoId.isNotBlank()) {
            cachedByVideoId[videoId] = stream
            videoIdByUrl[stream.url] = videoId
        }
        if (stream.headers.isNotEmpty()) {
            headersByUrl[stream.url] = stream.headers
        }
        if (stream.clientName.isNotBlank()) {
            clientByUrl[stream.url] = stream.clientName
        }
    }

    fun forget(videoId: String) {
        if (videoId.isBlank()) return
        cachedByVideoId.remove(videoId)?.let { removed ->
            headersByUrl.remove(removed.url)
            videoIdByUrl.remove(removed.url)
            clientByUrl.remove(removed.url)
        }
    }

    fun headersForUrl(url: String): Map<String, String> {
        headersByUrl[url]?.takeIf { it.isNotEmpty() }?.let { return it }
        return MusicPlayerClient.forStreamUrl(url).mediaHeaders()
    }

    fun isClientExcluded(videoId: String, clientKey: String): Boolean {
        val map = excludedClients[videoId] ?: return false
        val until = map[clientKey] ?: return false
        if (System.currentTimeMillis() >= until) {
            map.remove(clientKey)
            return false
        }
        return true
    }

    fun excludeClient(videoId: String, clientKey: String) {
        if (videoId.isBlank() || clientKey.isBlank()) return
        excludedClients.computeIfAbsent(videoId) { ConcurrentHashMap() }[clientKey] =
            System.currentTimeMillis() + EXCLUSION_TTL_MS
    }

    fun onPlaybackRefused(url: String, responseCode: Int) {
        if (responseCode !in REFUSAL_CODES) return
        val host = url.toHttpUrlOrNull()?.host.orEmpty()
        val videoId = videoIdByUrl[url]
            ?: cachedByVideoId.entries.firstOrNull { it.value.url == url }?.key
        val client = clientByUrl[url] ?: url.toHttpUrlOrNull()?.queryParameter("c")
        if (videoId != null) {
            cachedByVideoId.remove(videoId)
            if (host.endsWith("googlevideo.com", ignoreCase = true) && !client.isNullOrBlank()) {
                excludeClient(videoId, client)
            }
            Log.w(TAG, "Refused HTTP $responseCode for videoId=$videoId client=$client")
        }
        headersByUrl.remove(url)
        videoIdByUrl.remove(url)
        clientByUrl.remove(url)
    }
}

class MusicHttpRefusedException(
    val responseCode: Int,
    message: String,
    val url: String,
    val responseHeaders: Map<String, List<String>> = emptyMap()
) : IOException(message)

/**
 * Custom OkHttp-backed Media3 DataSource that honors exact per-request `DataSpec.httpRequestHeaders`
 * (without duplicating/overwriting `User-Agent`) and surfaces HTTP status refusals cleanly.
 */
@OptIn(UnstableApi::class)
class OkHttpMusicDataSource(
    private val client: OkHttpClient
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentDataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseStream: InputStream? = null
    private var opened = false
    private var bytesToRead = 0L
    private var bytesRead = 0L
    private var latestResponseHeaders: Map<String, List<String>> = emptyMap()

    override fun open(dataSpec: DataSpec): Long {
        currentDataSpec = dataSpec
        bytesRead = 0L
        bytesToRead = 0L
        transferInitializing(dataSpec)

        val urlStr = dataSpec.uri.toString()
        val builder = Request.Builder().url(urlStr)

        var hasUserAgent = false
        dataSpec.httpRequestHeaders.forEach { (key, value) ->
            if (key.equals("User-Agent", ignoreCase = true) && value.isNotBlank()) {
                hasUserAgent = true
            }
            if (value.isNotBlank()) {
                builder.header(key, value)
            }
        }
        val fallbackHeaders = MusicStreamRegistry.headersForUrl(urlStr)
        fallbackHeaders.forEach { (key, value) ->
            if (key.equals("User-Agent", ignoreCase = true)) {
                if (!hasUserAgent && value.isNotBlank()) {
                    builder.header(key, value)
                }
            } else if (!dataSpec.httpRequestHeaders.containsKey(key) && value.isNotBlank()) {
                builder.header(key, value)
            }
        }

        val isBoundedRange = dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong()
        if (isBoundedRange) {
            val rangeEnd = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                ""
            } else {
                (dataSpec.position + dataSpec.length - 1L).toString()
            }
            builder.header("Range", "bytes=${dataSpec.position}-$rangeEnd")
        }

        val execResponse = try {
            client.newCall(builder.build()).execute()
        } catch (e: IOException) {
            closeConnectionQuietly()
            throw e
        }

        response = execResponse
        latestResponseHeaders = execResponse.headers.toMultimap()
        val code = execResponse.code

        if (!execResponse.isSuccessful && code != 206) {
            val msg = "HTTP $code ${execResponse.message}".trim()
            closeConnectionQuietly()
            MusicStreamRegistry.onPlaybackRefused(urlStr, code)
            throw MusicHttpRefusedException(code, msg, urlStr, latestResponseHeaders)
        }

        val body = execResponse.body ?: run {
            closeConnectionQuietly()
            throw IOException("Empty HTTP body for $urlStr")
        }

        val contentLength = body.contentLength()
        val stream = body.byteStream()
        responseStream = stream

        // Handle rare case where origin returns 200 OK instead of 206 Partial Content
        var skipBytes = if (code == 200 && dataSpec.position > 0L) dataSpec.position else 0L
        if (skipBytes > 0L) {
            val skipBuf = ByteArray(8192)
            while (skipBytes > 0L) {
                val read = stream.read(skipBuf, 0, minOf(skipBytes, skipBuf.size.toLong()).toInt())
                if (read == -1) {
                    closeConnectionQuietly()
                    throw EOFException("Unexpected EOF while skipping to position ${dataSpec.position}")
                }
                skipBytes -= read
            }
        }

        bytesToRead = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> {
                if (contentLength > 0L) minOf(dataSpec.length, contentLength) else dataSpec.length
            }
            contentLength >= 0L -> {
                if (code == 200 && dataSpec.position > 0L) {
                    (contentLength - dataSpec.position).coerceAtLeast(0L)
                } else {
                    contentLength
                }
            }
            else -> C.LENGTH_UNSET.toLong()
        }

        opened = true
        transferStarted(dataSpec)
        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val remaining = bytesToRead - bytesRead
            if (remaining <= 0L) return C.RESULT_END_OF_INPUT
            val maxToRead = minOf(length.toLong(), remaining).toInt()
            return readInternal(buffer, offset, maxToRead)
        }
        return readInternal(buffer, offset, length)
    }

    private fun readInternal(buffer: ByteArray, offset: Int, length: Int): Int {
        val stream = responseStream ?: return C.RESULT_END_OF_INPUT
        val read = stream.read(buffer, offset, length)
        if (read == -1) {
            return C.RESULT_END_OF_INPUT
        }
        bytesRead += read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = response?.request?.url?.toString()?.let(Uri::parse) ?: currentDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = latestResponseHeaders

    override fun close() {
        currentDataSpec = null
        closeConnectionQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeConnectionQuietly() {
        runCatching { responseStream?.close() }
        responseStream = null
        runCatching { response?.close() }
        response = null
    }

    class Factory(private val client: OkHttpClient) : DataSource.Factory {
        override fun createDataSource(): DataSource = OkHttpMusicDataSource(client)
    }
}

/**
 * Adapted from BitChord ChunkedDataSource: fetches googlevideo streams carrying `clen` as a
 * sequence of bounded 512 KiB / 1 MiB byte-range requests instead of one unbounded GET that
 * googlevideo paces down to ~15 KB/s. Transparent to ExoPlayer.
 */
@OptIn(UnstableApi::class)
class ChunkedMusicDataSource(
    private val upstream: DataSource,
    private val defaultChunkBytes: Long = DEFAULT_STREAM_CHUNK_BYTES
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var chunkRemaining = 0L
    private var chunkOpen = false
    private var rangeBytes = defaultChunkBytes
    private var passthrough = false

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseSpec = dataSpec
        position = dataSpec.position
        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        if (total == null || total <= 0L) {
            passthrough = true
            chunkOpen = true
            return try {
                upstream.open(dataSpec)
            } catch (e: Exception) {
                if (e !is InterruptedIOException && e is MusicHttpRefusedException) {
                    MusicStreamRegistry.onPlaybackRefused(e.url, e.responseCode)
                }
                throw e
            }
        }

        passthrough = false
        val end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            total
        } else {
            minOf(total, position + dataSpec.length)
        }
        bytesRemaining = (end - position).coerceAtLeast(0L)
        rangeBytes = minOf(defaultChunkBytes, MusicPlayerClient.rangeBytesFor(dataSpec.uri.toString()))
        if (bytesRemaining > 0L) {
            openNextChunk()
        }
        return bytesRemaining
    }

    private fun openNextChunk() {
        val length = minOf(rangeBytes, bytesRemaining)
        val spec = requireNotNull(baseSpec).buildUpon()
            .setPosition(position)
            .setLength(length)
            .build()
        try {
            upstream.open(spec)
        } catch (e: Exception) {
            if (e !is InterruptedIOException && e is MusicHttpRefusedException) {
                MusicStreamRegistry.onPlaybackRefused(e.url, e.responseCode)
            }
            throw e
        }
        chunkRemaining = length
        chunkOpen = true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT

        repeat(MAX_EMPTY_RANGES) {
            if (chunkRemaining <= 0L) {
                closeChunk()
                if (bytesRemaining <= 0L) return C.RESULT_END_OF_INPUT
                openNextChunk()
            }
            val maxRead = minOf(length.toLong(), chunkRemaining).toInt()
            val read = upstream.read(buffer, offset, maxRead)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                bytesRemaining -= read
                return read
            }
            chunkRemaining = 0L
        }
        return C.RESULT_END_OF_INPUT
    }

    private fun closeChunk() {
        if (chunkOpen) {
            runCatching { upstream.close() }
            chunkOpen = false
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeChunk()
        baseSpec = null
        bytesRemaining = 0L
        chunkRemaining = 0L
    }

    companion object {
        const val DEFAULT_STREAM_CHUNK_BYTES = 1024L * 1024L
        private const val MAX_EMPTY_RANGES = 3
    }

    class Factory(
        private val upstream: DataSource.Factory,
        private val defaultChunkBytes: Long = DEFAULT_STREAM_CHUNK_BYTES
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedMusicDataSource(upstream.createDataSource(), defaultChunkBytes)
    }
}

/**
 * Combined Media3 DataSource.Factory handling BOTH:
 * - Local files (`file://`, `content://`, `asset://`) via DefaultDataSource
 * - HTTP/HTTPS streams via ResolvingDataSource -> ChunkedMusicDataSource -> OkHttpMusicDataSource
 *   so googlevideo streams always carry their matching client headers and 512K/1M range chunking.
 */
@OptIn(UnstableApi::class)
class KuroMusicDataSourceFactory(
    context: Context
) : DataSource.Factory {
    private val appContext = context.applicationContext
    private val localFactory = DefaultDataSource.Factory(appContext)
    private val httpFactory = ResolvingDataSource.Factory(
        ChunkedMusicDataSource.Factory(
            OkHttpMusicDataSource.Factory(MusicStreamRegistry.sharedStreamClient),
            ChunkedMusicDataSource.DEFAULT_STREAM_CHUNK_BYTES
        )
    ) { dataSpec ->
        val rawUrl = dataSpec.uri.toString()
        val headers = MusicStreamRegistry.headersForUrl(rawUrl)
        if (headers.isEmpty()) {
            dataSpec
        } else {
            val merged = LinkedHashMap<String, String>(headers.size + dataSpec.httpRequestHeaders.size)
            merged.putAll(dataSpec.httpRequestHeaders)
            merged.putAll(headers)
            dataSpec.buildUpon()
                .setHttpRequestHeaders(merged)
                .build()
        }
    }

    override fun createDataSource(): DataSource {
        val httpSource = httpFactory.createDataSource()
        val localSource = localFactory.createDataSource()
        return object : DataSource {
            private var active: DataSource? = null

            override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                httpSource.addTransferListener(transferListener)
                localSource.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val scheme = dataSpec.uri.scheme?.lowercase(Locale.ROOT).orEmpty()
                val chosen = if (scheme == "http" || scheme == "https") httpSource else localSource
                active = chosen
                return chosen.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
            }

            override fun getUri(): Uri? = active?.uri

            override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()

            override fun close() {
                active?.close()
                active = null
            }
        }
    }
}
