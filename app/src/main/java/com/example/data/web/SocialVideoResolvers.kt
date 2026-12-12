package com.example.data.web

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Multi-service online resolvers for Instagram, X/Twitter, Facebook, Reddit, Vimeo,
 * Dailymotion, Pinterest, TikTok fallbacks, and universal cloud downloaders.
 */
object SocialVideoResolvers {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private const val WEB_UA =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val BOT_UA =
        "Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)"
    private const val FB_BOT_UA =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
    private const val REDDIT_API_UA =
        "android:com.aistudio.kurolibrary:v2.0 (by /u/kuroapp)"

    private val OCEANSAVER_HOSTS = listOf(
        "https://ab.cococduc.com",
        "https://p.oceansaver.in"
    )

    // =========================================================================
    // INSTAGRAM: Embed API + DDInstagram/KKInstagram Mirrors + Crawler Meta
    // =========================================================================

    fun extractInstagramShortcode(rawUrl: String): String? {
        val m = Regex("""instagram\.com/(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(rawUrl)
            ?: Regex("""instagr\.am/(?:p|reel)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
                .find(rawUrl)
        return m?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    suspend fun resolveInstagram(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val shortcode = extractInstagramShortcode(url)
        val tasks = mutableListOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(url, "Instagram") } } },
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { fetchInstagramBotMirrors(url, shortcode) } } }
        )
        if (!shortcode.isNullOrBlank()) {
            tasks += async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { fetchInstagramEmbed(url, shortcode) } } }
        }
        val candidates = tasks.awaitAll().filterNotNull()
        for (c in candidates) {
            if (verifyAnyOptionReachable(c)) return@coroutineScope c
        }
        safeCall { withTimeoutOrNull(15_000L) { resolveViaOceanSaverGeneric(url, "Instagram") } }
            ?: candidates.firstOrNull()
    }

    private fun fetchInstagramEmbed(originalUrl: String, shortcode: String): ResolvedVideoSource? {
        val embedUrls = listOf(
            "https://www.instagram.com/reel/$shortcode/embed/captioned/",
            "https://www.instagram.com/p/$shortcode/embed/captioned/",
            "https://www.instagram.com/reel/$shortcode/embed/"
        )
        for (eu in embedUrls) {
            val html = HighSpeedDownloadEngine.fetchTextFast(
                urlStr = eu,
                referer = "https://www.instagram.com/",
                userAgent = DESKTOP_UA
            ) ?: continue
            parseInstagramEmbedHtml(html, originalUrl)?.let { return it }
        }
        return null
    }

    fun parseInstagramEmbedHtml(html: String, originalUrl: String): ResolvedVideoSource? {
        if (html.length < 80) return null
        val urls = linkedSetOf<String>()
        val patterns = listOf(
            Regex(""""video_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""playable_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""playback_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""video_versions"\s*:\s*\[\s*\{[^}]*?"url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""contentUrl"\s*:\s*"(https?:[^"]+)""""),
            Regex("""<video[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<source[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""https?:\\?/\\?/[^"'\s<>\\]+\.mp4(?:\?[^"'\s<>\\]*)?""", RegexOption.IGNORE_CASE)
        )
        patterns.forEach { re ->
            re.findAll(html).take(8).forEach { m ->
                val raw = m.groupValues.lastOrNull { it.startsWith("http") } ?: m.value
                val clean = unescapeUrl(raw)
                if (clean.startsWith("http") && !clean.contains(".jpg") && !clean.contains(".png")) {
                    urls.add(clean)
                }
            }
        }
        if (urls.isEmpty()) return null

        val title = Regex(""""caption"\s*:\s*"([^"]{2,120})"""")
            .find(html)?.groupValues?.getOrNull(1)
            ?.replace("\\n", " ")
            ?.trim()
            ?.ifBlank { null }
            ?: Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: "Instagram Video"

        val thumb = Regex(""""display_url"\s*:\s*"(https?:[^"]+)"""")
            .find(html)?.groupValues?.getOrNull(1)?.let { unescapeUrl(it) }.orEmpty()

        val opts = urls.mapIndexed { idx, vUrl ->
            VideoQualityOption(
                id = "ig_emb_$idx",
                label = if (idx == 0) "HD · MP4" else "Stream #${idx + 1} · MP4",
                qualityLabel = if (idx == 0) "HD" else "Alternativo",
                ext = "mp4",
                mimeType = "video/mp4",
                downloadUrl = vUrl,
                referer = "https://www.instagram.com/",
                userAgent = DESKTOP_UA
            )
        }
        return ResolvedVideoSource(
            pageUrl = originalUrl,
            title = title.take(120),
            platform = "Instagram",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "ig_vid_0",
                    title = title.take(120),
                    sourcePageUrl = originalUrl,
                    thumbnailUrl = thumb,
                    options = opts
                )
            ),
            serviceUsed = "Instagram Embed"
        )
    }

    private suspend fun fetchInstagramBotMirrors(originalUrl: String, shortcode: String?): ResolvedVideoSource? = coroutineScope {
        val candidates = buildList {
            if (!shortcode.isNullOrBlank()) {
                add("https://www.ddinstagram.com/reel/$shortcode" to "DDInstagram")
                add("https://www.kkinstagram.com/reel/$shortcode" to "KKInstagram")
                add("https://vxinstagram.com/reel/$shortcode" to "VxInstagram")
            }
            add(originalUrl to "Instagram Crawler")
        }
        candidates.map { (target, label) ->
            async(Dispatchers.IO) {
                safeCall {
                    val html = HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = target,
                        userAgent = BOT_UA
                    ) ?: return@safeCall null
                    parseMetaOgVideoHtml(html, originalUrl, "Instagram", label, BOT_UA)
                }
            }
        }.awaitAll().firstOrNull { it != null }
    }

    // =========================================================================
    // X / TWITTER: VxTwitter + FxTwitter + Twitter Syndication + Cobalt
    // =========================================================================

    fun extractTwitterStatusPath(rawUrl: String): Pair<String, String>? {
        val m = Regex("""(?:twitter\.com|x\.com|fxtwitter\.com|vxtwitter\.com)/([^/\s?#]+)/status/(\d+)""", RegexOption.IGNORE_CASE)
            .find(rawUrl)
            ?: Regex("""(?:twitter\.com|x\.com)/i/status/(\d+)""", RegexOption.IGNORE_CASE)
                .find(rawUrl)?.let { return "i/status/${it.groupValues[1]}" to it.groupValues[1] }
        return m?.let { "${it.groupValues[1]}/status/${it.groupValues[2]}" to it.groupValues[2] }
    }

    suspend fun resolveTwitter(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val parsed = extractTwitterStatusPath(url)
        val statusPath = parsed?.first
        val tweetId = parsed?.second

        val tasks = mutableListOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(url, "X / Twitter") } } }
        )
        if (!statusPath.isNullOrBlank()) {
            tasks += async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { queryVxAndFxTwitter(url, statusPath) } } }
        }
        if (!tweetId.isNullOrBlank()) {
            tasks += async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { queryTwitterSyndication(url, tweetId) } } }
        }

        val candidates = tasks.awaitAll().filterNotNull()
        for (c in candidates) {
            if (verifyAnyOptionReachable(c)) return@coroutineScope c
        }
        safeCall { withTimeoutOrNull(14_000L) { resolveViaOceanSaverGeneric(url, "X / Twitter") } }
            ?: candidates.firstOrNull()
    }

    private fun queryVxAndFxTwitter(originalUrl: String, statusPath: String): ResolvedVideoSource? {
        val endpoints = listOf(
            "https://api.vxtwitter.com/$statusPath",
            "https://api.fxtwitter.com/$statusPath"
        )
        for (ep in endpoints) {
            val raw = HighSpeedDownloadEngine.fetchTextFast(ep, userAgent = "curl/8.5.0") ?: continue
            parseVxOrFxTwitterJson(raw, originalUrl)?.let { return it }
        }
        return null
    }

    fun parseVxOrFxTwitterJson(rawJson: String, originalUrl: String): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject

            // vxtwitter schema
            val mediaExt = root["media_extended"]?.jsonArray
            if (mediaExt != null && mediaExt.isNotEmpty()) {
                val text = root.str("text").orEmpty().trim().ifBlank { "X Video" }.take(90)
                val author = root.str("user_name") ?: root.str("user_screen_name").orEmpty()
                val videos = mutableListOf<DetectedWebVideoItem>()
                mediaExt.forEachIndexed { i, el ->
                    val m = el.jsonObject
                    val type = m.str("type").orEmpty()
                    if (type != "video" && type != "gif") return@forEachIndexed
                    val mUrl = m.str("url").orEmpty().trim()
                    if (!mUrl.startsWith("http")) return@forEachIndexed
                    val thumb = m.str("thumbnail_url").orEmpty().trim()
                    val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(mUrl)
                    videos.add(
                        DetectedWebVideoItem(
                            id = "x_vid_$i",
                            title = if (mediaExt.size > 1) "$text (#${i + 1})" else text,
                            sourcePageUrl = originalUrl,
                            thumbnailUrl = thumb,
                            options = listOf(
                                VideoQualityOption(
                                    id = "x_opt_${i}_0",
                                    label = "$qLabel · MP4",
                                    qualityLabel = qLabel,
                                    resolutionText = resText,
                                    ext = "mp4",
                                    mimeType = "video/mp4",
                                    downloadUrl = mUrl,
                                    userAgent = WEB_UA
                                )
                            )
                        )
                    )
                }
                if (videos.isNotEmpty()) {
                    return ResolvedVideoSource(
                        pageUrl = originalUrl,
                        title = text,
                        author = author,
                        platform = "X / Twitter",
                        thumbnailUrl = videos.first().thumbnailUrl,
                        videos = videos,
                        serviceUsed = "VxTwitter API"
                    )
                }
            }

            // fxtwitter schema
            val tweet = root["tweet"]?.jsonObject ?: return null
            val fxVideos = tweet["media"]?.jsonObject?.get("videos")?.jsonArray ?: return null
            val text = tweet.str("text").orEmpty().trim().ifBlank { "X Video" }.take(90)
            val author = tweet["author"]?.jsonObject?.str("name").orEmpty()
            val items = mutableListOf<DetectedWebVideoItem>()
            fxVideos.forEachIndexed { i, el ->
                val fv = el.jsonObject
                val thumb = fv.str("thumbnail_url").orEmpty().trim()
                val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
                fv["variants"]?.jsonArray?.forEachIndexed { j, vaEl ->
                    val va = vaEl.jsonObject
                    val vUrl = va.str("url").orEmpty().trim()
                    if (!vUrl.startsWith("http") || vUrl.contains(".m3u8")) return@forEachIndexed
                    val bitrate = va.int("bitrate") ?: 0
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
                            downloadUrl = vUrl,
                            userAgent = WEB_UA
                        )
                    )
                }
                val mainUrl = fv.str("url").orEmpty().trim()
                if (opts.isEmpty() && mainUrl.startsWith("http")) {
                    opts.add(
                        0 to VideoQualityOption(
                            id = "fx_main_$i",
                            label = "Original · MP4",
                            qualityLabel = "Original",
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = mainUrl,
                            userAgent = WEB_UA
                        )
                    )
                }
                if (opts.isNotEmpty()) {
                    items.add(
                        DetectedWebVideoItem(
                            id = "fx_vid_$i",
                            title = if (fxVideos.size > 1) "$text (#${i + 1})" else text,
                            sourcePageUrl = originalUrl,
                            thumbnailUrl = thumb,
                            options = opts.sortedByDescending { it.first }.map { it.second }
                        )
                    )
                }
            }
            if (items.isNotEmpty()) {
                ResolvedVideoSource(
                    pageUrl = originalUrl,
                    title = text,
                    author = author,
                    platform = "X / Twitter",
                    thumbnailUrl = items.first().thumbnailUrl,
                    videos = items,
                    serviceUsed = "FxTwitter API"
                )
            } else null
        }.getOrNull()
    }

    private fun queryTwitterSyndication(originalUrl: String, tweetId: String): ResolvedVideoSource? {
        val ep = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=en&token=4"
        val raw = HighSpeedDownloadEngine.fetchTextFast(ep, referer = "https://platform.twitter.com/", userAgent = DESKTOP_UA)
            ?: return null
        return parseTwitterSyndicationJson(raw, originalUrl)
    }

    fun parseTwitterSyndicationJson(rawJson: String, originalUrl: String): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val text = root.str("text").orEmpty().trim().ifBlank { "X Video" }.take(90)
            val author = root["user"]?.jsonObject?.str("name").orEmpty()
            val details = root["mediaDetails"]?.jsonArray ?: return null
            val items = mutableListOf<DetectedWebVideoItem>()
            details.forEachIndexed { idx, el ->
                val m = el.jsonObject
                val vInfo = m["video_info"]?.jsonObject ?: return@forEachIndexed
                val thumb = m.str("media_url_https").orEmpty()
                val variants = vInfo["variants"]?.jsonArray ?: return@forEachIndexed
                val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
                variants.forEachIndexed { j, vaEl ->
                    val va = vaEl.jsonObject
                    val ct = va.str("content_type").orEmpty()
                    val u = va.str("url").orEmpty().trim()
                    if (!u.startsWith("http") || !ct.contains("mp4")) return@forEachIndexed
                    val bitrate = va.int("bitrate") ?: 0
                    val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(u)
                    val label = if (qLabel == "Calidad original" && bitrate > 0) "${bitrate / 1000} kbps" else qLabel
                    opts.add(
                        (rank * 10000 + bitrate) to VideoQualityOption(
                            id = "tws_${idx}_$j",
                            label = "$label · MP4",
                            qualityLabel = label,
                            resolutionText = resText,
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = u,
                            userAgent = DESKTOP_UA
                        )
                    )
                }
                if (opts.isNotEmpty()) {
                    items.add(
                        DetectedWebVideoItem(
                            id = "tws_vid_$idx",
                            title = if (details.size > 1) "$text (#${idx + 1})" else text,
                            sourcePageUrl = originalUrl,
                            thumbnailUrl = thumb,
                            options = opts.sortedByDescending { it.first }.map { it.second }
                        )
                    )
                }
            }
            if (items.isEmpty()) null
            else ResolvedVideoSource(
                pageUrl = originalUrl,
                title = text,
                author = author,
                platform = "X / Twitter",
                thumbnailUrl = items.first().thumbnailUrl,
                videos = items,
                serviceUsed = "X Syndication API"
            )
        }.getOrNull()
    }

    // =========================================================================
    // FACEBOOK: Multi-UA HTML Script/OG Extractor + Cobalt + OceanSaver
    // =========================================================================

    suspend fun resolveFacebook(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val probe = runCatching { HighSpeedDownloadEngine.probeRemoteResource(url, userAgent = DESKTOP_UA) }.getOrNull()
        val resolvedUrl = probe?.finalUrl?.takeIf { it.startsWith("http") } ?: url

        val tasks = listOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { fetchFacebookDirectHtml(resolvedUrl) } } },
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { fetchFacebookCrawlerMeta(resolvedUrl) } } },
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(resolvedUrl, "Facebook") } } }
        )
        val candidates = tasks.awaitAll().filterNotNull()
        for (c in candidates) {
            if (verifyAnyOptionReachable(c)) return@coroutineScope c
        }
        safeCall { withTimeoutOrNull(15_000L) { resolveViaOceanSaverGeneric(resolvedUrl, "Facebook") } }
            ?: candidates.firstOrNull()
    }

    private fun fetchFacebookDirectHtml(url: String): ResolvedVideoSource? {
        val headers = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none"
        )
        val html = HighSpeedDownloadEngine.fetchTextFast(url, userAgent = DESKTOP_UA, extraHeaders = headers) ?: return null
        return parseFacebookHtml(html, url)
    }

    private fun fetchFacebookCrawlerMeta(url: String): ResolvedVideoSource? {
        val html = HighSpeedDownloadEngine.fetchTextFast(url, userAgent = FB_BOT_UA) ?: return null
        return parseMetaOgVideoHtml(html, url, "Facebook", "Facebook Meta", FB_BOT_UA)
            ?: parseFacebookHtml(html, url)
    }

    fun parseFacebookHtml(html: String, originalUrl: String): ResolvedVideoSource? {
        if (html.length < 100) return null
        val hdMatches = listOf(
            Regex(""""browser_native_hd_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""playable_url_quality_hd"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""hd_src_no_ratelimit"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""hd_src"\s*:\s*"(https?:[^"]+)"""")
        )
        val sdMatches = listOf(
            Regex(""""browser_native_sd_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""playable_url"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""sd_src_no_ratelimit"\s*:\s*"(https?:[^"]+)""""),
            Regex(""""sd_src"\s*:\s*"(https?:[^"]+)"""")
        )

        val opts = mutableListOf<VideoQualityOption>()
        val seen = HashSet<String>()

        hdMatches.forEach { re ->
            re.findAll(html).take(2).forEach { m ->
                val u = unescapeUrl(m.groupValues[1])
                if (u.startsWith("http") && seen.add(u)) {
                    opts.add(
                        VideoQualityOption(
                            id = "fb_hd_${opts.size}",
                            label = "HD · MP4",
                            qualityLabel = "HD",
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = u,
                            referer = "https://www.facebook.com/",
                            userAgent = DESKTOP_UA
                        )
                    )
                }
            }
        }
        sdMatches.forEach { re ->
            re.findAll(html).take(2).forEach { m ->
                val u = unescapeUrl(m.groupValues[1])
                if (u.startsWith("http") && seen.add(u)) {
                    opts.add(
                        VideoQualityOption(
                            id = "fb_sd_${opts.size}",
                            label = "SD · MP4",
                            qualityLabel = "SD",
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = u,
                            referer = "https://www.facebook.com/",
                            userAgent = DESKTOP_UA
                        )
                    )
                }
            }
        }
        if (opts.isEmpty()) return null

        val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: "Facebook Video"
        val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { unescapeUrl(it) }.orEmpty()

        return ResolvedVideoSource(
            pageUrl = originalUrl,
            title = title.take(120),
            platform = "Facebook",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "fb_0",
                    title = title.take(120),
                    sourcePageUrl = originalUrl,
                    thumbnailUrl = thumb,
                    options = opts
                )
            ),
            serviceUsed = "Facebook Extractor"
        )
    }

    // =========================================================================
    // REDDIT: old.reddit.com JSON + rxddit/vxreddit Mirrors + Cobalt
    // =========================================================================

    suspend fun resolveReddit(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val probe = runCatching { HighSpeedDownloadEngine.probeRemoteResource(url, userAgent = REDDIT_API_UA) }.getOrNull()
        val resolvedUrl = (probe?.finalUrl?.takeIf { it.startsWith("http") } ?: url)
            .substringBefore('?')
            .trimEnd('/')

        val tasks = listOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { queryRedditJson(resolvedUrl, url) } } },
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { queryRedditMirrors(resolvedUrl, url) } } },
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(resolvedUrl, "Reddit") } } }
        )
        val candidates = tasks.awaitAll().filterNotNull()
        for (c in candidates) {
            if (verifyAnyOptionReachable(c)) return@coroutineScope c
        }
        candidates.firstOrNull()
    }

    private fun queryRedditJson(resolvedUrl: String, originalUrl: String): ResolvedVideoSource? {
        val oldUrl = resolvedUrl
            .replace("://www.reddit.com", "://old.reddit.com")
            .replace("://reddit.com", "://old.reddit.com")
        val jsonUrl = "$oldUrl.json?raw_json=1"
        val raw = HighSpeedDownloadEngine.fetchTextFast(jsonUrl, userAgent = REDDIT_API_UA) ?: return null
        return parseRedditPostJson(raw, originalUrl)
    }

    fun parseRedditPostJson(rawJson: String, originalUrl: String): ResolvedVideoSource? {
        return runCatching {
            val arr = json.parseToJsonElement(rawJson).jsonArray
            val postData = arr.firstOrNull()?.jsonObject
                ?.get("data")?.jsonObject
                ?.get("children")?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("data")?.jsonObject
                ?: return null

            val title = postData.str("title").orEmpty().trim().ifBlank { "Reddit Video" }
            val author = postData.str("author").orEmpty().trim()
            val thumb = postData.str("thumbnail")?.takeIf { it.startsWith("http") }.orEmpty()
            val mediaObj = postData["secure_media"]?.jsonObject
                ?: postData["media"]?.jsonObject
                ?: postData["crosspost_parent_list"]?.jsonArray?.firstOrNull()?.jsonObject?.get("secure_media")?.jsonObject
            val redditVid = mediaObj?.get("reddit_video")?.jsonObject ?: return null

            val fallbackUrl = redditVid.str("fallback_url").orEmpty().trim()
            val hlsUrl = redditVid.str("hls_url").orEmpty().trim()
            val height = redditVid.int("height") ?: 0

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
                        userAgent = WEB_UA,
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
                        downloadUrl = fallbackUrl,
                        userAgent = WEB_UA
                    )
                )
            }
            if (options.isEmpty()) null
            else ResolvedVideoSource(
                pageUrl = originalUrl,
                title = title,
                author = author,
                platform = "Reddit",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "reddit_0",
                        title = title,
                        sourcePageUrl = originalUrl,
                        thumbnailUrl = thumb,
                        options = options
                    )
                ),
                serviceUsed = "Reddit Media"
            )
        }.getOrNull()
    }

    private fun queryRedditMirrors(resolvedUrl: String, originalUrl: String): ResolvedVideoSource? {
        val mirrors = listOf(
            resolvedUrl.replace("://www.reddit.com", "://rxddit.com").replace("://reddit.com", "://rxddit.com") to "Rxddit",
            resolvedUrl.replace("://www.reddit.com", "://vxreddit.com").replace("://reddit.com", "://vxreddit.com") to "VxReddit"
        )
        for ((mUrl, label) in mirrors) {
            if (mUrl == resolvedUrl) continue
            val html = HighSpeedDownloadEngine.fetchTextFast(mUrl, userAgent = BOT_UA) ?: continue
            parseMetaOgVideoHtml(html, originalUrl, "Reddit", label, BOT_UA)?.let { return it }
        }
        return null
    }

    // =========================================================================
    // VIMEO & DAILYMOTION: Direct Player Config APIs
    // =========================================================================

    suspend fun resolveVimeo(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val idMatch = Regex("""vimeo\.com/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\d+)""").find(url)
        val vidId = idMatch?.groupValues?.getOrNull(1)
        val tasks = mutableListOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(url, "Vimeo") } } }
        )
        if (!vidId.isNullOrBlank()) {
            tasks += async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { queryVimeoConfig(vidId, url) } } }
        }
        val candidates = tasks.awaitAll().filterNotNull()
        candidates.firstOrNull { verifyAnyOptionReachable(it) } ?: candidates.firstOrNull()
    }

    private fun queryVimeoConfig(videoId: String, originalUrl: String): ResolvedVideoSource? {
        val raw = HighSpeedDownloadEngine.fetchTextFast(
            urlStr = "https://player.vimeo.com/video/$videoId/config",
            referer = "https://vimeo.com/",
            userAgent = DESKTOP_UA
        ) ?: return null
        return parseVimeoConfigJson(raw, originalUrl)
    }

    fun parseVimeoConfigJson(rawJson: String, originalUrl: String): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val videoObj = root["video"]?.jsonObject
            val title = videoObj?.str("title")?.takeIf { it.isNotBlank() } ?: "Vimeo Video"
            val thumb = videoObj?.get("thumbs")?.jsonObject?.str("base").orEmpty()
            val filesObj = root["request"]?.jsonObject?.get("files")?.jsonObject ?: return null

            val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
            filesObj["progressive"]?.jsonArray?.forEachIndexed { idx, el ->
                val p = el.jsonObject
                val u = p.str("url").orEmpty().trim()
                if (!u.startsWith("http")) return@forEachIndexed
                val qLabel = p.str("quality").orEmpty().ifBlank { "HD" }
                val h = p.int("height") ?: 0
                val w = p.int("width") ?: 0
                opts.add(
                    h to VideoQualityOption(
                        id = "vm_p_$idx",
                        label = "$qLabel · MP4",
                        qualityLabel = qLabel,
                        resolutionText = if (w > 0 && h > 0) "${w}x${h}" else "",
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = u,
                        referer = "https://player.vimeo.com/",
                        userAgent = DESKTOP_UA
                    )
                )
            }
            if (opts.isEmpty()) {
                val hlsCdn = filesObj["hls"]?.jsonObject?.get("cdns")?.jsonObject
                hlsCdn?.values?.firstOrNull()?.jsonObject?.str("url")?.let { hlsUrl ->
                    if (hlsUrl.startsWith("http")) {
                        opts.add(
                            720 to VideoQualityOption(
                                id = "vm_hls",
                                label = "HLS · MP4",
                                qualityLabel = "HLS",
                                ext = "mp4",
                                mimeType = "application/x-mpegURL",
                                downloadUrl = hlsUrl,
                                isHls = true
                            )
                        )
                    }
                }
            }
            if (opts.isEmpty()) null
            else ResolvedVideoSource(
                pageUrl = originalUrl,
                title = title,
                platform = "Vimeo",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "vm_0",
                        title = title,
                        sourcePageUrl = originalUrl,
                        thumbnailUrl = thumb,
                        options = opts.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Vimeo Player API"
            )
        }.getOrNull()
    }

    suspend fun resolveDailymotion(
        url: String,
        cobaltResolver: suspend (String, String) -> ResolvedVideoSource?
    ): ResolvedVideoSource? = coroutineScope {
        val vidId = Regex("""(?:dailymotion\.com/video/|dai\.ly/)([A-Za-z0-9]+)""").find(url)?.groupValues?.getOrNull(1)
        val tasks = mutableListOf(
            async(Dispatchers.IO) { safeCall { withTimeoutOrNull(8_000L) { cobaltResolver(url, "Dailymotion") } } }
        )
        if (!vidId.isNullOrBlank()) {
            tasks += async(Dispatchers.IO) {
                safeCall {
                    withTimeoutOrNull(8_000L) {
                        val raw = HighSpeedDownloadEngine.fetchTextFast(
                            "https://www.dailymotion.com/player/metadata/video/$vidId",
                            referer = "https://www.dailymotion.com/",
                            userAgent = DESKTOP_UA
                        ) ?: return@withTimeoutOrNull null
                        parseDailymotionMetaJson(raw, url)
                    }
                }
            }
        }
        val candidates = tasks.awaitAll().filterNotNull()
        candidates.firstOrNull { verifyAnyOptionReachable(it) } ?: candidates.firstOrNull()
    }

    fun parseDailymotionMetaJson(rawJson: String, originalUrl: String): ResolvedVideoSource? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val title = root.str("title").orEmpty().ifBlank { "Dailymotion Video" }
            val thumb = root["posters"]?.jsonObject?.values?.lastOrNull()?.let { it as? JsonPrimitive }?.contentOrNull.orEmpty()
            val qualities = root["qualities"]?.jsonObject ?: return null
            val opts = mutableListOf<Pair<Int, VideoQualityOption>>()
            qualities.forEach { (qKey, el) ->
                val arr = el as? JsonArray ?: return@forEach
                arr.forEachIndexed { idx, sEl ->
                    val sObj = sEl.jsonObject
                    val type = sObj.str("type").orEmpty()
                    val u = sObj.str("url").orEmpty().trim()
                    if (!u.startsWith("http")) return@forEachIndexed
                    val isHls = type.contains("mpegURL", ignoreCase = true) || u.contains(".m3u8")
                    val isMp4 = type.contains("mp4", ignoreCase = true) || u.contains(".mp4")
                    if (!isHls && !isMp4) return@forEachIndexed
                    val rank = qKey.toIntOrNull() ?: if (qKey == "auto") 900 else 360
                    val qLabel = if (qKey == "auto") "HLS Auto" else "${qKey}p"
                    opts.add(
                        rank to VideoQualityOption(
                            id = "dm_${qKey}_$idx",
                            label = "$qLabel · ${if (isHls) "HLS" else "MP4"}",
                            qualityLabel = qLabel,
                            ext = "mp4",
                            mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                            downloadUrl = u,
                            isHls = isHls
                        )
                    )
                }
            }
            if (opts.isEmpty()) null
            else ResolvedVideoSource(
                pageUrl = originalUrl,
                title = title,
                platform = "Dailymotion",
                thumbnailUrl = thumb,
                videos = listOf(
                    DetectedWebVideoItem(
                        id = "dm_0",
                        title = title,
                        sourcePageUrl = originalUrl,
                        thumbnailUrl = thumb,
                        options = opts.sortedByDescending { it.first }.map { it.second }
                    )
                ),
                serviceUsed = "Dailymotion Player API"
            )
        }.getOrNull()
    }

    // =========================================================================
    // UNIVERSAL CLOUD DOWNLOADER (OceanSaver / Loader.to for multi-platform)
    // =========================================================================

    suspend fun resolveViaOceanSaverGeneric(
        targetUrl: String,
        platform: String
    ): ResolvedVideoSource? = coroutineScope {
        val encoded = URLEncoder.encode(targetUrl, "UTF-8")
        val formats = listOf("1080" to "1080p HD", "720" to "720p HD", "mp4" to "MP4 Original")
        for (host in OCEANSAVER_HOSTS) {
            val items = formats.map { (fmt, label) ->
                async(Dispatchers.IO) {
                    val startRaw = HighSpeedDownloadEngine.fetchTextFast(
                        "$host/ajax/download.php?copyright=0&format=$fmt&url=$encoded",
                        referer = host,
                        userAgent = DESKTOP_UA
                    ) ?: return@async null
                    val startParsed = YouTubeOnlineResolvers.parseOceanSaverStartJson(startRaw) ?: return@async null
                    val (jobId, metaTitle, metaThumb) = startParsed
                    var dlUrl: String? = null
                    for (attempt in 0 until 9) {
                        val progRaw = HighSpeedDownloadEngine.fetchTextFast(
                            "$host/ajax/progress.php?id=${URLEncoder.encode(jobId, "UTF-8")}",
                            referer = host,
                            userAgent = DESKTOP_UA
                        )
                        val prog = progRaw?.let { YouTubeOnlineResolvers.parseOceanSaverProgressJson(it) }
                        if (prog != null && prog.first.startsWith("http")) {
                            dlUrl = prog.first
                            break
                        }
                        if (prog?.second == true) break
                        delay(1_100L)
                    }
                    val finalUrl = dlUrl ?: return@async null
                    Triple(
                        metaTitle,
                        metaThumb,
                        VideoQualityOption(
                            id = "osg_$fmt",
                            label = "$label · MP4",
                            qualityLabel = label,
                            ext = "mp4",
                            mimeType = "video/mp4",
                            downloadUrl = finalUrl,
                            referer = host,
                            userAgent = DESKTOP_UA
                        )
                    )
                }
            }.awaitAll().filterNotNull()

            if (items.isNotEmpty()) {
                val title = items.firstNotNullOfOrNull { it.first.takeIf(String::isNotBlank) } ?: "$platform Video"
                val thumb = items.firstNotNullOfOrNull { it.second.takeIf(String::isNotBlank) }.orEmpty()
                return@coroutineScope ResolvedVideoSource(
                    pageUrl = targetUrl,
                    title = title,
                    platform = platform,
                    thumbnailUrl = thumb,
                    videos = listOf(
                        DetectedWebVideoItem(
                            id = "osg_0",
                            title = title,
                            sourcePageUrl = targetUrl,
                            thumbnailUrl = thumb,
                            options = items.map { it.third }
                        )
                    ),
                    serviceUsed = "Cloud Downloader"
                )
            }
        }
        null
    }

    // =========================================================================
    // SHARED HTML / STREAM VERIFICATION HELPERS
    // =========================================================================

    fun parseMetaOgVideoHtml(
        html: String,
        originalUrl: String,
        platform: String,
        serviceUsed: String,
        userAgent: String
    ): ResolvedVideoSource? {
        if (html.length < 80) return null
        val patterns = listOf(
            Regex("""<meta[^>]+(?:property|name)=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']og:video(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name=["']twitter:player:stream["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<video[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<source[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        )
        val urls = linkedSetOf<String>()
        patterns.forEach { re ->
            re.findAll(html).take(8).forEach { m ->
                val raw = unescapeUrl(m.groupValues[1])
                if (raw.startsWith("http") && !raw.endsWith(".html")) {
                    urls.add(raw)
                }
            }
        }
        if (urls.isEmpty()) return null

        val title = Regex("""<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: "$platform Video"
        val thumb = Regex("""<meta[^>]+(?:property|name)=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { unescapeUrl(it) }.orEmpty()

        val opts = urls.mapIndexed { idx, vUrl ->
            val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(vUrl)
            val (ext, mime) = WebPageVideoScanner.inferExtAndMime(vUrl)
            val isHls = vUrl.contains(".m3u8", ignoreCase = true)
            rank to VideoQualityOption(
                id = "og_opt_$idx",
                label = "$qLabel · ${if (isHls) "HLS" else ext.uppercase(Locale.ROOT)}",
                qualityLabel = qLabel,
                resolutionText = resText,
                ext = ext,
                mimeType = mime,
                downloadUrl = vUrl,
                referer = originalUrl,
                userAgent = userAgent,
                isHls = isHls
            )
        }.sortedByDescending { it.first }.map { it.second }

        return ResolvedVideoSource(
            pageUrl = originalUrl,
            title = title.take(120),
            platform = platform,
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "og_0",
                    title = title.take(120),
                    sourcePageUrl = originalUrl,
                    thumbnailUrl = thumb,
                    options = opts
                )
            ),
            serviceUsed = serviceUsed
        )
    }

    private fun verifyAnyOptionReachable(source: ResolvedVideoSource): Boolean {
        val firstOpt = source.videos.firstOrNull()?.options?.firstOrNull() ?: return false
        if (source.serviceUsed.contains("Cobalt", ignoreCase = true) ||
            firstOpt.downloadUrl.contains("/tunnel")
        ) {
            return true
        }
        return runCatching {
            var curUrl = firstOpt.downloadUrl
            val ua = firstOpt.userAgent.ifBlank { WEB_UA }
            var hop = 0
            while (hop < 5) {
                hop++
                val conn = (URL(curUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    requestMethod = if (firstOpt.isHls) "GET" else "HEAD"
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Accept", "*/*")
                    if (firstOpt.referer.isNotBlank()) setRequestProperty("Referer", firstOpt.referer)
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
                    conn.disconnect()
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun unescapeUrl(raw: String): String = raw
        .replace("\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\/", "/")
        .replace("&amp;", "&")
        .trim()

    private suspend inline fun <T> safeCall(crossinline block: suspend () -> T?): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
}
