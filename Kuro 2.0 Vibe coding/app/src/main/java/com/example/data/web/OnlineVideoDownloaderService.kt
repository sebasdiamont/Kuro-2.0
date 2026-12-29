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
import java.net.URLEncoder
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
            val memoryRecord = VideoSiteStrategyMemory.getRecordForUrl(context, cleanUrl)
            val rememberedSites = VideoSiteStrategyMemory.getRememberedDownloaderSites(context, cleanUrl)
            val failedRememberedHosts = mutableSetOf<String>()
            var alreadyTriedYtdlp = false
            var alreadyTriedOffscreenWebView = false
            var alreadyTriedDirectHtml = false

            val siteCookies = HiddenWebViewHost.getCookiesForUrl(cleanUrl).ifBlank {
                val ckDom = UniversalVideoExtractorEngine.cookieDomainForUrl(cleanUrl).removePrefix(".")
                HiddenWebViewHost.getCookiesForUrl("https://www.$ckDom/").ifBlank {
                    HiddenWebViewHost.getCookiesForUrl("https://$ckDom/")
                }
            }

            // 0. Try the last working strategy or remembered downloader page FIRST for this host/brand!
            if (memoryRecord?.preferredStrategy != null && platform != "YouTube") {
                when (memoryRecord.preferredStrategy) {
                    VideoExtractionStrategy.WEB_DOWNLOADER_SITE -> {
                        for (siteRec in rememberedSites) {
                            onStatus("Usando página recordada (${siteRec.host}) para $platform…")
                            val manualTry = DynamicWebSearchVideoDownloader.resolveWithManualDownloaderPage(
                                context = context,
                                videoUrl = cleanUrl,
                                downloaderPageUrl = siteRec.url,
                                adGuardEnabled = adGuardEnabled,
                                onStatus = onStatus
                            )
                            val verified = manualTry?.let { filterPlayableMediaItems(it.videos) }.orEmpty()
                            if (manualTry != null && verified.isNotEmpty()) {
                                VideoSiteStrategyMemory.recordStrategySuccess(
                                    context = context,
                                    rawVideoUrl = cleanUrl,
                                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                                    downloaderPageUrl = siteRec.url
                                )
                                return@withContext Result.success(
                                    attachYtdlpFallbackSource(
                                        manualTry.copy(
                                            videos = verified,
                                            serviceUsed = "${siteRec.host} (Recordado)"
                                        ),
                                        cleanUrl
                                    )
                                )
                            } else {
                                failedRememberedHosts += siteRec.host.lowercase(Locale.ROOT).removePrefix("www.")
                                VideoSiteStrategyMemory.recordStrategyFailure(
                                    context = context,
                                    rawVideoUrl = cleanUrl,
                                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                                    downloaderHost = siteRec.host
                                )
                                onStatus("${siteRec.host} no funcionó esta vez · Probando otras opciones…")
                            }
                        }
                    }
                    VideoExtractionStrategy.YTDLP -> {
                        alreadyTriedYtdlp = true
                        onStatus("Usando motor recordado (yt-dlp) para $platform…")
                        UniversalVideoExtractorEngine.resolveUniversalWithYtdlp(
                            context = context,
                            cleanUrl = cleanUrl,
                            platform = platform,
                            cookies = siteCookies,
                            preferYtdlpDownload = true,
                            onStatus = onStatus
                        )?.let { resolved ->
                            VideoSiteStrategyMemory.recordStrategySuccess(
                                context = context,
                                rawVideoUrl = cleanUrl,
                                strategy = VideoExtractionStrategy.YTDLP,
                                preferYtdlpDownload = true
                            )
                            return@withContext Result.success(resolved)
                        }
                        VideoSiteStrategyMemory.recordStrategyFailure(context, cleanUrl, VideoExtractionStrategy.YTDLP)
                        onStatus("El motor recordado falló · Probando alternativas…")
                    }
                    VideoExtractionStrategy.OFFSCREEN_WEBVIEW -> {
                        alreadyTriedOffscreenWebView = true
                        onStatus("Usando reproductor recordado para $platform…")
                        resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
                            val expanded = runCatching {
                                WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                            }.getOrDefault(resolved.videos)
                            val verified = filterPlayableMediaItems(expanded)
                            if (verified.isNotEmpty()) {
                                VideoSiteStrategyMemory.recordStrategySuccess(
                                    context = context,
                                    rawVideoUrl = cleanUrl,
                                    strategy = VideoExtractionStrategy.OFFSCREEN_WEBVIEW
                                )
                                return@withContext Result.success(
                                    attachYtdlpFallbackSource(resolved.copy(videos = verified), cleanUrl)
                                )
                            }
                        }
                        VideoSiteStrategyMemory.recordStrategyFailure(context, cleanUrl, VideoExtractionStrategy.OFFSCREEN_WEBVIEW)
                        onStatus("El reproductor recordado falló · Probando alternativas…")
                    }
                    else -> Unit
                }
            }

            // 1. Direct video file / HLS stream probe (only when URL looks like direct media or generic web link)
            val looksDirect = WebPageVideoScanner.isLikelyVideoStreamUrl(cleanUrl)
            onStatus("Analizando enlace ($platform)…")
            if (looksDirect || platform == "Web") {
                val directProbe = runCatching {
                    HighSpeedDownloadEngine.probeRemoteResource(
                        urlStr = cleanUrl,
                        userAgent = BROWSER_UA,
                        connectTimeoutMs = 3_500,
                        readTimeoutMs = 4_500
                    )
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
                    VideoSiteStrategyMemory.recordStrategySuccess(context, cleanUrl, VideoExtractionStrategy.DIRECT_PROBE)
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
            }

            // 2. Direct platform endpoints & HTML/JSON metadata extractors (fast, no third-party needed)
            onStatus("Extrayendo vídeo ($platform)…")
            var platformDiagnostic: String? = null
            if (platform == "YouTube") {
                val ytId = extractYoutubeVideoId(cleanUrl)
                val (ytResolved, ytReason) = if (!ytId.isNullOrBlank()) {
                    YoutubeHybridExtractor.resolveYoutubeHybridWithDiagnostic(
                        context = context,
                        cleanUrl = cleanUrl,
                        videoId = ytId,
                        hasReachableMediaOption = ::hasReachableMediaOption,
                        onStatus = onStatus
                    )
                } else {
                    null to "No se encontró el identificador de vídeo de YouTube en ese enlace."
                }
                if (ytResolved != null) {
                    val expanded = runCatching {
                        WebPageVideoScanner.expandHlsVariants(ytResolved.videos, cleanUrl, DESKTOP_UA)
                    }.getOrDefault(ytResolved.videos)
                    if (expanded.any { it.options.isNotEmpty() }) {
                        return@withContext Result.success(ytResolved.copy(videos = expanded))
                    }
                }
                platformDiagnostic = ytReason
                onStatus("Comprobando reproductor directo de YouTube…")
                resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
                    val expanded = runCatching {
                        WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                    }.getOrDefault(resolved.videos)
                    if (expanded.any { it.options.isNotEmpty() }) {
                        return@withContext Result.success(
                            attachYtdlpFallbackSource(resolved.copy(videos = expanded), cleanUrl)
                        )
                    }
                }
            } else {
                if (!alreadyTriedDirectHtml) {
                    try {
                        resolveDirectPlatformOrHtml(cleanUrl, platform)?.let { (resolved, softDiagnostic) ->
                            if (softDiagnostic != null && platformDiagnostic == null) {
                                platformDiagnostic = softDiagnostic
                            }
                            if (resolved != null) {
                                val expanded = runCatching {
                                    WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, DESKTOP_UA)
                                }.getOrDefault(resolved.videos)
                                val verified = filterPlayableMediaItems(expanded)
                                if (verified.isNotEmpty()) {
                                    VideoSiteStrategyMemory.recordStrategySuccess(
                                        context,
                                        cleanUrl,
                                        VideoExtractionStrategy.DIRECT_HTML
                                    )
                                    return@withContext Result.success(
                                        attachYtdlpFallbackSource(resolved.copy(videos = verified), cleanUrl)
                                    )
                                }
                            }
                        }
                    } catch (diag: PlatformDiagnosticException) {
                        platformDiagnostic = diag.message
                    }
                }

                if (platform == "Telegram" && !platformDiagnostic.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException(platformDiagnostic))
                }

                // 3. Universal yt-dlp engine (handles Instagram Reels/Posts/Stories, Facebook, Reddit, Twitch, etc.)
                if (platform == "Instagram" && !alreadyTriedYtdlp) {
                    alreadyTriedYtdlp = true
                    UniversalVideoExtractorEngine.resolveUniversalWithYtdlp(
                        context = context,
                        cleanUrl = cleanUrl,
                        platform = platform,
                        cookies = siteCookies,
                        preferYtdlpDownload = true,
                        onStatus = onStatus
                    )?.let { resolved ->
                        VideoSiteStrategyMemory.recordStrategySuccess(
                            context,
                            cleanUrl,
                            VideoExtractionStrategy.YTDLP,
                            preferYtdlpDownload = true
                        )
                        return@withContext Result.success(resolved)
                    }
                }

                // 4. Offscreen WebView capture directly on the source video URL (catches JS players & XHR streams)
                if (!alreadyTriedOffscreenWebView) {
                    onStatus("Capturando stream en el enlace ($platform)…")
                    resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
                        val expanded = runCatching {
                            WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                        }.getOrDefault(resolved.videos)
                        val verified = filterPlayableMediaItems(expanded)
                        if (verified.isNotEmpty()) {
                            VideoSiteStrategyMemory.recordStrategySuccess(
                                context,
                                cleanUrl,
                                VideoExtractionStrategy.OFFSCREEN_WEBVIEW
                            )
                            return@withContext Result.success(
                                attachYtdlpFallbackSource(resolved.copy(videos = verified), cleanUrl)
                            )
                        }
                    }
                }

                // 5. Universal yt-dlp rescue for ANY remaining site (Facebook, Reddit, Vimeo, Twitch, Rumble, etc.)
                if (platform != "Instagram" && !alreadyTriedYtdlp) {
                    UniversalVideoExtractorEngine.resolveUniversalWithYtdlp(
                        context = context,
                        cleanUrl = cleanUrl,
                        platform = platform,
                        cookies = siteCookies,
                        preferYtdlpDownload = true,
                        onStatus = onStatus
                    )?.let { resolved ->
                        VideoSiteStrategyMemory.recordStrategySuccess(
                            context,
                            cleanUrl,
                            VideoExtractionStrategy.YTDLP,
                            preferYtdlpDownload = true
                        )
                        return@withContext Result.success(resolved)
                    }
                }
            }

            // 6. Fallback: dynamic live web search for online downloader services
            DynamicWebSearchVideoDownloader.resolveViaLiveWebSearch(
                context = context,
                videoUrl = cleanUrl,
                adGuardEnabled = adGuardEnabled,
                excludedHosts = failedRememberedHosts,
                onStatus = onStatus
            )?.let { resolved ->
                val verified = filterPlayableMediaItems(resolved.videos)
                if (verified.isNotEmpty()) {
                    return@withContext Result.success(
                        attachYtdlpFallbackSource(resolved.copy(videos = verified), cleanUrl)
                    )
                }
            }

            return@withContext Result.failure(
                IllegalStateException(
                    platformDiagnostic?.takeIf { it.isNotBlank() }
                        ?: "No se encontró un flujo de vídeo descargable en este enlace de $platform. " +
                            "Prueba pegar una página descargadora manual o ábrelo en el Navegador Web de Kuro."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException(
                    t.message?.takeIf { it.isNotBlank() }
                        ?: "No se pudo analizar el enlace de vídeo."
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
                VideoSiteStrategyMemory.recordStrategySuccess(
                    context = context,
                    rawVideoUrl = cleanVideoUrl,
                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                    downloaderPageUrl = cleanPageUrl
                )
                Result.success(resolved)
            } else {
                VideoSiteStrategyMemory.recordStrategyFailure(
                    context = context,
                    rawVideoUrl = cleanVideoUrl,
                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                    downloaderHost = host
                )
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

    private class PlatformDiagnosticException(message: String) : IllegalStateException(message)

    private suspend fun resolveDirectPlatformOrHtml(url: String, platform: String): Pair<ResolvedVideoSource?, String?>? {
        val lower = url.lowercase(Locale.ROOT)
        // Follow shortener redirects first when helpful (redd.it, /s/, vm.tiktok.com, vt.tiktok.com, dai.ly, fb.watch, pin.it, t.co, instagr.am, instagram/share)
        val shouldExpand = lower.contains("redd.it/") ||
            (lower.contains("reddit.com") && lower.contains("/s/")) ||
            lower.contains("vm.tiktok.com") ||
            lower.contains("vt.tiktok.com") ||
            lower.contains("tiktok.com/t/") ||
            lower.contains("t.co/") ||
            lower.contains("fb.watch") ||
            lower.contains("fb.com/share") ||
            lower.contains("facebook.com/share") ||
            lower.contains("pin.it/") ||
            lower.contains("dai.ly/") ||
            lower.contains("instagr.am/") ||
            lower.contains("ig.me/") ||
            (lower.contains("instagram.com") && lower.contains("/share/"))
        val expandedUrl = if (shouldExpand) {
            expandRedirectsUrlOnly(url) ?: url
        } else url

        var softDiag: String? = null
        val direct: ResolvedVideoSource? = when (platform) {
            "TikTok" -> resolveTikTokDirect(expandedUrl)
            "Instagram" -> {
                val (igRes, igDiag) = resolveInstagramDirectWithDiagnostic(expandedUrl)
                softDiag = igDiag
                igRes
            }
            "Facebook" -> resolveFacebookDirect(expandedUrl)
            "X / Twitter" -> resolveTwitterDirect(expandedUrl)
            "Reddit" -> resolveRedditDirect(expandedUrl)
            "Pinterest" -> resolvePinterestDirect(expandedUrl)
            "Vimeo" -> resolveVimeoDirect(expandedUrl)
            "Dailymotion" -> resolveDailymotionDirect(expandedUrl)
            "Telegram" -> {
                val (tgRes, tgDiag) = TelegramWebVideoEngine.resolvePublicPostOrDiagnose(expandedUrl)
                if (tgDiag != null) {
                    if (softDiag == null) softDiag = tgDiag
                }
                tgRes
            }
            else -> null
        }
        if (direct != null) return direct to softDiag

        val htmlFallback = resolveViaHtmlMetadata(expandedUrl, platform)
        return htmlFallback to softDiag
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

    internal fun parseYoutubePlayerResponseJson(
        jsonStr: String,
        sourceUrl: String,
        userAgent: String = BROWSER_UA
    ): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        YoutubeHybridExtractor.parseYoutubeStreamingDataToSource(
            root = root,
            sourceUrl = sourceUrl,
            userAgent = userAgent
        )
    }.getOrNull()

    private fun resolveTikTokDirect(url: String): ResolvedVideoSource? {
        val canonicalUrl = url.substringBefore('#').trim()
        // 1. Public TikWM JSON endpoint (reliably returns clean non-watermarked HD & SD MP4 without JS captcha)
        runCatching {
            val enc = URLEncoder.encode(canonicalUrl, "UTF-8")
            val apiJson = HighSpeedDownloadEngine.fetchTextFast(
                urlStr = "https://www.tikwm.com/api/?url=$enc&hd=1",
                referer = "https://www.tikwm.com/",
                userAgent = DESKTOP_UA
            )
            if (!apiJson.isNullOrBlank()) {
                parseTikWmJson(apiJson, canonicalUrl)?.let { resolved ->
                    if (hasReachableMediaOption(resolved)) return resolved
                }
            }
        }

        // 2. Native TikTok Web Rehydration / SIGI_STATE HTML parser with session Set-Cookie forwarding
        val fetched = fetchTextWithCookies(
            urlStr = canonicalUrl,
            referer = "https://www.tiktok.com/",
            userAgent = DESKTOP_UA
        ) ?: return null
        parseTikTokHtmlRehydration(fetched.text, fetched.finalUrl, fetched.cookies, DESKTOP_UA)?.let { resolved ->
            if (hasReachableMediaOption(resolved)) return resolved
        }

        // 3. Fallback via TikTok Embed v2 when video numeric ID is known
        val videoId = Regex("""/(?:video|photo)/(\d+)""").find(fetched.finalUrl)?.groupValues?.getOrNull(1)
            ?: Regex("""/(?:video|photo)/(\d+)""").find(canonicalUrl)?.groupValues?.getOrNull(1)
        if (!videoId.isNullOrBlank()) {
            val embedFetch = fetchTextWithCookies(
                urlStr = "https://www.tiktok.com/embed/v2/$videoId",
                referer = "https://www.tiktok.com/",
                userAgent = DESKTOP_UA,
                initialCookies = fetched.cookies
            )
            if (embedFetch != null) {
                parseTikTokHtmlRehydration(embedFetch.text, canonicalUrl, embedFetch.cookies, DESKTOP_UA)?.let { resolved ->
                    if (hasReachableMediaOption(resolved)) return resolved
                }
            }
        }
        return null
    }

    internal fun parseTikWmJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        if (root.intVal("code", -1) != 0) return@runCatching null
        val data = root["data"].asObj() ?: return@runCatching null

        // TikTok photo carousel without video stream should not be falsely saved as MP4
        val imagesArr = data["images"].asArr()
        val hdPlayRaw = data.str("hdplay").trim()
        val playRaw = data.str("play").trim()
        val wmPlayRaw = data.str("wmplay").trim()
        if (imagesArr != null && imagesArr.isNotEmpty() && hdPlayRaw.isBlank() && playRaw.isBlank() && wmPlayRaw.isBlank()) {
            return@runCatching null
        }

        fun normalizeTikWmUrl(raw: String): String {
            if (raw.isBlank()) return ""
            return when {
                raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("/") -> "https://www.tikwm.com$raw"
                else -> raw
            }
        }

        val author = data["author"].asObj()?.str("nickname").orEmpty()
        val rawTitle = data.str("title").trim()
        val title = when {
            rawTitle.isNotBlank() && author.isNotBlank() -> "$author: $rawTitle"
            rawTitle.isNotBlank() -> rawTitle
            author.isNotBlank() -> "TikTok de $author"
            else -> "Vídeo de TikTok"
        }.take(120)
        val thumb = normalizeTikWmUrl(data.str("cover").ifBlank { data.str("origin_cover") })
        val durSec = data.longVal("duration", 0L)
        val durText = if (durSec > 0L) formatDurationSec(durSec) else ""

        val opts = mutableListOf<VideoQualityOption>()
        val seen = hashSetOf<String>()

        fun addVideoOption(id: String, urlRaw: String, label: String, qLabel: String, sizeBytes: Long) {
            val u = normalizeTikWmUrl(urlRaw)
            if (u.startsWith("http") && seen.add(u)) {
                opts.add(
                    VideoQualityOption(
                        id = id,
                        label = label,
                        qualityLabel = qLabel,
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = u,
                        referer = "https://www.tikwm.com/",
                        userAgent = DESKTOP_UA,
                        fileSizeBytes = sizeBytes
                    )
                )
            }
        }

        addVideoOption("tt_hd", hdPlayRaw, "HD Sin marca · MP4", "HD", data.longVal("hd_size", -1L))
        addVideoOption("tt_sd", playRaw, "Sin marca · MP4", "Estándar", data.longVal("size", -1L))
        addVideoOption("tt_wm", wmPlayRaw, "Original con marca · MP4", "Original", data.longVal("wm_size", -1L))

        val musicUrl = normalizeTikWmUrl(data.str("music"))
        if (musicUrl.startsWith("http") && seen.add(musicUrl)) {
            opts.add(
                VideoQualityOption(
                    id = "tt_aud",
                    label = "Audio original · MP3",
                    qualityLabel = "Audio",
                    ext = "mp3",
                    mimeType = "audio/mpeg",
                    downloadUrl = musicUrl,
                    referer = "https://www.tikwm.com/",
                    userAgent = DESKTOP_UA,
                    isAudioOnly = true
                )
            )
        }

        if (opts.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "TikTok",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "tt_vid_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durText,
                    options = opts
                )
            ),
            serviceUsed = "Extractor TikTok directo"
        )
    }.getOrNull()

    internal fun parseTikTokHtmlRehydration(
        html: String,
        sourceUrl: String,
        cookies: String,
        userAgent: String
    ): ResolvedVideoSource? = runCatching {
        val scriptPatterns = listOf(
            Regex("""<script[^>]+id=["']__UNIVERSAL_DATA_FOR_REHYDRATION__["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            Regex("""<script[^>]+id=["']SIGI_STATE["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        )
        val rawJson = scriptPatterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1)?.trim() }
            ?: return@runCatching null
        val root = lenientJson.parseToJsonElement(rawJson).asObj() ?: return@runCatching null

        val itemStruct = root["__DEFAULT_SCOPE__"].asObj()
            ?.get("webapp.video-detail").asObj()
            ?.get("itemInfo").asObj()
            ?.get("itemStruct").asObj()
            ?: root["ItemModule"].asObj()?.values?.firstOrNull().asObj()
            ?: return@runCatching null

        val videoObj = itemStruct["video"].asObj() ?: return@runCatching null
        val author = itemStruct["author"].asObj()?.str("nickname").orEmpty()
        val desc = itemStruct.str("desc").trim()
        val title = when {
            desc.isNotBlank() && author.isNotBlank() -> "$author: $desc"
            desc.isNotBlank() -> desc
            author.isNotBlank() -> "TikTok de $author"
            else -> "Vídeo de TikTok"
        }.take(120)
        val thumb = videoObj.str("cover").ifBlank { videoObj.str("originCover") }
        val durSec = videoObj.longVal("duration", 0L)
        val durText = if (durSec > 0L) formatDurationSec(durSec) else ""

        val scored = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seen = hashSetOf<String>()

        fun addStream(rank: Int, rawUrl: String, qLabel: String, resText: String, sizeBytes: Long) {
            val clean = rawUrl.replace("\\u002F", "/").replace("\\u0026", "&").trim()
            if (!clean.startsWith("http") || !seen.add(clean)) return
            scored.add(
                rank to VideoQualityOption(
                    id = "tt_web_${scored.size}",
                    label = "$qLabel · MP4",
                    qualityLabel = qLabel,
                    resolutionText = resText,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    downloadUrl = clean,
                    referer = "https://www.tiktok.com/",
                    userAgent = userAgent,
                    cookies = cookies,
                    fileSizeBytes = sizeBytes
                )
            )
        }

        val bitrateArr = videoObj["bitrateInfo"].asArr()
        bitrateArr?.forEach { el ->
            val bObj = el.asObj() ?: return@forEach
            val bitrate = bObj.intVal("Bitrate", 0)
            val playAddr = bObj["PlayAddr"].asObj() ?: return@forEach
            val h = playAddr.intVal("Height", 0)
            val w = playAddr.intVal("Width", 0)
            val sz = playAddr.longVal("DataSize", -1L)
            val qLabel = if (h >= 1080) "1080p HD" else if (h >= 720) "720p HD" else if (h > 0) "${h}p" else "HD"
            val resText = if (w > 0 && h > 0) "${w}x$h" else ""
            val urlList = playAddr["UrlList"].asArr()
            val chosen = urlList?.firstNotNullOfOrNull { uEl ->
                runCatching { uEl.jsonPrimitive.contentOrNull }.getOrNull()?.takeIf { it.startsWith("http") }
            }
            if (!chosen.isNullOrBlank()) {
                addStream(bitrate + h * 1000, chosen, qLabel, resText, sz)
            }
        }

        addStream(500, videoObj.str("downloadAddr"), "Descarga HD", "", -1L)
        addStream(400, videoObj.str("playAddr"), "Original", "", -1L)

        if (scored.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "TikTok",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "tt_web_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durText,
                    options = scored.sortedByDescending { it.first }.map { it.second }
                )
            ),
            serviceUsed = "Extractor TikTok directo"
        )
    }.getOrNull()

    private const val IG_APP_ID = "936619743392459"

    internal fun instagramShortcodeToMediaId(shortcode: String): String? {
        val clean = shortcode.trim()
        if (clean.isEmpty() || clean.length > 28) return null
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        var id = java.math.BigInteger.ZERO
        val base = java.math.BigInteger.valueOf(64L)
        for (ch in clean) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0) return null
            id = id.multiply(base).add(java.math.BigInteger.valueOf(idx.toLong()))
        }
        return if (id > java.math.BigInteger.ZERO) id.toString() else null
    }

    private fun extractCookieValue(cookieHeader: String, name: String): String {
        if (cookieHeader.isBlank()) return ""
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.trim()
            .orEmpty()
    }

    private fun decodeBasicHtmlEntities(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .trim()

    private fun resolveInstagramDirectWithDiagnostic(url: String): Pair<ResolvedVideoSource?, String?> {
        val igCookies = listOf(
            HiddenWebViewHost.getCookiesForUrl("https://www.instagram.com/"),
            HiddenWebViewHost.getCookiesForUrl("https://i.instagram.com/"),
            HiddenWebViewHost.getCookiesForUrl(url)
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val csrfToken = extractCookieValue(igCookies, "csrftoken")
        val browserUa = HiddenWebViewHost.resolveBrowserUserAgent(null).ifBlank { DESKTOP_UA }

        val shortcode = Regex("""instagram\.com/(?:[^/]+/)?(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
        val storyMediaId = Regex("""instagram\.com/stories/[^/]+/(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)
        val mediaId = storyMediaId ?: shortcode?.let(::instagramShortcodeToMediaId)

        val apiHeaders = buildMap {
            put("Accept", "*/*")
            put("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            put("X-IG-App-ID", IG_APP_ID)
            put("X-Requested-With", "XMLHttpRequest")
            put("Sec-Fetch-Mode", "cors")
            put("Sec-Fetch-Site", "same-origin")
            if (csrfToken.isNotBlank()) put("X-CSRFToken", csrfToken)
        }

        // 1. Authenticated / Web API v1 media info (supports Reels, Posts, Carousels, Stories with WebView session cookies)
        if (!mediaId.isNullOrBlank()) {
            val apiUrls = listOf(
                "https://www.instagram.com/api/v1/media/$mediaId/info/",
                "https://i.instagram.com/api/v1/media/$mediaId/info/"
            )
            for (apiUrl in apiUrls) {
                val apiResp = fetchTextWithCookies(
                    urlStr = apiUrl,
                    referer = url,
                    userAgent = browserUa,
                    initialCookies = igCookies,
                    extraHeaders = apiHeaders
                )
                if (apiResp != null && apiResp.text.trimStart().startsWith("{")) {
                    parseInstagramMediaInfoJson(apiResp.text, url, apiResp.cookies.ifBlank { igCookies }, browserUa)
                        ?.let { resolved ->
                            if (hasReachableMediaOption(resolved)) return resolved to null
                        }
                }
            }
        }

        // 2. Instagram GraphQL web query (works with or without cookies on public Reels/Posts)
        if (!shortcode.isNullOrBlank()) {
            val varsEncoded = URLEncoder.encode("""{"shortcode":"$shortcode"}""", "UTF-8")
            val gqlUrls = listOf(
                "https://www.instagram.com/graphql/query/?doc_id=8845758582119845&variables=$varsEncoded",
                "https://www.instagram.com/graphql/query/?doc_id=10015901848480474&variables=$varsEncoded",
                "https://www.instagram.com/api/v1/media/web_info/?shortcode=$shortcode"
            )
            for (gqlUrl in gqlUrls) {
                val gqlResp = fetchTextWithCookies(
                    urlStr = gqlUrl,
                    referer = url,
                    userAgent = DESKTOP_UA,
                    initialCookies = igCookies,
                    extraHeaders = apiHeaders
                )
                if (gqlResp != null && gqlResp.text.trimStart().startsWith("{")) {
                    parseInstagramGraphQlOrMediaJson(gqlResp.text, url, gqlResp.cookies.ifBlank { igCookies }, DESKTOP_UA)
                        ?.let { resolved ->
                            if (hasReachableMediaOption(resolved)) return resolved to null
                        }
                }
            }
        }

        // 3. Embed & main HTML scraping WITH WebView session cookies + modern JSON blob extraction
        val candidatePages = buildList {
            if (!shortcode.isNullOrBlank()) {
                add("https://www.instagram.com/p/$shortcode/embed/captioned/")
                add("https://www.instagram.com/reel/$shortcode/embed/")
            }
            add(url)
        }
        var sawLoginWall = false
        for (target in candidatePages) {
            val fetched = fetchTextWithCookies(
                urlStr = target,
                referer = "https://www.instagram.com/",
                userAgent = DESKTOP_UA,
                initialCookies = igCookies,
                extraHeaders = mapOf("Accept-Language" to "es-ES,es;q=0.9,en;q=0.8")
            ) ?: continue
            val html = fetched.text
            val mergedCookies = fetched.cookies.ifBlank { igCookies }
            if (fetched.finalUrl.contains("/accounts/login", ignoreCase = true) ||
                html.contains("login_and_signup_page", ignoreCase = true)
            ) {
                sawLoginWall = true
            }

            // Try modern Instagram embed contextJSON payload first (double-encoded gql_data)
            UniversalVideoExtractorEngine.parseInstagramEmbedContextJson(html, url, mergedCookies, DESKTOP_UA)?.let { resolved ->
                if (hasReachableMediaOption(resolved)) return resolved to null
            }

            // Try structured JSON blobs embedded inside modern Instagram pages
            parseInstagramHtmlEmbeddedJson(html, url, mergedCookies, DESKTOP_UA)?.let { resolved ->
                if (hasReachableMediaOption(resolved)) return resolved to null
            }

            val candidates = linkedSetOf<String>()
            val patterns = listOf(
                Regex("\"video_url\"\\s*:\\s*\"(https?:[^\"]+)\""),
                Regex("\"playable_url_quality_hd\"\\s*:\\s*\"(https?:[^\"]+)\""),
                Regex("\"playable_url\"\\s*:\\s*\"(https?:[^\"]+)\""),
                Regex("\"contentUrl\"\\s*:\\s*\"(https?:[^\"]+)\""),
                Regex("""<meta[^>]+property=["']og:video(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.(?:mp4|m3u8)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
            )
            patterns.forEach { re ->
                re.findAll(html).take(16).forEach { m ->
                    val raw = m.groupValues.lastOrNull { it.startsWith("http") } ?: m.value
                    val clean = unescapeExtractedUrl(raw)
                    if (clean.startsWith("http") &&
                        (clean.contains(".mp4", true) || clean.contains(".m3u8", true) ||
                            clean.contains("cdninstagram", true) || clean.contains("fbcdn", true))
                    ) {
                        candidates.add(clean)
                    }
                }
            }
            if (candidates.isNotEmpty()) {
                val title = decodeBasicHtmlEntities(
                    Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.getOrNull(1)?.ifBlank { null }
                        ?: "Vídeo de Instagram"
                )
                val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1).orEmpty()
                val opts = candidates.mapIndexed { idx, vUrl ->
                    val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(vUrl)
                    val (ext, mime) = WebPageVideoScanner.inferExtAndMime(vUrl)
                    val isHls = vUrl.contains(".m3u8", true)
                    rank to VideoQualityOption(
                        id = "ig_opt_$idx",
                        label = "$qLabel · ${if (isHls) "HLS" else ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = vUrl,
                        referer = "https://www.instagram.com/",
                        userAgent = DESKTOP_UA,
                        cookies = mergedCookies,
                        isHls = isHls
                    )
                }.sortedByDescending { it.first }.map { it.second }

                val resolved = ResolvedVideoSource(
                    pageUrl = url,
                    title = title.take(120),
                    platform = "Instagram",
                    thumbnailUrl = unescapeExtractedUrl(thumb),
                    videos = listOf(
                        DetectedWebVideoItem(
                            id = "ig_vid_0",
                            title = title.take(120),
                            sourcePageUrl = url,
                            thumbnailUrl = unescapeExtractedUrl(thumb),
                            options = opts
                        )
                    ),
                    serviceUsed = "Extractor Instagram directo"
                )
                if (hasReachableMediaOption(resolved)) return resolved to null
            }
        }

        // Return non-fatal diagnostic so HTML metadata, WebView capture, and dynamic web search can still run
        val softDiag = if (sawLoginWall) {
            "Instagram pidió iniciar sesión para ese enlace. Si es contenido privado o restringido, inicia sesión en el Navegador Web de Kuro para reutilizar tu sesión."
        } else null
        return null to softDiag
    }

    internal fun parseInstagramMediaInfoJson(
        jsonStr: String,
        sourceUrl: String,
        cookies: String = "",
        userAgent: String = DESKTOP_UA
    ): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        val itemsArr = root["items"].asArr() ?: return@runCatching null
        val first = itemsArr.firstOrNull().asObj() ?: return@runCatching null

        val captionText = first["caption"].asObj()?.str("text").orEmpty().trim()
        val ownerName = first["user"].asObj()?.str("username").orEmpty().ifBlank {
            first["user"].asObj()?.str("full_name").orEmpty()
        }
        val baseTitle = when {
            captionText.isNotBlank() && ownerName.isNotBlank() -> "@$ownerName: $captionText"
            captionText.isNotBlank() -> captionText
            ownerName.isNotBlank() -> "Instagram de @$ownerName"
            else -> "Vídeo de Instagram"
        }.take(120)

        fun extractThumb(obj: JsonObject?): String =
            obj?.get("image_versions2").asObj()?.get("candidates").asArr()?.firstOrNull().asObj()?.str("url").orEmpty()

        fun buildOptionsFromMediaNode(node: JsonObject, prefix: String): List<VideoQualityOption> {
            val scored = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seen = hashSetOf<String>()
            node["video_versions"].asArr()?.forEachIndexed { idx, vEl ->
                val vObj = vEl.asObj() ?: return@forEachIndexed
                val dlUrl = vObj.str("url").trim()
                if (!dlUrl.startsWith("http") || !seen.add(dlUrl)) return@forEachIndexed
                val w = vObj.intVal("width", 0)
                val h = vObj.intVal("height", 0)
                val qLabel = when {
                    h >= 1080 -> "1080p HD"
                    h >= 720 -> "720p HD"
                    h > 0 -> "${h}p"
                    else -> if (idx == 0) "HD" else "MP4"
                }
                val resText = if (w > 0 && h > 0) "${w}x$h" else ""
                val rank = if (w > 0 && h > 0) (w * h) else (1000 - idx)
                scored.add(
                    rank to VideoQualityOption(
                        id = "${prefix}_vv_$idx",
                        label = "$qLabel · MP4",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = dlUrl,
                        referer = "https://www.instagram.com/",
                        userAgent = userAgent,
                        cookies = cookies
                    )
                )
            }
            // Fallback: DASH manifest embedded inside API node when video_versions is absent
            val dashXml = node.str("video_dash_manifest")
            if (scored.isEmpty() && dashXml.contains("<BaseURL", ignoreCase = true)) {
                parseInstagramDashXmlToOption(dashXml, "${prefix}_dash", userAgent, cookies)?.let { opt ->
                    scored.add(2000 to opt)
                }
            }
            return scored.sortedByDescending { it.first }.map { it.second }
        }

        val detected = mutableListOf<DetectedWebVideoItem>()
        val carousel = first["carousel_media"].asArr()
        if (carousel != null && carousel.isNotEmpty()) {
            carousel.forEachIndexed { cIdx, cEl ->
                val cObj = cEl.asObj() ?: return@forEachIndexed
                val opts = buildOptionsFromMediaNode(cObj, "ig_car_$cIdx")
                if (opts.isNotEmpty()) {
                    val dur = (cObj.longVal("video_duration", 0L)).takeIf { it > 0L }?.let(::formatDurationSec).orEmpty()
                    detected.add(
                        DetectedWebVideoItem(
                            id = "ig_vid_$cIdx",
                            title = if (carousel.size > 1) "$baseTitle (${cIdx + 1})".take(120) else baseTitle,
                            sourcePageUrl = sourceUrl,
                            thumbnailUrl = extractThumb(cObj).ifBlank { extractThumb(first) },
                            durationText = dur,
                            options = opts
                        )
                    )
                }
            }
        } else {
            val opts = buildOptionsFromMediaNode(first, "ig_main")
            if (opts.isNotEmpty()) {
                val dur = (first.longVal("video_duration", 0L)).takeIf { it > 0L }?.let(::formatDurationSec).orEmpty()
                detected.add(
                    DetectedWebVideoItem(
                        id = "ig_vid_0",
                        title = baseTitle,
                        sourcePageUrl = sourceUrl,
                        thumbnailUrl = extractThumb(first),
                        durationText = dur,
                        options = opts
                    )
                )
            }
        }

        if (detected.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = baseTitle,
            platform = "Instagram",
            thumbnailUrl = detected.first().thumbnailUrl,
            videos = detected,
            serviceUsed = if (cookies.isNotBlank()) "Instagram API (con sesión)" else "Instagram API"
        )
    }.getOrNull()

    internal fun parseInstagramGraphQlOrMediaJson(
        jsonStr: String,
        sourceUrl: String,
        cookies: String = "",
        userAgent: String = DESKTOP_UA
    ): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        // Check wrapped media_info first if present
        if (root["items"].asArr() != null) {
            return@runCatching parseInstagramMediaInfoJson(jsonStr, sourceUrl, cookies, userAgent)
        }
        val data = root["data"].asObj() ?: root
        val mediaNode = data["xdt_shortcode_media"].asObj()
            ?: data["shortcode_media"].asObj()
            ?: data["xdt_api__v1__media__shortcode__web_info"].asObj()?.get("items").asArr()?.firstOrNull().asObj()
            ?: return@runCatching null

        if (mediaNode["video_versions"].asArr() != null || mediaNode["carousel_media"].asArr() != null) {
            val wrapped = buildJsonObject {
                put("items", JsonArray(listOf(mediaNode)))
            }.toString()
            return@runCatching parseInstagramMediaInfoJson(wrapped, sourceUrl, cookies, userAgent)
        }

        val owner = mediaNode["owner"].asObj()?.str("username").orEmpty()
        val caption = mediaNode["edge_media_to_caption"].asObj()
            ?.get("edges").asArr()?.firstOrNull().asObj()
            ?.get("node").asObj()?.str("text").orEmpty().trim()
        val baseTitle = when {
            caption.isNotBlank() && owner.isNotBlank() -> "@$owner: $caption"
            caption.isNotBlank() -> caption
            owner.isNotBlank() -> "Instagram de @$owner"
            else -> "Vídeo de Instagram"
        }.take(120)

        val detected = mutableListOf<DetectedWebVideoItem>()
        fun extractNodeVideo(node: JsonObject, id: String, title: String) {
            val opts = mutableListOf<VideoQualityOption>()
            val vidUrl = node.str("video_url").trim()
            if (vidUrl.startsWith("http")) {
                val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(vidUrl)
                opts.add(
                    VideoQualityOption(
                        id = "${id}_mp4",
                        label = if (qLabel != "Original") "$qLabel · MP4" else "HD · MP4",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = vidUrl,
                        referer = "https://www.instagram.com/",
                        userAgent = userAgent,
                        cookies = cookies
                    )
                )
            }
            val dashManifest = node["dash_info"].asObj()?.str("video_dash_manifest").orEmpty()
            if (opts.isEmpty() && dashManifest.contains("<BaseURL", ignoreCase = true)) {
                parseInstagramDashXmlToOption(dashManifest, "${id}_dash", userAgent, cookies)?.let { opts.add(it) }
            }
            if (opts.isNotEmpty()) {
                val thumb = node.str("display_url").ifBlank { node.str("thumbnail_src") }
                detected.add(
                    DetectedWebVideoItem(
                        id = id,
                        title = title,
                        sourcePageUrl = sourceUrl,
                        thumbnailUrl = thumb,
                        options = opts
                    )
                )
            }
        }

        val children = mediaNode["edge_sidecar_to_children"].asObj()?.get("edges").asArr()
        if (children != null && children.isNotEmpty()) {
            children.forEachIndexed { idx, el ->
                val node = el.asObj()?.get("node").asObj() ?: return@forEachIndexed
                extractNodeVideo(node, "ig_gql_$idx", if (children.size > 1) "$baseTitle (${idx + 1})".take(120) else baseTitle)
            }
        } else {
            extractNodeVideo(mediaNode, "ig_gql_0", baseTitle)
        }

        if (detected.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = baseTitle,
            platform = "Instagram",
            thumbnailUrl = detected.first().thumbnailUrl,
            videos = detected,
            serviceUsed = if (cookies.isNotBlank()) "Instagram GraphQL (con sesión)" else "Instagram GraphQL"
        )
    }.getOrNull()

    private fun parseInstagramHtmlEmbeddedJson(
        html: String,
        sourceUrl: String,
        cookies: String,
        userAgent: String
    ): ResolvedVideoSource? {
        // Match modern Relay/ScheduledServerJS <script type="application/json"> blocks containing video_versions or xdt_shortcode_media
        val scriptRe = Regex("""<script[^>]+type=["']application/json["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (m in scriptRe.findAll(html).take(40)) {
            val body = m.groupValues.getOrNull(1)?.trim().orEmpty()
            if (!body.contains("video_versions") && !body.contains("xdt_shortcode_media") && !body.contains("video_url")) {
                continue
            }
            for (markerKey in listOf("\"xdt_shortcode_media\"", "\"shortcode_media\"")) {
                val outerSlice = UniversalVideoExtractorEngine.extractOuterJsonObjectContaining(body, markerKey)
                if (!outerSlice.isNullOrBlank()) {
                    parseInstagramGraphQlOrMediaJson(outerSlice, sourceUrl, cookies, userAgent)?.let { return it }
                }
            }
            if (body.contains("\"video_versions\"")) {
                val vvUrls = linkedSetOf<String>()
                val urlRe = Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.mp4(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
                val vvIdx = body.indexOf("\"video_versions\"")
                val window = body.substring(vvIdx, (vvIdx + 8000).coerceAtMost(body.length))
                urlRe.findAll(window).take(8).forEach { um ->
                    val clean = unescapeExtractedUrl(um.value)
                    if (clean.startsWith("http")) vvUrls.add(clean)
                }
                if (vvUrls.isNotEmpty()) {
                    val opts = vvUrls.mapIndexed { i, u ->
                        val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(u)
                        VideoQualityOption(
                            id = "ig_rel_$i",
                            label = "$qLabel · MP4",
                            qualityLabel = qLabel,
                            resolutionText = resText,
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = u,
                            referer = "https://www.instagram.com/",
                            userAgent = userAgent,
                            cookies = cookies
                        )
                    }
                    return ResolvedVideoSource(
                        pageUrl = sourceUrl,
                        title = "Vídeo de Instagram",
                        platform = "Instagram",
                        videos = listOf(
                            DetectedWebVideoItem(
                                id = "ig_rel_vid_0",
                                title = "Vídeo de Instagram",
                                sourcePageUrl = sourceUrl,
                                options = opts
                            )
                        ),
                        serviceUsed = "Extractor Instagram directo"
                    )
                }
            }
        }
        return null
    }

    private fun parseInstagramDashXmlToOption(
        dashXmlRaw: String,
        id: String,
        userAgent: String,
        cookies: String
    ): VideoQualityOption? {
        val xml = dashXmlRaw.replace("\\u003C", "<").replace("\\u003E", ">").replace("\\/", "/")
        val sets = Regex("""<AdaptationSet\b([^>]*)>(.*?)</AdaptationSet>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(xml)
        var bestVideoUrl = ""
        var bestVideoRes = ""
        var bestVideoArea = 0
        var bestAudioUrl = ""

        for (set in sets) {
            val attrs = set.groupValues[1]
            val body = set.groupValues[2]
            val isAudio = attrs.contains("audio", ignoreCase = true) || body.contains("mp4a", ignoreCase = true)
            val repRe = Regex("""<Representation\b([^>]*)>.*?<BaseURL[^>]*>([^<]+)</BaseURL>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (rep in repRe.findAll(body)) {
                val rAttrs = rep.groupValues[1]
                val baseUrl = decodeBasicHtmlEntities(rep.groupValues[2].trim())
                if (!baseUrl.startsWith("http")) continue
                if (isAudio) {
                    if (bestAudioUrl.isBlank()) bestAudioUrl = baseUrl
                } else {
                    val w = Regex("""width=["'](\d+)["']""").find(rAttrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val h = Regex("""height=["'](\d+)["']""").find(rAttrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val area = w * h
                    if (bestVideoUrl.isBlank() || area > bestVideoArea) {
                        bestVideoUrl = baseUrl
                        bestVideoArea = area
                        bestVideoRes = if (w > 0 && h > 0) "${w}x$h" else ""
                    }
                }
            }
        }
        if (bestVideoUrl.isBlank()) return null
        return VideoQualityOption(
            id = id,
            label = if (bestVideoRes.isNotBlank()) "$bestVideoRes · MP4 (DASH)" else "HD · MP4",
            qualityLabel = if (bestVideoRes.isNotBlank()) bestVideoRes else "HD",
            resolutionText = bestVideoRes,
            ext = "mp4",
            mimeType = "video/mp4",
            downloadUrl = bestVideoUrl,
            referer = "https://www.instagram.com/",
            userAgent = userAgent,
            cookies = cookies,
            auxiliaryAudioUrl = bestAudioUrl,
            auxiliaryAudioMimeType = if (bestAudioUrl.isNotBlank()) "audio/mp4" else ""
        )
    }

    private fun resolveFacebookDirect(url: String): ResolvedVideoSource? {
        val fetched = fetchTextWithCookies(
            urlStr = url,
            referer = "https://www.facebook.com/",
            userAgent = DESKTOP_UA,
            extraHeaders = mapOf(
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "es-ES,es;q=0.9,en;q=0.8",
                "Sec-Fetch-Site" to "none",
                "Sec-Fetch-Mode" to "navigate"
            )
        ) ?: return null

        val html = fetched.text
        val scored = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seen = hashSetOf<String>()

        val hdKeys = listOf("browser_native_hd_url", "playable_url_quality_hd", "hd_src_no_ratelimit", "hd_src")
        val sdKeys = listOf("browser_native_sd_url", "playable_url", "sd_src_no_ratelimit", "sd_src")

        fun scanKey(key: String, rank: Int, label: String, qLabel: String) {
            val re = Regex("\"$key\"\\s*:\\s*\"(https?:[^\"]+)\"")
            re.findAll(html).take(6).forEach { m ->
                val clean = unescapeExtractedUrl(m.groupValues[1])
                if (clean.startsWith("http") && seen.add(clean)) {
                    scored.add(
                        rank to VideoQualityOption(
                            id = "fb_${scored.size}",
                            label = "$label · MP4",
                            qualityLabel = qLabel,
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = clean,
                            referer = "https://www.facebook.com/",
                            userAgent = DESKTOP_UA,
                            cookies = fetched.cookies
                        )
                    )
                }
            }
        }

        hdKeys.forEach { scanKey(it, 1000, "HD", "HD") }
        sdKeys.forEach { scanKey(it, 500, "SD", "SD") }

        if (scored.isEmpty()) {
            if (fetched.finalUrl.contains("/login", ignoreCase = true) ||
                html.contains("id=\"login_form\"", ignoreCase = true)
            ) {
                throw PlatformDiagnosticException(
                    "Este vídeo de Facebook es privado o exige iniciar sesión. Puedes abrirlo en el Navegador Web de Kuro."
                )
            }
            return null
        }

        val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.ifBlank { null }
            ?: Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
            ?: "Vídeo de Facebook"
        val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1).orEmpty()

        val resolved = ResolvedVideoSource(
            pageUrl = url,
            title = title.trim().take(120),
            platform = "Facebook",
            thumbnailUrl = unescapeExtractedUrl(thumb),
            videos = listOf(
                DetectedWebVideoItem(
                    id = "fb_vid_0",
                    title = title.trim().take(120),
                    sourcePageUrl = url,
                    thumbnailUrl = unescapeExtractedUrl(thumb),
                    options = scored.sortedByDescending { it.first }.map { it.second }
                )
            ),
            serviceUsed = "Extractor Facebook directo"
        )
        return if (hasReachableMediaOption(resolved)) resolved else null
    }

    private fun resolvePinterestDirect(url: String): ResolvedVideoSource? {
        val fetched = fetchTextWithCookies(
            urlStr = url,
            referer = "https://www.pinterest.com/",
            userAgent = DESKTOP_UA
        ) ?: return null
        val html = fetched.text
        val scored = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seen = hashSetOf<String>()

        // Match video_list entries and v.pinimg.com direct URLs
        val pinUrlRe = Regex("""https?:\\?/\\?/v[^"'\s<>\\]*pinimg\.com[^"'\s<>\\]+\.(?:mp4|m3u8)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
        pinUrlRe.findAll(html).take(16).forEach { m ->
            val clean = unescapeExtractedUrl(m.value)
            if (clean.startsWith("http") && seen.add(clean)) {
                val isHls = clean.contains(".m3u8", true)
                val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(clean)
                val finalRank = if (isHls) rank - 500 else rank + 500
                scored.add(
                    finalRank to VideoQualityOption(
                        id = "pin_${scored.size}",
                        label = "$qLabel · ${if (isHls) "HLS" else "MP4"}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = "mp4",
                        mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                        downloadUrl = clean,
                        referer = "https://www.pinterest.com/",
                        userAgent = DESKTOP_UA,
                        isHls = isHls
                    )
                )
            }
        }
        if (scored.isEmpty()) return null

        val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.ifBlank { null }
            ?: "Vídeo de Pinterest"
        val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1).orEmpty()

        val resolved = ResolvedVideoSource(
            pageUrl = url,
            title = title.trim().take(120),
            platform = "Pinterest",
            thumbnailUrl = unescapeExtractedUrl(thumb),
            videos = listOf(
                DetectedWebVideoItem(
                    id = "pin_0",
                    title = title.trim().take(120),
                    sourcePageUrl = url,
                    thumbnailUrl = unescapeExtractedUrl(thumb),
                    options = scored.sortedByDescending { it.first }.map { it.second }
                )
            ),
            serviceUsed = "Extractor Pinterest directo"
        )
        return if (hasReachableMediaOption(resolved)) resolved else null
    }

    private fun resolveTwitterDirect(url: String): ResolvedVideoSource? {
        val tweetId = Regex("""/status/(\d+)""").find(url)?.groupValues?.getOrNull(1) ?: return null

        // 1. Primary: FxTwitter public API (returns clean MP4 bitrate variants, dimensions, author, text)
        runCatching {
            val fxJson = HighSpeedDownloadEngine.fetchTextFast(
                urlStr = "https://api.fxtwitter.com/status/$tweetId",
                userAgent = DESKTOP_UA,
                connectTimeoutMs = 4_500,
                readTimeoutMs = 5_500
            )
            if (!fxJson.isNullOrBlank()) {
                parseFxTwitterJson(fxJson, url)?.let { if (hasReachableMediaOption(it)) return it }
            }
        }

        // 2. Secondary: VxTwitter public API
        runCatching {
            val vxJson = HighSpeedDownloadEngine.fetchTextFast(
                urlStr = "https://api.vxtwitter.com/Twitter/status/$tweetId",
                userAgent = DESKTOP_UA,
                connectTimeoutMs = 4_500,
                readTimeoutMs = 5_500
            )
            if (!vxJson.isNullOrBlank()) {
                parseVxTwitterJson(vxJson, url)?.let { if (hasReachableMediaOption(it)) return it }
            }
        }

        // 3. Tertiary: Twitter syndication widget endpoint
        val syndicationUrl = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&token=x"
        val json = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(
                urlStr = syndicationUrl,
                userAgent = DESKTOP_UA,
                connectTimeoutMs = 4_500,
                readTimeoutMs = 5_500
            )
        }.getOrNull()
        if (!json.isNullOrBlank()) {
            parseTwitterSyndicationJson(json, url)?.let { if (hasReachableMediaOption(it)) return it }
        }
        return null
    }

    internal fun parseFxTwitterJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        val tweet = root["tweet"].asObj() ?: return@runCatching null
        val media = tweet["media"].asObj() ?: return@runCatching null
        val videosArr = media["videos"].asArr() ?: return@runCatching null

        val items = mutableListOf<DetectedWebVideoItem>()
        val author = tweet["author"].asObj()?.str("name").orEmpty()
        val text = tweet.str("text").replace(Regex("""https?://\S+"""), "").trim()
        val baseTitle = when {
            text.isNotBlank() && author.isNotBlank() -> "$author: $text"
            text.isNotBlank() -> text
            author.isNotBlank() -> "Vídeo de $author"
            else -> "Vídeo de X / Twitter"
        }.take(120)

        videosArr.forEachIndexed { vIdx, vEl ->
            val vObj = vEl.asObj() ?: return@forEachIndexed
            val thumb = vObj.str("thumbnail_url")
            val w = vObj.intVal("width", 0)
            val h = vObj.intVal("height", 0)
            val resFallback = if (w > 0 && h > 0) "${w}x$h" else ""
            val durSec = vObj.longVal("duration", 0L)
            val options = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seen = hashSetOf<String>()

            vObj["formats"].asArr()?.forEach { fEl ->
                val f = fEl.asObj() ?: return@forEach
                val dl = f.str("url").trim()
                if (!dl.startsWith("http") || !seen.add(dl)) return@forEach
                val container = f.str("container").lowercase(Locale.ROOT)
                val isHls = container.contains("m3u8") || dl.contains(".m3u8", true)
                val (qLabel, resText, metaRank) = WebPageVideoScanner.inferQualityMeta(dl)
                val bitrate = f.intVal("bitrate", 0)
                val rank = if (isHls) -100 else (if (bitrate > 0) bitrate else metaRank)
                options.add(
                    rank to VideoQualityOption(
                        id = "fx_${vIdx}_${options.size}",
                        label = if (isHls) "HLS Adaptativo" else if (qLabel != "Original") "$qLabel · MP4" else "MP4",
                        qualityLabel = qLabel,
                        resolutionText = resText.ifBlank { resFallback },
                        ext = "mp4",
                        mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                        downloadUrl = dl,
                        referer = sourceUrl,
                        userAgent = DESKTOP_UA,
                        isHls = isHls
                    )
                )
            }
            val directUrl = vObj.str("url").trim()
            if (directUrl.startsWith("http") && seen.add(directUrl)) {
                val (qLabel, resText, metaRank) = WebPageVideoScanner.inferQualityMeta(directUrl)
                options.add(
                    (metaRank + 1000) to VideoQualityOption(
                        id = "fx_${vIdx}_main",
                        label = if (qLabel != "Original") "$qLabel · MP4" else "HD · MP4",
                        qualityLabel = qLabel,
                        resolutionText = resText.ifBlank { resFallback },
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = directUrl,
                        referer = sourceUrl,
                        userAgent = DESKTOP_UA
                    )
                )
            }
            if (options.isNotEmpty()) {
                val itemTitle = if (videosArr.size > 1) "$baseTitle (${vIdx + 1})" else baseTitle
                items.add(
                    DetectedWebVideoItem(
                        id = "fx_vid_$vIdx",
                        title = itemTitle.take(120),
                        sourcePageUrl = sourceUrl,
                        thumbnailUrl = thumb,
                        durationText = if (durSec > 0L) formatDurationSec(durSec) else "",
                        options = options.sortedByDescending { it.first }.map { it.second }
                    )
                )
            }
        }
        if (items.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = items.first().title,
            platform = "X / Twitter",
            thumbnailUrl = items.first().thumbnailUrl,
            videos = items,
            serviceUsed = "Extractor X directo"
        )
    }.getOrNull()

    internal fun parseVxTwitterJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
        val mediaArr = root["media_extended"].asArr() ?: return@runCatching null
        val user = root.str("user_name")
        val text = root.str("text").replace(Regex("""https?://\S+"""), "").trim()
        val baseTitle = when {
            text.isNotBlank() && user.isNotBlank() -> "$user: $text"
            text.isNotBlank() -> text
            user.isNotBlank() -> "Vídeo de $user"
            else -> "Vídeo de X / Twitter"
        }.take(120)

        val items = mutableListOf<DetectedWebVideoItem>()
        mediaArr.forEachIndexed { idx, el ->
            val m = el.asObj() ?: return@forEachIndexed
            val type = m.str("type").lowercase(Locale.ROOT)
            if (type != "video" && type != "gif") return@forEachIndexed
            val dl = m.str("url").trim()
            if (!dl.startsWith("http")) return@forEachIndexed
            val thumb = m.str("thumbnail_url")
            val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(dl)
            items.add(
                DetectedWebVideoItem(
                    id = "vx_vid_$idx",
                    title = if (mediaArr.size > 1) "$baseTitle (${idx + 1})" else baseTitle,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    options = listOf(
                        VideoQualityOption(
                            id = "vx_opt_$idx",
                            label = if (qLabel != "Original") "$qLabel · MP4" else "MP4",
                            qualityLabel = qLabel,
                            resolutionText = resText,
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = dl,
                            referer = sourceUrl,
                            userAgent = DESKTOP_UA
                        )
                    )
                )
            )
        }
        if (items.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = items.first().title,
            platform = "X / Twitter",
            thumbnailUrl = items.first().thumbnailUrl,
            videos = items,
            serviceUsed = "Extractor X directo"
        )
    }.getOrNull()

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
                val finalRank = if (isHls) -100 else (if (bitrate > 0) bitrate else rank)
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
        val jsonEndpoints = listOf(
            "https://www.reddit.com/comments/$postId.json?raw_json=1",
            "https://old.reddit.com/comments/$postId.json?raw_json=1"
        )
        for (jsonUrl in jsonEndpoints) {
            val json = runCatching {
                HighSpeedDownloadEngine.fetchTextFast(jsonUrl, userAgent = "Mozilla/5.0 (compatible; KuroLibrary/2.5; Android)")
            }.getOrNull()
            if (!json.isNullOrBlank()) {
                parseRedditPostJson(json, url)?.let { if (hasReachableMediaOption(it)) return it }
            }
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
        val previewVideo = postData["preview"].asObj()?.get("reddit_video_preview").asObj()
        val redditVideo = media?.get("reddit_video").asObj()
            ?: crosspostMedia?.get("reddit_video").asObj()
            ?: previewVideo
            ?: return@runCatching null

        val options = mutableListOf<VideoQualityOption>()
        val hlsUrl = redditVideo.str("hls_url").replace("&amp;", "&").trim()
        val fallbackUrl = redditVideo.str("fallback_url").replace("&amp;", "&").trim()
        val height = redditVideo.intVal("height", 0)
        val width = redditVideo.intVal("width", 0)
        val resText = if (width > 0 && height > 0) "${width}x$height" else ""
        val durSec = redditVideo.longVal("duration", 0L)
        val hasAudio = redditVideo["has_audio"]?.jsonPrimitive?.contentOrNull?.equals("true", true) != false

        // Prioritize HLS when audio is expected because Reddit DASH fallback_url lacks audio track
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
                    userAgent = DESKTOP_UA,
                    isHls = true
                )
            )
        }
        if (fallbackUrl.startsWith("http")) {
            val mp4Label = when {
                !hasAudio && height > 0 -> "${height}p (sin audio) · MP4"
                hlsUrl.startsWith("http") && height > 0 -> "${height}p (solo vídeo) · MP4"
                height > 0 -> "${height}p · MP4"
                else -> "Original · MP4"
            }
            options.add(
                VideoQualityOption(
                    id = "rd_mp4_1",
                    label = mp4Label,
                    qualityLabel = if (height > 0) "${height}p" else "MP4",
                    resolutionText = resText,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    downloadUrl = fallbackUrl,
                    referer = sourceUrl,
                    userAgent = DESKTOP_UA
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
        val match = Regex("""vimeo\.com/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\d+)(?:/([a-zA-Z0-9]+))?""").find(url)
        val vidId = match?.groupValues?.getOrNull(1) ?: return null
        val pathHash = match.groupValues.getOrNull(2).orEmpty()
        val queryHash = Regex("""[?&]h=([a-zA-Z0-9]+)""").find(url)?.groupValues?.getOrNull(1).orEmpty()
        val hash = pathHash.ifBlank { queryHash }

        val directConfigUrl = buildString {
            append("https://player.vimeo.com/video/$vidId/config")
            if (hash.isNotBlank()) append("?h=$hash")
        }
        val directJson = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(directConfigUrl, referer = "https://vimeo.com/", userAgent = DESKTOP_UA)
        }.getOrNull()
        if (!directJson.isNullOrBlank()) {
            parseVimeoConfigJson(directJson, url)?.let { if (hasReachableMediaOption(it)) return it }
        }

        // Fallback: read player config URL / embedded JSON from Vimeo page HTML
        val playerUrl = buildString {
            append("https://player.vimeo.com/video/$vidId")
            if (hash.isNotBlank()) append("?h=$hash")
        }
        val html = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(playerUrl, referer = "https://vimeo.com/", userAgent = DESKTOP_UA)
        }.getOrNull()
        if (!html.isNullOrBlank()) {
            val inlineConfig = extractBalancedJsonObject(html, "window.playerConfig")
                ?: extractBalancedJsonObject(html, "clip_page_config")
            if (!inlineConfig.isNullOrBlank()) {
                parseVimeoConfigJson(inlineConfig, url)?.let { if (hasReachableMediaOption(it)) return it }
                val cfgUrl = Regex("\"config_url\"\\s*:\\s*\"(https?:[^\"]+)\"").find(inlineConfig)?.groupValues?.getOrNull(1)
                    ?.let(::unescapeExtractedUrl)
                if (!cfgUrl.isNullOrBlank()) {
                    val fetchedCfg = runCatching {
                        HighSpeedDownloadEngine.fetchTextFast(cfgUrl, referer = "https://vimeo.com/", userAgent = DESKTOP_UA)
                    }.getOrNull()
                    if (!fetchedCfg.isNullOrBlank()) {
                        parseVimeoConfigJson(fetchedCfg, url)?.let { if (hasReachableMediaOption(it)) return it }
                    }
                }
            }
        }
        return null
    }

    internal fun parseVimeoConfigJson(jsonStr: String, sourceUrl: String): ResolvedVideoSource? = runCatching {
        val root = lenientJson.parseToJsonElement(jsonStr).asObj() ?: return@runCatching null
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
                    (1000 + h) to VideoQualityOption(
                        id = "vimeo_p_$i",
                        label = "$q · MP4",
                        qualityLabel = q,
                        resolutionText = if (w > 0 && h > 0) "${w}x$h" else "",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = dl,
                        referer = "https://vimeo.com/",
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
                    referer = "https://vimeo.com/",
                    userAgent = DESKTOP_UA,
                    isHls = true
                )
            )
        }
        if (opts.isEmpty()) return@runCatching null
        ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "Vimeo",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "vimeo_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    options = opts.sortedByDescending { it.first }.map { it.second }
                )
            ),
            serviceUsed = "Extractor Vimeo directo"
        )
    }.getOrNull()

    private fun resolveDailymotionDirect(url: String): ResolvedVideoSource? {
        val vidId = Regex("""(?:dailymotion\.com/(?:video|embed/video)/|dai\.ly/)([a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1) ?: return null
        val json = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(
                "https://www.dailymotion.com/player/metadata/video/$vidId",
                referer = "https://www.dailymotion.com/",
                userAgent = DESKTOP_UA
            )
        }.getOrNull() ?: return null

        val root = runCatching { lenientJson.parseToJsonElement(json).asObj() }.getOrNull() ?: return null
        val errorObj = root["error"].asObj()
        if (errorObj != null) {
            val errTitle = errorObj.str("title").ifBlank { errorObj.str("message") }
            if (errTitle.isNotBlank()) {
                throw PlatformDiagnosticException("Dailymotion restringió este vídeo: $errTitle")
            }
            return null
        }

        val title = root.str("title", "Vídeo de Dailymotion").ifBlank { "Vídeo de Dailymotion" }.take(120)
        val thumb = root["posters"].asObj().str("720").ifBlank { root["posters"].asObj().str("480") }
        val qualities = root["qualities"].asObj() ?: return null
        val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
        for ((key, value) in qualities) {
            val arr = value.asArr() ?: continue
            for ((i, el) in arr.withIndex()) {
                val qObj = el.asObj() ?: continue
                val dl = qObj.str("url").trim()
                if (!dl.startsWith("http")) continue
                val type = qObj.str("type").lowercase(Locale.ROOT)
                val isHls = type.contains("mpegurl") || dl.contains(".m3u8", true)
                val baseRank = key.toIntOrNull() ?: if (key.equals("auto", true)) 900 else 100
                val rank = if (isHls) baseRank else baseRank + 2000
                opts.add(
                    rank to VideoQualityOption(
                        id = "dm_${key}_$i",
                        label = if (key.equals("auto", true)) "HLS Adaptativo" else "${key}p · ${if (isHls) "HLS" else "MP4"}",
                        qualityLabel = if (key.equals("auto", true)) "HLS" else "${key}p",
                        ext = "mp4",
                        mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                        downloadUrl = dl,
                        referer = "https://www.dailymotion.com/",
                        userAgent = DESKTOP_UA,
                        isHls = isHls
                    )
                )
            }
        }
        if (opts.isEmpty()) return null
        val resolved = ResolvedVideoSource(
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
        return if (hasReachableMediaOption(resolved)) resolved else null
    }

    private fun resolveViaHtmlMetadata(url: String, platform: String): ResolvedVideoSource? {
        val uas = listOf(
            DESKTOP_UA,
            "Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)"
        )
        for (ua in uas) {
            val parsed = runCatching {
                val html = HighSpeedDownloadEngine.fetchTextFast(
                    urlStr = url,
                    userAgent = ua,
                    connectTimeoutMs = 4_500,
                    readTimeoutMs = 6_000
                ) ?: return@runCatching null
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
                    Regex("\"(?:playAddr|downloadAddr|video_url|playable_url_quality_hd|playable_url|contentUrl|hd_src|sd_src|browser_native_hd_url|browser_native_sd_url|fallback_url|hls_url|hlsUrl|manifest_url|stream_url)\"\\s*:\\s*\"(https?:[^\"]+)\"", RegexOption.IGNORE_CASE),
                    Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.(?:mp4|m3u8|webm|mpd)(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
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
            withTimeoutOrNull(14_000L) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<Pair<String?, List<SniffedVideoStream>>> { cont ->
                        val handler = Handler(Looper.getMainLooper())
                        val finished = AtomicBoolean(false)
                        val scheduledScan = AtomicBoolean(false)
                        val sniffed = Collections.synchronizedList(mutableListOf<SniffedVideoStream>())

                        val attached = runCatching {
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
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
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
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
                                        val acceptHdr = request?.requestHeaders?.entries
                                            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
                                            ?.value.orEmpty().lowercase(Locale.ROOT)
                                        val looksMediaReq = WebPageVideoScanner.isLikelyVideoStreamUrl(reqUrl) ||
                                            acceptHdr.contains("video/") ||
                                            acceptHdr.contains("mpegurl") ||
                                            reqUrl.contains(".mpd", ignoreCase = true)
                                        if (looksMediaReq && reqUrl.startsWith("http")) {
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

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    if (finished.get()) return
                                    runCatching {
                                        view?.evaluateJavascript(
                                            """
                                            (function(){
                                              if(window.__kuroNetHook) return;
                                              window.__kuroNetHook = true;
                                              window.__kuroCapturedUrls = [];
                                              function rec(u){
                                                if(typeof u==='string' && /^https?:\/\//i.test(u) && /\.(m3u8|mp4|webm|mpd)(\?|$)/i.test(u)){
                                                  if(window.__kuroCapturedUrls.indexOf(u)<0 && window.__kuroCapturedUrls.length<30){
                                                    window.__kuroCapturedUrls.push(u);
                                                  }
                                                }
                                              }
                                              if(window.fetch){
                                                var origFetch = window.fetch;
                                                window.fetch = function(inp){
                                                  try{ rec(typeof inp==='string'?inp:(inp&&inp.url)); }catch(e){}
                                                  return origFetch.apply(this, arguments);
                                                };
                                              }
                                              if(window.XMLHttpRequest){
                                                var origOpen = XMLHttpRequest.prototype.open;
                                                XMLHttpRequest.prototype.open = function(m, u){
                                                  try{ rec(u); }catch(e){}
                                                  return origOpen.apply(this, arguments);
                                                };
                                              }
                                            })();
                                            """.trimIndent(),
                                            null
                                        )
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get() || !scheduledScan.compareAndSet(false, true)) return
                                    handler.postDelayed({
                                        if (finished.get()) return@postDelayed
                                        runCatching {
                                            webView.evaluateJavascript(
                                                "(function(){var v=document.querySelector('video');if(v){try{v.muted=true;v.play();}catch(e){}}var b=document.querySelector('[aria-label*=\"Play\"],[aria-label*=\"Reproducir\"],.ytp-large-play-button,.vjs-big-play-button,.plyr__control--overlaid');if(b){try{b.click();}catch(e){}}var cap=window.__kuroCapturedUrls||[];return JSON.stringify(cap);})();"
                                            ) { rawCap ->
                                                runCatching {
                                                    val trimmed = rawCap?.trim().orEmpty()
                                                    val decoded = if (trimmed.startsWith("\"")) {
                                                        lenientJson.parseToJsonElement(trimmed).jsonPrimitive.content
                                                    } else trimmed
                                                    lenientJson.parseToJsonElement(decoded).asArr()?.forEach { el ->
                                                        val u = el.jsonPrimitive.contentOrNull.orEmpty()
                                                        if (u.startsWith("http")) {
                                                            sniffed.add(SniffedVideoStream(url = u, referer = targetUrl, userAgent = BROWSER_UA))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }, 650L)
                                    scheduleMultiPoll(0, longArrayOf(1_200L, 1_800L, 2_400L, 3_000L))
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

    private data class FetchedPageWithCookies(
        val finalUrl: String,
        val text: String,
        val cookies: String
    )

    private fun expandRedirectsUrlOnly(urlStr: String): String? = runCatching {
        var cur = urlStr.trim()
        var referer = ""
        repeat(8) {
            val parsed = URL(cur)
            val conn = (parsed.openConnection() as? HttpURLConnection ?: return@runCatching cur).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", DESKTOP_UA)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Range", "bytes=0-1023")
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return@runCatching cur
                    referer = cur
                    cur = URL(parsed, loc).toString()
                } else {
                    return@runCatching cur
                }
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        cur
    }.getOrNull()

    private fun fetchTextWithCookies(
        urlStr: String,
        referer: String = "",
        userAgent: String = DESKTOP_UA,
        initialCookies: String = "",
        extraHeaders: Map<String, String> = emptyMap()
    ): FetchedPageWithCookies? = runCatching {
        val jar = LinkedHashMap<String, String>()
        initialCookies.split(';').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) jar[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
        }
        var currentUrl = urlStr.trim()
        var currentReferer = referer
        repeat(8) {
            val parsed = URL(currentUrl)
            val cookieStr = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val conn = (parsed.openConnection() as? HttpURLConnection ?: return@runCatching null).apply {
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 18_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Encoding", "gzip, deflate")
                if (currentReferer.isNotBlank()) setRequestProperty("Referer", currentReferer)
                if (cookieStr.isNotBlank()) setRequestProperty("Cookie", cookieStr)
                extraHeaders.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) setRequestProperty(k, v) }
            }
            try {
                val code = conn.responseCode
                conn.headerFields?.forEach { (k, vals) ->
                    if (k.equals("Set-Cookie", ignoreCase = true)) {
                        vals.forEach { sc ->
                            val nv = sc.substringBefore(';')
                            val eq = nv.indexOf('=')
                            if (eq > 0) jar[nv.substring(0, eq).trim()] = nv.substring(eq + 1).trim()
                        }
                    }
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return@runCatching null
                    currentReferer = currentUrl
                    currentUrl = URL(parsed, loc).toString()
                    return@repeat
                }
                if (code !in 200..299) return@runCatching null
                val rawIn = when (conn.contentEncoding?.lowercase(Locale.ROOT).orEmpty()) {
                    "gzip" -> java.util.zip.GZIPInputStream(conn.inputStream)
                    "deflate" -> java.util.zip.InflaterInputStream(conn.inputStream)
                    else -> conn.inputStream
                }
                val body = rawIn.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return@runCatching FetchedPageWithCookies(
                    finalUrl = currentUrl,
                    text = body,
                    cookies = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }
                )
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        null
    }.getOrNull()

    private fun unescapeExtractedUrl(raw: String): String =
        UniversalVideoExtractorEngine.unescapeJsonUrl(raw)

    private fun attachYtdlpFallbackSource(
        source: ResolvedVideoSource,
        pageUrl: String
    ): ResolvedVideoSource {
        val cleanPage = pageUrl.trim()
        if (!cleanPage.startsWith("http://", true) && !cleanPage.startsWith("https://", true)) {
            return source
        }
        val pathNoQuery = cleanPage.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
        val looksDirectFile = pathNoQuery.endsWith(".mp4") || pathNoQuery.endsWith(".webm") ||
            pathNoQuery.endsWith(".mkv") || pathNoQuery.endsWith(".m3u8") ||
            pathNoQuery.endsWith(".mp3") || pathNoQuery.endsWith(".m4a")
        if (looksDirectFile) return source
        val updatedVideos = source.videos.map { item ->
            item.copy(
                options = item.options.map { opt ->
                    if (opt.ytdlpSourceUrl.isBlank()) opt.copy(ytdlpSourceUrl = cleanPage) else opt
                }
            )
        }
        return source.copy(videos = updatedVideos)
    }

    private fun verifyUrlReachableAsMedia(
        targetUrl: String,
        userAgent: String,
        referer: String,
        cookies: String,
        headers: Map<String, String>,
        isHls: Boolean
    ): Boolean = runCatching {
        var curUrl = targetUrl
        val ua = userAgent.ifBlank { DESKTOP_UA }
        repeat(6) {
            val conn = (URL(curUrl).openConnection() as? HttpURLConnection ?: return@runCatching false).apply {
                instanceFollowRedirects = false
                connectTimeout = 3_500
                readTimeout = 4_500
                requestMethod = "GET"
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Accept", "*/*")
                if (!isHls) setRequestProperty("Range", "bytes=0-1023")
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) setRequestProperty(k, v) }
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return@runCatching false
                    curUrl = URL(URL(curUrl), loc).toString()
                    return@repeat
                }
                if (code !in 200..299) return@runCatching false
                val ct = conn.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (HighSpeedDownloadEngine.isRejectedNonMediaMime(ct)) {
                    // For HLS manifests allow application/vnd.apple.mpegurl or text-like m3u8 if starting with #EXTM3U
                    if (!(isHls && (ct.contains("mpegurl") || ct.startsWith("text/") || ct.isBlank()))) {
                        return@runCatching false
                    }
                }
                val headBuf = ByteArray(256)
                val readCount = runCatching { conn.inputStream.use { it.read(headBuf) } }.getOrDefault(0)
                if (readCount > 0) {
                    val sample = String(headBuf, 0, readCount, Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
                    if (isHls) {
                        return@runCatching sample.startsWith("#extm3u") || sample.contains("#ext-x-")
                    }
                    if (sample.startsWith("<!doctype") || sample.startsWith("<html") || sample.startsWith("<head") || sample.startsWith("{")) {
                        return@runCatching false
                    }
                }
                return@runCatching true
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        false
    }.getOrDefault(false)

    private fun verifyOptionReachableAsMedia(opt: VideoQualityOption): Boolean {
        val primaryOk = verifyUrlReachableAsMedia(
            targetUrl = opt.downloadUrl,
            userAgent = opt.userAgent,
            referer = opt.referer,
            cookies = opt.cookies,
            headers = opt.headers,
            isHls = opt.isHls
        )
        if (!primaryOk) return false
        if (opt.isDashMuxedPair && opt.auxiliaryAudioUrl.isNotBlank()) {
            return verifyUrlReachableAsMedia(
                targetUrl = opt.auxiliaryAudioUrl,
                userAgent = opt.userAgent,
                referer = opt.referer,
                cookies = opt.cookies,
                headers = opt.auxiliaryAudioHeaders.ifEmpty { opt.headers },
                isHls = false
            )
        }
        return true
    }

    private fun hasReachableMediaOption(source: ResolvedVideoSource): Boolean {
        val opts = source.videos.firstOrNull()?.options ?: return false
        return opts.take(2).any { verifyOptionReachableAsMedia(it) }
    }

    private fun filterPlayableMediaItems(items: List<DetectedWebVideoItem>): List<DetectedWebVideoItem> {
        return items.mapNotNull { item ->
            val checkedOpts = item.options.filterIndexed { idx, opt ->
                if (idx < 2) verifyOptionReachableAsMedia(opt) else !HighSpeedDownloadEngine.isRejectedNonMediaMime(opt.mimeType)
            }
            val finalOpts = checkedOpts.ifEmpty { emptyList() }
            if (finalOpts.isEmpty()) null else item.copy(options = finalOpts)
        }
    }

    private fun formatDurationSec(seconds: Long): String {
        val mins = seconds / 60L
        val secs = seconds % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

