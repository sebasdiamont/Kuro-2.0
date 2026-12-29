/*
 * Kuro NewPipe Audio Resolver for Kuro Library 2.0 (GPL-3.0).
 */
package com.example.data.music

import com.example.data.music.bitchord.BitChordHttp
import com.example.data.music.bitchord.BitChordStreamResolver
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.concurrent.TimeUnit

class KuroNewPipeAudioResolver : Downloader() {

    private val client: OkHttpClient by lazy {
        BitChordHttp.client.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Throws(IOException::class)
    override fun execute(request: Request): Response {
        val url = request.url()
        val httpMethod = request.httpMethod()
        val dataToSend = request.dataToSend()
        val headersMap = request.headers()

        val reqBuilder = okhttp3.Request.Builder().url(url)

        val okHeaders = Headers.Builder()
        for ((key, values) in headersMap) {
            for (value in values) {
                okHeaders.add(key, value)
            }
        }
        reqBuilder.headers(okHeaders.build())

        val body = if (dataToSend != null && dataToSend.isNotEmpty()) {
            val contentType = headersMap["Content-Type"]?.firstOrNull() ?: "application/json"
            dataToSend.toRequestBody(contentType.toMediaTypeOrNull())
        } else if (httpMethod.equals("POST", ignoreCase = true)) {
            ByteArray(0).toRequestBody(null)
        } else {
            null
        }

        reqBuilder.method(httpMethod, body)

        val okResponse = client.newCall(reqBuilder.build()).execute()
        val code = okResponse.code
        val message = okResponse.message
        val responseBody = okResponse.body?.string().orEmpty()
        val latestUrl = okResponse.request.url.toString()

        val respHeaders = mutableMapOf<String, MutableList<String>>()
        for (name in okResponse.headers.names()) {
            respHeaders[name] = okResponse.headers.values(name).toMutableList()
        }

        return Response(code, message, respHeaders, responseBody, latestUrl)
    }

    companion object {
        @Volatile
        private var initialized = false

        fun init() {
            if (!initialized) {
                runCatching {
                    NewPipe.init(BitChordStreamResolver.getExtractorDownloader())
                    initialized = true
                }.onFailure {
                    runCatching {
                        NewPipe.init(KuroNewPipeAudioResolver())
                        initialized = true
                    }
                }
            }
        }

        fun resolveAudioUrl(videoIdOrUrl: String): ResolvedMusicStream? {
            return runCatching {
                init()
                val url = if (videoIdOrUrl.startsWith("http")) {
                    videoIdOrUrl
                } else {
                    "https://www.youtube.com/watch?v=$videoIdOrUrl"
                }
                val info = StreamInfo.getInfo(ServiceList.YouTube, url)
                val audioStreams = info.audioStreams.orEmpty()
                val best = audioStreams.maxByOrNull { it.averageBitrate } ?: audioStreams.firstOrNull()
                if (best != null && best.content.isNotBlank()) {
                    ResolvedMusicStream(
                        url = best.content,
                        codecLabel = best.format?.name ?: "AAC/Opus",
                        bitrateKbps = best.averageBitrate,
                        clientName = "NewPipeExtractor"
                    )
                } else {
                    null
                }
            }.getOrNull()
        }
    }
}
