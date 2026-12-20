package com.example.data.web

import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.WebSeriesCrawlDraft
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

enum class KuroNovelPlatform(val displayName: String) {
    WEBNOVEL("WebNovel"),
    AO3("AO3"),
    WATTPAD("Wattpad"),
    ROYALROAD("RoyalRoad"),
    SCRIBBLEHUB("ScribbleHub"),
    FANFICTION("FanFiction"),
    FICTIONPRESS("FictionPress"),
    NOVEL_AGGREGATOR("NovelSite"),
    LIGHTNOVELPUB("LightNovelPub"),
    WUXIAWORLD("WuxiaWorld"),
    SYOSETU("Syosetu"),
    KAKUYOMU("Kakuyomu"),
    INKITT("Inkitt"),
    GUTENBERG("Project Gutenberg"),
    STANDARD_EBOOKS("Standard Ebooks"),
    RANOBES("Ranobes"),
    NOVELUPDATES("NovelUpdates"),
    READLIGHTNOVEL("ReadLightNovel"),
    GENERIC("Web")
}

internal data class PaginatedNovelIndex(
    val draft: WebSeriesCrawlDraft,
    val nextTocPageUrl: String? = null,
    val ajaxChaptersUrl: String? = null,
    val ajaxPostBody: String? = null,
    val parentBookUrl: String? = null,
    val catalogSubUrl: String? = null
)

/**
 * Pure Kotlin parser & readability engine created from scratch for Kuro Library.
 * Zero dependency on third-party converter websites or Android framework stubs so
 * every platform parser is fast, deterministic, and unit-testable on JVM.
 */
object KuroNovelParsers {

    internal val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to "\u00A0",
        "ndash" to "–",
        "mdash" to "—",
        "hellip" to "…",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "laquo" to "«",
        "raquo" to "»",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "bull" to "•",
        "middot" to "·",
        "iexcl" to "¡",
        "iquest" to "¿",
        "aacute" to "á",
        "eacute" to "é",
        "iacute" to "í",
        "oacute" to "ó",
        "uacute" to "ú",
        "ntilde" to "ñ",
        "uuml" to "ü",
        "Aacute" to "Á",
        "Eacute" to "É",
        "Iacute" to "Í",
        "Oacute" to "Ó",
        "Uacute" to "Ú",
        "Ntilde" to "Ñ",
        "Uuml" to "Ü"
    )

    fun decodeEntities(raw: String): String {
        if (raw.isEmpty() || !raw.contains('&')) return raw
        return Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""").replace(raw) { m ->
            val token = m.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val cp = token.substring(2).toIntOrNull(16)
                    if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
                }
                token.startsWith("#") -> {
                    val cp = token.substring(1).toIntOrNull()
                    if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
                }
                else -> NAMED_ENTITIES[token] ?: m.value
            }
        }
    }

    fun normalizeInputUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val firstHttp = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(trimmed)?.value
        val candidate = (firstHttp ?: if (trimmed.contains('.') && !trimmed.contains(' ')) "https://$trimmed" else trimmed)
            .trimEnd('.', ',', ';', ')', ']', '>')
            .substringBefore('#')
        return upgradeMobileHost(candidate)
    }

    private fun upgradeMobileHost(url: String): String = runCatching {
        val u = URI(url)
        val h = u.host?.lowercase(Locale.ROOT).orEmpty()
        val mappedHost = when (h) {
            "m.fanfiction.net" -> "www.fanfiction.net"
            "m.fictionpress.com" -> "www.fictionpress.com"
            "m.wattpad.com" -> "www.wattpad.com"
            "m.webnovel.com" -> "www.webnovel.com"
            else -> h
        }
        if (mappedHost == h || h.isBlank()) url else url.replaceFirst(h, mappedHost, ignoreCase = true)
    }.getOrDefault(url)

    fun isShortenerHost(url: String): Boolean {
        val host = extractHost(url)
        return host == "w.tt" || host == "my.w.tt" || host == "bit.ly" || host == "t.co" ||
            host == "tinyurl.com" || host == "is.gd" || host == "ow.ly" || host == "goo.gl"
    }

    fun extractHost(url: String): String =
        runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")

    fun extractOrigin(url: String): String = runCatching {
        val u = URL(url)
        "${u.protocol}://${u.authority}"
    }.getOrDefault("")

    fun resolveAbsUrl(baseUrl: String, href: String): String? {
        val t = decodeEntities(href.trim())
        if (t.isBlank() || t.startsWith("javascript:", true) || t.startsWith("#") ||
            t.startsWith("mailto:", true) || t.startsWith("tel:", true)
        ) return null
        return runCatching {
            val resolved = if (t.startsWith("//")) {
                val scheme = if (baseUrl.startsWith("http://", true)) "http:" else "https:"
                "$scheme$t"
            } else {
                URL(URL(baseUrl), t).toString()
            }
            resolved.substringBefore('#')
        }.getOrNull()
    }

    fun detectPlatform(url: String): KuroNovelPlatform {
        val host = extractHost(url)
        return when {
            host.contains("webnovel.com") -> KuroNovelPlatform.WEBNOVEL
            host.contains("archiveofourown.org") || host.contains("archive.transformativeworks.org") ||
                host == "ao3.org" || host.endsWith(".ao3.org") -> KuroNovelPlatform.AO3
            host.contains("wattpad.com") || host == "w.tt" || host == "my.w.tt" -> KuroNovelPlatform.WATTPAD
            host.contains("royalroad.com") -> KuroNovelPlatform.ROYALROAD
            host.contains("scribblehub.com") -> KuroNovelPlatform.SCRIBBLEHUB
            host.contains("fanfiction.net") -> KuroNovelPlatform.FANFICTION
            host.contains("fictionpress.com") -> KuroNovelPlatform.FICTIONPRESS
            host.contains("lightnovelpub") || host.contains("lightnovelworld") || host.contains("novelpub") -> KuroNovelPlatform.LIGHTNOVELPUB
            host.contains("wuxiaworld.com") -> KuroNovelPlatform.WUXIAWORLD
            host.contains("syosetu.com") -> KuroNovelPlatform.SYOSETU
            host.contains("kakuyomu.jp") -> KuroNovelPlatform.KAKUYOMU
            host.contains("inkitt.com") -> KuroNovelPlatform.INKITT
            host.contains("gutenberg.org") -> KuroNovelPlatform.GUTENBERG
            host.contains("standardebooks.org") -> KuroNovelPlatform.STANDARD_EBOOKS
            host.contains("ranobes.") -> KuroNovelPlatform.RANOBES
            host.contains("novelupdates.com") -> KuroNovelPlatform.NOVELUPDATES
            host.contains("readlightnovel.") -> KuroNovelPlatform.READLIGHTNOVEL
            host.contains("novelfull") || host.contains("novelbin") || host.contains("readnovelfull") ||
                host.contains("allnovelfull") || host.contains("boxnovel") || host.contains("freewebnovel") ||
                host.contains("libread") || host.contains("novelfire") -> KuroNovelPlatform.NOVEL_AGGREGATOR
            else -> KuroNovelPlatform.GENERIC
        }
    }

    fun extractAo3WorkId(url: String): String? =
        Regex("""(?:archiveofourown\.org|archive\.transformativeworks\.org|ao3\.org)/works/(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun extractWebNovelBookId(url: String): String? =
        Regex("""webnovel\.com/(?:[^/]+/)?book/(?:[^/?#]+_)?(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun extractWebNovelBookSlug(url: String): String? {
        val bookId = extractWebNovelBookId(url) ?: return null
        return Regex("""webnovel\.com/(?:[^/]+/)?book/([^/?#]+)_$bookId""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    fun extractWebNovelChapterId(url: String): String? =
        Regex("""webnovel\.com/(?:[^/]+/)?book/(?:[^/?#]+_)?\d+/(?:[^/?#]+_)?(\d+)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    fun isWebNovelChapterUrlForBook(url: String, bookId: String): Boolean {
        if (bookId.isBlank()) return false
        return Regex(
            """webnovel\.com/(?:[^/]+/)?book/(?:[^/?#]+_)?${Regex.escape(bookId)}/(?:[^/?#]+_)?\d+(?:[/?#]|$)""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(url)
    }

    fun extractWattpadStoryId(url: String): String? =
        Regex("""wattpad\.com/story/(\d+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)

    fun extractWattpadPartId(url: String): String? =
        Regex("""wattpad\.com/(?:story/\d+/part/)?(\d{5,})(?:[-/?#]|$)""", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)

    /**
     * Resolves a chapter/reading URL back to its parent book/TOC URL whenever possible
     * so pasting *any* chapter link automatically downloads the full book.
     */
    fun inferParentBookUrl(url: String): String? {
        val clean = normalizeInputUrl(url)
        return when (detectPlatform(clean)) {
            KuroNovelPlatform.WEBNOVEL -> {
                val bookId = extractWebNovelBookId(clean) ?: return null
                "https://www.webnovel.com/book/$bookId"
            }
            KuroNovelPlatform.AO3 -> {
                val workId = extractAo3WorkId(clean) ?: return null
                val host = extractHost(clean).ifBlank { "archiveofourown.org" }
                "https://$host/works/$workId?view_adult=true"
            }
            KuroNovelPlatform.ROYALROAD -> {
                val m = Regex("""(https?://[^/]+/fiction/\d+(?:/[^/?#]+)?)/chapter/\d+""", RegexOption.IGNORE_CASE).find(clean)
                m?.groupValues?.getOrNull(1)
            }
            KuroNovelPlatform.SCRIBBLEHUB -> {
                val m = Regex("""scribblehub\.com/read/(\d+)-([^/]+)/chapter/\d+""", RegexOption.IGNORE_CASE).find(clean)
                    ?: return null
                "https://www.scribblehub.com/series/${m.groupValues[1]}/${m.groupValues[2]}/"
            }
            KuroNovelPlatform.FANFICTION -> {
                val m = Regex("""fanfiction\.net/s/(\d+)(?:/\d+(?:/([^/?#]+))?)?""", RegexOption.IGNORE_CASE).find(clean)
                    ?: return null
                val slug = m.groupValues[2].takeIf { it.isNotBlank() }?.let { "/$it" }.orEmpty()
                "https://www.fanfiction.net/s/${m.groupValues[1]}/1$slug"
            }
            KuroNovelPlatform.FICTIONPRESS -> {
                val m = Regex("""fictionpress\.com/s/(\d+)(?:/\d+(?:/([^/?#]+))?)?""", RegexOption.IGNORE_CASE).find(clean)
                    ?: return null
                val slug = m.groupValues[2].takeIf { it.isNotBlank() }?.let { "/$it" }.orEmpty()
                "https://www.fictionpress.com/s/${m.groupValues[1]}/1$slug"
            }
            KuroNovelPlatform.SYOSETU -> {
                val m = Regex("""(https?://[^/]+/n\d+[a-z]+)/\d+/?$""", RegexOption.IGNORE_CASE).find(clean)
                m?.groupValues?.getOrNull(1)?.let { "$it/" }
            }
            KuroNovelPlatform.KAKUYOMU -> {
                val m = Regex("""(https?://kakuyomu\.jp/works/\d+)/episodes/\d+""", RegexOption.IGNORE_CASE).find(clean)
                m?.groupValues?.getOrNull(1)
            }
            else -> null
        }
    }

    fun findEmbeddedEpubUrl(html: String, baseUrl: String): String? {
        val platform = detectPlatform(baseUrl)
        val anchorRe = Regex("""<a\b[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val candidates = mutableListOf<Pair<Int, String>>()
        for (m in anchorRe.findAll(html)) {
            val href = resolveAbsUrl(baseUrl, m.groupValues[1]) ?: continue
            val lowerHref = href.lowercase(Locale.ROOT)
            val label = stripHtmlText(m.groupValues[2]).lowercase(Locale.ROOT)
            val score = when {
                lowerHref.endsWith(".epub") -> 100
                lowerHref.contains(".epub3.images") -> 98
                lowerHref.contains(".epub.images") -> 95
                lowerHref.contains(".epub.noimages") -> 88
                lowerHref.contains(".epub?") || lowerHref.contains("/epub") -> 85
                platform == KuroNovelPlatform.STANDARD_EBOOKS && lowerHref.contains("/downloads/") && lowerHref.contains("epub") -> 96
                label.contains("epub") && (label.contains("download") || label.contains("descargar") || label.contains("compatible")) -> 75
                else -> 0
            }
            if (score > 0) candidates.add(score to href)
        }
        return candidates.maxByOrNull { it.first }?.second
    }

    // =========================================================================
    // WEBNOVEL PARSERS (__NEXT_DATA__, PCM API JSON, Catalog & Chapter HTML)
    // =========================================================================

    internal fun extractNextDataJsonString(html: String): String? {
        val m = Regex("""<script\b[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html) ?: return null
        return m.groupValues[1].trim().takeIf { it.startsWith("{") }
    }

    fun parseWebNovelPcmChapterListJson(
        rawJson: String,
        bookId: String,
        bookSlug: String = "",
        fallbackTitle: String = "WebNovel $bookId",
        fallbackAuthor: String = "WebNovel",
        fallbackSummary: String = "",
        fallbackCoverUrl: String = ""
    ): WebSeriesCrawlDraft? {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: root
        val bookInfo = data["bookInfo"] as? JsonObject
        val title = bookInfo?.str("bookName").orEmpty().ifBlank { fallbackTitle }
        val author = bookInfo?.str("authorName").orEmpty().ifBlank { fallbackAuthor }
        val summary = bookInfo?.str("description").orEmpty().ifBlank { fallbackSummary }
        val cover = fallbackCoverUrl.ifBlank {
            "https://img.webnovel.com/bookcover/$bookId/600/600.jpg"
        }

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()

        fun addFromChapterArray(arr: JsonArray?) {
            if (arr == null) return
            for (el in arr) {
                val ch = el as? JsonObject ?: continue
                val chId = ch.str("chapterId").ifBlank { ch.str("id") }.ifBlank { continue }
                val chName = decodeEntities(ch.str("chapterName").ifBlank { ch.str("name") }).trim()
                val chIdx = ch.intVal("chapterIndex") ?: ch.intVal("index") ?: (chapters.size + 1)
                val chapterLevel = ch.intVal("chapterLevel") ?: 0
                val isAuth = ch.intVal("isAuth")
                val vipStatus = ch.intVal("vipStatus") ?: 0
                val isLocked = (chapterLevel > 0 || vipStatus > 0) && isAuth != 1
                val slugPart = if (bookSlug.isNotBlank()) "${bookSlug}_$bookId" else bookId
                val chUrl = "https://www.webnovel.com/book/$slugPart/$chId"
                val canon = WebSeriesCrawler.normalizeChapterUrl(chUrl)
                if (seen.add(canon)) {
                    val ord = chapters.size + 1
                    val label = if (chName.isNotBlank()) chName else "Chapter $chIdx"
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = label.take(120),
                            url = chUrl,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            isLocked = isLocked,
                            lockReason = if (isLocked) "Capítulo VIP / de pago en WebNovel" else "",
                            selected = !isLocked,
                            status = if (isLocked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }

        val catalogNested = data["catalog"] as? JsonObject
        val volumeItems = (data["volumeItems"] as? JsonArray) ?: (catalogNested?.get("volumeItems") as? JsonArray)
        if (volumeItems != null) {
            for (vEl in volumeItems) {
                val volObj = vEl as? JsonObject ?: continue
                addFromChapterArray(volObj["chapterItems"] as? JsonArray)
            }
        }
        if (chapters.isEmpty()) {
            val directItems = (data["chapterItems"] as? JsonArray) ?: (catalogNested?.get("chapterItems") as? JsonArray)
            addFromChapterArray(directItems)
        }
        if (chapters.isEmpty()) return null

        val slugPath = if (bookSlug.isNotBlank()) "${bookSlug}_$bookId" else bookId
        return WebSeriesCrawlDraft(
            sourceUrl = "https://www.webnovel.com/book/$slugPath",
            siteName = "WebNovel",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary.take(400),
            coverUrl = cover,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    fun parseWebNovelBookHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val bookId = extractWebNovelBookId(baseUrl) ?: return null
        val slugMatch = Regex("""webnovel\.com/(?:[^/]+/)?book/([^/?#]+)_$bookId""", RegexOption.IGNORE_CASE).find(baseUrl)
        val bookSlug = slugMatch?.groupValues?.getOrNull(1).orEmpty()

        // 1. Try __NEXT_DATA__ embedded JSON (supports nested catalog / bookDetail / initialState)
        extractNextDataJsonString(html)?.let { nextJson ->
            val root = runCatching { jsonParser.parseToJsonElement(nextJson) as? JsonObject }.getOrNull()
            val pageProps = (root?.get("props") as? JsonObject)?.get("pageProps") as? JsonObject
            val bookInfo = (pageProps?.get("bookInfo") as? JsonObject)
                ?: (pageProps?.get("detail") as? JsonObject)?.get("bookInfo") as? JsonObject
                ?: (pageProps?.get("bookDetail") as? JsonObject)?.get("bookInfo") as? JsonObject
                ?: findJsonObjectByKey(pageProps, "bookInfo")
            val catalogObj = (pageProps?.get("catalog") as? JsonObject)
                ?: findJsonObjectByKey(pageProps, "volumeItems")
                ?: findJsonObjectByKey(pageProps, "chapterItems")
                ?: pageProps
            val title = decodeEntities(bookInfo?.str("bookName").orEmpty())
                .ifBlank { extractMetaContent(html, "og:title") }
                .ifBlank { "WebNovel $bookId" }
            val author = decodeEntities(bookInfo?.str("authorName").orEmpty()).ifBlank { "WebNovel" }
            val summary = decodeEntities(bookInfo?.str("description").orEmpty())
                .ifBlank { extractMetaContent(html, "og:description") }
            val cover = extractMetaContent(html, "og:image")
                .ifBlank { "https://img.webnovel.com/bookcover/$bookId/600/600.jpg" }

            if (catalogObj != null) {
                val parsed = parseWebNovelPcmChapterListJson(
                    rawJson = catalogObj.toString(),
                    bookId = bookId,
                    bookSlug = bookSlug,
                    fallbackTitle = title,
                    fallbackAuthor = author,
                    fallbackSummary = summary,
                    fallbackCoverUrl = cover
                )
                if (parsed != null && parsed.chapters.isNotEmpty()) return parsed
            }
        }

        // 1b. Scan inline hydration scripts (window.g_data / __INITIAL_STATE__ / catalog JSON)
        val inlineJsonCandidate = extractBalancedJsonObjectAroundKey(html, "volumeItems")
            ?: extractBalancedJsonObjectAroundKey(html, "chapterItems")
        if (!inlineJsonCandidate.isNullOrBlank()) {
            val parsedInline = parseWebNovelPcmChapterListJson(
                rawJson = inlineJsonCandidate,
                bookId = bookId,
                bookSlug = bookSlug
            )
            if (parsedInline != null && parsedInline.chapters.isNotEmpty()) return parsedInline
        }

        // 2. Parse HTML catalog DOM strictly scoped to THIS bookId + numeric chapterId
        val title = extractRegexText(html, """<h1[^>]*>(.*?)</h1>""")
            .ifBlank { extractMetaContent(html, "og:title") }
            .substringBefore(" - ")
            .trim()
            .ifBlank { "WebNovel $bookId" }
        val author = extractRegexText(html, """<a[^>]+href=["'][^"']*/profile/\d+[^"']*["'][^>]*>(.*?)</a>""")
            .ifBlank { "WebNovel" }
        val summary = extractMetaContent(html, "og:description").take(400)
        val cover = extractMetaContent(html, "og:image")
            .ifBlank { "https://img.webnovel.com/bookcover/$bookId/600/600.jpg" }

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        val anchorRe = Regex(
            """<a\b([^>]*)href=["']([^"']*/book/(?:[^/"'?#]+_)?${Regex.escape(bookId)}/(?:[^/"'?#]+_)?\d+(?:[/?#][^"']*)?)["']([^>]*)>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (m in anchorRe.findAll(html)) {
            val href = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: continue
            if (!isWebNovelChapterUrlForBook(href, bookId)) continue
            val canon = WebSeriesCrawler.normalizeChapterUrl(href)
            if (canon.isBlank() || !seen.add(canon)) continue
            val attrs = "${m.groupValues[1]} ${m.groupValues[3]} ${m.groupValues[4]}"
            val locked = Regex("""(g_lock|_lock|icon-lock|chapter-lock|vip|coin)""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val label = stripHtmlText(m.groupValues[4]).ifBlank { "Capítulo ${chapters.size + 1}" }.take(120)
            val ord = chapters.size + 1
            chapters.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = ord,
                    title = label,
                    url = href,
                    canonicalUrl = canon,
                    discoveryOrder = ord,
                    isLocked = locked,
                    lockReason = if (locked) "Capítulo VIP / de pago en WebNovel" else "",
                    selected = !locked,
                    status = if (locked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                )
            )
        }
        if (chapters.isEmpty()) return null
        val slugPath = if (bookSlug.isNotBlank()) "${bookSlug}_$bookId" else bookId
        return WebSeriesCrawlDraft(
            sourceUrl = "https://www.webnovel.com/book/$slugPath",
            siteName = "WebNovel",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary.take(400),
            coverUrl = cover,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    fun parseWebNovelChapterHtmlOrNextData(
        html: String,
        chapterIndex: Int,
        fallbackTitle: String,
        baseUrl: String
    ): WebSeriesCrawler.CrawledChapterNovelResult? {
        // 1. Try __NEXT_DATA__ structured chapter contents
        extractNextDataJsonString(html)?.let { nextJson ->
            val root = runCatching { jsonParser.parseToJsonElement(nextJson) as? JsonObject }.getOrNull()
            val pageProps = (root?.get("props") as? JsonObject)?.get("pageProps") as? JsonObject
            val chapterInfo = pageProps?.get("chapterInfo") as? JsonObject
                ?: (pageProps?.get("detail") as? JsonObject)?.get("chapterInfo") as? JsonObject
            if (chapterInfo != null) {
                val vipStatus = chapterInfo.intVal("vipStatus") ?: 0
                val isAuth = chapterInfo.intVal("isAuth")
                val chapterLevel = chapterInfo.intVal("chapterLevel") ?: 0
                val contents = chapterInfo["contents"] as? JsonArray
                if ((vipStatus > 0 || chapterLevel > 0) && isAuth != 1 && (contents == null || contents.isEmpty())) {
                    return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP bloqueado en WebNovel.")
                }
                if (contents != null && contents.isNotEmpty()) {
                    val chTitle = decodeEntities(chapterInfo.str("chapterName")).ifBlank { fallbackTitle }
                    val paras = buildList {
                        for (item in contents) {
                            val obj = item as? JsonObject ?: continue
                            val p = decodeEntities(obj.str("content"))
                                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                                .replace(Regex("""<[^>]+>"""), "")
                                .trim()
                            if (p.isNotBlank()) add(p)
                        }
                    }
                    val totalWords = paras.sumOf { it.split(Regex("""\s+""")).count { w -> w.isNotBlank() } }
                    if (totalWords >= 8) {
                        val htmlBody = paras.joinToString("\n") { "<p>${escapeXmlHtml(it)}</p>" }
                        return WebSeriesCrawler.CrawledChapterNovelResult(
                            chapter = ExtractedNovelChapter(
                                id = "wn_${chapterIndex}_${System.currentTimeMillis()}",
                                chapterNumber = chapterIndex,
                                title = chTitle.ifBlank { "Capítulo $chapterIndex" },
                                htmlBody = htmlBody,
                                plainPreview = paras.joinToString("\n\n").take(260),
                                wordCount = totalWords,
                                selected = true
                            )
                        )
                    }
                }
            }
        }

        // 2. HTML DOM containers (.cha-words / .cha-content / .j_chapterContent)
        val lower = html.lowercase(Locale.ROOT)
        val fragment = extractBalancedBlockByMarker(
            html,
            listOf("cha-words", "cha-content", "j_chapterContent", "cha-paragraph")
        )
        if (fragment == null && (lower.contains("j_locked") || lower.contains("lock-tip") || lower.contains("cha-pay"))) {
            return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP bloqueado en WebNovel.")
        }
        val useFragment = fragment ?: return null
        val chTitle = extractRegexText(html, """<h[13][^>]*class=["'][^"']*cha-tit[^"']*["'][^>]*>(.*?)</h[13]>""")
            .ifBlank { fallbackTitle }
        val ch = buildChapterFromRawHtmlFragment(
            fragmentHtml = useFragment,
            chapterIndex = chapterIndex,
            chapterTitle = chTitle,
            minWords = 15,
            baseUrl = baseUrl
        ) ?: return null
        return WebSeriesCrawler.CrawledChapterNovelResult(chapter = ch)
    }

    fun extractWebNovelCsrfFromHtml(html: String): String? {
        return Regex("""(?:_csrfToken|csrfToken|csrf_token)["']?\s*[:=]\s*["']([a-zA-Z0-9_-]{8,})["']""")
            .find(html)?.groupValues?.getOrNull(1)
            ?: extractMetaContent(html, "csrf-token").takeIf { it.length >= 8 }
    }

    /**
     * Parses WebNovel's `/go/pcm/chapter/getChapterContent` JSON response (`data.chapterInfo.contents`).
     */
    fun parseWebNovelChapterContentApiJson(
        rawJson: String,
        chapterIndex: Int,
        fallbackTitle: String
    ): WebSeriesCrawler.CrawledChapterNovelResult? {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: root
        val chapterInfo = data["chapterInfo"] as? JsonObject ?: data
        val vipStatus = chapterInfo.intVal("vipStatus") ?: 0
        val chapterLevel = chapterInfo.intVal("chapterLevel") ?: 0
        val isAuth = chapterInfo.intVal("isAuth")
        val contents = chapterInfo["contents"] as? JsonArray
        if ((vipStatus > 0 || chapterLevel > 0) && isAuth != 1 && (contents == null || contents.isEmpty())) {
            return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP bloqueado en WebNovel.")
        }
        if (contents == null || contents.isEmpty()) return null
        val chTitle = decodeEntities(chapterInfo.str("chapterName")).ifBlank { fallbackTitle }
        val paras = buildList {
            for (el in contents) {
                val obj = el as? JsonObject ?: continue
                val p = decodeEntities(obj.str("content"))
                    .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                    .trim()
                if (p.isNotBlank()) add(p)
            }
        }
        val words = paras.sumOf { it.split(Regex("""\s+""")).count { w -> w.isNotBlank() } }
        if (words < 8) return null
        val htmlBody = paras.joinToString("\n") { "<p>${escapeXmlHtml(it)}</p>" }
        return WebSeriesCrawler.CrawledChapterNovelResult(
            chapter = ExtractedNovelChapter(
                id = "wn_api_${chapterIndex}_${System.currentTimeMillis()}",
                chapterNumber = chapterIndex,
                title = chTitle.ifBlank { "Capítulo $chapterIndex" },
                htmlBody = htmlBody,
                plainPreview = paras.joinToString("\n\n").take(260),
                wordCount = words,
                selected = true
            )
        )
    }

    // =========================================================================
    // AO3 PARSERS (Multi-chapter full-work HTML splitter + /navigate TOC)
    // =========================================================================

    fun parseAo3FullWorkHtml(
        html: String,
        workId: String
    ): Pair<WebSeriesCrawlDraft, List<ExtractedNovelChapter>>? {
        val title = extractRegexText(html, """<h2[^>]*class=["'][^"']*title[^"']*["'][^>]*>(.*?)</h2>""")
            .ifBlank { extractTitleTag(html).substringBefore(" - Chapter").substringBefore(" - ").trim() }
            .ifBlank { "AO3 $workId" }
        val author = extractRegexText(html, """<a[^>]*rel=["']author["'][^>]*>(.*?)</a>""")
            .ifBlank { "AO3 Author" }
        val summary = extractBalancedBlockByMarker(html, listOf("summary module"))
            ?.let { stripHtmlText(it).take(400) }.orEmpty()

        val extracted = mutableListOf<ExtractedNovelChapter>()
        val chapterBlockStarts = Regex("""<div\b[^>]*id=["']chapter-(\d+)["'][^>]*>""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .toList()

        if (chapterBlockStarts.isNotEmpty()) {
            for (i in chapterBlockStarts.indices) {
                val startIdx = chapterBlockStarts[i].range.first
                val endIdx = if (i + 1 < chapterBlockStarts.size) chapterBlockStarts[i + 1].range.first else html.length
                val slice = html.substring(startIdx, endIdx)
                val chNumStr = chapterBlockStarts[i].groupValues[1]
                val rawChTitle = extractRegexText(slice, """<h3[^>]*class=["']title["'][^>]*>(.*?)</h3>""")
                    .ifBlank { "Chapter $chNumStr" }
                val userstuff = extractBalancedBlockByMarker(slice, listOf("userstuff module", "userstuff")) ?: continue
                val chapter = buildChapterFromRawHtmlFragment(
                    fragmentHtml = userstuff,
                    chapterIndex = extracted.size + 1,
                    chapterTitle = rawChTitle,
                    minWords = 5,
                    baseUrl = "https://archiveofourown.org/works/$workId"
                )
                if (chapter != null) extracted.add(chapter)
            }
        } else {
            // Single-chapter work: #workskin / #chapters .userstuff
            val chapStart = html.indexOf("id=\"chapters\"", ignoreCase = true).takeIf { it >= 0 }
                ?: html.indexOf("id='chapters'", ignoreCase = true).takeIf { it >= 0 } ?: 0
            val scope = html.substring(chapStart)
            val userstuff = extractBalancedBlockByMarker(scope, listOf("userstuff module", "userstuff"))
            if (userstuff != null) {
                val chapter = buildChapterFromRawHtmlFragment(
                    fragmentHtml = userstuff,
                    chapterIndex = 1,
                    chapterTitle = title,
                    minWords = 5,
                    baseUrl = "https://archiveofourown.org/works/$workId"
                )
                if (chapter != null) extracted.add(chapter)
            }
        }

        if (extracted.isEmpty()) return null
        val links = extracted.mapIndexed { idx, ch ->
            val u = "https://archiveofourown.org/works/$workId#chapter-${idx + 1}"
            DiscoveredChapterLink(
                id = u,
                index = idx + 1,
                title = ch.title,
                url = u,
                canonicalUrl = u,
                discoveryOrder = idx + 1,
                selected = true,
                status = DiscoveredChapterStatus.SELECTED
            )
        }
        val draft = WebSeriesCrawlDraft(
            sourceUrl = "https://archiveofourown.org/works/$workId",
            siteName = "AO3",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            ao3WorkId = workId,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = links
        )
        return draft to extracted
    }

    // =========================================================================
    // WATTPAD PARSERS (API v3 JSON + window.prefetched HTML JSON + storytext)
    // =========================================================================

    fun parseWattpadStoryJson(rawJson: String, fallbackUrl: String): WebSeriesCrawlDraft? {
        val obj = runCatching { jsonParser.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val title = decodeEntities(obj.str("title")).ifBlank { "Historia Wattpad" }
        val userObj = obj["user"] as? JsonObject
        val author = decodeEntities(
            userObj?.str("name").orEmpty().ifBlank { userObj?.str("username").orEmpty() }
        ).ifBlank { "Wattpad" }
        val summary = decodeEntities(obj.str("description")).take(400)
        val coverUrl = obj.str("cover")
        val parts = obj["parts"] as? JsonArray ?: return null
        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        for (el in parts) {
            val p = el as? JsonObject ?: continue
            val pId = p.str("id")
            val pUrl = p.str("url").ifBlank { if (pId.isNotBlank()) "https://www.wattpad.com/$pId" else "" }
            if (pUrl.isBlank()) continue
            val canon = WebSeriesCrawler.normalizeChapterUrl(pUrl)
            if (!seen.add(canon)) continue
            val isPaywalled = p.boolVal("isPaywalled") ?: false
            val ord = chapters.size + 1
            chapters.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = ord,
                    title = decodeEntities(p.str("title")).ifBlank { "Parte $ord" }.take(120),
                    url = pUrl,
                    canonicalUrl = canon,
                    discoveryOrder = ord,
                    isLocked = isPaywalled,
                    lockReason = if (isPaywalled) "Capítulo de pago en Wattpad" else "",
                    selected = !isPaywalled,
                    status = if (isPaywalled) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                )
            )
        }
        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = fallbackUrl,
            siteName = "Wattpad",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    /**
     * Parses `window.prefetched = {...};` inside Wattpad SSR story/part HTML when v3 API returns 403/429.
     */
    fun parseWattpadPrefetchedHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val m = Regex("""window\.prefetched\s*=\s*(\{.*?\});\s*(?:</script>|window\.)""", setOf(RegexOption.DOT_MATCHES_ALL))
            .find(html) ?: return null
        val root = runCatching { jsonParser.parseToJsonElement(m.groupValues[1]) as? JsonObject }.getOrNull() ?: return null
        for ((key, value) in root) {
            if (!key.startsWith("story.")) continue
            val data = (value as? JsonObject)?.get("data") as? JsonObject ?: (value as? JsonObject) ?: continue
            val parsed = parseWattpadStoryJson(data.toString(), baseUrl)
            if (parsed != null && parsed.chapters.isNotEmpty()) return parsed
        }
        return null
    }

    fun extractWattpadGroupIdFromHtml(html: String): String? {
        return Regex(""""groupId"\s*:\s*"?(\d{4,})"?""").find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""wattpad\.com/story/(\d{4,})""").find(html)?.groupValues?.getOrNull(1)
    }

    // =========================================================================
    // ROYALROAD / SCRIBBLEHUB / FANFICTION / SYOSETU / KAKUYOMU / AGGREGATORS
    // =========================================================================

    fun parseRoyalRoadBookHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val title = extractRegexText(html, """<h1[^>]*>(.*?)</h1>""")
            .ifBlank { extractTitleTag(html).substringBefore(" | Royal Road") }
            .ifBlank { "RoyalRoad" }
        val author = extractRegexText(html, """<a[^>]+href=["']/profile/\d+[^"']*["'][^>]*>(.*?)</a>""")
            .ifBlank { extractMetaContent(html, "books:author") }
            .ifBlank { "RoyalRoad" }
        val summary = extractBalancedBlockByMarker(html, listOf("description", "fic-header"))
            ?.let { stripHtmlText(it).take(400) }.orEmpty()
        val coverUrl = Regex("""<img[^>]*class=["'][^"']*thumbnail[^"']*["'][^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { resolveAbsUrl(baseUrl, it) }
            ?: extractMetaContent(html, "og:image").takeIf { it.isNotBlank() }?.let { resolveAbsUrl(baseUrl, it) }.orEmpty()

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()

        val jsonMatch = Regex("""window\.chapters\s*=\s*(\[[\s\S]*?\]);""").find(html)?.groupValues?.getOrNull(1)
        if (!jsonMatch.isNullOrBlank()) {
            val arr = runCatching { jsonParser.parseToJsonElement(jsonMatch) as? JsonArray }.getOrNull()
            if (arr != null) {
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val rawUrl = obj.str("url")
                    val abs = resolveAbsUrl(baseUrl, rawUrl) ?: continue
                    val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
                    if (seen.add(canon)) {
                        val ord = chapters.size + 1
                        chapters.add(
                            DiscoveredChapterLink(
                                id = canon,
                                index = ord,
                                title = decodeEntities(obj.str("title")).ifBlank { "Chapter $ord" }.take(120),
                                url = abs,
                                canonicalUrl = canon,
                                discoveryOrder = ord,
                                selected = true,
                                status = DiscoveredChapterStatus.SELECTED
                            )
                        )
                    }
                }
            }
        }

        if (chapters.isEmpty()) {
            val rowRe = Regex("""<a[^>]+href=["'](/fiction/\d+/[^"']+/chapter/\d+[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (m in rowRe.findAll(html)) {
                val abs = resolveAbsUrl(baseUrl, m.groupValues[1]) ?: continue
                val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
                if (seen.add(canon)) {
                    val ord = chapters.size + 1
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = stripHtmlText(m.groupValues[2]).ifBlank { "Chapter $ord" }.take(120),
                            url = abs,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }

        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = "RoyalRoad",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    fun parseFanFictionBookHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val storyId = Regex("""/(?:s)/(\d+)""").find(baseUrl)?.groupValues?.getOrNull(1) ?: return null
        val siteName = if (baseUrl.contains("fictionpress", true)) "FictionPress" else "FanFiction"
        val title = extractRegexText(html, """<b[^>]*class=["'][^"']*xcontrast_txt[^"']*["'][^>]*>(.*?)</b>""")
            .ifBlank { extractTitleTag(html).substringBefore(", a ").substringBefore(" Chapter").trim() }
            .ifBlank { "$siteName $storyId" }
        val author = extractRegexText(html, """<a[^>]+href=["']/u/\d+[^"']*["'][^>]*>(.*?)</a>""")
            .ifBlank { siteName }
        val summary = extractRegexText(html, """<div[^>]*class=["'][^"']*xcontrast_txt[^"']*["'][^>]*>(.*?)</div>""")
            .take(400)
        val coverUrl = Regex("""<img[^>]+class=["'][^"']*cimage[^"']*["'][^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { resolveAbsUrl(baseUrl, it) }.orEmpty()

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        val selMatch = Regex("""<select[^>]*id=["']chap_select["'][^>]*>(.*?)</select>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
        val origin = extractOrigin(baseUrl).ifBlank { "https://www.fanfiction.net" }
        if (!selMatch.isNullOrBlank()) {
            val optRe = Regex("""<option\b[^>]*value=["']?(\d+)["']?[^>]*>(.*?)</option>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (m in optRe.findAll(selMatch)) {
                val chNum = m.groupValues[1]
                val chUrl = "$origin/s/$storyId/$chNum"
                val canon = WebSeriesCrawler.normalizeChapterUrl(chUrl)
                if (seen.add(canon)) {
                    val ord = chapters.size + 1
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = stripHtmlText(m.groupValues[2]).ifBlank { "Chapter $chNum" }.take(120),
                            url = chUrl,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }
        if (chapters.isEmpty() && html.contains("storytext", ignoreCase = true)) {
            val chUrl = "$origin/s/$storyId/1"
            val canon = WebSeriesCrawler.normalizeChapterUrl(chUrl)
            chapters.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = 1,
                    title = title,
                    url = chUrl,
                    canonicalUrl = canon,
                    discoveryOrder = 1,
                    selected = true,
                    status = DiscoveredChapterStatus.SELECTED
                )
            )
        }
        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = siteName,
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    fun parseKakuyomuWorkHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val nextJson = extractNextDataJsonString(html) ?: return null
        val root = runCatching { jsonParser.parseToJsonElement(nextJson) as? JsonObject }.getOrNull() ?: return null
        val apollo = (root["props"] as? JsonObject)?.get("pageProps")
            ?.let { it as? JsonObject }?.get("__APOLLO_STATE__") as? JsonObject ?: return null

        val workId = Regex("""/works/(\d+)""").find(baseUrl)?.groupValues?.getOrNull(1) ?: return null
        var title = extractMetaContent(html, "og:title").substringBefore("（").trim().ifBlank { "Kakuyomu $workId" }
        var author = "Kakuyomu"
        var summary = extractMetaContent(html, "og:description").take(400)

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        for ((k, v) in apollo) {
            val obj = v as? JsonObject ?: continue
            if (k == "Work:$workId") {
                obj.str("title").takeIf { it.isNotBlank() }?.let { title = decodeEntities(it) }
                obj.str("introduction").takeIf { it.isNotBlank() }?.let { summary = decodeEntities(it).take(400) }
            } else if (k.startsWith("UserAccount:") && author == "Kakuyomu") {
                obj.str("activityName").takeIf { it.isNotBlank() }?.let { author = decodeEntities(it) }
            } else if (k.startsWith("Episode:")) {
                val epId = obj.str("id").ifBlank { k.substringAfter("Episode:") }
                val epTitle = decodeEntities(obj.str("title")).ifBlank { "Episode ${chapters.size + 1}" }
                val epUrl = "https://kakuyomu.jp/works/$workId/episodes/$epId"
                val canon = WebSeriesCrawler.normalizeChapterUrl(epUrl)
                if (seen.add(canon)) {
                    val ord = chapters.size + 1
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = epTitle.take(120),
                            url = epUrl,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }
        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = "Kakuyomu",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    internal fun parsePaginatedNovelHtml(html: String, baseUrl: String): PaginatedNovelIndex? {
        val platform = detectPlatform(baseUrl)
        when (platform) {
            KuroNovelPlatform.WEBNOVEL -> {
                val d = parseWebNovelBookHtml(html, baseUrl)
                return if (d != null && d.chapters.isNotEmpty()) PaginatedNovelIndex(d) else null
            }
            KuroNovelPlatform.WATTPAD -> {
                val d = parseWattpadPrefetchedHtml(html, baseUrl)
                if (d != null && d.chapters.isNotEmpty()) return PaginatedNovelIndex(d)
            }
            KuroNovelPlatform.ROYALROAD -> {
                val d = parseRoyalRoadBookHtml(html, baseUrl)
                if (d != null && d.chapters.isNotEmpty()) return PaginatedNovelIndex(d)
            }
            KuroNovelPlatform.FANFICTION, KuroNovelPlatform.FICTIONPRESS -> {
                val d = parseFanFictionBookHtml(html, baseUrl)
                if (d != null && d.chapters.isNotEmpty()) return PaginatedNovelIndex(d)
            }
            KuroNovelPlatform.KAKUYOMU -> {
                val d = parseKakuyomuWorkHtml(html, baseUrl)
                if (d != null && d.chapters.isNotEmpty()) return PaginatedNovelIndex(d)
            }
            KuroNovelPlatform.RANOBES -> {
                val d = parseRanobesWorkHtml(html, baseUrl)
                if (d != null) return d
            }
            else -> Unit
        }

        val origin = extractOrigin(baseUrl)
        // NovelFull / NovelBin / ReadNovelFull / AllNovelFull / NovelFire / NovelUpdates AJAX chapter endpoints
        val novelId = Regex("""data-novel-id=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""novelId\s*[:=]\s*["']?(\d+)["']?""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
        val novelFirePostId = Regex("""listChapterDataAjax\?post_id=(\d+)""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
        val nuPostId = if (platform == KuroNovelPlatform.NOVELUPDATES) {
            Regex("""id=["']mypostid["'][^>]+value=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
        } else null

        val ajaxCandidates = buildList {
            if (!novelFirePostId.isNullOrBlank() && origin.isNotBlank()) {
                add("$origin/listChapterDataAjax?post_id=$novelFirePostId")
            }
            if (!novelId.isNullOrBlank() && origin.isNotBlank()) {
                when {
                    html.contains("ajax/chapter-archive", true) -> add("$origin/ajax/chapter-archive?novelId=$novelId")
                    html.contains("ajax/chapter-option", true) -> add("$origin/ajax/chapter-option?novelId=$novelId")
                    html.contains("ajax-chapter-option", true) -> add("$origin/ajax-chapter-option?novelId=$novelId")
                    html.contains("ajax/chapter-list", true) -> add("$origin/ajax/chapter-list?novelId=$novelId")
                    platform == KuroNovelPlatform.NOVEL_AGGREGATOR -> add("$origin/ajax/chapter-archive?novelId=$novelId")
                }
            }
        }
        val ajaxPostBody = if (!nuPostId.isNullOrBlank()) "action=nd_getchapters&mygrr=0&mypostid=$nuPostId" else null
        val nuAjaxUrl = if (!nuPostId.isNullOrBlank() && origin.isNotBlank()) "$origin/wp-admin/admin-ajax.php" else null

        // LightNovelPub / LightNovelWorld / NovelFire / WebNovel catalog subpage (/chapters or /catalog)
        var catalogSubUrl: String? = null
        if ((platform == KuroNovelPlatform.LIGHTNOVELPUB || baseUrl.contains("novelfire", true)) &&
            !baseUrl.trimEnd('/').endsWith("/chapters", true)
        ) {
            val chTab = Regex("""<a\b[^>]*href=["']([^"']+/chapters/?)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
            catalogSubUrl = chTab?.let { resolveAbsUrl(baseUrl, it) }
        }

        val generic = parseGenericNovelHtml(html, baseUrl)
        val nextToc = extractNextTocPageUrl(html, baseUrl)
        val parentBook = if (generic == null || generic.chapters.size <= 1) findParentTocAnchor(html, baseUrl) else null
        return if (generic != null) {
            PaginatedNovelIndex(
                draft = generic,
                nextTocPageUrl = nextToc,
                ajaxChaptersUrl = ajaxCandidates.firstOrNull() ?: nuAjaxUrl,
                ajaxPostBody = ajaxPostBody,
                parentBookUrl = parentBook,
                catalogSubUrl = catalogSubUrl
            )
        } else if (ajaxCandidates.isNotEmpty() || nuAjaxUrl != null || parentBook != null || catalogSubUrl != null) {
            PaginatedNovelIndex(
                draft = WebSeriesCrawlDraft(
                    sourceUrl = baseUrl,
                    siteName = platform.displayName,
                    seriesTitle = extractTitleTag(html).ifBlank { "Novela Web" },
                    author = platform.displayName,
                    suggestedType = CrawlTargetType.NOVEL,
                    chapters = emptyList()
                ),
                nextTocPageUrl = nextToc,
                ajaxChaptersUrl = ajaxCandidates.firstOrNull() ?: nuAjaxUrl,
                ajaxPostBody = ajaxPostBody,
                parentBookUrl = parentBook,
                catalogSubUrl = catalogSubUrl
            )
        } else null
    }

    internal fun parseRanobesWorkHtml(html: String, baseUrl: String): PaginatedNovelIndex? {
        val dataJson = Regex("""window\.__DATA__\s*=\s*(\{.*?\})\s*;?\s*</script>""", setOf(RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1) ?: return null
        val root = runCatching { jsonParser.parseToJsonElement(dataJson) as? JsonObject }.getOrNull() ?: return null
        val chaptersArr = root["chapters"] as? JsonArray ?: return null
        val bookObj = root["book"] as? JsonObject
        val title = decodeEntities(bookObj?.str("title").orEmpty())
            .ifBlank { extractTitleTag(html).substringBefore(" - Ranobes").trim() }
            .ifBlank { "Ranobes" }
        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        for (el in chaptersArr) {
            val c = el as? JsonObject ?: continue
            val link = c.str("link").ifBlank { c.str("url") }
            val abs = resolveAbsUrl(baseUrl, link) ?: continue
            val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
            if (seen.add(canon)) {
                val ord = chapters.size + 1
                chapters.add(
                    DiscoveredChapterLink(
                        id = canon,
                        index = ord,
                        title = decodeEntities(c.str("title")).ifBlank { "Chapter $ord" }.take(120),
                        url = abs,
                        canonicalUrl = canon,
                        discoveryOrder = ord,
                        selected = true,
                        status = DiscoveredChapterStatus.SELECTED
                    )
                )
            }
        }
        if (chapters.isEmpty()) return null
        val pagesCount = root.intVal("pages_count") ?: 1
        val curPage = root.intVal("cpage") ?: 1
        val nextUrl = if (curPage < pagesCount) {
            val baseNoPage = baseUrl.replace(Regex("""/page/\d+/?$"""), "").trimEnd('/')
            "$baseNoPage/page/${curPage + 1}/"
        } else null
        return PaginatedNovelIndex(
            draft = WebSeriesCrawlDraft(
                sourceUrl = baseUrl,
                siteName = "Ranobes",
                seriesTitle = title,
                author = "Ranobes",
                suggestedType = CrawlTargetType.NOVEL,
                chapters = chapters
            ),
            nextTocPageUrl = nextUrl
        )
    }

    fun parseGenericNovelHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        if (detectPlatform(baseUrl) == KuroNovelPlatform.WEBNOVEL) {
            return parseWebNovelBookHtml(html, baseUrl)
        }
        val host = extractHost(baseUrl)
        val siteName = host.removePrefix("www.").ifBlank { "Web" }
        val title = extractRegexText(html, """<h1[^>]*>(.*?)</h1>""")
            .ifBlank { extractMetaContent(html, "og:title") }
            .ifBlank { extractTitleTag(html) }
            .ifBlank { "Novela Web" }
        val author = extractRegexText(html, """<a[^>]*rel=["']author["'][^>]*>(.*?)</a>""")
            .ifBlank { extractMetaContent(html, "author") }
            .ifBlank { siteName }
        val summary = extractMetaContent(html, "og:description")
            .ifBlank { extractMetaContent(html, "description") }
            .take(400)
        val coverUrl = extractMetaContent(html, "og:image")
            .ifBlank { extractMetaContent(html, "twitter:image") }
            .takeIf { it.isNotBlank() && !it.contains("avatar", true) && !it.contains("logo", true) }
            ?.let { resolveAbsUrl(baseUrl, it) }.orEmpty()

        val cleanCur = WebSeriesCrawler.normalizeChapterUrl(baseUrl)
        val links = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()

        fun addCandidate(rawTitle: String, rawHref: String, locked: Boolean = false, reason: String = "") {
            val abs = resolveAbsUrl(baseUrl, rawHref) ?: return
            val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
            if (canon.isBlank() || canon == cleanCur || !seen.add(canon)) return
            val label = stripHtmlText(rawTitle).replace(Regex("""\s+"""), " ").trim().take(120)
            if (label.isBlank()) return
            if (Regex("""^(siguiente|anterior|next|prev|previous|leer primero|first|last|inicio|home|index|toc)$""", RegexOption.IGNORE_CASE).matches(label)) return
            val ord = links.size + 1
            links.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = ord,
                    title = label,
                    url = abs,
                    canonicalUrl = canon,
                    discoveryOrder = ord,
                    isLocked = locked,
                    lockReason = reason,
                    selected = !locked,
                    status = if (locked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                )
            )
        }

        // 1. Dedicated novel/book TOC containers
        val containerBlocks = buildList {
            extractBalancedBlockByMarker(html, listOf("list-chapter", "chapter-list", "chapters-list", "chapterlist", "eplister"))?.let(::add)
            extractBalancedBlockByMarker(html, listOf("listing-chapters_wrap", "wp-manga-chapters-list", "kuro-madara-ajax", "mychapters"))?.let(::add)
            extractBalancedBlockByMarker(html, listOf("ul-list5", "idData", "m-newest2"))?.let(::add) // FreeWebNovel / LibRead
            extractBalancedBlockByMarker(html, listOf("index_box", "p-eplist", "novel_sublist2"))?.let(::add) // Syosetu
            extractBalancedBlockByMarker(html, listOf("table-of-contents", "toc-list", "book-chapters", "kuro-sh-ajax", "toc_ol"))?.let(::add)
        }
        val anchorRe = Regex("""<a\b([^>]*)href=["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (block in containerBlocks) {
            anchorRe.findAll(block).forEach { m ->
                val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
                val locked = Regex("""(lock|vip|premium|coin)""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
                addCandidate(m.groupValues[4], m.groupValues[2], locked, if (locked) "Bloqueado" else "")
            }
        }

        // 2. <select> chapter dropdowns
        if (links.size < 2) {
            val selectRe = Regex("""<select\b[^>]*>(.*?)</select>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val optionRe = Regex("""<option\b([^>]*)>(.*?)</option>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (selMatch in selectRe.findAll(html)) {
                val opts = optionRe.findAll(selMatch.groupValues[1]).toList()
                if (opts.size < 2) continue
                val selectCandidates = mutableListOf<Pair<String, String>>()
                for (opt in opts) {
                    val attrs = opt.groupValues[1]
                    val target = Regex("""(?:data-url|data-href|value)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(attrs)
                        .map { it.groupValues[1].trim() }
                        .firstOrNull { it.startsWith("http", true) || it.startsWith("/") }
                    if (!target.isNullOrBlank()) {
                        selectCandidates.add(opt.groupValues[2] to target)
                    }
                }
                if (selectCandidates.size >= 2) {
                    selectCandidates.forEach { (t, h) -> addCandidate(t, h) }
                    break
                }
            }
        }

        // 3. Same-origin chapter link clustering
        if (links.size < 2) {
            val origin = extractOrigin(baseUrl)
            val chapPattern = Regex("""(chapter|capitulo|cap[-_/]?|ch[-_/]?|ep[-_/]?|episode|parte|part|tomo|vol|reader|read|leer)""", RegexOption.IGNORE_CASE)
            val junkRe = Regex("""/(genre|genres|tag|tags|author|login|register|search|privacy|dmca|comment|user|profile)(/|$|\?)""", RegexOption.IGNORE_CASE)
            val clustered = mutableListOf<Pair<String, String>>()
            anchorRe.findAll(html).forEach { m ->
                val abs = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: return@forEach
                if (origin.isNotBlank() && !abs.startsWith(origin, ignoreCase = true)) return@forEach
                if (junkRe.containsMatchIn(abs)) return@forEach
                val label = stripHtmlText(m.groupValues[4])
                if (label.length in 1..100 && (chapPattern.containsMatchIn(abs) || Regex("""^(cap|ch|ep|#|capitulo|chapter|parte|tomo|\d+)""", RegexOption.IGNORE_CASE).containsMatchIn(label))) {
                    clustered.add(label to abs)
                }
            }
            if (clustered.size >= 2) {
                clustered.forEach { (l, u) -> addCandidate(l, u) }
            }
        }

        // Auto-reverse descending chapter order (e.g., Chapter 100 -> Chapter 1)
        if (links.size >= 2) {
            val sampled = links.chunked(maxOf(1, links.size / 10)).mapNotNull { chunk ->
                val item = chunk.first()
                Regex("""(?:cap[ií]tulo|chapter|cap\.?|ch\.?|ep\.?|#)?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                    .find(item.title)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                    ?: Regex("""(\d+(?:\.\d+)?)/?$""").find(item.url)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            }
            if (sampled.size >= 2) {
                var desc = 0
                var asc = 0
                for (i in 1 until sampled.size) {
                    if (sampled[i] < sampled[i - 1]) desc++ else if (sampled[i] > sampled[i - 1]) asc++
                }
                if (desc > asc && desc >= 1) {
                    val reversed = links.reversed().mapIndexed { idx, l -> l.copy(index = idx + 1, discoveryOrder = idx + 1) }
                    links.clear()
                    links.addAll(reversed)
                }
            }
        }

        // 4. Single readable story fallback if page contains substantial novel prose
        if (links.isEmpty()) {
            val frag = extractReadableNovelFragment(html)
            if (frag != null) {
                val ch = buildChapterFromRawHtmlFragment(frag, 1, title, minWords = 35, baseUrl = baseUrl)
                if (ch != null) {
                    links.add(
                        DiscoveredChapterLink(
                            id = cleanCur.ifBlank { baseUrl },
                            index = 1,
                            title = title.take(120),
                            url = baseUrl,
                            canonicalUrl = cleanCur.ifBlank { baseUrl },
                            discoveryOrder = 1,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }

        if (links.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = siteName,
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = links
        )
    }

    fun extractNextTocPageUrl(html: String, baseUrl: String): String? {
        val nextLinkRe = Regex("""<link\b[^>]*rel=["']next["'][^>]*href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        nextLinkRe.find(html)?.groupValues?.getOrNull(1)?.let { href ->
            resolveAbsUrl(baseUrl, href)?.takeIf { it != baseUrl }?.let { return it }
        }
        val anchorRe = Regex("""<a\b([^>]*)href=["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (m in anchorRe.findAll(html)) {
            val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
            val text = stripHtmlText(m.groupValues[4]).lowercase(Locale.ROOT)
            val isNextRel = Regex("""\brel=["'][^"']*next[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs) ||
                Regex("""class=["'][^"']*\b(next|next_page|pager-next)\b""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val isNextLabel = text == "next" || text == "siguiente" || text == "›" || text == "»" || text == ">" || text == "next ›"
            if (isNextRel || (isNextLabel && attrs.contains("page", ignoreCase = true) || m.groupValues[2].contains("page", ignoreCase = true) || m.groupValues[2].contains("?p=", ignoreCase = true))) {
                val abs = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: continue
                if (abs != baseUrl && !abs.contains("#")) return abs
            }
        }
        return null
    }

    fun extractNextChapterUrl(html: String, baseUrl: String): String? {
        val origin = extractOrigin(baseUrl)
        val anchorRe = Regex("""<a\b([^>]*)href=["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val cleanCur = WebSeriesCrawler.normalizeChapterUrl(baseUrl)
        for (m in anchorRe.findAll(html)) {
            val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
            val text = stripHtmlText(m.groupValues[4]).lowercase(Locale.ROOT)
            val isRelNext = Regex("""\brel=["'][^"']*next[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs) ||
                Regex("""(?:id|class)=["'][^"']*(?:next[-_]?chap|next[-_]?chapter|btn[-_]?next|chapter[-_]?next)[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val isLabelNext = Regex("""^(?:next(?:\s+chapter|\s+part)?|siguiente(?:\s+cap[ií]tulo)?|cap[ií]tulo\s+siguiente|next\s*»|»\s*next)$""", RegexOption.IGNORE_CASE)
                .matches(text)
            if (isRelNext || isLabelNext) {
                val abs = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: continue
                if (origin.isNotBlank() && !abs.startsWith(origin, ignoreCase = true)) continue
                val canon = WebSeriesCrawler.normalizeChapterUrl(abs)
                if (canon.isNotBlank() && canon != cleanCur) return abs
            }
        }
        return null
    }

    private fun findParentTocAnchor(html: String, baseUrl: String): String? {
        val origin = extractOrigin(baseUrl)
        val cleanCur = WebSeriesCrawler.normalizeChapterUrl(baseUrl)
        val anchorRe = Regex("""<a\b([^>]*)href=["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (m in anchorRe.findAll(html)) {
            val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
            val text = stripHtmlText(m.groupValues[4]).lowercase(Locale.ROOT)
            val isToc = Regex("""\brel=["'][^"']*\bup\b[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs) ||
                Regex("""^(?:table of contents|all chapters|chapters|index|toc|tabla de contenido|todos los cap[ií]tulos|ver [ií]ndice|[ií]ndice|目次)$""", RegexOption.IGNORE_CASE)
                    .matches(text)
            if (isToc) {
                val abs = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: continue
                if (origin.isNotBlank() && !abs.startsWith(origin, ignoreCase = true)) continue
                if (WebSeriesCrawler.normalizeChapterUrl(abs) != cleanCur) return abs
            }
        }
        return null
    }

    // =========================================================================
    // UNIVERSAL CHAPTER READABILITY & HTML FRAGMENT BUILDER
    // =========================================================================

    fun extractReadableNovelFragment(html: String): String? {
        // 1. Known high-signal novel container selectors
        extractBalancedBlockByMarker(
            html,
            listOf(
                "cha-words", "cha-content",
                "chapter-content", "chr-c", "txt",
                "chapter-inner", "chapter_body", "chapter-body",
                "chp_raw", "userstuff module", "userstuff",
                "novel_honbun", "p-novel__body", "widget-episodeBody",
                "reading-content", "storytext", "story-text",
                "entry-content", "post-content", "fr-view"
            )
        )?.let { frag ->
            if (stripHtmlText(frag).length >= 80) return frag
        }

        // 2. Semantic <article> or <main>
        val articleMatch = Regex("""<article\b[^>]*>(.*?)</article>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { it.groupValues[1] }
            .maxByOrNull { stripHtmlText(it).length }
        if (!articleMatch.isNullOrBlank() && stripHtmlText(articleMatch).length > 180) return articleMatch

        val mainMatch = Regex("""<main\b[^>]*>(.*?)</main>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
        if (!mainMatch.isNullOrBlank() && stripHtmlText(mainMatch).length > 180) return mainMatch

        // 3. Paragraph cluster fallback
        val pMatches = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { it.value }
            .filter { stripHtmlText(it).length > 30 }
            .toList()
        return if (pMatches.size >= 3) pMatches.joinToString("\n") else null
    }

    fun buildChapterFromRawHtmlFragment(
        fragmentHtml: String,
        chapterIndex: Int,
        chapterTitle: String,
        minWords: Int,
        baseUrl: String = ""
    ): ExtractedNovelChapter? {
        if (fragmentHtml.isBlank()) return null
        val cleaned = fragmentHtml
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<noscript\b[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<(button|svg|iframe|form|nav)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<(span|p|div)\b[^>]*style=["'][^"']*(?:display\s*:\s*none|visibility\s*:\s*hidden)[^"']*["'][^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<span[^>]*class=["'][^"']*(comment|badge|num-comment|comment-marker|para-comment)[^"']*["'][^>]*>.*?</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<h3[^>]*class=["']landmark[^"']*["'][^>]*>.*?</h3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")

        val preservedImgs = mutableListOf<Pair<String, String>>()
        val seenImgUrls = hashSetOf<String>()
        val imgTagRe = Regex("""<img\b([^>]*)/?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val withMarkers = imgTagRe.replace(cleaned) { match ->
            val attrs = match.groupValues[1]
            val rawSrc = listOf("data-src", "data-original", "data-lazy-src", "data-cfsrc", "src")
                .firstNotNullOfOrNull { attr ->
                    Regex("""\b$attr\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(attrs)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
                }.orEmpty()
            if (rawSrc.isBlank() ||
                rawSrc.startsWith("data:image/svg", ignoreCase = true) ||
                Regex("""1x1|blank\.gif|spacer|pixel|avatar|emoji|emoticon|badge|spinner|loader""", RegexOption.IGNORE_CASE).containsMatchIn("$rawSrc $attrs")
            ) {
                ""
            } else {
                val resolved = if (rawSrc.startsWith("data:image/", ignoreCase = true)) {
                    rawSrc
                } else if (baseUrl.isNotBlank()) {
                    resolveAbsUrl(baseUrl, rawSrc) ?: rawSrc
                } else {
                    rawSrc
                }
                if (resolved.isBlank() || !seenImgUrls.add(resolved)) {
                    ""
                } else {
                    val alt = Regex("""\balt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(attrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    val idx = preservedImgs.size
                    preservedImgs.add(resolved to alt)
                    "\n\n__KURO_IMG_${idx}__\n\n"
                }
            }
        }

        val plain = htmlFragmentToCleanPlainText(withMarkers)
        val markerRe = Regex("""^__KURO_IMG_(\d+)__$""")
        val watermarkRe = Regex(
            """^(?:read\s+(?:latest|more)\s+chapters?\s+at\s+\S+|source\s*:\s*https?://|this\s+chapter\s+is\s+updated\s+by\s+\S+|if\s+you\s+find\s+any\s+errors.*report|prev(?:ious)?|next|siguiente|anterior|table of contents|advertisement|publicidad)$""",
            RegexOption.IGNORE_CASE
        )
        val paragraphs = plain
            .split(Regex("""\n\s*\n+"""))
            .map { it.trim() }
            .filter {
                it.isNotBlank() &&
                    !Regex("""^\d{1,4}$""").matches(it) &&
                    !watermarkRe.matches(it)
            }

        val textOnly = paragraphs.filterNot { markerRe.matches(it) }.joinToString("\n\n")
        val words = textOnly.split(Regex("""\s+""")).count { it.isNotBlank() }
        if (words < minWords && preservedImgs.isEmpty()) return null

        val htmlOut = paragraphs.joinToString("\n") { para ->
            val m = markerRe.matchEntire(para)
            if (m != null) {
                val idx = m.groupValues[1].toIntOrNull()
                val pair = idx?.let { preservedImgs.getOrNull(it) }
                if (pair != null) {
                    "<p class=\"epub-img-wrap\"><img src=\"${escapeXmlHtml(pair.first)}\" alt=\"${escapeXmlHtml(pair.second)}\" /></p>"
                } else ""
            } else {
                "<p>${escapeXmlHtml(para)}</p>"
            }
        }

        return ExtractedNovelChapter(
            id = "kuro_ch_${chapterIndex}_${System.currentTimeMillis()}",
            chapterNumber = chapterIndex,
            title = decodeEntities(chapterTitle).trim().ifBlank { "Capítulo $chapterIndex" },
            htmlBody = htmlOut,
            plainPreview = textOnly.ifBlank { "[Capítulo ilustrado]" }.take(260),
            wordCount = words,
            selected = true
        )
    }

    internal fun htmlFragmentToCleanPlainText(rawHtml: String): String {
        val withBreaks = rawHtml
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|li|blockquote|h[1-6]|pre|tr|section)>""", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("""<(?:hr)\s*/?>""", RegexOption.IGNORE_CASE), "\n\n* * *\n\n")
            .replace(Regex("""<[^>]+>"""), "")
        return decodeEntities(withBreaks)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("""[ \t\u00A0]+"""), " ")
            .replace(Regex(""" *\n *"""), "\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    internal fun extractBalancedBlockByMarker(html: String, markers: List<String>): String? {
        for (marker in markers) {
            val markerPattern = Regex.escape(marker).replace("\\ ", "\\s+")
            val attrRegex = Regex(
                """<(div|article|section|main|ul|ol|blockquote|dl|tbody|table|p|span|form)\b[^>]*\b(?:id|class)\s*=\s*(?:"[^"]*(?<![a-z0-9.])$markerPattern(?![a-z0-9.])[^"]*"|'[^']*(?<![a-z0-9.])$markerPattern(?![a-z0-9.])[^']*')[^>]*>""",
                setOf(RegexOption.IGNORE_CASE)
            )
            var bestCandidate: String? = null
            var bestTextLen = -1
            for (match in attrRegex.findAll(html)) {
                val tagName = match.groupValues[1].lowercase(Locale.ROOT)
                val bodyStart = match.range.last + 1
                val openPrefix = "<$tagName"
                val closeTag = "</$tagName>"
                var depth = 1
                var cursor = bodyStart
                var extracted: String? = null
                while (depth > 0 && cursor < html.length) {
                    var nextOpen = html.indexOf(openPrefix, cursor, ignoreCase = true)
                    while (nextOpen >= 0) {
                        val afterIdx = nextOpen + openPrefix.length
                        val nextCh = if (afterIdx < html.length) html[afterIdx] else '>'
                        if (nextCh == '>' || nextCh == '/' || nextCh.isWhitespace()) break
                        nextOpen = html.indexOf(openPrefix, afterIdx, ignoreCase = true)
                    }
                    val nextClose = html.indexOf(closeTag, cursor, ignoreCase = true)
                    if (nextClose < 0) break
                    if (nextOpen in 0 until nextClose) {
                        depth++
                        cursor = nextOpen + openPrefix.length
                    } else {
                        depth--
                        if (depth == 0) {
                            extracted = html.substring(bodyStart, nextClose)
                            break
                        }
                        cursor = nextClose + closeTag.length
                    }
                }
                if (!extracted.isNullOrBlank()) {
                    val textLen = extracted.replace(Regex("""<[^>]+>"""), " ").trim().length
                    if (textLen > bestTextLen) {
                        bestTextLen = textLen
                        bestCandidate = extracted
                    }
                    // If substantial text or anchor links already found, no need to scan huge remainder
                    if (textLen >= 160 || extracted.contains("<a ", ignoreCase = true)) {
                        return extracted
                    }
                }
            }
            if (bestCandidate != null) return bestCandidate
        }
        return null
    }

    internal fun extractTitleTag(html: String): String =
        Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtmlText).orEmpty()

    internal fun extractMetaContent(html: String, key: String): String {
        val esc = Regex.escape(key)
        val r1 = Regex("""<meta[^>]+(?:property|name)=["']$esc["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val r2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$esc["']""", RegexOption.IGNORE_CASE)
        val raw = r1.find(html)?.groupValues?.getOrNull(1) ?: r2.find(html)?.groupValues?.getOrNull(1).orEmpty()
        return decodeEntities(raw).trim()
    }

    internal fun extractRegexText(html: String, pattern: String): String =
        Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtmlText).orEmpty()

    internal fun stripHtmlText(raw: String): String =
        decodeEntities(raw.replace(Regex("""<[^>]+>"""), " "))
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun escapeXmlHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it != "null" }?.trim().orEmpty()

    private fun JsonObject.intVal(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull ?: this[key]?.jsonPrimitive?.contentOrNull?.toIntOrNull() }.getOrNull()

    private fun JsonObject.boolVal(key: String): Boolean? =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()

    private fun findJsonObjectByKey(root: JsonElement?, targetKey: String, depth: Int = 0): JsonObject? {
        if (root == null || depth > 5) return null
        return when (root) {
            is JsonObject -> {
                if (root.containsKey(targetKey)) root
                else {
                    for (v in root.values) {
                        findJsonObjectByKey(v, targetKey, depth + 1)?.let { return it }
                    }
                    null
                }
            }
            is JsonArray -> {
                for (el in root.take(8)) {
                    findJsonObjectByKey(el, targetKey, depth + 1)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    private fun extractBalancedJsonObjectAroundKey(html: String, keyName: String): String? {
        val idx = html.indexOf("\"$keyName\"", ignoreCase = false)
        if (idx < 0) return null
        var openBrace = -1
        var depthBack = 0
        var p = idx - 1
        val lowerBound = (idx - 120_000).coerceAtLeast(0)
        while (p >= lowerBound) {
            when (html[p]) {
                '}' -> depthBack++
                '{' -> {
                    if (depthBack == 0) {
                        openBrace = p
                        break
                    } else depthBack--
                }
            }
            p--
        }
        if (openBrace < 0) return null
        var depth = 0
        var inStr = false
        var esc = false
        val upperBound = (openBrace + 1_200_000).coerceAtMost(html.length)
        for (i in openBrace until upperBound) {
            val c = html[i]
            if (inStr) {
                if (esc) esc = false
                else if (c == '\\') esc = true
                else if (c == '"') inStr = false
            } else {
                when (c) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return html.substring(openBrace, i + 1)
                    }
                }
            }
        }
        return null
    }
}

