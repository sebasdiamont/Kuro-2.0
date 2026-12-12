package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.DownloadListener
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Dynamically searches the open web for up-to-date online video downloader websites based on the
 * detected platform (YouTube, Instagram, TikTok, X/Twitter, Facebook, Reddit, etc.), with ZERO
 * hardcoded third-party downloader service URLs in source code.
 *
 * For each discovered service webpage, uses an offscreen WebView to paste the user's video URL,
 * trigger the site's download/conversion form, intercept resulting file downloads / CDN streams /
 * DOM quality links, and return verified download options.
 */
object DynamicWebSearchVideoDownloader {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    data class PlatformInfo(
        val label: String,
        val sourceHost: String,
        val searchQueries: List<String>
    )

    data class DiscoveredDownloaderSite(
        val url: String,
        val host: String,
        val title: String,
        val score: Int
    )

    private val SEARCH_ENGINE_HOSTS = setOf(
        "google.com", "www.google.com", "maps.google.com", "accounts.google.com", "support.google.com",
        "bing.com", "www.bing.com", "go.microsoft.com",
        "duckduckgo.com", "html.duckduckgo.com", "lite.duckduckgo.com",
        "yahoo.com", "search.yahoo.com", "yandex.com", "startpage.com", "ecosia.org", "brave.com", "search.brave.com"
    )

    private val NON_TOOL_HOSTS = setOf(
        "play.google.com", "apps.apple.com", "itunes.apple.com", "microsoft.com", "apple.com",
        "wikipedia.org", "en.wikipedia.org", "es.wikipedia.org", "github.com", "gitlab.com",
        "quora.com", "linkedin.com", "medium.com", "amazon.com", "adobe.com", "canva.com",
        "techradar.com", "pcmag.com", "zapier.com", "makeuseof.com", "lifewire.com", "wikihow.com",
        "xataka.com", "genbeta.com", "computerhoy.com", "softonic.com", "uptodown.com"
    )

    fun recognizePlatform(videoUrl: String): PlatformInfo {
        val host = runCatching { URL(videoUrl).host.lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.") }
            .getOrDefault("")
        val lower = videoUrl.lowercase(Locale.ROOT)
        return when {
            host.endsWith("youtube.com") || host == "youtu.be" || host == "youtube-nocookie.com" -> {
                val isShorts = lower.contains("/shorts/")
                PlatformInfo(
                    label = "YouTube",
                    sourceHost = "youtube",
                    searchQueries = if (isShorts) {
                        listOf(
                            "youtube shorts video downloader online mp4",
                            "youtube video downloader online hd mp4",
                            "descargar videos de youtube online gratis"
                        )
                    } else {
                        listOf(
                            "youtube video downloader online mp4 hd",
                            "descargar videos de youtube online gratis"
                        )
                    }
                )
            }
            host.endsWith("instagram.com") || host == "instagr.am" -> PlatformInfo(
                label = "Instagram",
                sourceHost = "instagram",
                searchQueries = listOf(
                    "instagram video reels downloader online",
                    "descargar video instagram online gratis"
                )
            )
            host.endsWith("tiktok.com") -> PlatformInfo(
                label = "TikTok",
                sourceHost = "tiktok",
                searchQueries = listOf(
                    "tiktok video downloader no watermark online",
                    "descargar video tiktok sin marca de agua online"
                )
            )
            host.endsWith("twitter.com") || host == "x.com" || host.endsWith(".x.com") -> PlatformInfo(
                label = "X / Twitter",
                sourceHost = "twitter",
                searchQueries = listOf(
                    "twitter x video downloader online mp4",
                    "descargar video twitter x online"
                )
            )
            host.endsWith("facebook.com") || host == "fb.watch" || host == "fb.com" -> PlatformInfo(
                label = "Facebook",
                sourceHost = "facebook",
                searchQueries = listOf(
                    "facebook video downloader hd online",
                    "descargar video facebook online gratis"
                )
            )
            host.endsWith("reddit.com") || host == "redd.it" -> PlatformInfo(
                label = "Reddit",
                sourceHost = "reddit",
                searchQueries = listOf(
                    "reddit video downloader with audio online",
                    "descargar video reddit con audio online"
                )
            )
            host.endsWith("vimeo.com") -> PlatformInfo(
                label = "Vimeo",
                sourceHost = "vimeo",
                searchQueries = listOf("vimeo video downloader online mp4")
            )
            host.endsWith("dailymotion.com") || host == "dai.ly" -> PlatformInfo(
                label = "Dailymotion",
                sourceHost = "dailymotion",
                searchQueries = listOf("dailymotion video downloader online mp4")
            )
            host.endsWith("twitch.tv") -> PlatformInfo(
                label = "Twitch",
                sourceHost = "twitch",
                searchQueries = listOf("twitch clip video downloader online")
            )
            host.contains("pinterest.") || host == "pin.it" -> PlatformInfo(
                label = "Pinterest",
                sourceHost = "pinterest",
                searchQueries = listOf("pinterest video downloader online")
            )
            host.endsWith("threads.net") -> PlatformInfo(
                label = "Threads",
                sourceHost = "threads",
                searchQueries = listOf("threads video downloader online")
            )
            else -> {
                val brand = host.substringBefore('.').ifBlank { "web" }
                val label = if (host.isNotBlank()) host else "Web"
                PlatformInfo(
                    label = label,
                    sourceHost = brand,
                    searchQueries = listOf(
                        "$brand online video downloader",
                        "online video downloader from url mp4"
                    )
                )
            }
        }
    }

    /**
     * Searches live web search engines for online downloader services matching the detected platform
     * and automates the top discovered services in an offscreen WebView.
     */
    suspend fun resolveViaLiveWebSearch(
        context: Context,
        videoUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        val platformInfo = recognizePlatform(videoUrl)
        onStatus("Buscando servicios en línea actualizados para ${platformInfo.label}…")

        val discoveredSites = discoverDownloaderSites(
            context = context,
            platformInfo = platformInfo,
            adGuardEnabled = adGuardEnabled
        )
        if (discoveredSites.isEmpty()) return null

        val maxCandidates = discoveredSites.take(6)
        var unverifiedFallback: ResolvedVideoSource? = null

        for ((index, site) in maxCandidates.withIndex()) {
            onStatus("Probando servicio encontrado (${index + 1}/${maxCandidates.size}): ${site.host}…")
            val candidate = runCatching {
                automateDownloaderSite(
                    context = context,
                    site = site,
                    targetVideoUrl = videoUrl,
                    platformLabel = platformInfo.label,
                    adGuardEnabled = adGuardEnabled
                )
            }.getOrNull() ?: continue

            val expanded = runCatching {
                WebPageVideoScanner.expandHlsVariants(candidate.videos, site.url, MOBILE_UA)
            }.getOrDefault(candidate.videos)

            val updated = candidate.copy(videos = expanded)
            if (verifyAnyOptionReachable(updated)) {
                return updated
            } else if (unverifiedFallback == null && updated.videos.any { it.options.isNotEmpty() }) {
                unverifiedFallback = updated
            }
        }

        return unverifiedFallback
    }

    fun extractDomainNameForSearch(rawVideoUrl: String): String {
        val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawVideoUrl)
        if (cleanUrl.isBlank()) return ""
        val info = recognizePlatform(cleanUrl)
        return when (info.label) {
            "X / Twitter" -> "Twitter X"
            "Web" -> ""
            else -> info.label
        }
    }

    fun buildWebSearchQueryForVideoUrl(rawVideoUrl: String): String {
        val domainName = extractDomainNameForSearch(rawVideoUrl)
        return if (domainName.isBlank()) {
            "descargar video gratis online"
        } else {
            "descargar video de $domainName gratis"
        }
    }

    fun buildWebSearchUrlForVideoUrl(
        rawVideoUrl: String,
        searchEngine: String = "duckduckgo"
    ): String {
        val query = buildWebSearchQueryForVideoUrl(rawVideoUrl)
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
        return if (searchEngine.equals("google", ignoreCase = true)) {
            "https://www.google.com/search?q=$encoded"
        } else {
            "https://duckduckgo.com/?q=$encoded"
        }
    }

    suspend fun resolveWithManualDownloaderPage(
        context: Context,
        videoUrl: String,
        downloaderPageUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        val cleanVideoUrl = OnlineVideoDownloaderService.normalizeInputUrl(videoUrl)
        val cleanDownloaderUrl = OnlineVideoDownloaderService.normalizeInputUrl(downloaderPageUrl)
        if (cleanVideoUrl.isBlank() || cleanDownloaderUrl.isBlank()) return null

        val parsed = runCatching { URL(cleanDownloaderUrl) }.getOrNull() ?: return null
        val host = parsed.host.lowercase(Locale.ROOT).removePrefix("www.")
        if (host.isBlank() || !host.contains('.')) return null

        val platformInfo = recognizePlatform(cleanVideoUrl)
        val site = DiscoveredDownloaderSite(
            url = cleanDownloaderUrl,
            host = host,
            title = host,
            score = 100
        )
        onStatus("Abriendo $host y enviando enlace…")
        val candidate = runCatching {
            automateDownloaderSite(
                context = context,
                site = site,
                targetVideoUrl = cleanVideoUrl,
                platformLabel = platformInfo.label,
                adGuardEnabled = adGuardEnabled,
                timeoutMs = 22_000L
            )
        }.getOrNull() ?: return null

        val expanded = runCatching {
            WebPageVideoScanner.expandHlsVariants(candidate.videos, site.url, MOBILE_UA)
        }.getOrDefault(candidate.videos)

        val updated = candidate.copy(
            videos = expanded,
            serviceUsed = "Manual: $host"
        )
        return if (updated.videos.any { it.options.isNotEmpty() }) updated else null
    }

    internal suspend fun discoverDownloaderSites(
        context: Context,
        platformInfo: PlatformInfo,
        adGuardEnabled: Boolean
    ): List<DiscoveredDownloaderSite> = coroutineScope {
        val queries = platformInfo.searchQueries.take(2)
        val rawResults = Collections.synchronizedList(mutableListOf<DiscoveredDownloaderSite>())

        // 1. Query multiple live search engines over HTTP concurrently
        val httpJobs = queries.flatMap { q ->
            val enc = runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q)
            listOf(
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        "https://html.duckduckgo.com/html/?q=$enc",
                        referer = "https://html.duckduckgo.com/",
                        userAgent = DESKTOP_UA
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        "https://lite.duckduckgo.com/lite/?q=$enc",
                        referer = "https://lite.duckduckgo.com/",
                        userAgent = MOBILE_UA
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        "https://www.bing.com/search?q=$enc&count=15",
                        referer = "https://www.bing.com/",
                        userAgent = DESKTOP_UA,
                        extraHeaders = mapOf("Accept-Language" to "es-ES,es;q=0.9,en;q=0.8")
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        "https://search.yahoo.com/search?p=$enc",
                        referer = "https://search.yahoo.com/",
                        userAgent = DESKTOP_UA
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo))
                    }
                }
            )
        }
        runCatching { withTimeoutOrNull(9_000L) { httpJobs.awaitAll() } }

        // 2. If HTTP search returned fewer than 2 distinct downloader sites (e.g. bot wall), search via live WebView
        if (rankAndDeduplicateSites(rawResults, platformInfo).size < 2) {
            val primaryQuery = queries.firstOrNull().orEmpty()
            val enc = runCatching { URLEncoder.encode(primaryQuery, "UTF-8") }.getOrDefault(primaryQuery)
            val webViewUrls = listOf(
                "https://duckduckgo.com/?q=$enc",
                "https://www.bing.com/search?q=$enc",
                "https://www.google.com/search?q=$enc"
            )
            for (searchUrl in webViewUrls) {
                val found = runCatching {
                    searchViaOffscreenWebView(context, searchUrl, platformInfo, adGuardEnabled)
                }.getOrDefault(emptyList())
                if (found.isNotEmpty()) {
                    rawResults.addAll(found)
                    if (rankAndDeduplicateSites(rawResults, platformInfo).size >= 4) break
                }
            }
        }

        rankAndDeduplicateSites(rawResults, platformInfo)
    }

    internal fun parseSearchResultsFromHtml(
        html: String,
        platformInfo: PlatformInfo
    ): List<DiscoveredDownloaderSite> {
        val out = mutableListOf<DiscoveredDownloaderSite>()
        val anchorRe = Regex(
            """<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (match in anchorRe.findAll(html)) {
            val rawHref = match.groupValues[1]
                .replace("&amp;", "&")
                .trim()
            val rawText = match.groupValues[2]
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            val resolved = unwrapSearchEngineRedirect(rawHref) ?: continue
            val candidate = scoreCandidateUrl(resolved, rawText, platformInfo) ?: continue
            out.add(candidate)
        }
        return out
    }

    internal fun unwrapSearchEngineRedirect(rawHref: String): String? {
        if (rawHref.isBlank() || rawHref.startsWith("#") || rawHref.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        val normalized = when {
            rawHref.startsWith("//") -> "https:$rawHref"
            rawHref.startsWith("/l/?", ignoreCase = true) -> "https://duckduckgo.com$rawHref"
            else -> rawHref
        }

        // DuckDuckGo uddg=
        if (normalized.contains("duckduckgo.com/l/", ignoreCase = true)) {
            val uddg = Regex("""[?&]uddg=([^&]+)""").find(normalized)?.groupValues?.getOrNull(1)
            if (!uddg.isNullOrBlank()) {
                return runCatching { URLDecoder.decode(uddg, "UTF-8") }.getOrNull()
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            }
        }

        // Bing ck/a? ... &u=a1<base64>
        if (normalized.contains("bing.com/ck/a", ignoreCase = true)) {
            val uParam = Regex("""[?&]u=([^&]+)""").find(normalized)?.groupValues?.getOrNull(1)
            if (!uParam.isNullOrBlank()) {
                val b64 = if (uParam.startsWith("a1")) uParam.drop(2) else uParam
                val decoded = runCatching {
                    val padded = b64.replace('-', '+').replace('_', '/')
                        .let { s -> s + "=".repeat((4 - s.length % 4) % 4) }
                    String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
                }.getOrNull()
                if (!decoded.isNullOrBlank() && decoded.startsWith("http", ignoreCase = true)) {
                    return decoded
                }
            }
        }

        // Google /url?q=...
        if (normalized.contains("google.com/url?", ignoreCase = true) || normalized.startsWith("/url?")) {
            val q = Regex("""[?&](?:q|url)=([^&]+)""").find(normalized)?.groupValues?.getOrNull(1)
            if (!q.isNullOrBlank()) {
                return runCatching { URLDecoder.decode(q, "UTF-8") }.getOrNull()
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            }
        }

        // Yahoo /RU=<encoded>/RK=
        if (normalized.contains("search.yahoo.com") || normalized.contains("r.search.yahoo.com")) {
            val ru = Regex("""/RU=([^/]+)/""").find(normalized)?.groupValues?.getOrNull(1)
            if (!ru.isNullOrBlank()) {
                return runCatching { URLDecoder.decode(ru, "UTF-8") }.getOrNull()
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
            }
        }

        return if (normalized.startsWith("http://", ignoreCase = true) ||
            normalized.startsWith("https://", ignoreCase = true)
        ) normalized else null
    }

    internal fun scoreCandidateUrl(
        candidateUrl: String,
        titleText: String,
        platformInfo: PlatformInfo
    ): DiscoveredDownloaderSite? {
        val parsed = runCatching { URL(candidateUrl) }.getOrNull() ?: return null
        val host = parsed.host.lowercase(Locale.ROOT).removePrefix("www.")
        if (host.isBlank() || !host.contains('.')) return null

        if (SEARCH_ENGINE_HOSTS.any { host == it || host.endsWith(".$it") }) return null
        if (NON_TOOL_HOSTS.any { host == it || host.endsWith(".$it") }) return null
        if (platformInfo.sourceHost.length >= 3 && host.contains(platformInfo.sourceHost)) return null
        if (host.contains("doubleclick") || host.contains("googlesyndication") || host.contains("facebook.com") ||
            host.contains("instagram.com") || host.contains("youtube.com") || host.contains("tiktok.com") ||
            host.contains("twitter.com") || host.contains("reddit.com")
        ) return null

        val path = parsed.path.lowercase(Locale.ROOT)
        val combined = "$host $path ${titleText.lowercase(Locale.ROOT)}"

        // Reject obvious static files or non-downloader sites
        if (path.endsWith(".pdf") || path.endsWith(".jpg") || path.endsWith(".png") || path.endsWith(".xml")) return null

        var score = 0
        val actionKeywords = listOf(
            "download", "descargar", "downloader", "save", "snap", "mp4", "video",
            "converter", "convert", "grab", "reel", "shorts", "watermark"
        )
        actionKeywords.forEach { kw ->
            if (host.contains(kw)) score += 25
            if (path.contains(kw)) score += 12
            if (titleText.contains(kw, ignoreCase = true)) score += 10
        }
        if (platformInfo.sourceHost.isNotBlank() && combined.contains(platformInfo.sourceHost)) {
            score += 20
        }

        // Prefer interactive tool root/short pages over articles/listicles
        val slashCount = path.trim('/').split('/').count { it.isNotBlank() }
        if (slashCount == 0) score += 24
        else if (slashCount == 1) score += 14
        else score -= (slashCount * 6)

        val titleLower = titleText.lowercase(Locale.ROOT)
        val articleMarkers = listOf(
            "/blog", "/article", "/news", "/how-to", "/como-", "/best-", "/top-", "/mejores-",
            "/review", "/guide", "/guia", "/wiki", "/faq", "/privacy", "/terms", "/login"
        )
        if (articleMarkers.any { path.contains(it) }) return null
        if (Regex("""\b(?:top|best|mejores)\s+\d+\b""", RegexOption.IGNORE_CASE).containsMatchIn(titleLower) ||
            Regex("""\b(?:review|reseña|guía|tutorial)\b""", RegexOption.IGNORE_CASE).containsMatchIn(titleLower)
        ) {
            return null
        }

        if (score < 10) return null
        return DiscoveredDownloaderSite(
            url = candidateUrl,
            host = host,
            title = titleText.ifBlank { host }.take(80),
            score = score
        )
    }

    internal fun rankAndDeduplicateSites(
        raw: List<DiscoveredDownloaderSite>,
        platformInfo: PlatformInfo
    ): List<DiscoveredDownloaderSite> {
        val byHost = LinkedHashMap<String, DiscoveredDownloaderSite>()
        for (item in raw) {
            val prev = byHost[item.host]
            if (prev == null || item.score > prev.score) {
                byHost[item.host] = item
            }
        }
        return byHost.values
            .sortedByDescending { it.score }
            .filter { it.host != platformInfo.sourceHost }
    }

    private suspend fun searchViaOffscreenWebView(
        context: Context,
        searchUrl: String,
        platformInfo: PlatformInfo,
        adGuardEnabled: Boolean
    ): List<DiscoveredDownloaderSite> {
        val rawJson = runCatching {
            withTimeoutOrNull(14_000L) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<String?> { cont ->
                        val handler = Handler(Looper.getMainLooper())
                        val finished = AtomicBoolean(false)
                        val scheduled = AtomicBoolean(false)
                        val attached = runCatching {
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
                        }.getOrNull()
                        if (attached == null) {
                            if (cont.isActive) cont.resume(null)
                            return@suspendCancellableCoroutine
                        }
                        val webView = attached.webView

                        fun complete(res: String?) {
                            if (!finished.compareAndSet(false, true)) return
                            handler.post {
                                runCatching { handler.removeCallbacksAndMessages(null) }
                                runCatching { attached.cleanup() }
                            }
                            if (cont.isActive) cont.resume(res)
                        }

                        cont.invokeOnCancellation { complete(null) }

                        runCatching {
                            webView.webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                                    if (adGuardEnabled && host.isNotBlank() && AdGuardDnsBlocker.isHostBlocked(host, true, false)) {
                                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return null
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get() || !scheduled.compareAndSet(false, true)) return
                                    handler.postDelayed({
                                        if (finished.get()) return@postDelayed
                                        val js = """
                                            (function(){
                                              try {
                                                var anchors = document.querySelectorAll('a[href]');
                                                var items = [];
                                                for (var i = 0; i < anchors.length && items.length < 40; i++) {
                                                  var a = anchors[i];
                                                  var href = a.href || a.getAttribute('href') || '';
                                                  var txt = (a.innerText || a.textContent || '').replace(/\s+/g, ' ').trim();
                                                  if (href && txt.length >= 3) {
                                                    items.push({ href: href, text: txt.slice(0, 120) });
                                                  }
                                                }
                                                return JSON.stringify(items);
                                              } catch(e) { return '[]'; }
                                            })();
                                        """.trimIndent()
                                        runCatching {
                                            webView.evaluateJavascript(js) { res -> complete(res) }
                                        }.onFailure { complete(null) }
                                    }, 2_400L)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) complete(null)
                                }
                            }
                            webView.loadUrl(searchUrl)
                        }.onFailure { complete(null) }
                    }
                }
            }
        }.getOrNull() ?: return emptyList()

        return parseSearchJsonArray(rawJson, platformInfo)
    }

    internal fun parseSearchJsonArray(
        rawEvalResult: String,
        platformInfo: PlatformInfo
    ): List<DiscoveredDownloaderSite> {
        val unwrapped = unwrapEvaluateJsString(rawEvalResult) ?: return emptyList()
        val results = mutableListOf<DiscoveredDownloaderSite>()
        runCatching {
            val arr = Json.parseToJsonElement(unwrapped) as? JsonArray ?: return emptyList()
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val href = (obj["href"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val text = (obj["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val resolved = unwrapSearchEngineRedirect(href) ?: continue
                scoreCandidateUrl(resolved, text, platformInfo)?.let { results.add(it) }
            }
        }
        return results
    }

    // =========================================================================
    // UNIVERSAL AUTOMATED WEBVIEW DOWNLOADER EXECUTOR
    // =========================================================================

    private suspend fun automateDownloaderSite(
        context: Context,
        site: DiscoveredDownloaderSite,
        targetVideoUrl: String,
        platformLabel: String,
        adGuardEnabled: Boolean,
        timeoutMs: Long = 18_000L
    ): ResolvedVideoSource? {
        val outcome = runCatching {
            withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<AutomationCapture?> { cont ->
                        val handler = Handler(Looper.getMainLooper())
                        val finished = AtomicBoolean(false)
                        val formSubmitted = AtomicBoolean(false)
                        val sniffedStreams = Collections.synchronizedList(mutableListOf<SniffedVideoStream>())
                        val capturedDownloads = Collections.synchronizedList(mutableListOf<VideoQualityOption>())

                        val attached = runCatching {
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
                        }.getOrNull()
                        if (attached == null) {
                            if (cont.isActive) cont.resume(null)
                            return@suspendCancellableCoroutine
                        }
                        val webView = attached.webView
                        val siteUa = HiddenWebViewHost.resolveBrowserUserAgent(context)

                        fun finishWith(capture: AutomationCapture?) {
                            if (!finished.compareAndSet(false, true)) return
                            handler.post {
                                runCatching { handler.removeCallbacksAndMessages(null) }
                                runCatching { attached.cleanup() }
                            }
                            if (cont.isActive) cont.resume(capture)
                        }

                        cont.invokeOnCancellation { finishWith(null) }

                        runCatching {
                            webView.setDownloadListener(DownloadListener { dlUrl, userAgent, contentDisposition, mimeType, contentLength ->
                                if (dlUrl.isNullOrBlank() || !dlUrl.startsWith("http", ignoreCase = true)) return@DownloadListener
                                val cookies = HiddenWebViewHost.getCookiesForUrl(dlUrl)
                                    .ifBlank { HiddenWebViewHost.getCookiesForUrl(site.url) }
                                val (ext, cleanMime) = WebPageVideoScanner.inferExtAndMime(dlUrl, mimeType.orEmpty())
                                val nameHint = DeviceDownloadExporter.extractFilenameFromDisposition(contentDisposition).orEmpty()
                                val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(dlUrl, nameHint)
                                val isAudio = cleanMime.startsWith("audio/") || ext == "mp3" || ext == "m4a"
                                capturedDownloads.add(
                                    VideoQualityOption(
                                        id = "dl_${capturedDownloads.size}",
                                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                                        qualityLabel = qLabel,
                                        resolutionText = resText,
                                        ext = ext,
                                        mimeType = cleanMime,
                                        downloadUrl = dlUrl,
                                        referer = site.url,
                                        userAgent = userAgent?.ifBlank { siteUa } ?: siteUa,
                                        cookies = cookies,
                                        fileSizeBytes = contentLength,
                                        isHls = dlUrl.contains(".m3u8", ignoreCase = true),
                                        isAudioOnly = isAudio
                                    )
                                )
                                // Immediately finish as soon as a real file download fires after submit
                                if (formSubmitted.get()) {
                                    finishWith(
                                        AutomationCapture(
                                            pageTitle = webView.title.orEmpty(),
                                            domJson = null,
                                            directDownloads = capturedDownloads.toList(),
                                            sniffedStreams = sniffedStreams.toList(),
                                            cookies = cookies,
                                            userAgent = siteUa
                                        )
                                    )
                                }
                            })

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
                                        if (formSubmitted.get() && isDownloaderMediaStreamUrl(reqUrl)) {
                                            sniffedStreams.add(
                                                SniffedVideoStream(
                                                    url = reqUrl,
                                                    referer = site.url,
                                                    userAgent = siteUa
                                                )
                                            )
                                        }
                                        null
                                    }.getOrNull()
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val navUrl = request?.url?.toString().orEmpty()
                                    if (formSubmitted.get() && isDownloaderMediaStreamUrl(navUrl)) {
                                        val cookies = HiddenWebViewHost.getCookiesForUrl(navUrl)
                                            .ifBlank { HiddenWebViewHost.getCookiesForUrl(site.url) }
                                        val (ext, cleanMime) = WebPageVideoScanner.inferExtAndMime(navUrl)
                                        val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(navUrl)
                                        capturedDownloads.add(
                                            VideoQualityOption(
                                                id = "nav_${capturedDownloads.size}",
                                                label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                                                qualityLabel = qLabel,
                                                resolutionText = resText,
                                                ext = ext,
                                                mimeType = cleanMime,
                                                downloadUrl = navUrl,
                                                referer = site.url,
                                                userAgent = siteUa,
                                                cookies = cookies,
                                                isHls = navUrl.contains(".m3u8", ignoreCase = true)
                                            )
                                        )
                                        finishWith(
                                            AutomationCapture(
                                                pageTitle = view?.title.orEmpty(),
                                                domJson = null,
                                                directDownloads = capturedDownloads.toList(),
                                                sniffedStreams = sniffedStreams.toList(),
                                                cookies = cookies,
                                                userAgent = siteUa
                                            )
                                        )
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get()) return
                                    if (formSubmitted.compareAndSet(false, true)) {
                                        // 1. Fill the video URL into the downloader webpage form & submit
                                        handler.postDelayed({
                                            if (finished.get()) return@postDelayed
                                            runCatching {
                                                webView.evaluateJavascript(buildAutoFillAndSubmitJs(targetVideoUrl), null)
                                            }
                                        }, 900L)

                                        // 2. Poll DOM for extracted download links / quality buttons
                                        val pollDelays = listOf(3_200L, 5_600L, 8_200L, 11_000L, 14_000L)
                                        pollDelays.forEachIndexed { idx, delayMs ->
                                            val isLastPoll = idx == pollDelays.lastIndex
                                            handler.postDelayed({
                                                if (finished.get()) return@postDelayed
                                                if (capturedDownloads.isNotEmpty()) {
                                                    val cookies = HiddenWebViewHost.getCookiesForUrl(site.url)
                                                    finishWith(
                                                        AutomationCapture(
                                                            pageTitle = webView.title.orEmpty(),
                                                            domJson = null,
                                                            directDownloads = capturedDownloads.toList(),
                                                            sniffedStreams = sniffedStreams.toList(),
                                                            cookies = cookies,
                                                            userAgent = siteUa
                                                        )
                                                    )
                                                    return@postDelayed
                                                }
                                                runCatching {
                                                    webView.evaluateJavascript(buildResultLinkScannerJs(clickActionIfNeeded = idx in 1..2)) { raw ->
                                                        val parsed = parseAutomationDomJson(
                                                            rawEvalResult = raw,
                                                            siteUrl = site.url,
                                                            siteTitle = site.title,
                                                            platformLabel = platformLabel,
                                                            userAgent = siteUa,
                                                            cookies = HiddenWebViewHost.getCookiesForUrl(site.url)
                                                        )
                                                        if ((parsed != null && parsed.options.isNotEmpty()) ||
                                                            sniffedStreams.isNotEmpty() ||
                                                            isLastPoll
                                                        ) {
                                                            finishWith(
                                                                AutomationCapture(
                                                                    pageTitle = webView.title.orEmpty(),
                                                                    domJson = raw,
                                                                    directDownloads = capturedDownloads.toList(),
                                                                    sniffedStreams = sniffedStreams.toList(),
                                                                    cookies = HiddenWebViewHost.getCookiesForUrl(site.url),
                                                                    userAgent = siteUa
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }, delayMs)
                                        }
                                    } else {
                                        // Form triggered a page navigation: scan the newly loaded results page
                                        handler.postDelayed({
                                            if (finished.get()) return@postDelayed
                                            runCatching {
                                                webView.evaluateJavascript(buildResultLinkScannerJs(clickActionIfNeeded = true)) { raw ->
                                                    val parsed = parseAutomationDomJson(
                                                        rawEvalResult = raw,
                                                        siteUrl = url ?: site.url,
                                                        siteTitle = site.title,
                                                        platformLabel = platformLabel,
                                                        userAgent = siteUa,
                                                        cookies = HiddenWebViewHost.getCookiesForUrl(url ?: site.url)
                                                    )
                                                    if (parsed != null && parsed.options.isNotEmpty()) {
                                                        finishWith(
                                                            AutomationCapture(
                                                                pageTitle = webView.title.orEmpty(),
                                                                domJson = raw,
                                                                directDownloads = capturedDownloads.toList(),
                                                                sniffedStreams = sniffedStreams.toList(),
                                                                cookies = HiddenWebViewHost.getCookiesForUrl(url ?: site.url),
                                                                userAgent = siteUa
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }, 1_400L)
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: android.webkit.WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) finishWith(null)
                                }
                            }

                            webView.loadUrl(site.url)
                        }.onFailure { finishWith(null) }
                    }
                }
            }
        }.getOrNull() ?: return null

        val allOptions = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seenUrls = HashSet<String>()

        outcome.directDownloads.forEach { opt ->
            if (seenUrls.add(opt.downloadUrl)) {
                val (_, _, rank) = WebPageVideoScanner.inferQualityMeta(opt.downloadUrl, opt.qualityLabel, opt.resolutionText)
                allOptions.add((rank + 200) to opt)
            }
        }

        var parsedTitle = outcome.pageTitle.ifBlank { "$platformLabel Video" }
        var parsedThumb = ""
        val domItem = parseAutomationDomJson(
            rawEvalResult = outcome.domJson,
            siteUrl = site.url,
            siteTitle = parsedTitle,
            platformLabel = platformLabel,
            userAgent = outcome.userAgent,
            cookies = outcome.cookies
        )
        if (domItem != null) {
            if (domItem.title.isNotBlank()) parsedTitle = domItem.title
            if (domItem.thumbnailUrl.isNotBlank()) parsedThumb = domItem.thumbnailUrl
            domItem.options.forEach { opt ->
                if (seenUrls.add(opt.downloadUrl)) {
                    val (_, _, rank) = WebPageVideoScanner.inferQualityMeta(opt.downloadUrl, opt.qualityLabel, opt.resolutionText)
                    allOptions.add(rank to opt)
                }
            }
        }

        outcome.sniffedStreams.forEachIndexed { idx, s ->
            if (seenUrls.add(s.url)) {
                val isHls = s.url.contains(".m3u8", ignoreCase = true)
                val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(s.url)
                val (ext, mime) = WebPageVideoScanner.inferExtAndMime(s.url, s.mimeHint)
                allOptions.add(
                    rank to VideoQualityOption(
                        id = "sniff_${idx}",
                        label = "$qLabel · ${if (isHls) "HLS" else ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = s.url,
                        referer = s.referer.ifBlank { site.url },
                        userAgent = s.userAgent.ifBlank { outcome.userAgent },
                        cookies = outcome.cookies,
                        isHls = isHls
                    )
                )
            }
        }

        if (allOptions.isEmpty()) return null
        val sortedOpts = allOptions.sortedByDescending { it.first }.map { it.second }
        return ResolvedVideoSource(
            pageUrl = targetVideoUrl,
            title = parsedTitle,
            platform = platformLabel,
            thumbnailUrl = parsedThumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "websearch_${site.host}",
                    title = parsedTitle,
                    sourcePageUrl = targetVideoUrl,
                    thumbnailUrl = parsedThumb,
                    options = sortedOpts
                )
            ),
            serviceUsed = "Web: ${site.host}"
        )
    }

    private data class AutomationCapture(
        val pageTitle: String,
        val domJson: String?,
        val directDownloads: List<VideoQualityOption>,
        val sniffedStreams: List<SniffedVideoStream>,
        val cookies: String,
        val userAgent: String
    )

    internal fun isDownloaderMediaStreamUrl(rawUrl: String): Boolean {
        if (WebPageVideoScanner.isLikelyVideoStreamUrl(rawUrl)) return true
        val lower = rawUrl.lowercase(Locale.ROOT)
        if (!lower.startsWith("http")) return false
        if (lower.contains(".js") || lower.contains(".css") || lower.contains(".png") ||
            lower.contains(".jpg") || lower.contains(".webp") || lower.contains(".svg")
        ) return false
        return (lower.contains("googlevideo.com/videoplayback") && !lower.contains("range=")) ||
            lower.contains("content-disposition=attachment") ||
            lower.contains("dl=1") ||
            lower.contains("download=1")
    }

    private fun buildAutoFillAndSubmitJs(targetUrl: String): String {
        val escapedUrl = JsonPrimitive(targetUrl).toString()
        return """
            (function(){
              try {
                var target = $escapedUrl;
                var inputs = Array.prototype.slice.call(document.querySelectorAll('input, textarea'));
                var bestInput = null;
                var bestScore = -1;
                for (var i = 0; i < inputs.length; i++) {
                  var el = inputs[i];
                  if (el.disabled || el.readOnly) continue;
                  var tp = (el.getAttribute('type') || 'text').toLowerCase();
                  if (tp === 'hidden' || tp === 'submit' || tp === 'button' || tp === 'checkbox' || tp === 'radio' || tp === 'file') continue;
                  var r = el.getBoundingClientRect();
                  if (r.width < 80 || r.height < 18) continue;
                  var hints = ((el.placeholder || '') + ' ' + (el.name || '') + ' ' + (el.id || '') + ' ' + (el.className || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                  var sc = 10;
                  if (tp === 'url' || tp === 'search') sc += 30;
                  if (/url|link|enlace|paste|pegar|video|youtube|insta|tiktok|search/.test(hints)) sc += 50;
                  if (r.width >= 200) sc += 20;
                  if (sc > bestScore) { bestScore = sc; bestInput = el; }
                }
                if (!bestInput) return 'NO_INPUT';
                bestInput.focus();
                var proto = bestInput.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                var setter = Object.getOwnPropertyDescriptor(proto, 'value');
                if (setter && setter.set) {
                  setter.set.call(bestInput, target);
                } else {
                  bestInput.value = target;
                }
                bestInput.dispatchEvent(new Event('input', { bubbles: true }));
                bestInput.dispatchEvent(new Event('change', { bubbles: true }));
                bestInput.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'Enter' }));

                var form = bestInput.closest('form');
                var btn = null;
                if (form) {
                  btn = form.querySelector('button[type="submit"], input[type="submit"], button:not([type="button"]), button');
                }
                if (!btn) {
                  var buttons = Array.prototype.slice.call(document.querySelectorAll('button, input[type="submit"], a.btn, a[role="button"]'));
                  var bestBtnScore = -1;
                  for (var j = 0; j < buttons.length; j++) {
                    var b = buttons[j];
                    var br = b.getBoundingClientRect();
                    if (br.width < 24 || br.height < 18) continue;
                    var bt = ((b.innerText || b.value || b.getAttribute('aria-label') || '') + ' ' + (b.className || '') + ' ' + (b.id || '')).toLowerCase();
                    if (/cookie|accept|consent|login|sign|menu|close|cerrar/.test(bt)) continue;
                    var bsc = 5;
                    if (/download|descargar|start|get|go|convert|submit|fetch|extract|paste|→/.test(bt)) bsc += 40;
                    if (b.type === 'submit') bsc += 25;
                    if (bsc > bestBtnScore) { bestBtnScore = bsc; btn = b; }
                  }
                }
                if (btn) {
                  btn.click();
                  return 'CLICKED_BTN';
                }
                if (form) {
                  if (typeof form.requestSubmit === 'function') form.requestSubmit();
                  else form.submit();
                  return 'SUBMITTED_FORM';
                }
                return 'FILLED_ONLY';
              } catch(e) { return 'ERR:' + e; }
            })();
        """.trimIndent()
    }

    private fun buildResultLinkScannerJs(clickActionIfNeeded: Boolean): String {
        return """
            (function(){
              try {
                var pageUrl = window.location.href || '';
                var pageHost = window.location.hostname || '';
                function abs(u) {
                  if (!u) return '';
                  u = ('' + u).trim();
                  if (!u || u === '#' || u.indexOf('javascript:') === 0 || u.indexOf('blob:') === 0 || u.indexOf('data:') === 0) return '';
                  try { return new URL(u, pageUrl).href; } catch(e) { return ''; }
                }
                var results = [];
                var seen = {};
                function pushOpt(u, label, mime) {
                  var a = abs(u);
                  if (!a || seen[a]) return;
                  if (/\.(png|jpe?g|webp|gif|svg|css|js|ico|woff2?)(\?|$)/i.test(a)) return;
                  if (/doubleclick|googlesyndication|adsystem|facebook\.com\/sharer|twitter\.com\/intent/i.test(a)) return;
                  var low = a.toLowerCase();
                  var txtLow = (label || '').toLowerCase();
                  var looksDirect = /\.(mp4|m4v|webm|mov|m3u8|mp3|m4a)(\?|$|#)/i.test(low) ||
                    /videoplayback|mime=video|mime=audio|content-disposition|dl=1|download=1|token=|googlevideo|cdninstagram|fbcdn|tiktokcdn|twimg|akamaized|cloudfront/i.test(low);
                  var hasDownloadCue = /download|descargar|mp4|webm|mp3|m4a|1080p|720p|480p|360p|hd|sd|sin marca|no watermark/i.test(txtLow);
                  var samePageLink = false;
                  try {
                    var parsed = new URL(a);
                    samePageLink = (parsed.hostname === pageHost && !looksDirect && !parsed.search);
                  } catch(e2) {}
                  if (!looksDirect && !(hasDownloadCue && !samePageLink && a.indexOf('#') < 0)) return;
                  seen[a] = true;
                  results.push({ url: a, label: (label || '').trim().slice(0, 60), mime: (mime || '').trim() });
                }

                // 1. Anchors with download links or video CDN links
                var anchors = document.querySelectorAll('a[href], [data-url], [data-href], [data-link]');
                for (var i = 0; i < anchors.length; i++) {
                  var el = anchors[i];
                  var u = el.getAttribute('href') || el.getAttribute('data-url') || el.getAttribute('data-href') || el.getAttribute('data-link') || '';
                  var lbl = (el.innerText || el.textContent || el.getAttribute('title') || el.getAttribute('download') || '').replace(/\s+/g, ' ').trim();
                  if (el.hasAttribute('download') && u) {
                    var absDl = abs(u);
                    if (absDl && !seen[absDl]) {
                      seen[absDl] = true;
                      results.push({ url: absDl, label: lbl || 'HD MP4', mime: 'video/mp4' });
                      continue;
                    }
                  }
                  pushOpt(u, lbl, '');
                }

                // 2. <video> and <source> injected in results
                var videos = document.querySelectorAll('video, video source');
                for (var v = 0; v < videos.length; v++) {
                  var ve = videos[v];
                  var vu = ve.currentSrc || ve.getAttribute('src') || ve.getAttribute('data-src') || '';
                  pushOpt(vu, ve.getAttribute('label') || ve.getAttribute('res') || 'HD MP4', ve.getAttribute('type') || 'video/mp4');
                }

                // 3. If no direct link yet, click a primary result download/convert button if present
                if (results.length === 0 && ${if (clickActionIfNeeded) "true" else "false"}) {
                  var btns = document.querySelectorAll('button, a.btn, a[role="button"]');
                  for (var b = 0; b < btns.length; b++) {
                    var bt = btns[b];
                    if (bt.getAttribute('data-kuro-clicked')) continue;
                    var text = (bt.innerText || bt.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (/^(download|descargar|convert|convertir|download video|descargar vídeo|download mp4|hd|mp4)/.test(text) ||
                        (/download|descargar/.test(text) && /mp4|hd|video|without watermark|sin marca|1080|720/.test(text))) {
                      bt.setAttribute('data-kuro-clicked', '1');
                      bt.click();
                      break;
                    }
                  }
                }

                var titleEl = document.querySelector('.video-title, .title, h1, h2, h3, [class*="title"]');
                var titleText = titleEl ? (titleEl.innerText || titleEl.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 120) : (document.title || '');
                var thumbEl = document.querySelector('img[src*="ytimg"], img[src*="cdninstagram"], img[src*="tiktok"], img[src*="twimg"], .thumbnail img, img.thumb');
                var thumbUrl = thumbEl ? abs(thumbEl.getAttribute('src') || '') : '';

                return JSON.stringify({
                  title: titleText,
                  thumbnail: thumbUrl,
                  options: results
                });
              } catch(err) {
                return JSON.stringify({ title: '', thumbnail: '', options: [] });
              }
            })();
        """.trimIndent()
    }

    internal fun parseAutomationDomJson(
        rawEvalResult: String?,
        siteUrl: String,
        siteTitle: String,
        platformLabel: String,
        userAgent: String,
        cookies: String
    ): DetectedWebVideoItem? {
        val unwrapped = unwrapEvaluateJsString(rawEvalResult) ?: return null
        return runCatching {
            val root = Json.parseToJsonElement(unwrapped) as? JsonObject ?: return null
            val title = (root["title"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() } ?: siteTitle.ifBlank { "$platformLabel Video" }
            val thumb = (root["thumbnail"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val arr = root["options"] as? JsonArray ?: return null
            val options = mutableListOf<Pair<Int, VideoQualityOption>>()
            val seen = HashSet<String>()

            arr.forEachIndexed { idx, el ->
                val obj = el as? JsonObject ?: return@forEachIndexed
                val u = (obj["url"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (!u.startsWith("http", ignoreCase = true) || !seen.add(u)) return@forEachIndexed
                val labelHint = (obj["label"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val mimeHint = (obj["mime"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val isHls = u.contains(".m3u8", ignoreCase = true) || mimeHint.contains("mpegurl", ignoreCase = true)
                val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(u, labelHint)
                val (ext, cleanMime) = WebPageVideoScanner.inferExtAndMime(u, mimeHint)
                val isAudio = cleanMime.startsWith("audio/") || ext == "mp3" || ext == "m4a"
                val finalRank = if (isAudio) -100 else rank
                options.add(
                    finalRank to VideoQualityOption(
                        id = "ws_opt_$idx",
                        label = "$qLabel · ${if (isHls) "HLS" else ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = cleanMime,
                        downloadUrl = u,
                        referer = siteUrl,
                        userAgent = userAgent,
                        cookies = cookies,
                        isHls = isHls,
                        isAudioOnly = isAudio
                    )
                )
            }
            if (options.isEmpty()) return null
            DetectedWebVideoItem(
                id = "ws_vid_0",
                title = title.take(120),
                sourcePageUrl = siteUrl,
                thumbnailUrl = thumb,
                options = options.sortedByDescending { it.first }.map { it.second }
            )
        }.getOrNull()
    }

    private fun verifyAnyOptionReachable(source: ResolvedVideoSource): Boolean {
        val firstOpt = source.videos.firstOrNull()?.options?.firstOrNull() ?: return false
        return runCatching {
            var curUrl = firstOpt.downloadUrl
            val ua = firstOpt.userAgent.ifBlank { MOBILE_UA }
            var hop = 0
            while (hop < 5) {
                hop++
                val conn = (URL(curUrl).openConnection() as? HttpURLConnection ?: return false).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = if (firstOpt.isHls) "GET" else "HEAD"
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Accept", "*/*")
                    if (firstOpt.referer.isNotBlank()) setRequestProperty("Referer", firstOpt.referer)
                    if (firstOpt.cookies.isNotBlank()) setRequestProperty("Cookie", firstOpt.cookies)
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return false
                        curUrl = URL(URL(curUrl), loc).toString()
                        continue
                    }
                    if (code in 200..299) {
                        val ct = conn.contentType?.lowercase(Locale.ROOT).orEmpty()
                        return !ct.contains("text/html")
                    }
                    if (code == 405 || code == 501) return true
                    return false
                } finally {
                    runCatching { conn.disconnect() }
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun unwrapEvaluateJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val trimmed = raw.trim()
        return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            runCatching { Json.parseToJsonElement(trimmed).jsonPrimitive.contentOrNull }.getOrNull()
        } else {
            trimmed
        }
    }
}
