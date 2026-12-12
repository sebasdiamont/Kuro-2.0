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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
import java.util.concurrent.atomic.AtomicBoolean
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
        "https://cobalt-api.kwiatekmiki.com/",
        "https://cobalt.canine.tools/",
        "https://cobalt-backend.canine.tools/",
        "https://capi.3kh0.net/",
        "https://cobalt.omega.gg/",
        "https://api.cobalt.tools/",
        "https://co.wuk.sh/api/json"
    )

    fun normalizeInputUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val extracted = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
            .find(trimmed)?.value?.trimEnd('.', ',', ';', ')')
        if (!extracted.isNullOrBlank()) return extracted
        val firstToken = trimmed.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (firstToken.isBlank()) return ""
        return if (firstToken.startsWith("http://", ignoreCase = true) ||
            firstToken.startsWith("https://", ignoreCase = true)
        ) firstToken else "https://$firstToken"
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
            lower.contains("dailymotion.") || lower.contains("dai.ly") -> "Dailymotion"
            else -> runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("Web")
        }
    }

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

        // 2. Multi-service platform resolvers (always using multiple independent online services!)
        when (platform) {
            "YouTube" -> {
                YouTubeOnlineResolvers.resolveYouTubeVideo(cleanUrl, ::resolveViaCobaltApis, onStatus)?.let {
                    return@withContext Result.success(it)
                }
            }
            "TikTok" -> {
                onStatus("Consultando servicios en línea para TikTok…")
                resolveTikTokViaTikWm(cleanUrl)?.let { return@withContext Result.success(it) }
                resolveViaCobaltApis(cleanUrl, "TikTok")?.let { return@withContext Result.success(it) }
                SocialVideoResolvers.resolveViaOceanSaverGeneric(cleanUrl, "TikTok")?.let {
                    return@withContext Result.success(it)
                }
            }
            "Instagram" -> {
                onStatus("Consultando múltiples extractores para Instagram…")
                SocialVideoResolvers.resolveInstagram(cleanUrl, ::resolveViaCobaltApis)?.let {
                    return@withContext Result.success(it)
                }
            }
            "X / Twitter" -> {
                onStatus("Consultando múltiples servicios para X / Twitter…")
                SocialVideoResolvers.resolveTwitter(cleanUrl, ::resolveViaCobaltApis)?.let {
                    return@withContext Result.success(it)
                }
            }
            "Facebook" -> {
                onStatus("Consultando extractores de Facebook…")
                SocialVideoResolvers.resolveFacebook(cleanUrl, ::resolveViaCobaltApis)?.let {
                    return@withContext Result.success(it)
                }
            }
            "Reddit" -> {
                onStatus("Consultando servicios para Reddit…")
                SocialVideoResolvers.resolveReddit(cleanUrl, ::resolveViaCobaltApis)?.let {
                    return@withContext Result.success(it)
                }
            }
            "Vimeo" -> {
                onStatus("Consultando Vimeo Player API y servidores…")
                SocialVideoResolvers.resolveVimeo(cleanUrl, ::resolveViaCobaltApis)?.let {
                    val expanded = WebPageVideoScanner.expandHlsVariants(it.videos, cleanUrl, BROWSER_UA)
                    return@withContext Result.success(it.copy(videos = expanded))
                }
            }
            "Dailymotion" -> {
                onStatus("Consultando Dailymotion API y servidores…")
                SocialVideoResolvers.resolveDailymotion(cleanUrl, ::resolveViaCobaltApis)?.let {
                    val expanded = WebPageVideoScanner.expandHlsVariants(it.videos, cleanUrl, BROWSER_UA)
                    return@withContext Result.success(it.copy(videos = expanded))
                }
            }
            else -> {
                // Generic: race Cobalt + HTML metadata + OceanSaver
                onStatus("Consultando servidores de descarga en línea ($platform)…")
                resolveViaCobaltApis(cleanUrl, platform)?.let { resolved ->
                    val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                    return@withContext Result.success(resolved.copy(videos = expanded))
                }
            }
        }

        // 3. Multi-UA HTML metadata scan (Browser UA + Bot preview UA)
        onStatus("Buscando streams de vídeo en la página…")
        resolveViaHtmlMetadata(cleanUrl, platform)?.let { resolved ->
            val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
            return@withContext Result.success(resolved.copy(videos = expanded))
        }

        // 4. Universal cloud muxer fallback if not yet tried for generic sites
        if (platform !in setOf("YouTube", "TikTok", "Instagram", "X / Twitter", "Facebook")) {
            onStatus("Consultando extractor en la nube ($platform)…")
            SocialVideoResolvers.resolveViaOceanSaverGeneric(cleanUrl, platform)?.let {
                return@withContext Result.success(it)
            }
        }

        // 5. Offscreen WebView capture on target URL with play trigger + network stream sniffer
        onStatus("Ejecutando analizador web profundo ($platform)…")
        resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
            val expanded = WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
            return@withContext Result.success(resolved.copy(videos = expanded))
        }

            Result.failure(
                IllegalStateException(
                    "No se pudo extraer un stream descargable de $platform desde los servicios en línea. " +
                        "Prueba abrir el enlace en la pestaña Web de Kuro y tocar el botón flotante → «Descargar vídeo de esta página»."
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

    private suspend fun resolveViaCobaltApis(url: String, platform: String): ResolvedVideoSource? = coroutineScope {
        val probes = COBALT_API_ENDPOINTS.map { endpoint ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(7_500L) {
                    val resp = queryCobaltEndpoint(endpoint, url, videoQuality = "1080", downloadMode = "auto")
                        ?: return@withTimeoutOrNull null
                    val st = resp.optString("status")
                    if (st == "picker" || st == "tunnel" || st == "redirect") endpoint to resp else null
                }
            }
        }.awaitAll().filterNotNull()

        for ((endpoint, firstResp) in probes) {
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
        val isLegacyV7 = endpoint.endsWith("/api/json")
        return runCatching {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", BROWSER_UA)
            }
            try {
                val payload = if (isLegacyV7) {
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("vQuality", videoQuality)
                        put("vCodec", "h264")
                        put("isAudioOnly", downloadMode == "audio")
                        put("filenamePattern", "pretty")
                    }.toString()
                } else {
                    JSONObject().apply {
                        put("url", targetUrl)
                        put("videoQuality", videoQuality)
                        put("downloadMode", downloadMode)
                        put("youtubeVideoCodec", "h264")
                        put("filenameStyle", "pretty")
                    }.toString()
                }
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
        val uas = listOf(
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
                    Regex(""""(?:video_url|playable_url_quality_hd|playable_url|contentUrl|hd_src|sd_src|browser_native_hd_url|browser_native_sd_url)"\s*:\s*"(https?:[^"]+)"""", RegexOption.IGNORE_CASE),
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
                    serviceUsed = "Extractor HTML"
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
            withTimeoutOrNull(26_000L) {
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
                                    }, 1_400L)
                                    handler.postDelayed({
                                        if (finished.get()) return@postDelayed
                                        runCatching {
                                            webView.evaluateJavascript(WebPageVideoScanner.VIDEO_SCANNER_JS) { raw ->
                                                complete(raw)
                                            }
                                        }.onFailure { complete(null) }
                                    }, 4_500L)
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
}
