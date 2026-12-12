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
import java.io.ByteArrayInputStream
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Resolves social & web video links (YouTube, Instagram, TikTok, X/Twitter, Reddit, Facebook,
 * Vimeo, direct MP4/WebM/M3U8, etc.) by recognizing the platform, dynamically searching the web
 * for up-to-date online downloader services (with zero hardcoded downloader site URLs), and
 * falling back to native page metadata & offscreen WebView capture on the source link.
 */
object OnlineVideoDownloaderService {

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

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

            // 2. Dynamic live web search for up-to-date online video downloader websites for this platform
            DynamicWebSearchVideoDownloader.resolveViaLiveWebSearch(
                context = context,
                videoUrl = cleanUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )?.let { resolved ->
                return@withContext Result.success(resolved)
            }

            // 3. Fallback: inspect the target video URL's own HTML metadata (OpenGraph / <video>)
            onStatus("Buscando streams directos en el enlace ($platform)…")
            resolveViaHtmlMetadata(cleanUrl, platform)?.let { resolved ->
                val expanded = runCatching {
                    WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                }.getOrDefault(resolved.videos)
                return@withContext Result.success(resolved.copy(videos = expanded))
            }

            // 4. Fallback: offscreen WebView capture directly on the source video URL
            onStatus("Ejecutando analizador web profundo ($platform)…")
            resolveViaOffscreenWebView(context, cleanUrl, platform, adGuardEnabled)?.let { resolved ->
                val expanded = runCatching {
                    WebPageVideoScanner.expandHlsVariants(resolved.videos, cleanUrl, BROWSER_UA)
                }.getOrDefault(resolved.videos)
                return@withContext Result.success(resolved.copy(videos = expanded))
            }

            Result.failure(
                IllegalStateException(
                    "No se pudo extraer un stream descargable de $platform mediante los servicios buscados en la web. " +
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
                            "Puedes abrir esa página en el Navegador Web de Kuro o pulsar «Descargar en la web»."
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
