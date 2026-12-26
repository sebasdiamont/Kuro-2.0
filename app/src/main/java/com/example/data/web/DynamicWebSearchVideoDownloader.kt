package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.DownloadListener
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

    fun extractCleanBrandName(rawHost: String): String {
        val clean = rawHost.lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
            .removePrefix("video.")
            .removePrefix("embed.")
            .removePrefix("api.")
            .removePrefix("cdn.")
            .removePrefix("player.")
            .removePrefix("watch.")
            .removePrefix("v.")
            .removePrefix("s.")
        val parts = clean.split('.')
        if (parts.isEmpty()) return "web"
        val tld2 = if (parts.size >= 3 && parts[parts.size - 2] in setOf("com", "co", "org", "net", "gob", "edu", "tv", "me")) {
            parts[parts.size - 3]
        } else if (parts.size >= 2) {
            parts[parts.size - 2]
        } else {
            parts[0]
        }
        return tld2.ifBlank { "web" }
    }

    fun recognizePlatform(videoUrl: String): PlatformInfo {
        val parsedHost = runCatching { URL(videoUrl).host }.getOrNull().orEmpty()
        val fallbackHost = videoUrl.substringAfter("://", videoUrl)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')
        val host = parsedHost.ifBlank { fallbackHost }
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
        val lower = videoUrl.lowercase(Locale.ROOT)
        return when {
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" || host.endsWith(".youtu.be") ||
                host.contains("youtube-nocookie.com") || host.startsWith("youtube.") -> {
                val isShorts = lower.contains("/shorts/")
                PlatformInfo(
                    label = "YouTube",
                    sourceHost = "youtube.com",
                    searchQueries = if (isShorts) {
                        listOf(
                            "descargar video de YouTube Shorts online",
                            "descargar shorts de youtube gratis",
                            "youtube shorts downloader online"
                        )
                    } else {
                        listOf(
                            "descargar video de YouTube",
                            "descargar videos de youtube online gratis",
                            "youtube video downloader online"
                        )
                    }
                )
            }
            host.endsWith("instagram.com") || host == "instagr.am" -> PlatformInfo(
                label = "Instagram",
                sourceHost = "instagram.com",
                searchQueries = listOf(
                    "descargar video de Instagram",
                    "descargar reels instagram online",
                    "instagram video downloader online"
                )
            )
            host.endsWith("tiktok.com") -> PlatformInfo(
                label = "TikTok",
                sourceHost = "tiktok.com",
                searchQueries = listOf(
                    "descargar video de TikTok",
                    "descargar video tiktok sin marca de agua",
                    "tiktok video downloader no watermark"
                )
            )
            host.endsWith("twitter.com") || host == "x.com" || host.endsWith(".x.com") -> PlatformInfo(
                label = "Twitter",
                sourceHost = "twitter.com",
                searchQueries = listOf(
                    "descargar video de Twitter",
                    "descargar video de X",
                    "descargar video twitter online",
                    "twitter video downloader online"
                )
            )
            host.endsWith("facebook.com") || host == "fb.watch" || host == "fb.com" -> PlatformInfo(
                label = "Facebook",
                sourceHost = "facebook.com",
                searchQueries = listOf(
                    "descargar video de Facebook",
                    "descargar video facebook online hd",
                    "facebook video downloader online"
                )
            )
            host.endsWith("reddit.com") || host == "redd.it" || host == "v.redd.it" -> PlatformInfo(
                label = "Reddit",
                sourceHost = "reddit.com",
                searchQueries = listOf(
                    "descargar video de Reddit",
                    "descargar video reddit con audio online",
                    "reddit video downloader with audio"
                )
            )
            host.endsWith("vimeo.com") -> PlatformInfo(
                label = "Vimeo",
                sourceHost = "vimeo.com",
                searchQueries = listOf(
                    "descargar video de Vimeo",
                    "vimeo video downloader online"
                )
            )
            host.endsWith("dailymotion.com") || host == "dai.ly" -> PlatformInfo(
                label = "Dailymotion",
                sourceHost = "dailymotion.com",
                searchQueries = listOf(
                    "descargar video de Dailymotion",
                    "dailymotion video downloader online"
                )
            )
            host.endsWith("twitch.tv") -> PlatformInfo(
                label = "Twitch",
                sourceHost = "twitch.tv",
                searchQueries = listOf(
                    "descargar video de Twitch",
                    "twitch clip video downloader online"
                )
            )
            host.contains("pinterest.") || host == "pin.it" -> PlatformInfo(
                label = "Pinterest",
                sourceHost = "pinterest.com",
                searchQueries = listOf(
                    "descargar video de Pinterest",
                    "pinterest video downloader online"
                )
            )
            host.endsWith("threads.net") -> PlatformInfo(
                label = "Threads",
                sourceHost = "threads.net",
                searchQueries = listOf(
                    "descargar video de Threads",
                    "threads video downloader online"
                )
            )
            host == "t.me" || host.endsWith(".t.me") || host == "telegram.me" ||
                host == "telegram.org" || host.endsWith(".telegram.org") ||
                host == "telesco.pe" || host.endsWith(".telesco.pe") -> PlatformInfo(
                label = "Telegram",
                sourceHost = "t.me",
                searchQueries = listOf(
                    "descargar video de Telegram",
                    "telegram video downloader online"
                )
            )
            else -> {
                val cleanBrand = extractCleanBrandName(host)
                val displayBrand = cleanBrand.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
                PlatformInfo(
                    label = displayBrand,
                    sourceHost = host,
                    searchQueries = listOf(
                        "descargar video de $displayBrand",
                        "descargar video de $host",
                        "$displayBrand video downloader online",
                        "descargar video online de $displayBrand gratis"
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
        excludedHosts: Set<String> = emptySet(),
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        val platformInfo = recognizePlatform(videoUrl)
        val normalizedExcluded = excludedHosts.map { it.lowercase(Locale.ROOT).removePrefix("www.") }.toSet()

        // 0. Check remembered working third-party downloader sites for this host/brand first
        val rememberedSites = VideoSiteStrategyMemory.getRememberedDownloaderSites(context, videoUrl)
            .filter { it.host.lowercase(Locale.ROOT).removePrefix("www.") !in normalizedExcluded }

        onStatus("Buscando servicios en línea actualizados para ${platformInfo.label}…")
        val discoveredSites = discoverDownloaderSites(
            context = context,
            platformInfo = platformInfo,
            adGuardEnabled = adGuardEnabled
        )

        val rememberedAsDiscovered = rememberedSites.mapIndexed { idx, rec ->
            DiscoveredDownloaderSite(
                url = rec.url,
                host = rec.host,
                title = "${rec.host} (Recordado)",
                score = 10_000 - idx
            )
        }
        val mergedCandidates = (rememberedAsDiscovered + discoveredSites)
            .filter { it.host.lowercase(Locale.ROOT).removePrefix("www.") !in normalizedExcluded }
            .distinctBy { it.host.lowercase(Locale.ROOT).removePrefix("www.") }
            .sortedWith(
                compareByDescending<DiscoveredDownloaderSite> {
                    it.score >= 9_000
                }.thenBy {
                    VideoSiteStrategyMemory.isHostRecentlyFailed(context, videoUrl, it.host)
                }.thenByDescending {
                    it.score
                }
            )

        if (mergedCandidates.isEmpty()) return null

        val maxCandidates = mergedCandidates.take(6)
        var unverifiedFallback: ResolvedVideoSource? = null
        var unverifiedSite: DiscoveredDownloaderSite? = null

        val result = withTimeoutOrNull(30_000L) {
            for (batchStart in maxCandidates.indices step 2) {
                val batch = maxCandidates.subList(batchStart, minOf(batchStart + 2, maxCandidates.size))
                val batchLabel = batch.joinToString(" · ") { it.host }
                onStatus("Probando servicios (${batchStart + 1}-${batchStart + batch.size}/${maxCandidates.size}): $batchLabel…")
                val batchResults = coroutineScope {
                    batch.map { site ->
                        async(Dispatchers.IO) {
                            val candidate = runCatching {
                                automateDownloaderSite(
                                    context = context,
                                    site = site,
                                    targetVideoUrl = videoUrl,
                                    platformLabel = platformInfo.label,
                                    adGuardEnabled = adGuardEnabled,
                                    timeoutMs = 13_500L
                                )
                            }.getOrNull()
                            if (candidate == null) {
                                VideoSiteStrategyMemory.recordStrategyFailure(
                                    context = context,
                                    rawVideoUrl = videoUrl,
                                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                                    downloaderHost = site.host
                                )
                                return@async null
                            }

                            val expanded = runCatching {
                                WebPageVideoScanner.expandHlsVariants(candidate.videos, site.url, MOBILE_UA)
                            }.getOrDefault(candidate.videos)
                            val updated = candidate.copy(videos = expanded)
                            val reachable = verifyAnyOptionReachable(updated)
                            if (reachable) {
                                VideoSiteStrategyMemory.recordStrategySuccess(
                                    context = context,
                                    rawVideoUrl = videoUrl,
                                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                                    downloaderPageUrl = site.url
                                )
                            } else if (updated.videos.none { it.options.isNotEmpty() }) {
                                VideoSiteStrategyMemory.recordStrategyFailure(
                                    context = context,
                                    rawVideoUrl = videoUrl,
                                    strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                                    downloaderHost = site.host
                                )
                            }
                            Triple(site, updated, reachable)
                        }
                    }.awaitAll()
                }
                for (triple in batchResults) {
                    val (site, updated, reachable) = triple ?: continue
                    if (reachable) return@withTimeoutOrNull updated
                    if (unverifiedFallback == null && updated.videos.any { it.options.isNotEmpty() }) {
                        unverifiedFallback = updated
                        unverifiedSite = site
                    }
                }
            }
            unverifiedFallback
        }
        if (result == null && unverifiedFallback != null && unverifiedSite != null) {
            VideoSiteStrategyMemory.recordStrategySuccess(
                context = context,
                rawVideoUrl = videoUrl,
                strategy = VideoExtractionStrategy.WEB_DOWNLOADER_SITE,
                downloaderPageUrl = unverifiedSite?.url
            )
        }
        return result ?: unverifiedFallback
    }

    fun extractDomainNameForSearch(rawVideoUrl: String): String {
        val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawVideoUrl)
        if (cleanUrl.isNotBlank()) {
            val info = recognizePlatform(cleanUrl)
            if (info.label.isNotBlank() && !info.label.equals("Web", ignoreCase = true)) {
                return info.label
            }
        }
        val host = runCatching { URL(rawVideoUrl).host }.getOrNull().orEmpty()
        val brand = extractCleanBrandName(host)
        return brand.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    fun buildWebSearchQueryForVideoUrl(rawVideoUrl: String): String {
        val domainName = extractDomainNameForSearch(rawVideoUrl)
        return if (domainName.isBlank() || domainName.equals("Web", ignoreCase = true)) {
            "descargar video online gratis"
        } else {
            "descargar video de $domainName"
        }
    }

    fun buildWebSearchUrlForVideoUrl(
        rawVideoUrl: String,
        searchEngine: String = "google"
    ): String {
        val query = buildWebSearchQueryForVideoUrl(rawVideoUrl)
        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
        return if (searchEngine.equals("duckduckgo", ignoreCase = true)) {
            "https://duckduckgo.com/?q=$encoded"
        } else {
            "https://www.google.com/search?q=$encoded"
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

        // 1. Query multiple live search engines over HTTP concurrently (strictly parsing organic results)
        val httpJobs = queries.flatMap { q ->
            val enc = runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q)
            listOf(
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "https://html.duckduckgo.com/html/?q=$enc",
                        referer = "https://html.duckduckgo.com/",
                        userAgent = DESKTOP_UA,
                        connectTimeoutMs = 4_500,
                        readTimeoutMs = 5_500
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo, engineHint = "ddg_html"))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "https://lite.duckduckgo.com/lite/?q=$enc",
                        referer = "https://lite.duckduckgo.com/",
                        userAgent = MOBILE_UA,
                        connectTimeoutMs = 4_500,
                        readTimeoutMs = 5_500
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo, engineHint = "ddg_lite"))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "https://www.bing.com/search?q=$enc&count=15&setlang=es",
                        referer = "https://www.bing.com/",
                        userAgent = DESKTOP_UA,
                        extraHeaders = mapOf("Accept-Language" to "es-ES,es;q=0.9,en;q=0.8"),
                        connectTimeoutMs = 4_500,
                        readTimeoutMs = 5_500
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo, engineHint = "bing"))
                    }
                },
                async(Dispatchers.IO) {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "https://search.yahoo.com/search?p=$enc",
                        referer = "https://search.yahoo.com/",
                        userAgent = DESKTOP_UA,
                        connectTimeoutMs = 4_500,
                        readTimeoutMs = 5_500
                    )
                    if (!html.isNullOrBlank()) {
                        rawResults.addAll(parseSearchResultsFromHtml(html, platformInfo, engineHint = "yahoo"))
                    }
                }
            )
        }
        runCatching { withTimeoutOrNull(6_000L) { httpJobs.awaitAll() } }

        val rankedHttp = rankAndDeduplicateSites(rawResults, platformInfo)
        val hasStrongHttp = rankedHttp.count { it.score >= 220 } >= 2

        // 2. Always query Google/DDG via offscreen WebView if HTTP search didn't return strong top organic tools
        if (rankedHttp.size < 3 || !hasStrongHttp) {
            val primaryQuery = queries.firstOrNull().orEmpty()
            val enc = runCatching { URLEncoder.encode(primaryQuery, "UTF-8") }.getOrDefault(primaryQuery)
            val webViewUrls = listOf(
                "https://www.google.com/search?q=$enc&hl=es",
                "https://duckduckgo.com/?q=$enc"
            )
            val wvBatches = runCatching {
                withTimeoutOrNull(11_000L) {
                    webViewUrls.map { searchUrl ->
                        async(Dispatchers.IO) {
                            val found = searchViaOffscreenWebView(context, searchUrl, platformInfo, adGuardEnabled)
                            if (searchUrl.contains("google.com")) {
                                found.map { it.copy(score = it.score + 40) }
                            } else found
                        }
                    }.awaitAll()
                }
            }.getOrNull().orEmpty()
            wvBatches.forEach { rawResults.addAll(it) }
        }

        rankAndDeduplicateSites(rawResults, platformInfo)
    }

    internal fun parseSearchResultsFromHtml(
        html: String,
        platformInfo: PlatformInfo,
        engineHint: String = ""
    ): List<DiscoveredDownloaderSite> {
        val out = mutableListOf<DiscoveredDownloaderSite>()
        // Prefer organic search result anchors over arbitrary nav/ad/footer links
        val organicPatterns = when (engineHint) {
            "ddg_html" -> listOf(
                Regex("""<a\b[^>]*class\s*=\s*["'][^"']*\bresult__a\b[^"']*["'][^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                Regex("""<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*class\s*=\s*["'][^"']*\bresult__a\b[^"']*["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            )
            "ddg_lite" -> listOf(
                Regex("""<a\b[^>]*class\s*=\s*["'][^"']*\bresult-link\b[^"']*["'][^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
                Regex("""<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*class\s*=\s*["'][^"']*\bresult-link\b[^"']*["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            )
            "bing" -> listOf(
                Regex("""<li\b[^>]*class\s*=\s*["'][^"']*\bb_algo\b[^"']*["'][^>]*>[\s\S]*?<h2\b[^>]*>\s*<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)
            )
            "yahoo" -> listOf(
                Regex("""<h3\b[^>]*class\s*=\s*["'][^"']*\btitle\b[^"']*["'][^>]*>\s*<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", RegexOption.IGNORE_CASE)
            )
            else -> emptyList()
        }

        var rankIdx = 0
        for (pattern in organicPatterns) {
            for (match in pattern.findAll(html)) {
                val rawHref = match.groupValues[1].replace("&amp;", "&").trim()
                val rawText = match.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                val resolved = unwrapSearchEngineRedirect(rawHref) ?: continue
                val candidate = scoreCandidateUrl(resolved, rawText, platformInfo, rankIdx) ?: continue
                out.add(candidate)
                rankIdx++
            }
            if (out.isNotEmpty()) return out
        }

        // Fallback when engine HTML layout changed: scan anchors with strict penalty for unverified positions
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
            val candidate = scoreCandidateUrl(resolved, rawText, platformInfo, rankIdx + 6) ?: continue
            out.add(candidate)
            rankIdx++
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

        // Skip search engine ad click trackers
        val lowNorm = normalized.lowercase(Locale.ROOT)
        if (lowNorm.contains("bing.com/aclick") || lowNorm.contains("duckduckgo.com/y.js") ||
            lowNorm.contains("googleadservices.com") || lowNorm.contains("adurl=")
        ) {
            return null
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
        platformInfo: PlatformInfo,
        rankOrder: Int = 0
    ): DiscoveredDownloaderSite? {
        val parsed = runCatching { URL(candidateUrl) }.getOrNull() ?: return null
        val host = parsed.host.lowercase(Locale.ROOT).removePrefix("www.")
        if (host.isBlank() || !host.contains('.')) return null

        if (SEARCH_ENGINE_HOSTS.any { host == it || host.endsWith(".$it") }) return null
        if (NON_TOOL_HOSTS.any { host == it || host.endsWith(".$it") }) return null

        val sourceDomain = platformInfo.sourceHost.lowercase(Locale.ROOT)
        // Avoid source media/social platforms, app stores, wikis, and ad networks
        if (host == sourceDomain || host.endsWith(".$sourceDomain") ||
            host == "twitter.com" || host.endsWith(".twitter.com") ||
            host == "x.com" || host.endsWith(".x.com") ||
            host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "instagram.com" || host.endsWith(".instagram.com") ||
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ||
            host == "tiktok.com" || host.endsWith(".tiktok.com") ||
            host == "reddit.com" || host.endsWith(".reddit.com") ||
            host == "vimeo.com" || host.endsWith(".vimeo.com") ||
            host == "dailymotion.com" || host.endsWith(".dailymotion.com") ||
            host == "twitch.tv" || host.endsWith(".twitch.tv") ||
            host == "pinterest.com" || host.endsWith(".pinterest.com") ||
            host == "threads.net" || host.endsWith(".threads.net") ||
            host.startsWith("support.") || host.startsWith("help.") || host.startsWith("docs.") ||
            host.startsWith("chrome.") || host.contains("chromewebstore") ||
            host.contains("addons.mozilla") || host.contains("apkpure") ||
            host.contains("apkcombo") || host.contains("malavida") || host.contains("andro4all") ||
            host.contains("elandroidelibre") || host.contains("howtogeek") || host.contains("tomsguide") ||
            host.contains("doubleclick") || host.contains("googlesyndication") || host.contains("adservice") ||
            host.contains("taboola") || host.contains("outbrain")
        ) return null

        val path = parsed.path.lowercase(Locale.ROOT)
        val combined = "$host $path ${titleText.lowercase(Locale.ROOT)}"

        // Reject obvious static files or non-downloader sites
        if (path.endsWith(".pdf") || path.endsWith(".jpg") || path.endsWith(".png") || path.endsWith(".xml")) return null

        val titleLower = titleText.lowercase(Locale.ROOT)
        val articleMarkers = listOf(
            "/blog", "/article", "/news", "/how-to", "/como-", "/best-", "/top-", "/mejores-",
            "/review", "/guide", "/guia", "/wiki", "/faq", "/privacy", "/terms", "/login", "/forum"
        )
        if (articleMarkers.any { path.contains(it) }) return null
        if (Regex("""\b(?:top|best|mejores)\s+\d+\b""", RegexOption.IGNORE_CASE).containsMatchIn(titleLower) ||
            Regex("""\b(?:review|reseña|guía|tutorial)\b""", RegexOption.IGNORE_CASE).containsMatchIn(titleLower) ||
            Regex("""^(?:cómo|como|how to)\b""", RegexOption.IGNORE_CASE).containsMatchIn(titleLower)
        ) {
            return null
        }

        // Strict relevance gate: candidate MUST have explicit video/downloader intent before getting organic rank bonus
        var keywordScore = 0
        val actionKeywords = listOf(
            "download", "descargar", "downloader", "save", "snap", "mp4", "video",
            "converter", "convert", "grab", "reel", "shorts", "watermark", "bajar"
        )
        actionKeywords.forEach { kw ->
            if (host.contains(kw)) keywordScore += 25
            if (path.contains(kw)) keywordScore += 12
            if (titleText.contains(kw, ignoreCase = true)) keywordScore += 12
        }
        if (keywordScore < 12) {
            return null
        }

        val cleanSourceBrand = extractCleanBrandName(platformInfo.sourceHost)
        val matchesBrand = cleanSourceBrand.isNotBlank() && cleanSourceBrand != "web" && combined.contains(cleanSourceBrand)
        val brandBonus = if (matchesBrand) 35 else 0

        // Organic search ranking bonus: top search results keep their exact real-world priority
        val rankBonus = (250 - (rankOrder * 25)).coerceAtLeast(0)
        var score = keywordScore + brandBonus + rankBonus

        // Prefer interactive tool root/short pages over deep subpages
        val slashCount = path.trim('/').split('/').count { it.isNotBlank() }
        if (slashCount == 0) score += 24
        else if (slashCount == 1) score += 14
        else score -= (slashCount * 6)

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
        val sourceHost = platformInfo.sourceHost.lowercase(Locale.ROOT)
        return byHost.values
            .sortedByDescending { it.score }
            .filter {
                it.host != sourceHost &&
                    !it.host.endsWith(".$sourceHost") &&
                    !it.host.contains("google.") &&
                    !it.host.contains("bing.") &&
                    !it.host.contains("duckduckgo.")
            }
    }

    private suspend fun searchViaOffscreenWebView(
        context: Context,
        searchUrl: String,
        platformInfo: PlatformInfo,
        adGuardEnabled: Boolean
    ): List<DiscoveredDownloaderSite> {
        val rawJson = runCatching {
            withTimeoutOrNull(10_000L) {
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
                                                var items = [];
                                                var seen = {};

                                                function addLink(href, txt) {
                                                  if (!href || href.indexOf('javascript:') === 0 || href.indexOf('#') === 0) return;
                                                  var clean = href;
                                                  if (clean.indexOf('/url?') !== -1) {
                                                    try {
                                                      var u = new URL(clean, window.location.href);
                                                      var q = u.searchParams.get('q') || u.searchParams.get('url');
                                                      if (q && q.indexOf('http') === 0) clean = q;
                                                    } catch(e) {}
                                                  }
                                                  if (clean.indexOf('http') !== 0) return;
                                                  if (/google\.|bing\.|duckduckgo\.|yahoo\.|yandex\.|microsoft\.|apple\./i.test(clean)) return;
                                                  try {
                                                    var h = new URL(clean).host.toLowerCase().replace(/^www\./, '');
                                                    if (!seen[h] && items.length < 30) {
                                                      seen[h] = true;
                                                      items.push({ href: clean, text: (txt || '').slice(0, 120) });
                                                    }
                                                  } catch(e2) {}
                                                }

                                                // 1. Organic search result containers in Google, Bing, DuckDuckGo
                                                var organicSelectors = [
                                                  '#search .g a[href]',
                                                  '#rso a[href]',
                                                  '.MjjYud a[href]',
                                                  '#b_results .b_algo h2 a[href]',
                                                  '#b_results .b_algo a[href]',
                                                  '.results .result a.result__url',
                                                  '.results .result a.result__title',
                                                  'a.result__url',
                                                  'a.result__snippet',
                                                  'a[data-testid="result-title-a"]'
                                                ];
                                                for (var s = 0; s < organicSelectors.length; s++) {
                                                  var matches = document.querySelectorAll(organicSelectors[s]);
                                                  for (var m = 0; m < matches.length; m++) {
                                                    var el = matches[m];
                                                    var h = el.getAttribute('href') || el.href || '';
                                                    var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                                                    addLink(h, t);
                                                  }
                                                }

                                                // 2. Fallback: all links that look like external tool domains
                                                if (items.length < 5) {
                                                  var allA = document.querySelectorAll('a[href]');
                                                  for (var i = 0; i < allA.length && items.length < 30; i++) {
                                                    var a = allA[i];
                                                    var href = a.getAttribute('href') || a.href || '';
                                                    var txt = (a.innerText || a.textContent || '').replace(/\s+/g, ' ').trim();
                                                    addLink(href, txt);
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
            for ((idx, el) in arr.withIndex()) {
                val obj = el as? JsonObject ?: continue
                val href = (obj["href"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val text = (obj["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val resolved = unwrapSearchEngineRedirect(href) ?: continue
                scoreCandidateUrl(resolved, text, platformInfo, idx)?.let { results.add(it) }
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
        timeoutMs: Long = 14_000L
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
                            HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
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

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (finished.get()) return
                                    fun scheduleResultScan(delays: List<Long>) {
                                        delays.forEachIndexed { idx, delayMs ->
                                            val isLastPoll = idx == delays.lastIndex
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
                                    }

                                    if (formSubmitted.compareAndSet(false, true)) {
                                        // 1. Fill the video URL into the downloader webpage form & submit
                                        handler.postDelayed({
                                            if (finished.get()) return@postDelayed
                                            runCatching {
                                                webView.evaluateJavascript(buildAutoFillAndSubmitJs(targetVideoUrl), null)
                                            }
                                        }, 450L)

                                        // 2. Poll DOM for extracted download links / quality buttons
                                        scheduleResultScan(listOf(1_600L, 3_200L, 5_200L, 7_600L, 10_200L))
                                    } else {
                                        // Post-submit navigation/redirect completed: re-scan the new result page immediately
                                        scheduleResultScan(listOf(700L, 2_000L, 4_200L))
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
                bestInput.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true, key: 'Enter', keyCode: 13 }));
                bestInput.dispatchEvent(new KeyboardEvent('keypress', { bubbles: true, key: 'Enter', keyCode: 13 }));
                bestInput.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'Enter', keyCode: 13 }));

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
        fun probeWithMethod(method: String): Boolean = runCatching {
            var curUrl = firstOpt.downloadUrl
            val ua = firstOpt.userAgent.ifBlank { MOBILE_UA }
            var hop = 0
            while (hop < 5) {
                hop++
                val conn = (URL(curUrl).openConnection() as? HttpURLConnection ?: return false).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 3_500
                    readTimeout = 4_500
                    requestMethod = method
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Accept", "*/*")
                    if (method == "GET") setRequestProperty("Range", "bytes=0-1023")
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
                    if (method == "HEAD" && (code == 400 || code == 403 || code == 405 || code == 501)) {
                        return false // caller retries with Range GET
                    }
                    return false
                } finally {
                    runCatching { conn.disconnect() }
                }
            }
            false
        }.getOrDefault(false)

        return probeWithMethod("GET")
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
