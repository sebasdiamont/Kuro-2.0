package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Resolves social & web video links (YouTube, Instagram, TikTok, X/Twitter, Reddit, Facebook,
 * Vimeo, Dailymotion, direct MP4/WebM/M3U8, etc.) by probing direct media streams, native
 * platform/HTML JSON endpoints, offscreen WebView stream capture on the target link itself,
 * and finally falling back to live web search for online downloader services.
 */
object OnlineVideoDownloaderService {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject?.str(key: String, fallback: String = ""): String =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }) ?: fallback
    private fun JsonObject?.intVal(key: String, fallback: Int = 0): Int =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() })
            ?: str(key).toIntOrNull()
            ?: fallback
    private fun JsonObject?.longVal(key: String, fallback: Long = 0L): Long =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() })
            ?: str(key).toLongOrNull()
            ?: fallback

    fun normalizeInputUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val extracted = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
            .find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']', '"', '\'')
        if (!extracted.isNullOrBlank()) return extracted
        val bareDomain = Regex(
            """(?:[a-z0-9-]+\.)+[a-z]{2,}(?:/[^\s"'<>]*)?""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']', '"', '\'')
        if (!bareDomain.isNullOrBlank()) return "https://$bareDomain"
        val firstToken = trimmed.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstToken.isBlank() || firstToken.contains(' ')) return ""
        return if (firstToken.startsWith("http://", ignoreCase = true) ||
            firstToken.startsWith("https://", ignoreCase = true)
        ) firstToken else "https://$firstToken"
    }

    fun detectPlatformLabel(url: String): String =
        DynamicWebSearchVideoDownloader.recognizePlatform(url).label

    suspend fun resolveVideoUrl(
        context: Context,
        rawInputUrl: String,
        adGuardEnabled: Boolean = true,
        onStatus: (String) -> Unit = {}
    ): Result<ResolvedVideoSource> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = normalizeInputUrl(rawInputUrl)
            if (cleanUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Pega un enlace de vídeo válido."))
            }
            val platform = detectPlatformLabel(cleanUrl)

            // 1. Direct video file / HLS stream probe
            val looksDirect = WebPageVideoScanner.isLikelyVideoStreamUrl(cleanUrl)
            onStatus("Analizando enlace ($platform)…")
            val directProbe = runCatching {
                HighSpeedDownloadEngine.probeRemoteResource(cleanUrl, userAgent = BROWSER_UA)
            }.getOrNull()
            val mimeLower = directProbe?.mimeType?.lowercase(Locale.ROOT).orEmpty()
            if (looksDirect || mimeLower.startsWith("video/") || mimeLower.contains("mpegurl")) {
                val isHls = cleanUrl.contains(".m3u8", ignoreCase = true) || mimeLower.contains("mpegurl")
                val (ext, mime) = WebPageVideoScanner.inferExtAndMime(cleanUrl, mimeLower)
                val baseItem = DetectedWebVideoItem(
                    id = "direct_0",
                    title = cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Vídeo directo" },
                    sourcePageUrl = cleanUrl,
                    options = listOf(
                        VideoQualityOption(
                            id = "direct_opt_0",
                            label = if (isHls) "HLS Adaptativo · MP4" else "Original · ${ext.uppercase(Locale.ROOT)}",
                            qualityLabel = if (isHls) "HLS Adaptativo" else "Original",
                            ext = ext,
                            mimeType = mime,
                            downloadUrl = directProbe?.finalUrl?.ifBlank { cleanUrl } ?: cleanUrl,
                            fileSizeBytes = directProbe?.contentLength ?: -1L,
                            isHls = isHls
                        )
                    )
                )
                val expanded = if (isHls) WebPageVideoScanner.expandHlsVariants(listOf(baseItem), cleanUrl, BROWSER_UA) else listOf(baseItem)
                return@withContext Result.success(
                    ResolvedVideoSource(
                        pageUrl = cleanUrl,
                        title = expanded.first().title,
                        platform = platform,
                        videos = expanded,
                        serviceUsed = "Descarga directa"
                    )
                )
            }

            // 2. Direct platform endpoints & HTML/JSON metadata extractors (fast, no third-party needed)
            onStatus("Extrayendo vídeo directamente ($platform)…")
            resolveDirectPlatformOrHtml(cleanUrl, platform)?.let { resolved ->
                val expanded = runCatching {
                    WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, DESKTOP_UA)
                }.getOrDefault(resolved.videos)
                if (expanded.any { it.options.isNotEmpty() }) {
                    return@withContext Result.success(resolved.copy(videos = expanded))
                }
            }

            // 3. Offscreen WebView capture directly on the source video URL (catches JS players & XHR streams)
            onStatus("Capturando stream en el enlace ($platform)…")
            resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
                val expanded = runCatching {
                    WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                }.getOrDefault(resolved.videos)
                if (expanded.any { it.options.isNotEmpty() }) {
                    return@withContext Result.success(resolved.copy(videos = expanded))
                }
            }

            // 4. Fallback: dynamic live web search for online video downloader services
            DynamicWebSearchVideoDownloader.resolveViaLiveWebSearch(
                context = context,
                videoUrl = cleanUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )?.let { resolved ->
                return@withContext Result.success(resolved)
            }

            Result.failure(
                IllegalStateException(
                    "No se pudo extraer un stream descargable de $platform automáticamente. " +
                        "Puedes probar una página manual abajo, abrir el enlace en la pestaña Web de Kuro o buscar en Google."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message?.takeIf { it.isNotBlank() }
                        ?: "No se pudo analizar ese enlace en este momento."
                )
            )
        }
    }

    suspend fun resolveWithManualPage(
        context: Context,
        rawVideoUrl: String,
        rawDownloaderPageUrl: String,
        adGuardEnabled: Boolean = true,
        onStatus: (String) -> Unit = {}
    ): Result<ResolvedVideoSource> = withContext(Dispatchers.IO) {
        try {
            val cleanVideoUrl = normalizeInputUrl(rawVideoUrl)
            if (cleanVideoUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Primero pega el enlace del vídeo."))
            }
            val cleanPageUrl = normalizeInputUrl(rawDownloaderPageUrl)
            val parsedPage = runCatching { URL(cleanPageUrl) }.getOrNull()
            val host = parsedPage?.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
            if (cleanPageUrl.isBlank() || host.isBlank() || !host.contains('.')) {
                return@withContext Result.failure(IllegalArgumentException("Pega un enlace válido de una página de descarga."))
            }

            val resolved = DynamicWebSearchVideoDownloader.resolveWithManualDownloaderPage(
                context = context,
                videoUrl = cleanVideoUrl,
                downloaderPageUrl = cleanPageUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )
            if (resolved != null) {
                Result.success(resolved)
            } else {
                Result.failure(
                    IllegalStateException(
                        "No se pudo extraer automáticamente el vídeo desde $host. " +
                            "Puedes abrir esa página en el Navegador Web de Kuro o buscar en Google."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message?.takeIf { it.isNotBlank() }
                        ?: "No se pudo procesar esa página de descarga manual."
                )
            )
        }
    }

    private suspend fun resolveDirectPlatformOrHtml(url: String, platform: String): ResolvedVideoSource? {
        val lower = url.lowercase(Locale.ROOT)
        // Follow shortener redirects first when helpful (redd.it, vm.tiktok.com, dai.ly, fb.watch)
        val expandedUrl = if (lower.contains("redd.it/") || lower.contains("vm.tiktok.com") || lower.contains("vt.tiktok.com") || lower.contains("t.co/") || lower.contains("fb.watch")) {
            runCatching { HighSpeedDownloadEngine.probeRemoteResource(url, userAgent = DESKTOP_UA)?.finalUrl }
                .getOrNull()?.takeIf { it.startsWith("http") } ?: url
        } else url

        when (platform) {
            "YouTube" -> resolveYoutubeDirect(expandedUrl)?.let { return it }
            "X / Twitter" -> resolveTwitterDirect(expandedUrl)?.let { return it }
            "Reddit" -> resolveRedditDirect(expandedUrl)?.let { return it }
            "Vimeo" -> resolveVimeoDirect(expandedUrl)?.let { return it }
            "Dailymotion" -> resolveDailymotionDirect(expandedUrl)?.let { return it }
        }

        return resolveViaHtmlMetadata(expandedUrl, platform)
    }

    internal fun extractYoutubeVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""[?&]v=([a-zA-Z0-9_-]{11})"""),
            Regex("""youtu\.be/([a-zA-Z0-9_-]{11})""", RegexOption.IGNORE_CASE),
            Regex("""youtube\.com/(?:shorts|embed|live|v)/([a-zA-Z0-9_-]{11})""", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            val id = p.find(url)?.groupValues?.getOrNull(1)
            if (!id.isNullOrBlank()) return id
        }
        return null
    }

    private fun resolveYoutubeDirect(url: String): ResolvedVideoSource? {
        val videoId = extractYoutubeVideoId(url) ?: return null
        val clients = listOf(
            Triple("ANDROID", "19.29.37", "com.google.android.youtube/19.29.37 (Linux; U; Android 13) gzip"),
            Triple("IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)"),
            Triple("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", DESKTOP_UA)
        )
        for ((clientName, clientVersion, ua) in clients) {
            val payload = buildJsonObject {
                put("videoId", videoId)
                put("context", buildJsonObject {
                    put("client", buildJsonObject {
                        put("clientName", clientName)
                        put("clientVersion", clientVersion)
                        put("hl", "es")
                        put("gl", "US")
                        if (clientName == "ANDROID") put("androidSdkVersion", 33)
                    })
                    if (clientName.startsWith("TVHTML5")) {
                        put("thirdParty", buildJsonObject { put("embedUrl", "https://www.youtube.com/") })
                    }
                })
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }.toString()

            val resp = httpPostJson(
                targetUrl = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                jsonBody = payload,
                userAgent = ua,
                referer = "https://www.youtube.com/watch?v=$videoId"
            )
            if (!resp.isNullOrBlank()) {
                parseYoutubePlayerResponseJson(resp, url, ua)?.let { return it }
            }
        }

        // Fallback: parse ytInitialPlayerResponse from watch page HTML
        val html = runCatching {
            HighSpeedDownloadEngine.fetchTextFast("https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1", userAgent = DESKTOP_UA)
        }.getOrNull()
        if (!html.isNullOrBlank()) {
            val jsonObjText = extractBalancedJsonObject(html, "ytInitialPlayerResponse")
            if (!jsonObjText.isNullOrBlank()) {
                parseYoutubePlayerResponseJson(jsonObjText, url, DESKTOP_UA)?.let { return it }
            }
        }
        return null
    }

    internal fun parseYoutubePlayerResponseJson(
        jsonStr: String,
        sourceUrl: String,
        userAgent: String = BROWSER_UA
    ): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        val streaming = root["streamingData"].asObj() ?: return@runCatching null
        val details = root["videoDetails"].asObj()
        val title = details.str("title").ifBlank { "Vídeo de YouTube" }
        val durationSec = details.longVal("lengthSeconds", 0L)
        val durationText = if (durationSec > 0L) formatDurationSec(durationSec) else ""
        val thumb = details?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.str("url").orEmpty()

        val options = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seenUrls = hashSetOf<String>()

        fun parseFormatArray(arr: JsonArray?, muxed: Boolean) {
            if (arr == null) return
            for (el in arr) {
                val f = el.asObj() ?: continue
                val dlUrl = f.str("url").trim()
                if (dlUrl.isBlank() || !dlUrl.startsWith("http") || !seenUrls.add(dlUrl)) continue
                val mimeRaw = f.str("mimeType", "video/mp4")
                val mime = mimeRaw.substringBefore(';').trim().ifBlank { "video/mp4" }
                val isAudio = mime.startsWith("audio/")
                if (isAudio && !muxed) {
                    val audioExt = if (mime.contains("webm")) "webm" else "m4a"
                    val bitrateKbps = f.intVal("bitrate", 0) / 1000
                    val label = if (bitrateKbps > 0) "Audio ${bitrateKbps}kbps · ${audioExt.uppercase(Locale.ROOT)}" else "Audio · ${audioExt.uppercase(Locale.ROOT)}"
                    options.add(
                        10 to VideoQualityOption(
                            id = "yt_aud_${options.size}",
                            label = label,
                            qualityLabel = "Audio",
                            ext = audioExt,
                            mimeType = mime,
                            downloadUrl = dlUrl,
                            fileSizeBytes = f.longVal("contentLength", -1L),
                            userAgent = userAgent,
                            referer = sourceUrl,
                            isAudioOnly = true
                        )
                    )
                    continue
                }
                if (!muxed) continue // Keep muxed MP4/WebM streams cleanly playable offline
                val height = f.intVal("height", 0)
                val qLabel = f.str("qualityLabel").ifBlank { if (height > 0) "${height}p" else "SD" }
                val ext = if (mime.contains("webm")) "webm" else "mp4"
                val w = f.intVal("width", 0)
                val resText = if (w > 0 && height > 0) "${w}x$height" else ""
                options.add(
                    (1000 + height) to VideoQualityOption(
                        id = "yt_vid_${options.size}",
                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = dlUrl,
                        fileSizeBytes = f.longVal("contentLength", -1L),
                        userAgent = userAgent,
                        referer = sourceUrl
                    )
                )
            }
        }

        parseFormatArray(streaming["formats"].asArr(), muxed = true)
        val hlsManifest = streaming.str("hlsManifestUrl").trim()
        if (hlsManifest.startsWith("http") && seenUrls.add(hlsManifest)) {
            options.add(
                1500 to VideoQualityOption(
                    id = "yt_hls_${options.size}",
                    label = "HD · HLS",
                    qualityLabel = "HD HLS",
                    ext = "mp4",
                    mimeType = "application/x-mpegURL",
                    downloadUrl = hlsManifest,
                    userAgent = userAgent,
                    referer = sourceUrl,
                    isHls = true
                )
            )
        }
        parseFormatArray(streaming["adaptiveFormats"].asArr(), muxed = false)

        if (options.isEmpty()) return@runCatching null
        val sortedOpts = options.sortedByDescending { it.first }.map { it.second }
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title.take(120),
            platform = "YouTube",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "yt_item_0",
                    title = title.take(120),
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durationText,
                    options = sortedOpts
                )
            ),
            serviceUsed = "Extractor YouTube directo"
        )
    }.getOrNull()

    private fun resolveTwitterDirect(url: String): ResolvedVideoSource? {
        val tweetId = Regex("""/status/(\d+)""").find(url)?.groupValues?.getOrNull(1) ?: return null
        val syndicationUrl = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&token=x"
        val json = runCatching { HighSpeedDownloadEngine.fetchTextFast(syndicationUrl, userAgent = DESKTOP_UA) }.getOrNull()
        if (!json.isNullOrBlank()) {
            parseTwitterSyndicationJson(json, url)?.let { return it }
        }
        return null
    }

    internal fun parseTwitterSyndicationJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        val quoted = root["quoted_tweet"].asObj()
        val mediaArr = root["mediaDetails"].asArr() ?: quoted?.get("mediaDetails").asArr()
        val videoObj = root["video"].asObj() ?: quoted?.get("video").asObj()

        val options = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seen = hashSetOf<String>()
        var thumb = videoObj.str("poster")

        fun addVariants(variants: JsonArray?) {
            if (variants == null) return
            for (el in variants) {
                val v = el.asObj() ?: continue
                val dl = v.str("src").ifBlank { v.str("url") }.trim()
                if (dl.isBlank() || !dl.startsWith("http") || !seen.add(dl)) continue
                val type = v.str("type").ifBlank { v.str("content_type") }.lowercase(Locale.ROOT)
                val isHls = type.contains("mpegurl") || dl.contains(".m3u8", ignoreCase = true)
                val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(dl)
                val bitrate = v.intVal("bitrate", 0)
                val finalRank = if (bitrate > 0) bitrate else rank
                val displayLabel = if (isHls) "HLS Adaptativo" else if (qLabel != "Original") "$qLabel · MP4" else "MP4"
                options.add(
                    finalRank to VideoQualityOption(
                        id = "x_opt_${options.size}",
                        label = displayLabel,
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = "mp4",
                        mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                        downloadUrl = dl,
                        userAgent = DESKTOP_UA,
                        referer = sourceUrl,
                        isHls = isHls
                    )
                )
            }
        }

        addVariants(videoObj?.get("variants").asArr())
        if (mediaArr != null) {
            for (el in mediaArr) {
                val m = el.asObj() ?: continue
                if (thumb.isBlank()) thumb = m.str("media_url_https")
                val vi = m["video_info"].asObj() ?: continue
                addVariants(vi["variants"].asArr())
            }
        }
        if (options.isEmpty()) return@runCatching null

        val user = root["user"].asObj().str("name")
        val text = root.str("text").replace(Regex("""https?://\S+"""), "").trim()
        val title = when {
            text.isNotBlank() && user.isNotBlank() -> "$user: $text"
            text.isNotBlank() -> text
            user.isNotBlank() -> "Vídeo de $user"
            else -> "Vídeo de X / Twitter"
        }.take(120)

        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "X / Twitter",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "x_vid_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    options = options.sortedByDescending { it.first }.map { it.second }
                )
            ),
            serviceUsed = "Extractor X directo"
        )
    }.getOrNull()

    private fun resolveRedditDirect(url: String): ResolvedVideoSource? {
        val postId = Regex("""/comments/([a-z0-9]+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)
            ?: return null
        val jsonUrl = "https://www.reddit.com/comments/$postId.json?raw_json=1"
        val json = runCatching { HighSpeedDownloadEngine.fetchTextFast(jsonUrl, userAgent = "KuroLibrary/2.5 (Android)") }.getOrNull()
        if (!json.isNullOrBlank()) {
            parseRedditPostJson(json, url)?.let { return it }
        }
        return null
    }

    internal fun parseRedditPostJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val listings = lenientJson.parseToJsonElement(jsonStr).asArr() ?: return@runCatching null
        val postData = listings.firstOrNull().asObj()
            ?.get("data").asObj()
            ?.get("children").asArr()
            ?.firstOrNull().asObj()
            ?.get("data").asObj()
            ?: return@runCatching null

        val title = postData.str("title", "Vídeo de Reddit").ifBlank { "Vídeo de Reddit" }.take(120)
        val thumb = postData.str("thumbnail").takeIf { it.startsWith("http") }.orEmpty()
        val media = postData["secure_media"].asObj() ?: postData["media"].asObj()
        val crosspostMedia = postData["crosspost_parent_list"].asArr()
            ?.firstOrNull().asObj()
            ?.let { it["secure_media"].asObj() ?: it["media"].asObj() }
        val redditVideo = media?.get("reddit_video").asObj()
            ?: crosspostMedia?.get("reddit_video").asObj()
            ?: return@runCatching null

        val options = mutableListOf<VideoQualityOption>()
        val hlsUrl = redditVideo.str("hls_url").replace("&amp;", "&").trim()
        val fallbackUrl = redditVideo.str("fallback_url").replace("&amp;", "&").trim()
        val height = redditVideo.intVal("height", 0)
        val width = redditVideo.intVal("width", 0)
        val resText = if (width > 0 && height > 0) "${width}x$height" else ""
        val durSec = redditVideo.longVal("duration", 0L)

        // Prioritize HLS when available because Reddit DASH fallback_url lacks audio track
        if (hlsUrl.startsWith("http")) {
            options.add(
                VideoQualityOption(
                    id = "rd_hls_0",
                    label = if (height > 0) "${height}p con audio · HLS" else "Con audio · HLS",
                    qualityLabel = if (height > 0) "${height}p Audio" else "HLS Audio",
                    resolutionText = resText,
                    ext = "mp4",
                    mimeType = "application/x-mpegURL",
                    downloadUrl = hlsUrl,
                    referer = sourceUrl,
                    isHls = true
                )
            )
        }
        if (fallbackUrl.startsWith("http")) {
            options.add(
                VideoQualityOption(
                    id = "rd_mp4_1",
                    label = if (height > 0) "${height}p · MP4" else "Original · MP4",
                    qualityLabel = if (height > 0) "${height}p" else "MP4",
                    resolutionText = resText,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    downloadUrl = fallbackUrl,
                    referer = sourceUrl
                )
            )
        }
        if (options.isEmpty()) return@runCatching null

        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "Reddit",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "rd_vid_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = if (durSec > 0L) formatDurationSec(durSec) else "",
                    options = options
                )
            ),
            serviceUsed = "Extractor Reddit directo"
        )
    }.getOrNull()

    private fun resolveVimeoDirect(url: String): ResolvedVideoSource? {
        val vidId = Regex("""vimeo\.com/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\d+)""").find(url)
            ?.groupValues?.getOrNull(1) ?: return null
        val configUrl = "https://player.vimeo.com/video/$vidId/config"
        val json = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(configUrl, referer = url, userAgent = DESKTOP_UA)
        }.getOrNull() ?: return null

        return runCatching {
            val root = lenientJson.parseToJsonElement(json).asObj() ?: return@runCatching null
            val videoObj = root["video"].asObj()
            val title = videoObj.str("title").ifBlank { "Vídeo de Vimeo" }.take(120)
            val thumbs = videoObj?.get("thumbs").asObj()
            val thumb = thumbs.str("base").ifBlank { thumbs.str("640") }
            val files = root["request"].asObj()?.get("files").asObj() ?: return@runCatching null
            val opts = mutableListOf<Pair<Int, VideoQualityOption>>()

            val progressive = files["progressive"].asArr()
            if (progressive != null) {
                for ((i, el) in progressive.withIndex()) {
                    val p = el.asObj() ?: continue
                    val dl = p.str("url").trim()
                    if (!dl.startsWith("http")) continue
                    val q = p.str("quality", "HD")
                    val h = p.intVal("height", 0)
                    val w = p.intVal("width", 0)
                    opts.add(
                        h to VideoQualityOption(
                            id = "vimeo_p_$i",
                            label = "$q · MP4",
                            qualityLabel = q,
                            resolutionText = if (w > 0 && h > 0) "${w}x$h" else "",
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = dl,
                            referer = url,
                            userAgent = DESKTOP_UA
                        )
                    )
                }
            }
            val hls = files["hls"].asObj()
            val defaultCdn = hls.str("default_cdn")
            val hlsUrl = hls?.get("cdns").asObj()?.get(defaultCdn).asObj().str("url")
            if (hlsUrl.startsWith("http")) {
                opts.add(
                    10 to VideoQualityOption(
                        id = "vimeo_hls",
                        label = "HLS Adaptativo",
                        qualityLabel = "HLS",
                        ext = "mp4",
                        mimeType = "application/x-mpegURL",
                        downloadUrl = hlsUrl,
                        referer = url,
                        userAgent = DESKTOP_UA,
                        isHls = true
                    )
                )
            }
            if (opts.isEmpty()) return@runCatching null
            ResolvedVideoSource(
                pageUrl = url,
                title = title,
                platform = "Vimeo",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "vimeo_0",
                        title = title,
                        sourcePageUrl = url,
                        thumbnailUrl = thumb,
                        options = opts.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Extractor Vimeo directo"
            )
        }.getOrNull()
    }

    private fun resolveDailymotionDirect(url: String): ResolvedVideoSource? {
        val vidId = Regex("""(?:dailymotion\.com/(?:video|embed/video)/|dai\.ly/)([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return null
        val json = runCatching {
            HighSpeedDownloadEngine.fetchTextFast("https://www.dailymotion.com/player/metadata/video/$vidId", referer = url, userAgent = DESKTOP_UA)
        }.getOrNull() ?: return null

        return runCatching {
            val root = lenientJson.parseToJsonElement(json).asObj() ?: return@runCatching null
            val title = root.str("title", "Vídeo de Dailymotion").ifBlank { "Vídeo de Dailymotion" }.take(120)
            val thumb = root["posters"].asObj().str("720")
            val qualities = root["qualities"].asObj() ?: return@runCatching null
            val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
            for ((key, value) in qualities) {
                val arr = value.asArr() ?: continue
                for ((i, el) in arr.withIndex()) {
                    val qObj = el.asObj() ?: continue
                    val dl = qObj.str("url").trim()
                    if (!dl.startsWith("http")) continue
                    val type = qObj.str("type").lowercase(Locale.ROOT)
                    val isHls = type.contains("mpegurl") || dl.contains(".m3u8", true)
                    val rank = key.toIntOrNull() ?: if (key.equals("auto", true)) 900 else 100
                    opts.add(
                        rank to VideoQualityOption(
                            id = "dm_${key}_$i",
                            label = if (key.equals("auto", true)) "HLS Adaptativo" else "${key}p",
                            qualityLabel = if (key.equals("auto", true)) "HLS" else "${key}p",
                            ext = "mp4",
                            mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                            downloadUrl = dl,
                            referer = url,
                            userAgent = DESKTOP_UA,
                            isHls = isHls
                        )
                    )
                }
            }
            if (opts.isEmpty()) return@runCatching null
            ResolvedVideoSource(
                pageUrl = url,
                title = title,
                platform = "Dailymotion",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "dm_0",
                        title = title,
                        sourcePageUrl = url,
                        thumbnailUrl = thumb,
                        options = opts.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Extractor Dailymotion directo"
            )
        }.getOrNull()
    }

    private fun resolveViaHtmlMetadata(url: String, platform: String): ResolvedVideoSource? {
        val uas = listOf(
            DESKTOP_UA,
            BROWSER_UA,
            "Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)"
        )
        for (ua in uas) {
            val parsed = runCatching {
                val html = HighSpeedDownloadEngine.fetchTextFast(url, userAgent = ua) ?: return@runCatching null
                if (html.length < 100) return@runCatching null

                val title = Regex("""<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)
                    ?: Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)
                    ?: "$platform Video"

                val thumb = Regex("""<meta[^>]+(?:property|name)=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1).orEmpty()

                val candidateUrls = linkedSetOf<String>()
                val ogVidPatterns = listOf(
                    Regex("""<meta[^>]+(?:property|name)=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                    Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']og:video(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
                    Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                    Regex(""""(?:playAddr|downloadAddr|video_url|playable_url_quality_hd|playable_url|contentUrl|hd_src|sd_src|browser_native_hd_url|browser_native_sd_url|fallback_url|hls_url)"\s*:\s*"(https?:[^"]+)"""", RegexOption.IGNORE_CASE),
                    Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.(?:mp4|m3u8|webm)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
                )
                ogVidPatterns.forEach { re ->
                    re.findAll(html).take(16).forEach { m ->
                        val raw = m.groupValues.lastOrNull { it.startsWith("http") } ?: m.value
                        val unescaped = raw
                            .replace("\\u002F", "/")
                            .replace("\\u0026", "&")
                            .replace("\\/", "/")
                            .replace("&amp;", "&")
                            .trim()
                        if (WebPageVideoScanner.isLikelyVideoStreamUrl(unescaped)) {
                            candidateUrls.add(unescaped)
                        }
                    }
                }
                if (candidateUrls.isEmpty()) return@runCatching null

                val opts = candidateUrls.mapIndexed { idx, vUrl ->
                    val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(vUrl)
                    val (ext, mime) = WebPageVideoScanner.inferExtAndMime(vUrl)
                    val isHls = vUrl.contains(".m3u8", ignoreCase = true)
                    rank to VideoQualityOption(
                        id = "html_opt_$idx",
                        label = "$qLabel · ${if (isHls) "HLS" else ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = vUrl,
                        referer = url,
                        userAgent = ua,
                        isHls = isHls
                    )
                }.sortedByDescending { it.first }.map { it.second }

                ResolvedVideoSource(
                    pageUrl = url,
                    title = title.trim().take(120),
                    platform = platform,
                    thumbnailUrl = thumb,
                    videos = listOf(
                        DetectedWebVideoItem(
                            id = "html_vid_0",
                            title = title.trim().take(120),
                            sourcePageUrl = url,
                            thumbnailUrl = thumb,
                            options = opts
                        )
                    ),
                    serviceUsed = "Extractor directo ($platform)"
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private suspend fun resolveViaOffscreenWebView(
        context: Context,
        targetUrl: String,
        platform: String,
        adGuardEnabled: Boolean
    ): ResolvedVideoSource? {
        val scanResult = runCatching {
            withTimeoutOrNull(22_000L) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<Pair<String?, List<SniffedVideoStream>>> { cont ->
                        val handler = Handler(Looper.getMainLooper())
                        val finished = AtomicBoolean(false)
                        val scheduledScan = AtomicBoolean(false)
                        val sniffed = Collections.synchronizedList(mutableListOf<SniffedVideoStream>())

                        val attached = runCatching {
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
                        }.getOrNull()
                        if (attached == null) {
                            if (cont.isActive) cont.resume(null to emptyList())
                            return@suspendCancellableCoroutine
                        }
                        val webView = attached.webView

                        fun complete(rawJson: String?) {
                            if (!finished.compareAndSet(false, true)) return
                            handler.post {
                                runCatching { handler.removeCallbacksAndMessages(null) }
                                runCatching { attached.cleanup() }
                            }
                            if (cont.isActive) cont.resume(rawJson to sniffed.toList())
                        }

                        cont.invokeOnCancellation { complete(null) }

                        fun scheduleMultiPoll(attemptIndex: Int, delaysMs: LongArray) {
                            if (finished.get() || attemptIndex >= delaysMs.size) return
                            handler.postDelayed({
                                if (finished.get()) return@postDelayed
                                runCatching {
                                    webView.evaluateJavascript(WebPageVideoScanner.VIDEO_SCANNER_JS) { raw ->
                                        if (finished.get()) return@evaluateJavascript
                                        val prelim = WebPageVideoScanner.parseScannedVideosJson(
                                            rawEvalResult = raw,
                                            pageUrl = targetUrl,
                                            pageTitle = "$platform Video",
                                            sniffedStreams = sniffed.toList(),
                                            cookies = HiddenWebViewHost.getCookiesForUrl(targetUrl),
                                            userAgent = BROWSER_UA
                                        )
                                        if (prelim.isNotEmpty() || attemptIndex == delaysMs.lastIndex) {
                                            complete(raw)
                                        } else {
                                            scheduleMultiPoll(attemptIndex + 1, delaysMs)
                                        }
                                    }
                                }.onFailure { complete(null) }
                            }, delaysMs[attemptIndex])
                        }

                        runCatching {
                            webView.webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    return runCatching {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                                        if (adGuardEnabled && host.isNotBlank() && AdGuardDnsBlocker.isHostBlocked(host, true, false)) {
                                            return@runCatching WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                        }
                                        if (WebPageVideoScanner.isLikelyVideoStreamUrl(reqUrl)) {
                                            sniffed.add(
                                                SniffedVideoStream(
                                                    url = reqUrl,
                                                    referer = targetUrl,
                                                    userAgent = BROWSER_UA
                                                )
                                            )
                                        }
                                        null
                                    }.getOrNull()
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get() || !scheduledScan.compareAndSet(false, true)) return
                                    handler.postDelayed({
                                        if (finished.get()) return@postDelayed
                                        runCatching {
                                            webView.evaluateJavascript(
                                                "(function(){var v=document.querySelector('video');if(v){try{v.muted=true;v.play();}catch(e){}}var b=document.querySelector('[aria-label*=\"Play\"],[aria-label*=\"Reproducir\"],.ytp-large-play-button');if(b){try{b.click();}catch(e){}}})();",
                                                null
                                            )
                                        }
                                    }, 1_100L)
                                    scheduleMultiPoll(0, longArrayOf(2_000L, 2_500L, 3_000L, 3_500L))
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        complete(null)
                                    }
                                }
                            }

                            webView.loadUrl(targetUrl)
                        }.onFailure { complete(null) }
                    }
                }
            }
        }.getOrNull() ?: return null

        val (rawJson, sniffed) = scanResult
        val cookies = HiddenWebViewHost.getCookiesForUrl(targetUrl)
        val items = WebPageVideoScanner.parseScannedVideosJson(
            rawEvalResult = rawJson,
            pageUrl = targetUrl,
            pageTitle = "$platform Video",
            sniffedStreams = sniffed,
            cookies = cookies,
            userAgent = BROWSER_UA
        )
        if (items.isEmpty()) return null
        return ResolvedVideoSource(
            pageUrl = targetUrl,
            title = items.first().title,
            platform = platform,
            thumbnailUrl = items.first().thumbnailUrl,
            videos = items,
            serviceUsed = "Navegador Inteligente Kuro"
        )
    }

    private fun httpPostJson(
        targetUrl: String,
        jsonBody: String,
        userAgent: String,
        referer: String
    ): String? = runCatching {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            if (referer.isNotBlank()) setRequestProperty("Referer", referer)
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun extractBalancedJsonObject(text: String, marker: String): String? {
        val idx = text.indexOf(marker)
        if (idx < 0) return null
        val start = text.indexOf('{', idx)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun formatDurationSec(seconds: Long): String {
        val mins = seconds / 60L
        val secs = seconds % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

