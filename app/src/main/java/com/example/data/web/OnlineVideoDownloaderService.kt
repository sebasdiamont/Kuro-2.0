package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Resolves social & web video links (TikTok, Instagram, YouTube, X/Twitter, Reddit, Facebook,
 * Vimeo, direct MP4/WebM/M3U8, etc.) using public online video downloader services +
 * native metadata & offscreen WebView service fallback.
 */
object OnlineVideoDownloaderService {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val COBALT_API_ENDPOINTS = listOf(
        "https://api.cobalt.tools/",
        "https://cobalt-api.kwiatekmiki.com/",
        "https://cobalt.canine.tools/",
        "https://cobalt-backend.canine.tools/",
        "https://capi.3kh0.net/"
    )

    fun normalizeInputUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) trimmed else "https://$trimmed"
    }

    fun detectPlatformLabel(url: String): String {
        val lower = url.lowercase(Locale.ROOT)
        return when {
            lower.contains("tiktok.com") -> "TikTok"
            lower.contains("instagram.com") || lower.contains("instagr.am") -> "Instagram"
            lower.contains("youtube.com") || lower.contains("youtu.be") -> "YouTube"
            lower.contains("twitter.com") || lower.contains("x.com") -> "X / Twitter"
            lower.contains("facebook.com") || lower.contains("fb.watch") -> "Facebook"
            lower.contains("reddit.com") || lower.contains("redd.it") -> "Reddit"
            lower.contains("vimeo.com") -> "Vimeo"
            lower.contains("twitch.tv") -> "Twitch"
            lower.contains("pinterest.") -> "Pinterest"
            lower.contains("dailymotion.") -> "Dailymotion"
            else -> runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("Web")
        }
    }

    suspend fun resolveVideoUrl(
        context: Context,
        rawInputUrl: String,
        adGuardEnabled: Boolean = true,
        onStatus: (String) -> Unit = {}
    ): Result<ResolvedVideoSource> = withContext(Dispatchers.IO) {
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

        // 2. Platform-specialized fast online resolvers (TikWM for TikTok, VxTwitter for X, Reddit JSON)
        if (platform == "TikTok") {
            onStatus("Consultando servicio en línea para TikTok (HD sin marca de agua)…")
            resolveTikTokViaTikWm(cleanUrl)?.let { return@withContext Result.success(it) }
        }
        if (platform == "X / Twitter") {
            onStatus("Consultando extractor en línea para X / Twitter…")
            resolveTwitterViaVxTwitter(cleanUrl)?.let { return@withContext Result.success(it) }
        }
        if (platform == "Reddit") {
            onStatus("Consultando flujos de Reddit…")
            resolveRedditVideo(cleanUrl)?.let { return@withContext Result.success(it) }
        }

        // 3. Multi-instance Cobalt online downloader API (TikTok, Instagram, YouTube, X, FB, Reddit, Vimeo, etc.)
        onStatus("Consultando servidores de descarga en línea ($platform)…")
        resolveViaCobaltApis(cleanUrl, platform)?.let { resolved ->
            val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
            return@withContext Result.success(resolved.copy(videos = expanded))
        }

        // 4. Direct HTTP HTML video metadata scan (Instagram / Facebook / Vimeo / generic video pages)
        onStatus("Buscando streams de vídeo en la página…")
        resolveViaHtmlMetadata(cleanUrl, platform)?.let { resolved ->
            val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
            return@withContext Result.success(resolved.copy(videos = expanded))
        }

        // 5. Offscreen WebView capture on target URL + online downloader web fallback
        onStatus("Ejecutando analizador web profundo ($platform)…")
        resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
            val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
            return@withContext Result.success(resolved.copy(videos = expanded))
        }

        Result.failure(
            IllegalStateException(
                "No se pudo extraer un stream descargable de $platform desde servicios en línea. " +
                    "Prueba abrir la página en la pestaña Web y tocar el botón flotante → «Descargar vídeo»."
            )
        )
    }

    private fun resolveTikTokViaTikWm(url: String): ResolvedVideoSource? {
        return runCatching {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val apiUrl = "https://www.tikwm.com/api/?url=$encoded&hd=1"
            val jsonStr = HighSpeedDownloadEngine.fetchTextFast(apiUrl, userAgent = BROWSER_UA) ?: return null
            val root = JSONObject(jsonStr)
            if (root.optInt("code", -1) != 0) return null
            val data = root.optJSONObject("data") ?: return null
            val title = data.optString("title").trim().ifBlank { "TikTok Video" }
            val thumb = data.optString("cover").ifBlank { data.optString("origin_cover") }
            val author = data.optJSONObject("author")?.optString("nickname").orEmpty()
            val options = mutableListOf<VideoQualityOption>()

            val hdPlay = data.optString("hdplay").trim()
            if (hdPlay.startsWith("http")) {
                options.add(
                    VideoQualityOption(
                        id = "tk_hd",
                        label = "HD Sin marca de agua · MP4",
                        qualityLabel = "HD (Sin marca)",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = hdPlay,
                        fileSizeBytes = data.optLong("hd_size", -1L)
                    )
                )
            }
            val play = data.optString("play").trim()
            if (play.startsWith("http") && play != hdPlay) {
                options.add(
                    VideoQualityOption(
                        id = "tk_sd",
                        label = "Estándar Sin marca · MP4",
                        qualityLabel = "SD (Sin marca)",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = play,
                        fileSizeBytes = data.optLong("size", -1L)
                    )
                )
            }
            val wmPlay = data.optString("wmplay").trim()
            if (wmPlay.startsWith("http")) {
                options.add(
                    VideoQualityOption(
                        id = "tk_wm",
                        label = "Con marca de agua · MP4",
                        qualityLabel = "Original",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = wmPlay,
                        fileSizeBytes = data.optLong("wm_size", -1L)
                    )
                )
            }
            val music = data.optString("music").trim()
            if (music.startsWith("http")) {
                options.add(
                    VideoQualityOption(
                        id = "tk_audio",
                        label = "Solo Audio · MP3",
                        qualityLabel = "Audio MP3",
                        ext = "mp3",
                        mimeType = "audio/mpeg",
                        downloadUrl = music,
                        isAudioOnly = true
                    )
                )
            }

            if (options.isEmpty()) return null
            ResolvedVideoSource(
                pageUrl = url,
                title = title,
                author = author,
                platform = "TikTok",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "tikwm_0",
                        title = title,
                        sourcePageUrl = url,
                        thumbnailUrl = thumb,
                        options = options
                    )
                ),
                serviceUsed = "TikWM Online"
            )
        }.getOrNull()
    }

    private fun resolveTwitterViaVxTwitter(url: String): ResolvedVideoSource? {
        return runCatching {
            val parsed = URL(url)
            val path = parsed.path.trimStart('/')
            if (path.isBlank()) return null
            val endpoints = listOf(
                "https://api.vxtwitter.com/$path",
                "https://api.fxtwitter.com/$path"
            )
            for (ep in endpoints) {
                val jsonStr = HighSpeedDownloadEngine.fetchTextFast(ep, userAgent = BROWSER_UA) ?: continue
                val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue

                // vxtwitter format
                val mediaExt = root.optJSONArray("media_extended")
                if (mediaExt != null && mediaExt.length() > 0) {
                    val text = root.optString("text").trim().ifBlank { "X Video" }.take(90)
                    val author = root.optString("user_name").ifBlank { root.optString("user_screen_name") }
                    val videos = mutableListOf<DetectedWebVideoItem>()
                    for (i in 0 until mediaExt.length()) {
                        val m = mediaExt.optJSONObject(i) ?: continue
                        val type = m.optString("type")
                        if (type != "video" && type != "gif") continue
                        val mUrl = m.optString("url").trim()
                        if (!mUrl.startsWith("http")) continue
                        val thumb = m.optString("thumbnail_url").trim()
                        val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(mUrl)
                        videos.add(
                            DetectedWebVideoItem(
                                id = "x_vid_$i",
                                title = if (mediaExt.length() > 1) "$text (#${i + 1})" else text,
                                sourcePageUrl = url,
                                thumbnailUrl = thumb,
                                options = listOf(
                                    VideoQualityOption(
                                        id = "x_opt_${i}_0",
                                        label = "$qLabel · MP4",
                                        qualityLabel = qLabel,
                                        resolutionText = resText,
                                        ext = "mp4",
                                        mimeType = "video/mp4",
                                        downloadUrl = mUrl
                                    )
                                )
                            )
                        )
                    }
                    if (videos.isNotEmpty()) {
                        return ResolvedVideoSource(
                            pageUrl = url,
                            title = text,
                            author = author,
                            platform = "X / Twitter",
                            thumbnailUrl = videos.first().thumbnailUrl,
                            videos = videos,
                            serviceUsed = "VxTwitter API"
                        )
                    }
                }

                // fxtwitter format
                val tweet = root.optJSONObject("tweet") ?: continue
                val fxVideos = tweet.optJSONObject("media")?.optJSONArray("videos") ?: continue
                val text = tweet.optString("text").trim().ifBlank { "X Video" }.take(90)
                val author = tweet.optJSONObject("author")?.optString("name").orEmpty()
                val items = mutableListOf<DetectedWebVideoItem>()
                for (i in 0 until fxVideos.length()) {
                    val fv = fxVideos.optJSONObject(i) ?: continue
                    val thumb = fv.optString("thumbnail_url").trim()
                    val variants = fv.optJSONArray("variants")
                    val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
                    if (variants != null) {
                        for (j in 0 until variants.length()) {
                            val va = variants.optJSONObject(j) ?: continue
                            val vUrl = va.optString("url").trim()
                            if (!vUrl.startsWith("http") || vUrl.contains(".m3u8")) continue
                            val bitrate = va.optInt("bitrate", 0)
                            val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(vUrl)
                            val label = if (qLabel == "Calidad original" && bitrate > 0) "${bitrate / 1000} kbps" else qLabel
                            opts.add(
                                (rank * 10000 + bitrate) to VideoQualityOption(
                                    id = "fx_opt_${i}_$j",
                                    label = "$label · MP4",
                                    qualityLabel = label,
                                    resolutionText = resText,
                                    ext = "mp4",
                                    mimeType = "video/mp4",
                                    downloadUrl = vUrl
                                )
                            )
                        }
                    }
                    val mainUrl = fv.optString("url").trim()
                    if (opts.isEmpty() && mainUrl.startsWith("http")) {
                        opts.add(
                            0 to VideoQualityOption(
                                id = "fx_main_$i",
                                label = "Original · MP4",
                                qualityLabel = "Original",
                                ext = "mp4",
                                mimeType = "video/mp4",
                                downloadUrl = mainUrl
                            )
                        )
                    }
                    if (opts.isNotEmpty()) {
                        items.add(
                            DetectedWebVideoItem(
                                id = "fx_vid_$i",
                                title = if (fxVideos.length() > 1) "$text (#${i + 1})" else text,
                                sourcePageUrl = url,
                                thumbnailUrl = thumb,
                                options = opts.sortedByDescending { it.first }.map { it.second }
                            )
                        )
                    }
                }
                if (items.isNotEmpty()) {
                    return ResolvedVideoSource(
                        pageUrl = url,
                        title = text,
                        author = author,
                        platform = "X / Twitter",
                        thumbnailUrl = items.first().thumbnailUrl,
                        videos = items,
                        serviceUsed = "FxTwitter API"
                    )
                }
            }
            null
        }.getOrNull()
    }

    private suspend fun resolveRedditVideo(url: String): ResolvedVideoSource? {
        return runCatching {
            val probe = HighSpeedDownloadEngine.probeRemoteResource(url, userAgent = BROWSER_UA)
            val resolvedUrl = probe.finalUrl.ifBlank { url }.substringBefore('?').trimEnd('/')
            val jsonUrl = "$resolvedUrl.json?raw_json=1"
            val raw = HighSpeedDownloadEngine.fetchTextFast(jsonUrl, userAgent = BROWSER_UA) ?: return null
            val arr = JSONArray(raw)
            val postData = arr.optJSONObject(0)
                ?.optJSONObject("data")
                ?.optJSONArray("children")
                ?.optJSONObject(0)
                ?.optJSONObject("data")
                ?: return null

            val title = postData.optString("title").trim().ifBlank { "Reddit Video" }
            val author = postData.optString("author").trim()
            val thumb = postData.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty()

            val mediaObj = postData.optJSONObject("secure_media")
                ?: postData.optJSONObject("media")
                ?: postData.optJSONArray("crosspost_parent_list")?.optJSONObject(0)?.optJSONObject("secure_media")
            val redditVid = mediaObj?.optJSONObject("reddit_video") ?: return null
            val fallbackUrl = redditVid.optString("fallback_url").trim()
            val hlsUrl = redditVid.optString("hls_url").trim()
            val height = redditVid.optInt("height", 0)

            val options = mutableListOf<VideoQualityOption>()
            if (hlsUrl.startsWith("http")) {
                options.add(
                    VideoQualityOption(
                        id = "rd_hls",
                        label = "HLS Con Audio · MP4",
                        qualityLabel = if (height > 0) "${height}p + Audio" else "HLS + Audio",
                        ext = "mp4",
                        mimeType = "application/x-mpegURL",
                        downloadUrl = hlsUrl,
                        isHls = true
                    )
                )
            }
            if (fallbackUrl.startsWith("http")) {
                options.add(
                    VideoQualityOption(
                        id = "rd_mp4",
                        label = (if (height > 0) "${height}p Directo" else "MP4 Directo") + " · MP4",
                        qualityLabel = if (height > 0) "${height}p Directo" else "Directo",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = fallbackUrl
                    )
                )
            }
            if (options.isEmpty()) return null
            ResolvedVideoSource(
                pageUrl = url,
                title = title,
                author = author,
                platform = "Reddit",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "reddit_0",
                        title = title,
                        sourcePageUrl = url,
                        thumbnailUrl = thumb,
                        options = options
                    )
                ),
                serviceUsed = "Reddit Media"
            )
        }.getOrNull()
    }

    private suspend fun resolveViaCobaltApis(url: String, platform: String): ResolvedVideoSource? = coroutineScope {
        for (endpoint in COBALT_API_ENDPOINTS) {
            val firstResp = queryCobaltEndpoint(endpoint, url, videoQuality = "1080", downloadMode = "auto") ?: continue
            val status = firstResp.optString("status")

            if (status == "picker") {
                val pickerArr = firstResp.optJSONArray("picker") ?: continue
                val items = mutableListOf<DetectedWebVideoItem>()
                for (i in 0 until pickerArr.length()) {
                    val p = pickerArr.optJSONObject(i) ?: continue
                    val pType = p.optString("type")
                    val pUrl = p.optString("url").trim()
                    if (!pUrl.startsWith("http")) continue
                    if (pType != "video" && pType != "gif" && !WebPageVideoScanner.isLikelyVideoStreamUrl(pUrl)) continue
                    val thumb = p.optString("thumb").trim()
                    items.add(
                        DetectedWebVideoItem(
                            id = "cobalt_pick_$i",
                            title = "$platform · Vídeo #${items.size + 1}",
                            sourcePageUrl = url,
                            thumbnailUrl = thumb,
                            options = listOf(
                                VideoQualityOption(
                                    id = "cobalt_pick_opt_$i",
                                    label = "HD · MP4",
                                    qualityLabel = "HD",
                                    ext = "mp4",
                                    mimeType = "video/mp4",
                                    downloadUrl = pUrl
                                )
                            )
                        )
                    )
                }
                if (items.isNotEmpty()) {
                    return@coroutineScope ResolvedVideoSource(
                        pageUrl = url,
                        title = "$platform (${items.size} vídeos)",
                        platform = platform,
                        thumbnailUrl = items.first().thumbnailUrl,
                        videos = items,
                        serviceUsed = "Cobalt Online"
                    )
                }
            }

            if (status == "tunnel" || status == "redirect") {
                val mainStreamUrl = firstResp.optString("url").trim()
                if (!mainStreamUrl.startsWith("http")) continue
                val mainFilename = firstResp.optString("filename").trim()
                val title = mainFilename.substringBeforeLast('.').ifBlank { "$platform Video" }

                // Probe additional quality tiers in parallel from the same responsive Cobalt mirror
                val extraSpecs = listOf(
                    Triple("2160", "auto", "2160p (4K)"),
                    Triple("720", "auto", "720p HD"),
                    Triple("480", "auto", "480p SD"),
                    Triple("1080", "audio", "Solo Audio")
                )
                val extraResults = extraSpecs.map { (q, mode, label) ->
                    async(Dispatchers.IO) {
                        val resp = queryCobaltEndpoint(endpoint, url, videoQuality = q, downloadMode = mode)
                        val st = resp?.optString("status")
                        val u = resp?.optString("url")?.trim().orEmpty()
                        if ((st == "tunnel" || st == "redirect") && u.startsWith("http")) {
                            Triple(q, mode to label, u)
                        } else null
                    }
                }.awaitAll().filterNotNull()

                val options = mutableListOf<VideoQualityOption>()
                val seenUrls = HashSet<String>()

                extraResults.firstOrNull { it.first == "2160" }?.let { (_, _, u4k) ->
                    if (seenUrls.add(u4k)) {
                        options.add(
                            VideoQualityOption(
                                id = "cb_2160",
                                label = "2160p (4K) · MP4",
                                qualityLabel = "2160p (4K)",
                                ext = "mp4",
                                mimeType = "video/mp4",
                                downloadUrl = u4k
                            )
                        )
                    }
                }
                if (seenUrls.add(mainStreamUrl)) {
                    options.add(
                        VideoQualityOption(
                            id = "cb_1080",
                            label = "1080p Full HD · MP4",
                            qualityLabel = "1080p HD",
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = mainStreamUrl
                        )
                    )
                }
                extraResults.filter { it.first == "720" || it.first == "480" }.forEach { (q, pair, u) ->
                    if (seenUrls.add(u)) {
                        options.add(
                            VideoQualityOption(
                                id = "cb_$q",
                                label = "${pair.second} · MP4",
                                qualityLabel = pair.second,
                                ext = "mp4",
                                mimeType = "video/mp4",
                                downloadUrl = u
                            )
                        )
                    }
                }
                extraResults.firstOrNull { it.second.first == "audio" }?.let { (_, _, uAud) ->
                    if (seenUrls.add(uAud)) {
                        options.add(
                            VideoQualityOption(
                                id = "cb_audio",
                                label = "Solo Audio · MP3",
                                qualityLabel = "Solo Audio",
                                ext = "mp3",
                                mimeType = "audio/mpeg",
                                downloadUrl = uAud,
                                isAudioOnly = true
                            )
                        )
                    }
                }

                if (options.isNotEmpty()) {
                    return@coroutineScope ResolvedVideoSource(
                        pageUrl = url,
                        title = title,
                        platform = platform,
                        videos = listOf(
                            DetectedWebVideoItem(
                                id = "cobalt_0",
                                title = title,
                                sourcePageUrl = url,
                                options = options
                            )
                        ),
                        serviceUsed = "Cobalt Online"
                    )
                }
            }
        }
        null
    }

    private fun queryCobaltEndpoint(
        endpoint: String,
        targetUrl: String,
        videoQuality: String,
        downloadMode: String
    ): JSONObject? {
        return runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 9_000
                readTimeout = 14_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", BROWSER_UA)
            }
            try {
                val payload = JSONObject().apply {
                    put("url", targetUrl)
                    put("videoQuality", videoQuality)
                    put("downloadMode", downloadMode)
                    put("filenameStyle", "pretty")
                }.toString()
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                    w.write(payload)
                    w.flush()
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                if (code !in 200..299 || body.isBlank()) return null
                JSONObject(body)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun resolveViaHtmlMetadata(url: String, platform: String): ResolvedVideoSource? {
        return runCatching {
            val html = HighSpeedDownloadEngine.fetchTextFast(url, userAgent = BROWSER_UA) ?: return null
            if (html.length < 100) return null

            val title = Regex("""<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)
                ?: "$platform Video"

            val thumb = Regex("""<meta[^>]+(?:property|name)=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1).orEmpty()

            val candidateUrls = linkedSetOf<String>()
            val ogVidPatterns = listOf(
                Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:video(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
                Regex(""""(?:video_url|playable_url_quality_hd|playable_url|contentUrl|hd_src|sd_src)"\s*:\s*"(https?:[^"]+)"""", RegexOption.IGNORE_CASE),
                Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.(?:mp4|m3u8|webm)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
            )
            ogVidPatterns.forEach { re ->
                re.findAll(html).take(12).forEach { m ->
                    val raw = m.groupValues.lastOrNull { it.startsWith("http") } ?: m.value
                    val unescaped = raw
                        .replace("\\u0026", "&")
                        .replace("\\/", "/")
                        .replace("&amp;", "&")
                        .trim()
                    if (WebPageVideoScanner.isLikelyVideoStreamUrl(unescaped)) {
                        candidateUrls.add(unescaped)
                    }
                }
            }
            if (candidateUrls.isEmpty()) return null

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
                    userAgent = BROWSER_UA,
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
                serviceUsed = "Extractor HTML"
            )
        }.getOrNull()
    }

    private suspend fun resolveViaOffscreenWebView(
        context: Context,
        targetUrl: String,
        platform: String,
        adGuardEnabled: Boolean
    ): ResolvedVideoSource? {
        val scanResult = withTimeoutOrNull(26_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Pair<String?, List<SniffedVideoStream>>> { cont ->
                    val attached = HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
                    val webView = attached.webView
                    val handler = Handler(Looper.getMainLooper())
                    val sniffed = Collections.synchronizedList(mutableListOf<SniffedVideoStream>())
                    var finished = false
                    var scheduledScan = false

                    fun complete(rawJson: String?) {
                        if (finished) return
                        finished = true
                        handler.post { attached.cleanup() }
                        if (cont.isActive) cont.resume(rawJson to sniffed.toList())
                    }

                    cont.invokeOnCancellation { complete(null) }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                            if (adGuardEnabled && host.isNotBlank() && AdGuardDnsBlocker.isHostBlocked(host, true, false)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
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
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (finished || scheduledScan) return
                            scheduledScan = true
                            handler.postDelayed({
                                if (finished) return@postDelayed
                                webView.evaluateJavascript(WebPageVideoScanner.VIDEO_SCANNER_JS) { raw ->
                                    complete(raw)
                                }
                            }, 2_800L)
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
                }
            }
        } ?: return null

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
}
