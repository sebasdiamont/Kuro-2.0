package com.example.data.music

import android.content.Context
import com.example.data.web.OnlineVideoDownloaderService
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Kuro Music-adapted YouTube Music Innertube + Stream Resolver client for Kuro Library 2.0.
 * Handles session visitorData, Home feed + chips + continuation, Explore moods & genres,
 * live Search & suggestions, Album/Artist/Playlist detail pages, Up-Next Radio queues,
 * YouTube Music lyrics, and multi-client live audio stream URL resolution.
 */
class KuroMusicInnertubeService(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val visitorMutex = Mutex()
    @Volatile
    private var cachedVisitorData: String? = null

    private data class CachedStream(val url: String, val expiresAtMs: Long)
    private val streamCache = ConcurrentHashMap<String, CachedStream>()

    companion object {
        private const val YTM_WEB_REMIX_VERSION = "1.20241127.01.00"
        private const val ANDROID_MUSIC_VERSION = "7.29.52"
        private const val IOS_MUSIC_VERSION = "7.29"
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
        private const val ANDROID_MUSIC_UA =
            "com.google.android.apps.youtube.music/7.29.52 (Linux; U; Android 14; en_US) gzip"
        private const val IOS_UA =
            "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1 like Mac OS X)"
    }

    // -------------------------------------------------------------------------
    // JSON Helpers
    // -------------------------------------------------------------------------

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(key: String): String =
        asObj()?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()

    private fun JsonElement?.longVal(key: String, fallback: Long = 0L): Long =
        asObj()?.get(key)?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() } ?: fallback

    private fun JsonElement?.intVal(key: String, fallback: Int = 0): Int =
        asObj()?.get(key)?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() } ?: fallback

    private fun runsText(el: JsonElement?): String {
        val obj = el.asObj() ?: return ""
        val simple = obj.str("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj["runs"].asArr() ?: return ""
        return runs.mapNotNull { it.asObj()?.str("text") }.joinToString("")
    }

    private fun bestThumbUrl(el: JsonElement?): String {
        val obj = el.asObj() ?: return ""
        val arr = obj["thumbnails"].asArr()
            ?: obj["thumbnail"].asObj()?.get("thumbnails").asArr()
            ?: obj["thumbnailRenderer"].asObj()?.get("musicThumbnailRenderer").asObj()
                ?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj["thumbnailRenderer"].asObj()?.get("musicAnimatedThumbnailRenderer").asObj()
                ?.get("backupRenderer").asObj()?.get("musicThumbnailRenderer").asObj()
                ?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj.get("musicThumbnailRenderer").asObj()?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj.get("thumbnailRenderer").asObj()?.get("thumbnails").asArr()
            ?: obj.get("thumbnail").asObj()?.get("musicThumbnailRenderer").asObj()?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj.get("thumbnail").asObj()?.get("thumbnailRenderer").asObj()?.get("thumbnails").asArr()
            ?: return ""
        val raw = arr.lastOrNull()?.asObj()?.str("url").orEmpty()
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http") -> upscaleGoogleThumb(raw)
            else -> raw
        }
    }

    private fun upscaleGoogleThumb(url: String): String {
        return url.replace(Regex("""=w\d+-h\d+[^&\s]*"""), "=w544-h544-l90-rj")
    }

    private fun parseDurationSec(raw: String): Long {
        val parts = raw.trim().split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    }

    private fun hasExplicitBadge(renderer: JsonObject?): Boolean {
        if (renderer == null) return false
        val badges = renderer["badges"].asArr() ?: return false
        return badges.any { b ->
            val iconType = b.asObj()?.get("musicInlineBadgeRenderer").asObj()
                ?.get("icon").asObj()?.str("iconType").orEmpty()
            iconType.contains("EXPLICIT", ignoreCase = true)
        }
    }

    // -------------------------------------------------------------------------
    // Visitor ID + Innertube HTTP Transport
    // -------------------------------------------------------------------------

    private suspend fun ensureVisitorData(forceRefresh: Boolean = false): String {
        if (!forceRefresh) {
            cachedVisitorData?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return visitorMutex.withLock {
            if (!forceRefresh) {
                cachedVisitorData?.takeIf { it.isNotBlank() }?.let { return@withLock it }
            }
            val minted = runCatching {
                val bodyJson = buildJsonObject {
                    put("context", buildWebRemixContext(null))
                }.toString()
                val resp = postInnertube("https://music.youtube.com/youtubei/v1/visitor_id?prettyPrint=false", bodyJson)
                val parsed = resp?.let { json.parseToJsonElement(it).asObj() }
                parsed?.get("responseContext").asObj()?.str("visitorData")
                    ?.takeIf { it.isNotBlank() }
                    ?: runCatching {
                        val req = Request.Builder()
                            .url("https://music.youtube.com/")
                            .header("User-Agent", WEB_UA)
                            .get()
                            .build()
                        http.newCall(req).execute().use { r ->
                            val html = r.body?.string().orEmpty()
                            Regex("\"VISITOR_DATA\"\\s*:\\s*\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1).orEmpty()
                        }
                    }.getOrDefault("")
            }.getOrDefault("")
            if (minted.isNotBlank()) cachedVisitorData = minted
            minted
        }
    }

    private fun buildWebRemixContext(visitor: String?): JsonObject {
        val lang = Locale.getDefault().language.ifBlank { "es" }
        val country = Locale.getDefault().country.ifBlank { "US" }
        return buildJsonObject {
            put("client", buildJsonObject {
                put("clientName", "WEB_REMIX")
                put("clientVersion", YTM_WEB_REMIX_VERSION)
                put("hl", lang)
                put("gl", country)
                if (!visitor.isNullOrBlank()) put("visitorData", visitor)
            })
        }
    }

    private fun postInnertube(
        url: String,
        bodyJson: String,
        userAgent: String = WEB_UA,
        clientNameHeader: String = "67",
        clientVersionHeader: String = YTM_WEB_REMIX_VERSION,
        visitorData: String? = null
    ): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", userAgent)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", clientNameHeader)
            .header("X-YouTube-Client-Version", clientVersionHeader)
        if (!visitorData.isNullOrBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }
        return runCatching {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun collectRenderers(root: JsonElement?, keyName: String): List<JsonObject> {
        val out = ArrayList<JsonObject>()
        fun walk(el: JsonElement?) {
            when (el) {
                is JsonObject -> {
                    el[keyName]?.asObj()?.let { out.add(it) }
                    for ((_, v) in el) walk(v)
                }
                is JsonArray -> for (child in el) walk(child)
                else -> Unit
            }
        }
        walk(root)
        return out
    }

    // -------------------------------------------------------------------------
    // 1. Kuro Music Home Feed (Chips + Speed Dial + Shelves + Continuation)
    // -------------------------------------------------------------------------

    suspend fun fetchHomeFeed(
        chipParams: String? = null,
        continuation: String? = null
    ): Result<KuroMusicHomeFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                if (!continuation.isNullOrBlank()) {
                    put("continuation", continuation)
                } else {
                    put("browseId", "FEmusic_home")
                    if (!chipParams.isNullOrBlank()) put("params", chipParams)
                }
            }.toString()

            val url = if (!continuation.isNullOrBlank()) {
                "https://music.youtube.com/youtubei/v1/browse?ctoken=$continuation&continuation=$continuation&prettyPrint=false"
            } else {
                "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
            }

            val raw = postInnertube(url, payload, visitorData = visitor)
                ?: throw IllegalStateException("No se pudo conectar con YouTube Music.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de YouTube Music.")

            val chips = parseHomeChips(root)
            val shelves = parseCarouselAndPlainShelves(root)
            val nextToken = extractContinuationToken(root)
            KuroMusicHomeFeed(chips = chips, shelves = shelves, continuationToken = nextToken)
        }
    }

    private fun parseHomeChips(root: JsonObject): List<KuroMusicHomeChip> {
        val chipRenderers = collectRenderers(root, "chipCloudChipRenderer")
        return chipRenderers.mapNotNull { chip ->
            val title = runsText(chip["text"]).trim()
            val browseEp = chip["navigationEndpoint"].asObj()?.get("browseEndpoint").asObj() ?: return@mapNotNull null
            val params = browseEp.str("params")
            val browseId = browseEp.str("browseId").ifBlank { "FEmusic_home" }
            if (title.isBlank() || params.isBlank()) return@mapNotNull null
            KuroMusicHomeChip(title = title, browseId = browseId, params = params)
        }.distinctBy { it.params }
    }

    private fun parseCarouselAndPlainShelves(root: JsonElement): List<KuroMusicHomeShelf> {
        val out = ArrayList<KuroMusicHomeShelf>()
        val carousels = collectRenderers(root, "musicCarouselShelfRenderer")
        for (carousel in carousels) {
            val header = carousel["header"].asObj()?.get("musicCarouselShelfBasicHeaderRenderer").asObj()
            val title = runsText(header?.get("title")).ifBlank { "Recomendados" }
            val subtitle = runsText(header?.get("strapline"))
            val headerBrowse = header?.get("moreContentButton").asObj()
                ?.get("buttonRenderer").asObj()
                ?.get("navigationEndpoint").asObj()
                ?.get("browseEndpoint").asObj()
            val browseId = headerBrowse?.str("browseId")?.takeIf { it.isNotBlank() }
            val params = headerBrowse?.str("params")?.takeIf { it.isNotBlank() }

            val contents = carousel["contents"].asArr() ?: continue
            val items = contents.mapNotNull { parseCarouselEntry(it) }
            if (items.isNotEmpty()) {
                val hasSongsOnly = items.all { it.isSong }
                out.add(
                    KuroMusicHomeShelf(
                        title = title,
                        subtitle = subtitle,
                        items = items,
                        isQuickPicks = hasSongsOnly && items.size >= 4,
                        browseId = browseId,
                        params = params
                    )
                )
            }
        }
        return out
    }

    private fun parseCarouselEntry(el: JsonElement): KuroMusicShelfItem? {
        val obj = el.asObj() ?: return null
        obj["musicResponsiveListItemRenderer"].asObj()?.let { r ->
            return parseResponsiveListItemToShelf(r)
        }
        val twoRow = obj["musicTwoRowItemRenderer"].asObj() ?: return null
        val title = runsText(twoRow["title"]).trim()
        if (title.isBlank()) return null
        val subtitle = runsText(twoRow["subtitle"]).trim()
        val thumb = bestThumbUrl(twoRow)
        val nav = twoRow["navigationEndpoint"].asObj()
        val videoId = nav?.get("watchEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
            ?: nav?.get("watchPlaylistEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
        val browseEp = nav?.get("browseEndpoint").asObj()
        val browseId = browseEp?.str("browseId")?.takeIf { it.isNotBlank() }
        val params = browseEp?.str("params")?.takeIf { it.isNotBlank() }
        val pageType = browseEp?.get("browseEndpointContextSupportedConfigs").asObj()
            ?.get("browseEndpointContextMusicConfig").asObj()?.str("pageType").orEmpty()
        val isArtist = pageType.contains("ARTIST", ignoreCase = true) ||
            (browseId?.startsWith("UC") == true)
        return KuroMusicShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            videoId = videoId,
            browseId = browseId,
            params = params,
            isArtist = isArtist,
            isExplicit = hasExplicitBadge(twoRow)
        )
    }

    private fun parseResponsiveListItemToShelf(r: JsonObject): KuroMusicShelfItem? {
        val cols = r["flexColumns"].asArr().orEmpty()
        val col0Runs = cols.getOrNull(0).asObj()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObj()
            ?.get("text").asObj()
        val title = runsText(col0Runs).trim()
        if (title.isBlank()) return null

        val col1Text = runsText(
            cols.getOrNull(1).asObj()?.get("musicResponsiveListItemFlexColumnRenderer").asObj()?.get("text")
        ).trim()
        val col2Text = runsText(
            cols.getOrNull(2).asObj()?.get("musicResponsiveListItemFlexColumnRenderer").asObj()?.get("text")
        ).trim()

        val videoId = r["playlistItemData"].asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
            ?: col0Runs?.get("runs").asArr()?.firstOrNull()?.asObj()
                ?.get("navigationEndpoint").asObj()?.get("watchEndpoint").asObj()?.str("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: r["overlay"].asObj()?.get("musicItemThumbnailOverlayRenderer").asObj()
                ?.get("content").asObj()?.get("musicPlayButtonRenderer").asObj()
                ?.get("playNavigationEndpoint").asObj()?.get("watchEndpoint").asObj()?.str("videoId")
                ?.takeIf { it.isNotBlank() }

        val browseEp = r["navigationEndpoint"].asObj()?.get("browseEndpoint").asObj()
        val browseId = browseEp?.str("browseId")?.takeIf { it.isNotBlank() }
        val durationSec = listOf(col1Text, col2Text)
            .flatMap { it.split("•") }
            .map { parseDurationSec(it.trim()) }
            .firstOrNull { it > 0L } ?: 0L

        val subtitle = listOf(col1Text, col2Text).filter { it.isNotBlank() }.joinToString(" • ")
        val resolvedThumb = bestThumbUrl(r["thumbnail"]).ifBlank {
            videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }.orEmpty()
        }
        return KuroMusicShelfItem(
            title = title,
            subtitle = subtitle,
            thumbnailUrl = resolvedThumb,
            videoId = videoId,
            browseId = browseId,
            isArtist = browseId?.startsWith("UC") == true,
            isExplicit = hasExplicitBadge(r),
            durationSec = durationSec
        )
    }

    private fun extractContinuationToken(root: JsonElement): String? {
        val conts = collectRenderers(root, "nextContinuationData")
        return conts.firstOrNull()?.str("continuation")?.takeIf { it.isNotBlank() }
    }

    // -------------------------------------------------------------------------
    // 2. Kuro Music Explore (Moods & Genres)
    // -------------------------------------------------------------------------

    suspend fun fetchExploreMoodsAndGenres(): Result<List<KuroMusicMoodSection>> = withContext(Dispatchers.IO) {
        runCatching {
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("browseId", "FEmusic_moods_and_genres")
            }.toString()
            val raw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", payload, visitorData = visitor)
                ?: throw IllegalStateException("No se pudieron cargar los géneros y estados de ánimo.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de Explorar.")

            val grids = collectRenderers(root, "gridRenderer")
            val sections = ArrayList<KuroMusicMoodSection>()
            for (grid in grids) {
                val sectionTitle = runsText(
                    grid["header"].asObj()?.get("gridHeaderRenderer").asObj()?.get("title")
                ).ifBlank { "Estados de ánimo y géneros" }
                val buttons = grid["items"].asArr().orEmpty().mapNotNull { el ->
                    val btn = el.asObj()?.get("musicNavigationButtonRenderer").asObj() ?: return@mapNotNull null
                    val label = runsText(btn["buttonText"]).trim()
                    val ep = btn["clickCommand"].asObj()?.get("browseEndpoint").asObj() ?: return@mapNotNull null
                    val bId = ep.str("browseId")
                    val params = ep.str("params")
                    if (label.isBlank() || bId.isBlank()) return@mapNotNull null
                    val stripe = btn["solid"].asObj()?.get("leftStripeColor")?.let {
                        runCatching { it.jsonPrimitive.longOrNull }.getOrNull()
                    }
                    KuroMusicMoodGenre(
                        title = label,
                        browseId = bId,
                        params = params,
                        stripeColorLong = stripe,
                        thumbnailUrl = null
                    )
                }
                if (buttons.isNotEmpty()) {
                    sections.add(KuroMusicMoodSection(title = sectionTitle, items = buttons))
                }
            }

            if (sections.isEmpty()) {
                val fallbackButtons = collectRenderers(root, "musicNavigationButtonRenderer").mapNotNull { btn ->
                    val label = runsText(btn["buttonText"]).trim()
                    val ep = btn["clickCommand"].asObj()?.get("browseEndpoint").asObj() ?: return@mapNotNull null
                    val bId = ep.str("browseId")
                    val params = ep.str("params")
                    if (label.isBlank() || bId.isBlank()) return@mapNotNull null
                    val stripe = btn["solid"].asObj()?.get("leftStripeColor")?.let {
                        runCatching { it.jsonPrimitive.longOrNull }.getOrNull()
                    }
                    KuroMusicMoodGenre(title = label, browseId = bId, params = params, stripeColorLong = stripe)
                }
                if (fallbackButtons.isNotEmpty()) {
                    sections.add(KuroMusicMoodSection("Estados de ánimo y géneros", fallbackButtons))
                }
            }
            sections
        }
    }

    suspend fun fetchMoodDetailShelves(browseId: String, params: String): Result<List<KuroMusicHomeShelf>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val visitor = ensureVisitorData()
                val payload = buildJsonObject {
                    put("context", buildWebRemixContext(visitor))
                    put("browseId", browseId)
                    if (params.isNotBlank()) put("params", params)
                }.toString()
                val raw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", payload, visitorData = visitor)
                    ?: throw IllegalStateException("No se pudo abrir esta categoría.")
                val root = json.parseToJsonElement(raw).asObj()
                    ?: throw IllegalStateException("Respuesta inválida de categoría.")
                val carousels = parseCarouselAndPlainShelves(root)
                if (carousels.isNotEmpty()) return@runCatching carousels
                val gridItems = collectRenderers(root, "musicTwoRowItemRenderer").mapNotNull { twoRow ->
                    val title = runsText(twoRow["title"]).trim()
                    if (title.isBlank()) return@mapNotNull null
                    val nav = twoRow["navigationEndpoint"].asObj()
                    KuroMusicShelfItem(
                        title = title,
                        subtitle = runsText(twoRow["subtitle"]).trim(),
                        thumbnailUrl = bestThumbUrl(twoRow),
                        videoId = nav?.get("watchEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() },
                        browseId = nav?.get("browseEndpoint").asObj()?.str("browseId")?.takeIf { it.isNotBlank() },
                        params = nav?.get("browseEndpoint").asObj()?.str("params")?.takeIf { it.isNotBlank() }
                    )
                }
                if (gridItems.isNotEmpty()) listOf(KuroMusicHomeShelf("Playlists destacadas", items = gridItems)) else emptyList()
            }
        }

    // -------------------------------------------------------------------------
    // 3. Kuro Music Search + Suggestions
    // -------------------------------------------------------------------------

    suspend fun fetchSearchSuggestions(query: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = query.trim()
            if (clean.length < 2) return@runCatching emptyList()
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("input", clean)
            }.toString()
            val raw = postInnertube(
                "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?prettyPrint=false",
                payload,
                visitorData = visitor
            ) ?: return@runCatching emptyList()
            val root = json.parseToJsonElement(raw).asObj() ?: return@runCatching emptyList()
            collectRenderers(root, "searchSuggestionRenderer").mapNotNull { r ->
                runsText(r["suggestion"]).trim().takeIf { it.isNotBlank() }
            }.distinct().take(8)
        }
    }

    suspend fun searchKuro Music(
        rawQuery: String,
        filter: KuroMusicSearchFilter
    ): Result<KuroMusicSearchResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val query = rawQuery.trim()
            if (query.isBlank()) return@runCatching KuroMusicSearchResponse()

            if (query.contains("youtube.com/") || query.contains("youtu.be/") || query.contains("music.youtube.com/")) {
                val downloader = MusicDownloaderService(appContext, MusicLibraryManager(appContext))
                val direct = downloader.searchMusic(query, null).getOrDefault(emptyList())
                val top = direct.firstOrNull()?.let { r ->
                    KuroMusicShelfItem(
                        title = r.title,
                        subtitle = r.artist,
                        thumbnailUrl = r.thumbnailUrl,
                        videoId = r.id.takeIf { r.type == MusicSearchResultType.TRACK },
                        browseId = r.browseId.takeIf { it.isNotBlank() },
                        durationSec = r.durationSec
                    )
                }
                return@runCatching KuroMusicSearchResponse(topResult = top, results = direct)
            }

            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("query", query)
                filter.ytmParams?.let { put("params", it) }
            }.toString()
            val raw = postInnertube("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", payload, visitorData = visitor)
                ?: throw IllegalStateException("No se pudo buscar en YouTube Music.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de búsqueda.")

            // Parse Top Result card if present
            val card = collectRenderers(root, "musicCardShelfRenderer").firstOrNull()
            val topResult = card?.let { c ->
                val title = runsText(c["title"]).trim()
                val subtitle = runsText(c["subtitle"]).trim()
                val nav = c["onTap"].asObj()
                val vid = nav?.get("watchEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
                val bId = nav?.get("browseEndpoint").asObj()?.str("browseId")?.takeIf { it.isNotBlank() }
                if (title.isNotBlank() && (!vid.isNullOrBlank() || !bId.isNullOrBlank())) {
                    KuroMusicShelfItem(
                        title = title,
                        subtitle = subtitle,
                        thumbnailUrl = bestThumbUrl(c["thumbnail"]),
                        videoId = vid,
                        browseId = bId,
                        isArtist = bId?.startsWith("UC") == true
                    )
                } else null
            }

            val parsedRows = ArrayList<MusicSearchResult>()
            val seenKeys = HashSet<String>()
            val listItems = collectRenderers(root, "musicResponsiveListItemRenderer")
            for (item in listItems) {
                val cols = item["flexColumns"].asArr() ?: continue
                val col0Text = cols.getOrNull(0).asObj()
                    ?.get("musicResponsiveListItemFlexColumnRenderer").asObj()?.get("text")
                val title = runsText(col0Text).trim()
                if (title.isBlank()) continue

                val col1Text = runsText(
                    cols.getOrNull(1).asObj()?.get("musicResponsiveListItemFlexColumnRenderer").asObj()?.get("text")
                ).trim()
                val col2Text = runsText(
                    cols.getOrNull(2).asObj()?.get("musicResponsiveListItemFlexColumnRenderer").asObj()?.get("text")
                ).trim()

                val videoId = item["playlistItemData"].asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
                    ?: item["overlay"].asObj()?.get("musicItemThumbnailOverlayRenderer").asObj()
                        ?.get("content").asObj()?.get("musicPlayButtonRenderer").asObj()
                        ?.get("playNavigationEndpoint").asObj()?.get("watchEndpoint").asObj()?.str("videoId")
                        ?.takeIf { it.isNotBlank() }

                val browseEp = item["navigationEndpoint"].asObj()?.get("browseEndpoint").asObj()
                val browseId = browseEp?.str("browseId")?.takeIf { it.isNotBlank() }
                val pageType = browseEp?.get("browseEndpointContextSupportedConfigs").asObj()
                    ?.get("browseEndpointContextMusicConfig").asObj()?.str("pageType").orEmpty()

                val thumb = bestThumbUrl(item["thumbnail"])
                val parts = col1Text.split("•").map { it.trim() }.filter { it.isNotBlank() }
                val durFromCol = (parts + col2Text.split("•").map { it.trim() })
                    .mapNotNull { seg -> parseDurationSec(seg).takeIf { it > 0L }?.let { seg to it } }
                    .firstOrNull()

                if (!videoId.isNullOrBlank()) {
                    if (!seenKeys.add("v:$videoId")) continue
                    val artist = parts.firstOrNull {
                        !it.equals("Song", true) && !it.equals("Canción", true) &&
                            !it.equals("Video", true) && !it.equals("Vídeo", true) &&
                            parseDurationSec(it) == 0L
                    } ?: "Artista desconocido"
                    val album = parts.dropWhile { it == artist }.firstOrNull {
                        parseDurationSec(it) == 0L && !it.contains("views", true) && !it.contains("reproducciones", true)
                    }.orEmpty()
                    parsedRows.add(
                        MusicSearchResult(
                            id = videoId,
                            title = title,
                            artist = artist,
                            album = album,
                            durationSec = durFromCol?.second ?: 0L,
                            durationText = durFromCol?.first.orEmpty(),
                            thumbnailUrl = thumb,
                            sourceUrl = "https://music.youtube.com/watch?v=$videoId",
                            type = MusicSearchResultType.TRACK,
                            isExplicit = hasExplicitBadge(item)
                        )
                    )
                } else if (!browseId.isNullOrBlank()) {
                    if (!seenKeys.add("b:$browseId")) continue
                    val rType = when {
                        pageType.contains("ARTIST", true) || browseId.startsWith("UC") -> MusicSearchResultType.ARTIST
                        pageType.contains("ALBUM", true) || browseId.startsWith("MPREb_") -> MusicSearchResultType.ALBUM
                        else -> MusicSearchResultType.PLAYLIST
                    }
                    val artistName = parts.firstOrNull {
                        !it.equals("Album", true) && !it.equals("Álbum", true) &&
                            !it.equals("Playlist", true) && !it.equals("Artist", true) &&
                            !it.equals("Artista", true) && !it.equals("EP", true) &&
                            !it.equals("Single", true) && !it.equals("Sencillo", true)
                    } ?: col1Text.ifBlank { "YouTube Music" }
                    parsedRows.add(
                        MusicSearchResult(
                            id = browseId,
                            title = title,
                            artist = artistName,
                            thumbnailUrl = thumb,
                            sourceUrl = "https://music.youtube.com/browse/$browseId",
                            type = rType,
                            browseId = browseId
                        )
                    )
                }
            }
            KuroMusicSearchResponse(topResult = topResult, results = parsedRows)
        }
    }

    // -------------------------------------------------------------------------
    // 4. Kuro Music Detail Page (Album / Playlist / Artist)
    // -------------------------------------------------------------------------

    suspend fun fetchDetailPage(browseId: String): Result<KuroMusicDetailPage> = withContext(Dispatchers.IO) {
        runCatching {
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("browseId", browseId)
            }.toString()
            val raw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", payload, visitorData = visitor)
                ?: throw IllegalStateException("No se pudo abrir la página del contenido.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de detalle.")

            val isArtist = browseId.startsWith("UC")
            val isAlbum = browseId.startsWith("MPREb_") || browseId.startsWith("OLAK5uy_")

            val detailHeader = collectRenderers(root, "musicResponsiveHeaderRenderer").firstOrNull()
                ?: collectRenderers(root, "musicDetailHeaderRenderer").firstOrNull()
                ?: collectRenderers(root, "musicImmersiveHeaderRenderer").firstOrNull()

            val headerTitle = runsText(detailHeader?.get("title")).trim().ifBlank {
                if (isArtist) "Artista" else if (isAlbum) "Álbum" else "Playlist"
            }
            val headerSubtitle = runsText(detailHeader?.get("subtitle")).trim().ifBlank {
                runsText(detailHeader?.get("straplineTextOne")).trim()
            }
            val headerDesc = runsText(detailHeader?.get("description")).trim().ifBlank {
                runsText(
                    detailHeader?.get("description")?.asObj()?.get("musicDescriptionShelfRenderer")?.asObj()?.get("description")
                ).trim()
            }
            val headerThumb = bestThumbUrl(detailHeader?.get("thumbnail")).ifBlank {
                bestThumbUrl(detailHeader?.get("foregroundThumbnail"))
            }

            val tracks = ArrayList<MusicSearchResult>()
            val seenIds = HashSet<String>()
            val rows = collectRenderers(root, "musicResponsiveListItemRenderer")
            for (r in rows) {
                val shelfItem = parseResponsiveListItemToShelf(r) ?: continue
                val vid = shelfItem.videoId ?: continue
                if (!seenIds.add(vid)) continue
                val artistLabel = shelfItem.subtitle.substringBefore("•").trim()
                    .takeIf { it.isNotBlank() && parseDurationSec(it) == 0L }
                    ?: headerSubtitle.substringAfter("•").substringBefore("•").trim().ifBlank { headerTitle }
                tracks.add(
                    MusicSearchResult(
                        id = vid,
                        title = shelfItem.title,
                        artist = artistLabel,
                        album = if (isAlbum) headerTitle else "",
                        durationSec = shelfItem.durationSec,
                        durationText = if (shelfItem.durationSec > 0L) "%d:%02d".format(shelfItem.durationSec / 60L, shelfItem.durationSec % 60L) else "",
                        thumbnailUrl = shelfItem.thumbnailUrl.ifBlank { headerThumb },
                        sourceUrl = "https://music.youtube.com/watch?v=$vid",
                        type = MusicSearchResultType.TRACK,
                        isExplicit = shelfItem.isExplicit
                    )
                )
            }

            val sections = parseCarouselAndPlainShelves(root)
            KuroMusicDetailPage(
                browseId = browseId,
                title = headerTitle,
                subtitle = headerSubtitle,
                description = headerDesc,
                thumbnailUrl = headerThumb.ifBlank { tracks.firstOrNull()?.thumbnailUrl.orEmpty() },
                isArtist = isArtist,
                isAlbum = isAlbum,
                isPlaylist = !isArtist && !isAlbum,
                tracks = tracks,
                sections = sections
            )
        }
    }

    // -------------------------------------------------------------------------
    // 5. Up-Next Radio Queue + YTM Lyrics
    // -------------------------------------------------------------------------

    suspend fun fetchUpNextRadio(videoId: String, playlistId: String? = null): Result<List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val visitor = ensureVisitorData()
                val payload = buildJsonObject {
                    put("context", buildWebRemixContext(visitor))
                    put("videoId", videoId)
                    put("isAudioOnly", true)
                    if (!playlistId.isNullOrBlank()) {
                        put("playlistId", playlistId)
                    } else {
                        put("playlistId", "RDAMVM$videoId")
                    }
                }.toString()
                val raw = postInnertube("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", payload, visitorData = visitor)
                    ?: return@runCatching emptyList()
                val root = json.parseToJsonElement(raw).asObj() ?: return@runCatching emptyList()
                val items = collectRenderers(root, "playlistPanelVideoRenderer")
                val out = ArrayList<MusicTrack>(items.size)
                val seen = HashSet<String>()
                seen.add(videoId)
                for (r in items) {
                    val vid = r.str("videoId")
                    if (vid.isBlank() || !seen.add(vid)) continue
                    val title = runsText(r["title"]).trim()
                    if (title.isBlank()) continue
                    val artist = runsText(r["longBylineText"]).substringBefore("•").trim()
                        .ifBlank { runsText(r["shortBylineText"]).substringBefore("•").trim() }
                        .ifBlank { "Artista desconocido" }
                    val durSec = parseDurationSec(runsText(r["lengthText"]))
                    val thumb = bestThumbUrl(r["thumbnail"])
                    out.add(
                        MusicTrack(
                            id = "stream_$vid",
                            title = title,
                            artist = artist,
                            album = "Radio Kuro Music",
                            durationMs = durSec * 1000L,
                            thumbnailUrl = thumb,
                            sourceUrl = "https://music.youtube.com/watch?v=$vid",
                            sourceVideoId = vid,
                            isExplicit = hasExplicitBadge(r),
                            isStreamOnly = true
                        )
                    )
                }
                out.take(25)
            }
        }

    suspend fun fetchYtMusicLyrics(videoId: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val visitor = ensureVisitorData()
            val nextPayload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("videoId", videoId)
                put("isAudioOnly", true)
            }.toString()
            val nextRaw = postInnertube("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", nextPayload, visitorData = visitor)
                ?: return@runCatching null
            val nextRoot = json.parseToJsonElement(nextRaw).asObj() ?: return@runCatching null
            val lyricsBrowseId = collectRenderers(nextRoot, "tabRenderer")
                .mapNotNull { tab ->
                    val bId = tab["endpoint"].asObj()?.get("browseEndpoint").asObj()?.str("browseId")
                    bId?.takeIf { it.startsWith("MPLYt") }
                }.firstOrNull() ?: return@runCatching null

            val browsePayload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("browseId", lyricsBrowseId)
            }.toString()
            val browseRaw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", browsePayload, visitorData = visitor)
                ?: return@runCatching null
            val browseRoot = json.parseToJsonElement(browseRaw).asObj() ?: return@runCatching null
            val shelf = collectRenderers(browseRoot, "musicDescriptionShelfRenderer").firstOrNull()
            runsText(shelf?.get("description")).trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    // -------------------------------------------------------------------------
    // 6. Multi-Client Live Audio Stream URL Resolver
    // -------------------------------------------------------------------------

    suspend fun resolvePlayableStreamUrl(videoId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val now = System.currentTimeMillis()
        streamCache[videoId]?.let { cached ->
            if (cached.expiresAtMs > now) return@withContext cached.url to "AAC"
        }

        val visitor = ensureVisitorData()
        val clientSpecs = listOf(
            Triple("ANDROID_MUSIC", ANDROID_MUSIC_VERSION, "21") to ANDROID_MUSIC_UA,
            Triple("IOS", IOS_MUSIC_VERSION, "5") to IOS_UA,
            Triple("ANDROID_VR", "1.60.19", "28") to "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        )

        for ((spec, ua) in clientSpecs) {
            val (cName, cVer, cId) = spec
            val payload = buildJsonObject {
                put("context", buildJsonObject {
                    put("client", buildJsonObject {
                        put("clientName", cName)
                        put("clientVersion", cVer)
                        put("hl", Locale.getDefault().language.ifBlank { "es" })
                        put("gl", Locale.getDefault().country.ifBlank { "US" })
                        if (visitor.isNotBlank()) put("visitorData", visitor)
                        if (cName == "IOS") put("deviceModel", "iPhone16,2")
                    })
                })
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }.toString()

            val raw = postInnertube(
                url = "https://music.youtube.com/youtubei/v1/player?prettyPrint=false",
                bodyJson = payload,
                userAgent = ua,
                clientNameHeader = cId,
                clientVersionHeader = cVer,
                visitorData = visitor
            ) ?: continue

            val root = runCatching { json.parseToJsonElement(raw).asObj() }.getOrNull() ?: continue
            val streamingData = root["streamingData"].asObj() ?: continue
            val formats = (streamingData["adaptiveFormats"].asArr().orEmpty() + streamingData["formats"].asArr().orEmpty())
                .mapNotNull { it.asObj() }
                .filter { f ->
                    val mime = f.str("mimeType")
                    val url = f.str("url")
                    url.startsWith("http") && mime.startsWith("audio/", ignoreCase = true)
                }
                .sortedByDescending { f ->
                    val mime = f.str("mimeType")
                    val bitrate = f.intVal("bitrate", 0)
                    val bonus = if (mime.contains("mp4a", true)) 50_000 else 0
                    bitrate + bonus
                }

            val best = formats.firstOrNull()
            if (best != null) {
                val url = best.str("url")
                if (url.isNotBlank()) {
                    val codec = when {
                        best.str("mimeType").contains("opus", true) -> "Opus"
                        best.str("mimeType").contains("mp4a", true) -> "AAC"
                        else -> "Audio"
                    }
                    streamCache[videoId] = CachedStream(url, now + 45 * 60_000L)
                    return@withContext url to codec
                }
            }
        }

        // Failsafe: yt-dlp -g for age/signature/PoToken protected tracks
        val ytdlpUrl = runCatching {
            val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl("https://music.youtube.com/watch?v=$videoId")
            val req = YoutubeDLRequest(cleanUrl).apply {
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--get-url")
                addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            }
            val res = YoutubeDL.getInstance().execute(req)
            res.out.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("http") }
        }.getOrNull()

        if (!ytdlpUrl.isNullOrBlank()) {
            streamCache[videoId] = CachedStream(ytdlpUrl, now + 45 * 60_000L)
            return@withContext ytdlpUrl to "AAC"
        }
        null
    }

    private fun probeStreamUrl(url: String, ua: String): Boolean {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ua)
                .header("Range", "bytes=0-1")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                resp.code in 200..299 || resp.code == 206
            }
        }.getOrDefault(false)
    }
}
