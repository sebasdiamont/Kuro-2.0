/*
 * Adapted from BitChord's GPL-3.0 stream-resolution fallback:
 * https://github.com/kushagrasinghx/BitChord
 */
package com.example.data.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response as NewPipeResponse
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object KuroNewPipeAudioResolver {

    private const val NEXT_ENDPOINT = "/youtubei/v1/next"
    private const val EMPTY_NEXT_RESPONSE =
        """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private const val PROBE_BYTES = 2_048L
    private const val EXTRACTION_TIMEOUT_MS = 30_000L

    private val initLock = Any()
    private val extractionDeadlineMs = ThreadLocal<Long?>()

    @Volatile
    private var initialized = false

    private val extractorClient: OkHttpClient by lazy {
        MusicStreamRegistry.sharedStreamClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val downloader by lazy {
        object : Downloader() {
            override fun execute(request: NewPipeRequest): NewPipeResponse {
                if (NEXT_ENDPOINT in request.url()) {
                    return NewPipeResponse(
                        200,
                        "OK",
                        emptyMap(),
                        EMPTY_NEXT_RESPONSE,
                        request.url()
                    )
                }

                val builder = okhttp3.Request.Builder()
                    .url(request.url())
                    .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
                var hasUserAgent = false
                request.headers().forEach { (name, values) ->
                    if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                        hasUserAgent = true
                    }
                    values.forEach { value -> builder.addHeader(name, value) }
                }
                if (!hasUserAgent) builder.header("User-Agent", DEFAULT_USER_AGENT)

                val call = extractorClient.newCall(builder.build())
                extractionDeadlineMs.get()?.let { deadline ->
                    val remainingMs = deadline - System.currentTimeMillis()
                    if (remainingMs <= 0L) {
                        throw java.net.SocketTimeoutException("NewPipe audio extraction timed out")
                    }
                    call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS)
                }

                return call.execute().use { response ->
                    NewPipeResponse(
                        response.code,
                        response.message,
                        response.headers.toMultimap(),
                        response.body?.string().orEmpty(),
                        response.request.url.toString()
                    )
                }
            }
        }
    }

    suspend fun resolve(videoId: String): ResolvedMusicStream? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        ensureInitialized()
        extractionDeadlineMs.set(System.currentTimeMillis() + EXTRACTION_TIMEOUT_MS)
        try {
            val extractor = ServiceList.YouTube.getStreamExtractor(
                "https://www.youtube.com/watch?v=$videoId"
            )
            extractor.fetchPage()

            val audio = extractor.audioStreams
                .asSequence()
                .filter {
                    it.content.isNotBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .maxByOrNull { it.averageBitrate }
                ?: return@withContext null

            val url = audio.content
            val client = MusicPlayerClient.forStreamUrl(url)
            val headers = client.mediaHeaders()
            if (!probe(url, headers)) return@withContext null

            val bitrateKbps = (audio.averageBitrate / 1000).coerceAtLeast(0)
            val codec = when {
                audio.format?.mimeType.orEmpty().contains("opus", ignoreCase = true) -> "Opus"
                audio.format?.mimeType.orEmpty().contains("mp4a", ignoreCase = true) ||
                    audio.format?.mimeType.orEmpty().contains("audio/mp4", ignoreCase = true) -> "AAC"
                else -> audio.format?.name ?: "Audio"
            }
            ResolvedMusicStream(
                url = url,
                codecLabel = if (bitrateKbps > 0) "$codec $bitrateKbps" else codec,
                bitrateKbps = bitrateKbps,
                clientName = client.clientName,
                headers = headers
            )
        } finally {
            extractionDeadlineMs.remove()
        }
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                NewPipe.init(downloader)
                initialized = true
            }
        }
    }

    private fun probe(url: String, headers: Map<String, String>): Boolean {
        val request = okhttp3.Request.Builder()
            .url(url)
            .header("Range", "bytes=0-${PROBE_BYTES - 1}")
            .apply {
                headers.forEach { (name, value) ->
                    if (value.isNotBlank()) header(name, value)
                }
            }
            .build()

        return MusicStreamRegistry.probeClient.newCall(request).execute().use { response ->
            if (response.code !in 200..299) return@use false
            val contentType = response.header("Content-Type").orEmpty()
                .substringBefore(';')
                .lowercase(Locale.ROOT)
            if (!contentType.startsWith("audio/")) return@use false
            response.body?.source()?.request(PROBE_BYTES) == true
        }
    }
}
