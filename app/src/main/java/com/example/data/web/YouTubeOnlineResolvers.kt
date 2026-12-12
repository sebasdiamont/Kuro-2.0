package com.example.data.web

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Multi-service online resolver for YouTube videos.
 * Never depends on a single provider: races YouTube InnerTube (iOS / Android VR / TV Embedded),
 * Piped API instances, Invidious API instances, Cobalt mirrors, OceanSaver/Loader.to cloud muxers,
 * and watch-page ytInitialPlayerResponse extraction, verifying stream reachability before returning.
 */
object YouTubeOnlineResolvers {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private const val WEB_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val IOS_INNERTUBE_UA =
        "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X; en_US)"
    private const val ANDROID_VR_UA =
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; Quest 3 Build/SQ3A.220605.009.A1) gzip"

    private val PIPED_INSTANCES = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://pipedapi.ducks.party",
        "https://pipedapi.leptons.xyz",
        "https://pipedapi.darkness.services"
    )

    private val INVIDIOUS_INSTANCES = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://yewtu.be",
        "https://invidious.jing.rocks",
        "https://iv.datura.network",
        "https://invidious.privacyredirect.com"
    )

    private val OCEANSAVER_HOSTS = listOf(
        "https://ab.cococduc.com",
        "https://p.oceansaver.in"
    )

    private val YT_ID_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")

    fun extractYouTubeVideoId(rawUrl: String): String? {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return null
        val parsed = runCatching { URL(clean) }.getOrNull() ?: return null
        val host = parsed.host.lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.")
        if (!host.endsWith("youtube.com") && host != "youtu.be" && host != "youtube-nocookie.com") {
            return null
        }

        if (host == "youtu.be") {
            val seg = parsed.path.trim('/').substringBefore('/')
            if (YT_ID_REGEX.matches(seg)) return seg
        }

        val query = parsed.query.orEmpty()
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx > 0 && pair.substring(0, idx) == "v") {
                val candidate = pair.substring(idx + 1).trim()
                if (YT_ID_REGEX.matches(candidate)) return candidate
            }
        }

        val segments = parsed.path.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.size >= 2 && segments[0] in setOf("shorts", "embed", "live", "v")) {
            val candidate = segments[1]
            if (YT_ID_REGEX.matches(candidate)) return candidate
        }
        return null
    }

    fun canonicalWatchUrl(videoId: String): String =
        "https://www.youtube.com/watch?v=$videoId"

    suspend fun resolveYouTubeVideo(
        rawUrl: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? = coroutineScope {
        val videoId = extractYouTubeVideoId(rawUrl) ?: return@coroutineScope null
        val canonicalUrl = canonicalWatchUrl(videoId)

        // Tier 1: Race multiple independent online APIs concurrently and take the fastest verified winner
        onStatus("Consultando múltiples servicios en línea para YouTube…")
        val tier1Channel = Channel<ResolvedVideoSource?>(Channel.UNLIMITED)
        val tier1Jobs = listOf(
            launch(Dispatchers.IO) {
                var res: ResolvedVideoSource? = null
                try {
                    res = withTimeoutOrNull(9_000L) { queryInnerTubePool(videoId, canonicalUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                } finally {
                    tier1Channel.trySend(res)
                }
            },
            launch(Dispatchers.IO) {
                var res: ResolvedVideoSource? = null
                try {
                    res = withTimeoutOrNull(9_000L) { queryPipedPool(videoId, canonicalUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                } finally {
                    tier1Channel.trySend(res)
                }
            },
            launch(Dispatchers.IO) {
                var res: ResolvedVideoSource? = null
                try {
                    res = withTimeoutOrNull(9_000L) { queryInvidiousPool(videoId, canonicalUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                } finally {
                    tier1Channel.trySend(res)
                }
            },
            launch(Dispatchers.IO) {
                var res: ResolvedVideoSource? = null
                try {
                    res = withTimeoutOrNull(9_500L) { cobaltResolver(canonicalUrl, "YouTube") }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                } finally {
                    tier1Channel.trySend(res)
                }
            }
        )

        var winner: ResolvedVideoSource? = null
        var unverifiedFallback: ResolvedVideoSource? = null
        withTimeoutOrNull(11_000L) {
            for (i in tier1Jobs.indices) {
                val candidate = tier1Channel.receive() ?: continue
                val expanded = runCatching {
                    WebPageVideoScanner.expandHlsVariants(candidate.videos, canonicalUrl, WEB_UA)
                }.getOrDefault(candidate.videos)
                val isCobaltOrCloud = candidate.serviceUsed.contains("Cobalt", ignoreCase = true) ||
                    candidate.serviceUsed.contains("Cloud", ignoreCase = true)
                if (isCobaltOrCloud) {
                    winner = candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = expanded)
                    break
                }
                val verified = filterVerifiedVideoItems(expanded)
                if (verified.isNotEmpty()) {
                    winner = candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = verified)
                    break
                } else if (unverifiedFallback == null && expanded.any { it.options.isNotEmpty() }) {
                    unverifiedFallback = candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = expanded)
                }
            }
        }
        tier1Jobs.forEach { it.cancel() }
        if (winner != null) return@coroutineScope winner

        // Tier 2: Cloud server-side YouTube muxer services (OceanSaver / Loader.to) + Watch HTML extractor
        onStatus("Probando servidores alternativos de descarga YouTube…")
        val tier2Tasks = listOf(
            async(Dispatchers.IO) {
                try {
                    withTimeoutOrNull(18_000L) { queryOceanSaverPool(videoId, canonicalUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            },
            async(Dispatchers.IO) {
                try {
                    withTimeoutOrNull(9_000L) { queryWatchHtmlPlayer(videoId, canonicalUrl) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            }
        )
        val tier2Candidates = tier2Tasks.awaitAll().filterNotNull()
        for (candidate in tier2Candidates) {
            val expanded = runCatching {
                WebPageVideoScanner.expandHlsVariants(candidate.videos, canonicalUrl, WEB_UA)
            }.getOrDefault(candidate.videos)
            val isCloud = candidate.serviceUsed.contains("Cloud", ignoreCase = true)
            if (isCloud) {
                return@coroutineScope candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = expanded)
            }
            val verified = filterVerifiedVideoItems(expanded)
            if (verified.isNotEmpty()) {
                return@coroutineScope candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = verified)
            } else if (unverifiedFallback == null && expanded.any { it.options.isNotEmpty() }) {
                unverifiedFallback = candidate.copy(pageUrl = canonicalUrl, platform = "YouTube", videos = expanded)
            }
        }

        unverifiedFallback
    }

    private suspend fun filterVerifiedVideoItems(items: List<DetectedWebVideoItem>): List<DetectedWebVideoItem> =
        coroutineScope {
            val verifiedItems = mutableListOf<DetectedWebVideoItem>()
            for (item in items) {
                if (item.options.isEmpty()) continue
                val toProbe = item.options.take(6)
                val headProbes = toProbe.map { opt ->
                    async(Dispatchers.IO) {
                        opt to isStreamReachable(opt)
                    }
                }.awaitAll()
                val topWorking = headProbes.filter { it.second }.map { it.first }
                if (topWorking.isNotEmpty()) {
                    val remaining = item.options.drop(toProbe.size)
                    verifiedItems.add(item.copy(options = topWorking + remaining))
                }
            }
            verifiedItems
        }

    private fun isStreamReachable(option: VideoQualityOption): Boolean {
        val raw = option.downloadUrl.trim()
        if (!raw.startsWith("http")) return false
        if (raw.contains("/tunnel")) return true
        return runCatching {
            var curUrl = raw
            val ua = option.userAgent.ifBlank { WEB_UA }
            var hop = 0
            while (hop < 5) {
                hop++
                val conn = (URL(curUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = if (option.isHls) "GET" else "HEAD"
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Accept", "*/*")
                    if (option.referer.isNotBlank()) setRequestProperty("Referer", option.referer)
                    if (option.cookies.isNotBlank()) setRequestProperty("Cookie", option.cookies)
                    option.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return false
                        curUrl = URL(URL(curUrl), loc).toString()
                        continue
                    }
                    if (code == 200 || code == 206) {
                        if (option.isHls) {
                            val snippet = conn.inputStream.bufferedReader().readText().take(256)
                            return snippet.contains("#EXTM3U", ignoreCase = true)
                        }
                        val ct = conn.contentType?.lowercase(Locale.ROOT).orEmpty()
                        return !ct.contains("text/html")
                    }
                    if (code == 405 || code == 501) return true
                    return false
                } finally {
                    conn.disconnect()
                }
            }
            false
        }.getOrDefault(false)
    }

    // =========================================================================
    // 1. YouTube InnerTube Player API (IOS, ANDROID_VR, TVHTML5_SIMPLY_EMBEDDED)
    // =========================================================================

    private data class InnerTubeClientSpec(
        val label: String,
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null,
        val androidSdkVersion: Int? = null
    )

    private val INNERTUBE_CLIENTS = listOf(
        InnerTubeClientSpec(
            label = "YouTube iOS API",
            clientName = "IOS",
            clientVersion = "19.45.4",
            clientIdHeader = "5",
            userAgent = IOS_INNERTUBE_UA,
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.1.0.22B83"
        ),
        InnerTubeClientSpec(
            label = "YouTube VR API",
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            clientIdHeader = "28",
            userAgent = ANDROID_VR_UA,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L",
            androidSdkVersion = 32
        ),
        InnerTubeClientSpec(
            label = "YouTube Embedded API",
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientIdHeader = "85",
            userAgent = WEB_UA
        )
    )

    private suspend fun queryInnerTubePool(videoId: String, watchUrl: String): ResolvedVideoSource? = coroutineScope {
        val results = INNERTUBE_CLIENTS.map { spec ->
            async(Dispatchers.IO) {
                val payload = buildInnerTubeRequestJson(videoId, spec)
                val body = postJson(
                    endpoint = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                    jsonBody = payload,
                    userAgent = spec.userAgent,
                    extraHeaders = mapOf(
                        "Origin" to "https://www.youtube.com",
                        "Referer" to watchUrl,
                        "X-YouTube-Client-Name" to spec.clientIdHeader,
                        "X-YouTube-Client-Version" to spec.clientVersion
                    )
                ) ?: return@async null
                parseInnerTubePlayerJson(
                    rawJson = body,
                    watchUrl = watchUrl,
                    clientUserAgent = spec.userAgent,
                    serviceLabel = spec.label
                )
            }
        }.awaitAll().filterNotNull()

        results.firstOrNull { src -> src.videos.firstOrNull()?.options?.any { it.isHls } == true }
            ?: results.firstOrNull()
    }

    private fun buildInnerTubeRequestJson(videoId: String, spec: InnerTubeClientSpec): String {
        val clientFields = buildList {
            add(""""clientName":"${spec.clientName}"""")
            add(""""clientVersion":"${spec.clientVersion}"""")
            add(""""hl":"es"""")
            add(""""gl":"US"""")
            spec.deviceMake?.let { add(""""deviceMake":"$it"""") }
            spec.deviceModel?.let { add(""""deviceModel":"$it"""") }
            spec.osName?.let { add(""""osName":"$it"""") }
            spec.osVersion?.let { add(""""osVersion":"$it"""") }
            spec.androidSdkVersion?.let { add(""""androidSdkVersion":$it""") }
        }.joinToString(",")

        val thirdParty = if (spec.clientName == "TVHTML5_SIMPLY_EMBEDDED_PLAYER") {
            ""","thirdParty":{"embedUrl":"https://www.youtube.com/"}"""
        } else ""

        return """{"videoId":"$videoId","context":{"client":{$clientFields}$thirdParty},"playbackContext":{"contentPlaybackContext":{"html5Preference":"HTML5_PREF_WANTS"}},"contentCheckOk":true,"racyCheckOk":true}"""
    }

    fun parseInnerTubePlayerJson(
        rawJson: String,
        watchUrl: String,
        clientUserAgent: String = IOS_INNERTUBE_UA,
        serviceLabel: String = "YouTube InnerTube"
    ): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val playStatus = root["playabilityStatus"]?.jsonObject?.str("status").orEmpty()
            if (playStatus.isNotBlank() && playStatus != "OK" && playStatus != "LIVE_STREAM_OFFLINE") {
                return null
            }

            val details = root["videoDetails"]?.jsonObject
            val title = details?.str("title")?.takeIf { it.isNotBlank() } ?: "Vídeo de YouTube"
            val author = details?.str("author").orEmpty()
            val lengthSec = details?.str("lengthSeconds")?.toLongOrNull() ?: 0L
            val thumb = details?.get("thumbnail")?.jsonObject
                ?.get("thumbnails")?.jsonArray
                ?.lastOrNull()?.jsonObject?.str("url").orEmpty()

            val streaming = root["streamingData"]?.jsonObject ?: return null
            val options = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seenUrls = HashSet<String>()

            // Muxed formats (contain both video + audio)
            val muxedArr = streaming["formats"]?.jsonArray
            muxedArr?.forEachIndexed { idx, el ->
                val fmt = el.jsonObject
                val directUrl = fmt.str("url").orEmpty().trim()
                if (!directUrl.startsWith("http") || !seenUrls.add(directUrl)) return@forEachIndexed
                val mimeFull = fmt.str("mimeType").orEmpty()
                val mime = mimeFull.substringBefore(';').trim().ifBlank { "video/mp4" }
                val ext = if (mime.contains("webm")) "webm" else "mp4"
                val height = fmt.int("height") ?: 0
                val width = fmt.int("width") ?: 0
                val qLabel = fmt.str("qualityLabel").orEmpty().ifBlank {
                    if (height > 0) "${height}p" else "Estándar"
                }
                val sizeBytes = fmt.str("contentLength")?.toLongOrNull() ?: fmt.long("contentLength") ?: -1L
                val rank = height.takeIf { it > 0 } ?: 360
                options.add(
                    (rank + 50) to VideoQualityOption(
                        id = "yt_mux_$idx",
                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = if (width > 0 && height > 0) "${width}x${height}" else "",
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = directUrl,
                        userAgent = clientUserAgent,
                        fileSizeBytes = sizeBytes
                    )
                )
            }

            // HLS Master Playlist (usually 1080p/720p/480p/360p WITH audio!)
            val hlsUrl = streaming.str("hlsManifestUrl").orEmpty().trim()
            if (hlsUrl.startsWith("http") && seenUrls.add(hlsUrl)) {
                options.add(
                    1085 to VideoQualityOption(
                        id = "yt_hls_master",
                        label = "HD / Full HD · HLS",
                        qualityLabel = "HLS HD",
                        ext = "mp4",
                        mimeType = "application/x-mpegURL",
                        downloadUrl = hlsUrl,
                        userAgent = clientUserAgent,
                        isHls = true
                    )
                )
            }

            // Adaptive Audio-Only stream (M4A / WebM)
            val adaptiveArr = streaming["adaptiveFormats"]?.jsonArray
            val bestAudio = adaptiveArr
                ?.mapNotNull { el ->
                    val fmt = el.jsonObject
                    val directUrl = fmt.str("url").orEmpty().trim()
                    val mimeFull = fmt.str("mimeType").orEmpty()
                    if (!directUrl.startsWith("http") || !mimeFull.startsWith("audio/")) return@mapNotNull null
                    val bitrate = fmt.int("bitrate") ?: 0
                    val isM4a = mimeFull.contains("mp4") || mimeFull.contains("m4a")
                    Triple(if (isM4a) bitrate + 500_000 else bitrate, fmt, directUrl)
                }
                ?.maxByOrNull { it.first }

            bestAudio?.let { (_, fmt, aUrl) ->
                if (seenUrls.add(aUrl)) {
                    val mimeFull = fmt.str("mimeType").orEmpty()
                    val isM4a = mimeFull.contains("mp4")
                    val ext = if (isM4a) "m4a" else "webm"
                    val mime = if (isM4a) "audio/mp4" else "audio/webm"
                    val sizeBytes = fmt.str("contentLength")?.toLongOrNull() ?: fmt.long("contentLength") ?: -1L
                    options.add(
                        -100 to VideoQualityOption(
                            id = "yt_audio_0",
                            label = "Solo Audio · ${ext.uppercase(Locale.ROOT)}",
                            qualityLabel = "Audio ${ext.uppercase(Locale.ROOT)}",
                            ext = ext,
                            mimeType = mime,
                            downloadUrl = aUrl,
                            userAgent = clientUserAgent,
                            fileSizeBytes = sizeBytes,
                            isAudioOnly = true
                        )
                    )
                }
            }

            if (options.isEmpty()) return null
            val sortedOpts = options.sortedByDescending { it.first }.map { it.second }
            ResolvedVideoSource(
                pageUrl = watchUrl,
                title = title,
                author = author,
                platform = "YouTube",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "yt_it_0",
                        title = title,
                        sourcePageUrl = watchUrl,
                        thumbnailUrl = thumb,
                        durationText = formatSecondsDuration(lengthSec),
                        options = sortedOpts
                    )
                ),
                serviceUsed = serviceLabel
            )
        }.getOrNull()
    }

    // =========================================================================
    // 2. Piped Public API Pool
    // =========================================================================

    private suspend fun queryPipedPool(videoId: String, watchUrl: String): ResolvedVideoSource? = coroutineScope {
        val candidates = PIPED_INSTANCES.map { host ->
            async(Dispatchers.IO) {
                val raw = HighSpeedDownloadEngine.fetchTextFast(
                    urlStr = "$host/streams/$videoId",
                    userAgent = WEB_UA
                ) ?: return@async null
                parsePipedStreamsJson(raw, watchUrl, host)
            }
        }.awaitAll().filterNotNull()
        candidates.firstOrNull()
    }

    fun parsePipedStreamsJson(
        rawJson: String,
        watchUrl: String,
        instanceLabel: String = "Piped API"
    ): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            if (root.str("error")?.isNotBlank() == true && root["videoStreams"] == null && root.str("hls").isNullOrBlank()) {
                return null
            }
            val title = root.str("title").orEmpty().ifBlank { "Vídeo de YouTube" }
            val author = root.str("uploader").orEmpty()
            val thumb = root.str("thumbnailUrl").orEmpty()
            val duration = root.long("duration") ?: 0L

            val options = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seen = HashSet<String>()

            // Keep ONLY muxed streams (videoOnly == false) so downloaded MP4/WebM always has audio
            root["videoStreams"]?.jsonArray?.forEachIndexed { idx, el ->
                val vs = el.jsonObject
                val videoOnly = vs.bool("videoOnly") ?: true
                val u = vs.str("url").orEmpty().trim()
                if (videoOnly || !u.startsWith("http") || !seen.add(u)) return@forEachIndexed
                val qLabel = vs.str("quality").orEmpty().ifBlank { "HD" }
                val format = vs.str("format").orEmpty().lowercase(Locale.ROOT)
                val ext = if (format.contains("webm")) "webm" else "mp4"
                val mime = vs.str("mimeType").orEmpty().substringBefore(';').ifBlank {
                    if (ext == "webm") "video/webm" else "video/mp4"
                }
                val height = Regex("""(\d{3,4})p""").find(qLabel)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 360
                val sizeBytes = vs.long("contentLength") ?: -1L
                options.add(
                    (height + 50) to VideoQualityOption(
                        id = "piped_v_$idx",
                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = u,
                        userAgent = WEB_UA,
                        fileSizeBytes = sizeBytes
                    )
                )
            }

            val hls = root.str("hls").orEmpty().trim()
            if (hls.startsWith("http") && seen.add(hls)) {
                options.add(
                    1085 to VideoQualityOption(
                        id = "piped_hls",
                        label = "HD / Full HD · HLS",
                        qualityLabel = "HLS HD",
                        ext = "mp4",
                        mimeType = "application/x-mpegURL",
                        downloadUrl = hls,
                        userAgent = WEB_UA,
                        isHls = true
                    )
                )
            }

            val bestAudio = root["audioStreams"]?.jsonArray
                ?.mapNotNull { el ->
                    val au = el.jsonObject
                    val u = au.str("url").orEmpty().trim()
                    if (!u.startsWith("http")) return@mapNotNull null
                    val bitrate = au.int("bitrate") ?: 0
                    val fmt = au.str("format").orEmpty().lowercase(Locale.ROOT)
                    val isM4a = fmt.contains("m4a") || fmt.contains("mp4")
                    Triple(if (isM4a) bitrate + 500_000 else bitrate, au, u)
                }?.maxByOrNull { it.first }

            bestAudio?.let { (_, au, u) ->
                if (seen.add(u)) {
                    val fmt = au.str("format").orEmpty().lowercase(Locale.ROOT)
                    val ext = if (fmt.contains("m4a") || fmt.contains("mp4")) "m4a" else "webm"
                    val mime = if (ext == "m4a") "audio/mp4" else "audio/webm"
                    options.add(
                        -100 to VideoQualityOption(
                            id = "piped_audio",
                            label = "Solo Audio · ${ext.uppercase(Locale.ROOT)}",
                            qualityLabel = "Audio ${ext.uppercase(Locale.ROOT)}",
                            ext = ext,
                            mimeType = mime,
                            downloadUrl = u,
                            userAgent = WEB_UA,
                            fileSizeBytes = au.long("contentLength") ?: -1L,
                            isAudioOnly = true
                        )
                    )
                }
            }

            if (options.isEmpty()) return null
            val hostTag = runCatching { URL(instanceLabel).host }.getOrDefault(instanceLabel)
            ResolvedVideoSource(
                pageUrl = watchUrl,
                title = title,
                author = author,
                platform = "YouTube",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "piped_0",
                        title = title,
                        sourcePageUrl = watchUrl,
                        thumbnailUrl = thumb,
                        durationText = formatSecondsDuration(duration),
                        options = options.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Piped ($hostTag)"
            )
        }.getOrNull()
    }

    // =========================================================================
    // 3. Invidious Public API Pool
    // =========================================================================

    private suspend fun queryInvidiousPool(videoId: String, watchUrl: String): ResolvedVideoSource? = coroutineScope {
        val candidates = INVIDIOUS_INSTANCES.map { host ->
            async(Dispatchers.IO) {
                val raw = HighSpeedDownloadEngine.fetchTextFast(
                    urlStr = "$host/api/v1/videos/$videoId?local=true",
                    userAgent = WEB_UA
                ) ?: return@async null
                parseInvidiousVideoJson(raw, watchUrl, host)
            }
        }.awaitAll().filterNotNull()
        candidates.firstOrNull()
    }

    fun parseInvidiousVideoJson(
        rawJson: String,
        watchUrl: String,
        instanceBaseUrl: String
    ): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            if (root.str("error")?.isNotBlank() == true) return null
            val title = root.str("title").orEmpty().ifBlank { "Vídeo de YouTube" }
            val author = root.str("author").orEmpty()
            val lengthSec = root.long("lengthSeconds") ?: 0L
            val thumb = root["videoThumbnails"]?.jsonArray
                ?.firstOrNull()?.jsonObject?.str("url")
                ?.let { resolveRelativeUrl(instanceBaseUrl, it) }
                .orEmpty()

            val options = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seen = HashSet<String>()

            // formatStreams are muxed video+audio MP4/WebM
            root["formatStreams"]?.jsonArray?.forEachIndexed { idx, el ->
                val fs = el.jsonObject
                val rawStreamUrl = fs.str("url").orEmpty().trim()
                val absUrl = resolveRelativeUrl(instanceBaseUrl, rawStreamUrl)
                if (!absUrl.startsWith("http") || !seen.add(absUrl)) return@forEachIndexed
                val qLabel = fs.str("qualityLabel").orEmpty().ifBlank { fs.str("quality").orEmpty().ifBlank { "HD" } }
                val res = fs.str("resolution").orEmpty()
                val container = fs.str("container").orEmpty().ifBlank { "mp4" }
                val mime = fs.str("type").orEmpty().substringBefore(';').ifBlank { "video/$container" }
                val height = Regex("""(\d{3,4})p""").find(qLabel)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 360
                options.add(
                    (height + 50) to VideoQualityOption(
                        id = "inv_fs_$idx",
                        label = "$qLabel · ${container.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = res,
                        ext = container,
                        mimeType = mime,
                        downloadUrl = absUrl,
                        referer = instanceBaseUrl,
                        userAgent = WEB_UA
                    )
                )
            }

            val hlsRaw = root.str("hlsUrl").orEmpty().trim()
            val hlsAbs = resolveRelativeUrl(instanceBaseUrl, hlsRaw)
            if (hlsAbs.startsWith("http") && seen.add(hlsAbs)) {
                options.add(
                    1085 to VideoQualityOption(
                        id = "inv_hls",
                        label = "HD / Full HD · HLS",
                        qualityLabel = "HLS HD",
                        ext = "mp4",
                        mimeType = "application/x-mpegURL",
                        downloadUrl = hlsAbs,
                        referer = instanceBaseUrl,
                        userAgent = WEB_UA,
                        isHls = true
                    )
                )
            }

            val bestAudio = root["adaptiveFormats"]?.jsonArray
                ?.mapNotNull { el ->
                    val af = el.jsonObject
                    val type = af.str("type").orEmpty()
                    if (!type.startsWith("audio/")) return@mapNotNull null
                    val absUrl = resolveRelativeUrl(instanceBaseUrl, af.str("url").orEmpty())
                    if (!absUrl.startsWith("http")) return@mapNotNull null
                    val bitrate = af.str("bitrate")?.toIntOrNull() ?: af.int("bitrate") ?: 0
                    val isM4a = type.contains("mp4") || af.str("container") == "m4a"
                    Triple(if (isM4a) bitrate + 500_000 else bitrate, af, absUrl)
                }?.maxByOrNull { it.first }

            bestAudio?.let { (_, af, aUrl) ->
                if (seen.add(aUrl)) {
                    val container = af.str("container").orEmpty().ifBlank { "m4a" }
                    val ext = if (container == "mp4") "m4a" else container
                    options.add(
                        -100 to VideoQualityOption(
                            id = "inv_audio",
                            label = "Solo Audio · ${ext.uppercase(Locale.ROOT)}",
                            qualityLabel = "Audio ${ext.uppercase(Locale.ROOT)}",
                            ext = ext,
                            mimeType = if (ext == "m4a") "audio/mp4" else "audio/webm",
                            downloadUrl = aUrl,
                            referer = instanceBaseUrl,
                            userAgent = WEB_UA,
                            fileSizeBytes = af.str("clen")?.toLongOrNull() ?: -1L,
                            isAudioOnly = true
                        )
                    )
                }
            }

            if (options.isEmpty()) return null
            val hostTag = runCatching { URL(instanceBaseUrl).host }.getOrDefault(instanceBaseUrl)
            ResolvedVideoSource(
                pageUrl = watchUrl,
                title = title,
                author = author,
                platform = "YouTube",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "inv_0",
                        title = title,
                        sourcePageUrl = watchUrl,
                        thumbnailUrl = thumb,
                        durationText = formatSecondsDuration(lengthSec),
                        options = options.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Invidious ($hostTag)"
            )
        }.getOrNull()
    }

    // =========================================================================
    // 4. OceanSaver / Loader.to Online Cloud Muxer API
    // =========================================================================

    private suspend fun queryOceanSaverPool(videoId: String, watchUrl: String): ResolvedVideoSource? = coroutineScope {
        val encodedUrl = URLEncoder.encode(watchUrl, "UTF-8")
        val formatSpecs = listOf(
            Triple("1080", "1080p Full HD", false),
            Triple("720", "720p HD", false),
            Triple("360", "360p SD", false),
            Triple("mp3", "Audio MP3", true)
        )

        for (host in OCEANSAVER_HOSTS) {
            val resolvedPairs = formatSpecs.map { (fmt, label, isAudio) ->
                async(Dispatchers.IO) {
                    val startRaw = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "$host/ajax/download.php?copyright=0&format=$fmt&url=$encodedUrl",
                        referer = host,
                        userAgent = WEB_UA
                    ) ?: return@async null
                    val startParsed = parseOceanSaverStartJson(startRaw) ?: return@async null
                    val (jobId, metaTitle, metaThumb) = startParsed

                    // Poll progress until server finishes muxing (max ~14s)
                    var downloadUrl: String? = null
                    for (attempt in 0 until 10) {
                        val progRaw = HighSpeedDownloadEngine.fetchTextFast(
                            urlStr = "$host/ajax/progress.php?id=${URLEncoder.encode(jobId, "UTF-8")}",
                            referer = host,
                            userAgent = WEB_UA
                        )
                        val parsedProg = progRaw?.let { parseOceanSaverProgressJson(it) }
                        if (parsedProg != null && parsedProg.first.startsWith("http")) {
                            downloadUrl = parsedProg.first
                            break
                        }
                        if (parsedProg?.second == true) break // explicit failure
                        delay(1_200L)
                    }
                    val finalUrl = downloadUrl ?: return@async null
                    val ext = if (isAudio) "mp3" else "mp4"
                    val mime = if (isAudio) "audio/mpeg" else "video/mp4"
                    Triple(
                        metaTitle,
                        metaThumb,
                        VideoQualityOption(
                            id = "os_$fmt",
                            label = "$label · ${ext.uppercase(Locale.ROOT)}",
                            qualityLabel = label,
                            ext = ext,
                            mimeType = mime,
                            downloadUrl = finalUrl,
                            referer = host,
                            userAgent = WEB_UA,
                            isAudioOnly = isAudio
                        )
                    )
                }
            }.awaitAll().filterNotNull()

            if (resolvedPairs.isNotEmpty()) {
                val title = resolvedPairs.firstNotNullOfOrNull { it.first.takeIf(String::isNotBlank) }
                    ?: "Vídeo de YouTube ($videoId)"
                val thumb = resolvedPairs.firstNotNullOfOrNull { it.second.takeIf(String::isNotBlank) }.orEmpty()
                val hostName = runCatching { URL(host).host }.getOrDefault("Loader.to")
                return@coroutineScope ResolvedVideoSource(
                    pageUrl = watchUrl,
                    title = title,
                    platform = "YouTube",
                    thumbnailUrl = thumb,
                    videos = listOf(
                        DetectedWebVideoItem(
                            id = "os_vid_0",
                            title = title,
                            sourcePageUrl = watchUrl,
                            thumbnailUrl = thumb,
                            options = resolvedPairs.map { it.third }
                        )
                    ),
                    serviceUsed = "Cloud Downloader ($hostName)"
                )
            }
        }
        null
    }

    fun parseOceanSaverStartJson(rawJson: String): Triple<String, String, String>? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val success = root.bool("success") ?: false
            val jobId = root.str("id").orEmpty().trim()
            if (!success || jobId.isBlank()) return null
            val info = root["info"]?.jsonObject
            val title = info?.str("title").orEmpty().trim()
            val image = info?.str("image").orEmpty().trim()
            Triple(jobId, title, image)
        }.getOrNull()
    }

    /** Returns Pair(readyDownloadUrlOrEmpty, isTerminalError). */
    fun parseOceanSaverProgressJson(rawJson: String): Pair<String, Boolean>? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dl = root.str("download_url").orEmpty().trim()
            val text = root.str("text").orEmpty().lowercase(Locale.ROOT)
            val progress = root.int("progress") ?: 0
            val successInt = root.int("success") ?: 0
            val isError = text.contains("error") || text.contains("fail") || (progress >= 1000 && successInt == 0 && dl.isBlank())
            if (dl.startsWith("http")) {
                dl to false
            } else {
                "" to isError
            }
        }.getOrNull()
    }

    // =========================================================================
    // 5. Watch Page ytInitialPlayerResponse Fallback
    // =========================================================================

    private fun queryWatchHtmlPlayer(videoId: String, watchUrl: String): ResolvedVideoSource? {
        return runCatching {
            val html = HighSpeedDownloadEngine.fetchTextFast(
                urlStr = "https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1",
                referer = "https://www.youtube.com/",
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                cookies = "CONSENT=YES+cb.20210328-17-p0.en+FX+999"
            ) ?: return null
            val playerJson = extractYtInitialPlayerResponseJson(html) ?: return null
            parseInnerTubePlayerJson(
                rawJson = playerJson,
                watchUrl = watchUrl,
                clientUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                serviceLabel = "YouTube Web Player"
            )
        }.getOrNull()
    }

    fun extractYtInitialPlayerResponseJson(html: String): String? {
        val markerIdx = html.indexOf("ytInitialPlayerResponse")
        if (markerIdx < 0) return null
        val startBrace = html.indexOf('{', markerIdx)
        if (startBrace < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        val limit = (startBrace + 500_000).coerceAtMost(html.length)
        for (i in startBrace until limit) {
            val ch = html[i]
            if (inString) {
                if (escape) {
                    escape = false
                } else if (ch == '\\') {
                    escape = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(startBrace, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private fun resolveRelativeUrl(baseUrl: String, maybeRelative: String): String {
        val trimmed = maybeRelative.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        return runCatching { URL(URL(baseUrl), trimmed).toString() }.getOrDefault("")
    }

    private fun formatSecondsDuration(totalSec: Long): String {
        if (totalSec <= 0L) return ""
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun postJson(
        endpoint: String,
        jsonBody: String,
        userAgent: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
        return runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", userAgent)
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                    w.write(jsonBody)
                    w.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) return null
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
