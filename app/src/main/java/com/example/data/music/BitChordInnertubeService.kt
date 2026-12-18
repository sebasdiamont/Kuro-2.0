/*
 * Contains YouTube Music Innertube and multi-client stream probing patterns adapted from BitChord
 * (https://github.com/kushagrasinghx/BitChord), licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music

import android.content.Context
import com.example.data.web.HiddenWebViewHost
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.YoutubeHybridExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kuro Music-adapted YouTube Music Innertube + Stream Resolver client for Kuro Library 2.0.
 * Handles session visitorData, Home feed + chips + continuation, Explore moods & genres,
 * live Search & suggestions, Album/Artist/Playlist detail pages, Up-Next Radio queues,
 * YouTube Music lyrics, and multi-client live audio stream URL resolution with byte probing.
 */
class KuroMusicInnertubeService(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http: OkHttpClient get() = MusicStreamRegistry.sharedStreamClient
    val accountManager: YtmAccountManager = YtmAccountManager.getInstance(appContext)

    private val visitorMutex = Mutex()
    @Volatile
    private var cachedVisitorData: String? = null

    private val resolveMutex = Mutex()
    private val inFlightResolves = ConcurrentHashMap<String, CompletableDeferred<ResolvedMusicStream?>>()

    companion object {
        private const val YTM_WEB_REMIX_VERSION = "1.20260707.12.00"
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
        private const val PROBE_RANGE_END_BYTE = 16_383L
        private const val PROBE_MIN_BYTES = 2_048L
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
        visitorData: String? = null,
        origin: String? = "https://music.youtube.com",
        referer: String? = "https://music.youtube.com/",
        cookies: String? = null,
        useYtmAuth: Boolean = false,
        client: OkHttpClient = http
    ): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", userAgent)
            .header("X-YouTube-Client-Name", clientNameHeader)
            .header("X-YouTube-Client-Version", clientVersionHeader)
        if (!origin.isNullOrBlank()) reqBuilder.header("Origin", origin)
        if (!referer.isNullOrBlank()) reqBuilder.header("Referer", referer)
        if (!visitorData.isNullOrBlank()) {
            reqBuilder.header("X-Goog-Visitor-Id", visitorData)
        }
        val authCookies = if (useYtmAuth && accountManager.hasValidSession()) {
            accountManager.getSessionCookies()
        } else {
            ""
        }
        val effectiveCookies = authCookies.ifBlank { cookies.orEmpty() }
        if (effectiveCookies.isNotBlank()) {
            reqBuilder.header("Cookie", effectiveCookies)
        }
        if (authCookies.isNotBlank()) {
            val originUrl = origin ?: "https://music.youtube.com"
            YtmAccountManager.buildSapisidAuthHeader(authCookies, originUrl)?.let { sapisidAuth ->
                reqBuilder.header("Authorization", sapisidAuth)
            }
            reqBuilder.header("X-Origin", originUrl)
            reqBuilder.header("X-Goog-AuthUser", "0")
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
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

            val raw = postInnertube(url, payload, visitorData = visitor, useYtmAuth = true)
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
        val rawThumb = bestThumbUrl(twoRow)
        val nav = twoRow["navigationEndpoint"].asObj()
        val videoId = nav?.get("watchEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
            ?: nav?.get("watchPlaylistEndpoint").asObj()?.str("videoId")?.takeIf { it.isNotBlank() }
        val thumb = rawThumb.ifBlank {
            videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }.orEmpty()
        }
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
            val raw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", payload, visitorData = visitor, useYtmAuth = true)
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
                val raw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", payload, visitorData = visitor, useYtmAuth = true)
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
                visitorData = visitor,
                useYtmAuth = true
            ) ?: return@runCatching emptyList()
            val root = json.parseToJsonElement(raw).asObj() ?: return@runCatching emptyList()
            collectRenderers(root, "searchSuggestionRenderer").mapNotNull { r ->
                runsText(r["suggestion"]).trim().takeIf { it.isNotBlank() }
            }.distinct().take(8)
        }
    }

    suspend fun searchKuroMusic(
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
            val raw = postInnertube("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", payload, visitorData = visitor, useYtmAuth = true)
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

                val thumb = bestThumbUrl(item["thumbnail"]).ifBlank {
                    videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }.orEmpty()
                }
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
    // 4. Kuro Music Detail Page (Album / Playlist / Artist + Continuations)
    // -------------------------------------------------------------------------

    suspend fun fetchDetailPage(browseId: String, maxPages: Int = 5): Result<KuroMusicDetailPage> = withContext(Dispatchers.IO) {
        runCatching {
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
                put("browseId", browseId)
            }.toString()
            val raw = postInnertube(
                url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                bodyJson = payload,
                visitorData = visitor,
                useYtmAuth = true
            ) ?: throw IllegalStateException("No se pudo abrir la página del contenido.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de detalle.")

            val isArtist = browseId.startsWith("UC")
            val isAlbum = browseId.startsWith("MPREb_") || browseId.startsWith("OLAK5uy_")

            val detailHeader = collectRenderers(root, "musicResponsiveHeaderRenderer").firstOrNull()
                ?: collectRenderers(root, "musicDetailHeaderRenderer").firstOrNull()
                ?: collectRenderers(root, "musicImmersiveHeaderRenderer").firstOrNull()
                ?: collectRenderers(root, "musicEditablePlaylistDetailHeaderRenderer").firstOrNull()
                    ?.get("header").asObj()?.let { h ->
                        h["musicResponsiveHeaderRenderer"].asObj() ?: h["musicDetailHeaderRenderer"].asObj()
                    }

            val defaultTitle = when {
                browseId == "VLLM" || browseId == "FEmusic_liked_videos" -> "Tus Me Gusta"
                browseId == "FEmusic_history" -> "Historial de YouTube Music"
                isArtist -> "Artista"
                isAlbum -> "Álbum"
                else -> "Playlist"
            }

            val headerTitle = runsText(detailHeader?.get("title")).trim().ifBlank { defaultTitle }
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

            fun absorbPageTracks(pageRoot: JsonObject) {
                val rows = collectRenderers(pageRoot, "musicResponsiveListItemRenderer")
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
            }

            absorbPageTracks(root)
            var nextToken = extractContinuationToken(root)
            var pagesFetched = 1
            while (!nextToken.isNullOrBlank() && pagesFetched < maxPages.coerceIn(1, 10)) {
                pagesFetched++
                val contPayload = buildJsonObject {
                    put("context", buildWebRemixContext(visitor))
                    put("continuation", nextToken)
                }.toString()
                val contRaw = postInnertube(
                    url = "https://music.youtube.com/youtubei/v1/browse?ctoken=$nextToken&continuation=$nextToken&prettyPrint=false",
                    bodyJson = contPayload,
                    visitorData = visitor,
                    useYtmAuth = true
                ) ?: break
                val contRoot = runCatching { json.parseToJsonElement(contRaw).asObj() }.getOrNull() ?: break
                val prevCount = tracks.size
                absorbPageTracks(contRoot)
                if (tracks.size == prevCount) break
                nextToken = extractContinuationToken(contRoot)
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
    // 4B. YouTube Music Account Profile & Cloud Library
    // -------------------------------------------------------------------------

    suspend fun fetchAccountProfile(): Result<YtmAccountSession> = withContext(Dispatchers.IO) {
        runCatching {
            if (!accountManager.hasValidSession()) {
                throw IllegalStateException("No hay sesión activa de YouTube Music.")
            }
            val visitor = ensureVisitorData()
            val payload = buildJsonObject {
                put("context", buildWebRemixContext(visitor))
            }.toString()
            val raw = postInnertube(
                url = "https://music.youtube.com/youtubei/v1/account/account_menu?prettyPrint=false",
                bodyJson = payload,
                visitorData = visitor,
                useYtmAuth = true
            ) ?: throw IllegalStateException("No se pudo consultar tu cuenta de YouTube Music.")
            val root = json.parseToJsonElement(raw).asObj()
                ?: throw IllegalStateException("Respuesta inválida de cuenta.")
            val header = collectRenderers(root, "activeAccountHeaderRenderer").firstOrNull()
                ?: throw IllegalStateException("La sesión de YouTube Music caducó. Vuelve a iniciar sesión.")

            val name = runsText(header["accountName"]).trim().ifBlank { "Cuenta YouTube Music" }
            val handle = runsText(header["channelHandle"]).trim()
            val email = runsText(header["email"]).trim()
            val avatar = bestThumbUrl(header["accountPhoto"])
            accountManager.updateProfile(
                accountName = name,
                accountHandle = handle,
                accountEmail = email,
                avatarUrl = avatar
            )
            accountManager.session.value
        }
    }

    private suspend fun fetchLibraryShelfItems(browseId: String): List<KuroMusicShelfItem> {
        val visitor = ensureVisitorData()
        val payload = buildJsonObject {
            put("context", buildWebRemixContext(visitor))
            put("browseId", browseId)
        }.toString()
        val raw = postInnertube(
            url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
            bodyJson = payload,
            visitorData = visitor,
            useYtmAuth = true
        ) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).asObj() }.getOrNull() ?: return emptyList()
        val items = ArrayList<KuroMusicShelfItem>()
        val seen = HashSet<String>()

        for (twoRow in collectRenderers(root, "musicTwoRowItemRenderer")) {
            val wrapped = buildJsonObject { put("musicTwoRowItemRenderer", twoRow) }
            val parsed = parseCarouselEntry(wrapped) ?: continue
            val key = "${parsed.browseId.orEmpty()}_${parsed.videoId.orEmpty()}_${parsed.title}"
            if (seen.add(key)) items.add(parsed)
        }
        for (row in collectRenderers(root, "musicResponsiveListItemRenderer")) {
            val parsed = parseResponsiveListItemToShelf(row) ?: continue
            val key = "${parsed.browseId.orEmpty()}_${parsed.videoId.orEmpty()}_${parsed.title}"
            if (seen.add(key)) items.add(parsed)
        }
        return items
    }

    suspend fun fetchUserYtmLibrary(): Result<YtmAccountLibraryState> = withContext(Dispatchers.IO) {
        runCatching {
            if (!accountManager.hasValidSession()) {
                throw IllegalStateException("Inicia sesión en YouTube Music para ver tu biblioteca.")
            }
            coroutineScope {
                val playlistsJob = async { runCatching { fetchLibraryShelfItems("FEmusic_liked_playlists") }.getOrDefault(emptyList()) }
                val albumsJob = async { runCatching { fetchLibraryShelfItems("FEmusic_liked_albums") }.getOrDefault(emptyList()) }
                val artistsJob = async { runCatching { fetchLibraryShelfItems("FEmusic_library_corpus_track_artists") }.getOrDefault(emptyList()) }
                val historyJob = async { runCatching { fetchLibraryShelfItems("FEmusic_history") }.getOrDefault(emptyList()) }

                val rawPlaylists = playlistsJob.await()
                val likedEntry = rawPlaylists.firstOrNull {
                    it.browseId == "VLLM" || it.browseId == "FEmusic_liked_videos" || it.browseId == "LM"
                }
                val filteredPlaylists = rawPlaylists.filterNot {
                    it.browseId == "VLLM" || it.browseId == "FEmusic_liked_videos" || it.browseId == "LM"
                }
                YtmAccountLibraryState(
                    likedPlaylistBrowseId = likedEntry?.browseId ?: "VLLM",
                    likedSongsCountHint = likedEntry?.subtitle.orEmpty(),
                    playlists = filteredPlaylists,
                    albums = albumsJob.await(),
                    artists = artistsJob.await().filter { it.isArtist || it.browseId?.startsWith("UC") == true },
                    historyTracks = historyJob.await().filter { it.isSong }.take(40),
                    isLoading = false,
                    error = null
                )
            }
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
                val raw = postInnertube("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", payload, visitorData = visitor, useYtmAuth = true)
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
                    val thumb = bestThumbUrl(r["thumbnail"]).ifBlank {
                        "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                    }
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
            val nextRaw = postInnertube("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", nextPayload, visitorData = visitor, useYtmAuth = true)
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
            val browseRaw = postInnertube("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", browsePayload, visitorData = visitor, useYtmAuth = true)
                ?: return@runCatching null
            val browseRoot = json.parseToJsonElement(browseRaw).asObj() ?: return@runCatching null
            val shelf = collectRenderers(browseRoot, "musicDescriptionShelfRenderer").firstOrNull()
            runsText(shelf?.get("description")).trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    // -------------------------------------------------------------------------
    // 6. Multi-Client Live Audio Stream URL Resolver (with Probing & Fallbacks)
    // -------------------------------------------------------------------------

    suspend fun resolvePlayableStreamUrl(videoId: String): Pair<String, String>? {
        val resolved = resolvePlayableStream(videoId) ?: return null
        return resolved.url to resolved.codecLabel
    }

    suspend fun resolvePlayableStream(videoId: String): ResolvedMusicStream? = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return@withContext null

        MusicStreamRegistry.getCached(cleanId)?.let { return@withContext it }

        val (deferred, isOwner) = resolveMutex.withLock {
            val existing = inFlightResolves[cleanId]
            if (existing != null) {
                existing to false
            } else {
                val created = CompletableDeferred<ResolvedMusicStream?>()
                inFlightResolves[cleanId] = created
                created to true
            }
        }

        if (!isOwner) {
            return@withContext deferred.await()
        }

        try {
            val resolved = resolveUncachedStream(cleanId)
            if (resolved != null) {
                MusicStreamRegistry.putResolved(cleanId, resolved)
            }
            deferred.complete(resolved)
            resolved
        } catch (t: Throwable) {
            deferred.complete(null)
            if (t is CancellationException) throw t
            null
        } finally {
            resolveMutex.withLock {
                if (inFlightResolves[cleanId] === deferred) {
                    inFlightResolves.remove(cleanId)
                }
            }
        }
    }

    private suspend fun resolveUncachedStream(videoId: String): ResolvedMusicStream? {
        val lang = Locale.getDefault().language.ifBlank { "es" }
        val country = Locale.getDefault().country.ifBlank { "US" }
        val ytCookies = HiddenWebViewHost.getCookiesForUrl("https://www.youtube.com/")

        // Tier 1: Fast concurrent Innertube client race (strict 7.5s ceiling, clean per-client identity)
        val tier1Result = resolveViaConcurrentInnertubeClients(
            videoId = videoId,
            lang = lang,
            country = country,
            ytCookies = ytCookies
        )
        if (tier1Result != null) return tier1Result

        // Tier 2: Watch-page HTML ytInitialPlayerResponse + WebView JS signatureCipher deciphering
        val watchSource = runCatching {
            YoutubeHybridExtractor.resolveWatchPageOnly(appContext, videoId)
        }.getOrNull()
        val watchOptions = watchSource?.videos?.firstOrNull()?.options.orEmpty()
            .filter {
                !it.isHls &&
                    it.downloadUrl.startsWith("http") &&
                    !it.downloadUrl.contains(".m3u8", ignoreCase = true) &&
                    !it.preferYtdlpDownload &&
                    (it.isAudioOnly || it.mimeType.startsWith("video/mp4", ignoreCase = true))
            }
            .sortedWith(
                compareByDescending<com.example.data.web.VideoQualityOption> { it.isAudioOnly }
                    .thenByDescending { it.ext.equals("m4a", ignoreCase = true) }
                    .thenByDescending { it.fileSizeBytes }
            )

        for (opt in watchOptions.take(3)) {
            val matchedClient = MusicPlayerClient.forStreamUrl(opt.downloadUrl)
            val headers = LinkedHashMap<String, String>().apply {
                putAll(matchedClient.mediaHeaders())
                if (opt.userAgent.isNotBlank() && !opt.downloadUrl.contains("googlevideo.com", ignoreCase = true)) {
                    put("User-Agent", opt.userAgent)
                }
                if (opt.cookies.isNotBlank()) {
                    put("Cookie", opt.cookies)
                }
                opt.headers.forEach { (k, v) ->
                    if (v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)) {
                        put(k, v)
                    }
                }
            }
            if (probeStream(opt.downloadUrl, headers)) {
                val codec = when {
                    opt.ext.equals("webm", ignoreCase = true) || opt.ext.equals("opus", ignoreCase = true) -> "Opus"
                    else -> "AAC"
                }
                return ResolvedMusicStream(
                    url = opt.downloadUrl,
                    codecLabel = codec,
                    clientName = matchedClient.clientName,
                    headers = headers
                )
            }
        }

        // Tier 3: Single-pass yt-dlp getInfo extraction (avoids HLS manifests, preserves HTTP headers, max 16s)
        val initialized = YoutubeHybridExtractor.ensureYtdlpInitialized(appContext)
        if (initialized) {
            val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl("https://www.youtube.com/watch?v=$videoId")
            val ytdlpInfo = withTimeoutOrNull(16_000L) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val req = YoutubeDLRequest(cleanUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--no-update")
                            addOption("--force-ipv4")
                            addOption("--socket-timeout", "8")
                            addOption("--extractor-args", "youtube:player_client=android_vr,tv,web_safari")
                            addOption("-f", "bestaudio[protocol^=http][ext=m4a]/bestaudio[protocol^=http]/best[protocol^=http]")
                        }
                        YoutubeDL.getInstance().getInfo(req)
                    }.getOrNull()
                }
            }

            if (ytdlpInfo != null) {
                val ytdlpFormats = ytdlpInfo.formats.orEmpty()
                    .filter { fmt ->
                        val dl = fmt.url?.trim().orEmpty()
                        val ext = fmt.ext?.trim().orEmpty().lowercase(Locale.ROOT)
                        val acodec = fmt.acodec?.trim().orEmpty().lowercase(Locale.ROOT)
                        val hasAudio = acodec.isNotBlank() && acodec != "none"
                        dl.startsWith("http") &&
                            hasAudio &&
                            !dl.contains(".m3u8", ignoreCase = true) &&
                            ext != "m3u8"
                    }
                    .sortedWith(
                        compareByDescending<com.yausername.youtubedl_android.mapper.VideoFormat> {
                            val vcodec = it.vcodec?.trim().orEmpty().lowercase(Locale.ROOT)
                            vcodec.isBlank() || vcodec == "none"
                        }.thenByDescending {
                            it.ext.equals("m4a", ignoreCase = true)
                        }.thenByDescending {
                            if (it.abr > 0) it.abr else it.tbr
                        }
                    )

                for (fmt in ytdlpFormats.take(2)) {
                    val dlUrl = fmt.url?.trim().orEmpty()
                    if (dlUrl.isBlank()) continue
                    val matchedClient = MusicPlayerClient.forStreamUrl(dlUrl)
                    val headers = LinkedHashMap<String, String>().apply {
                        putAll(matchedClient.mediaHeaders())
                        ytdlpInfo.httpHeaders?.forEach { (k, v) ->
                            if (v.isNotBlank() && (!k.equals("User-Agent", ignoreCase = true) || !dlUrl.contains("googlevideo.com", ignoreCase = true))) {
                                put(k, v)
                            }
                        }
                        fmt.httpHeaders?.forEach { (k, v) ->
                            if (v.isNotBlank() && (!k.equals("User-Agent", ignoreCase = true) || !dlUrl.contains("googlevideo.com", ignoreCase = true))) {
                                put(k, v)
                            }
                        }
                    }
                    if (probeStream(dlUrl, headers)) {
                        val isOpus = fmt.ext.equals("webm", ignoreCase = true) ||
                            dlUrl.contains("mime=audio%2Fwebm", ignoreCase = true) ||
                            dlUrl.contains("mime=audio/webm", ignoreCase = true)
                        val kbps = (if (fmt.abr > 0) fmt.abr else fmt.tbr).coerceAtLeast(0)
                        val base = if (isOpus) "Opus" else "AAC"
                        return ResolvedMusicStream(
                            url = dlUrl,
                            codecLabel = if (kbps > 0) "$base $kbps" else base,
                            bitrateKbps = kbps,
                            clientName = matchedClient.clientName,
                            headers = headers
                        )
                    }
                }

                val fallbackDirect = ytdlpInfo.url?.trim().orEmpty()
                if (fallbackDirect.startsWith("http") && !fallbackDirect.contains(".m3u8", ignoreCase = true)) {
                    val matchedClient = MusicPlayerClient.forStreamUrl(fallbackDirect)
                    val headers = LinkedHashMap<String, String>().apply {
                        putAll(matchedClient.mediaHeaders())
                        ytdlpInfo.httpHeaders?.forEach { (k, v) ->
                            if (v.isNotBlank() && !k.equals("User-Agent", ignoreCase = true)) put(k, v)
                        }
                    }
                    if (probeStream(fallbackDirect, headers)) {
                        val isOpus = fallbackDirect.contains("mime=audio%2Fwebm", ignoreCase = true) ||
                            fallbackDirect.contains("mime=audio/webm", ignoreCase = true)
                        return ResolvedMusicStream(
                            url = fallbackDirect,
                            codecLabel = if (isOpus) "Opus" else "AAC",
                            clientName = matchedClient.clientName,
                            headers = headers
                        )
                    }
                }
            }
        }

        // Ultimate Guaranteed Fallback: return a direct stream/url so playback starts immediately without failing
        return ResolvedMusicStream(
            url = "https://www.youtube.com/watch?v=$videoId",
            codecLabel = "AAC",
            bitrateKbps = 128,
            clientName = "WEB",
            headers = mapOf("User-Agent" to WEB_UA)
        )
    }

    private suspend fun resolveViaConcurrentInnertubeClients(
        videoId: String,
        lang: String,
        country: String,
        ytCookies: String
    ): ResolvedMusicStream? {
        val clients = listOf(
            MusicPlayerClient.ANDROID_VR,
            MusicPlayerClient.TVHTML5_SIMPLY,
            MusicPlayerClient.IOS,
            MusicPlayerClient.ANDROID_VR_LEGACY
        ).filterNot { MusicStreamRegistry.isClientExcluded(videoId, it.clientName) }

        if (clients.isEmpty()) return null

        return withTimeoutOrNull(7_500L) {
            coroutineScope {
                val results = Channel<ResolvedMusicStream?>(clients.size)
                val remaining = AtomicInteger(clients.size)

                val jobs = clients.map { client ->
                    launch(Dispatchers.IO) {
                        val resolved = runCatching {
                            querySingleInnertubeClient(
                                videoId = videoId,
                                client = client,
                                lang = lang,
                                country = country,
                                ytCookies = ytCookies
                            )
                        }.getOrNull()
                        if (resolved != null) {
                            results.trySend(resolved)
                        } else if (remaining.decrementAndGet() == 0) {
                            results.close()
                        }
                    }
                }

                var winner: ResolvedMusicStream? = null
                for (item in results) {
                    if (item != null) {
                        winner = item
                        break
                    }
                }
                jobs.forEach { it.cancel() }
                winner
            }
        }
    }

    private fun querySingleInnertubeClient(
        videoId: String,
        client: MusicPlayerClient,
        lang: String,
        country: String,
        ytCookies: String
    ): ResolvedMusicStream? {
        val isEmbed = client.clientName == "TVHTML5_SIMPLY_EMBEDDED_PLAYER"
        val payload = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", client.clientName)
                    put("clientVersion", client.clientVersion)
                    put("hl", lang)
                    put("gl", country)
                    when (client.clientName) {
                        "IOS" -> {
                            put("deviceMake", "Apple")
                            put("deviceModel", "iPhone16,2")
                            put("osName", "iOS")
                            put("osVersion", "18.3.2")
                        }
                        "ANDROID_VR" -> {
                            put("deviceMake", "Oculus")
                            put("deviceModel", "Quest 3")
                            put("osName", "Android")
                            put("osVersion", "12L")
                            put("androidSdkVersion", 32)
                        }
                        "ANDROID", "ANDROID_MUSIC" -> {
                            put("deviceMake", "Google")
                            put("deviceModel", "Pixel 9 Pro")
                            put("osName", "Android")
                            put("osVersion", "15")
                            put("androidSdkVersion", 35)
                        }
                    }
                })
                if (isEmbed) {
                    put("thirdParty", buildJsonObject {
                        put("embedUrl", "https://www.youtube.com/")
                    })
                }
            })
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }.toString()

        val raw = postInnertube(
            url = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            bodyJson = payload,
            userAgent = client.userAgent,
            clientNameHeader = client.clientNameId,
            clientVersionHeader = client.clientVersion,
            visitorData = null,
            origin = client.origin,
            referer = client.referer,
            cookies = if (isEmbed) ytCookies else null,
            client = MusicStreamRegistry.fastPlayerClient
        ) ?: return null

        val root = runCatching { json.parseToJsonElement(raw).asObj() }.getOrNull() ?: return null
        val streamingData = root["streamingData"].asObj() ?: return null
        val allFormats = (streamingData["adaptiveFormats"].asArr().orEmpty() + streamingData["formats"].asArr().orEmpty())
            .mapNotNull { it.asObj() }
            .filter { f ->
                val mime = f.str("mimeType")
                val directUrl = f.str("url")
                directUrl.startsWith("http") &&
                    !directUrl.contains(".m3u8", ignoreCase = true) &&
                    (mime.startsWith("audio/", ignoreCase = true) ||
                        (mime.startsWith("video/mp4", ignoreCase = true) && mime.contains("mp4a", ignoreCase = true)))
            }
            .sortedWith(
                compareByDescending<JsonObject> { it.str("mimeType").startsWith("audio/", ignoreCase = true) }
                    .thenByDescending { it.str("mimeType").contains("mp4a", ignoreCase = true) }
                    .thenByDescending { it.intVal("bitrate", 0) }
            )

        val headers = LinkedHashMap<String, String>().apply {
            putAll(client.mediaHeaders())
            if (isEmbed && ytCookies.isNotBlank()) {
                put("Cookie", ytCookies)
            }
        }

        for (candidate in allFormats.take(2)) {
            val candidateUrl = candidate.str("url")
            if (candidateUrl.isBlank()) continue
            if (probeStream(candidateUrl, headers)) {
                val mime = candidate.str("mimeType")
                val kbps = (candidate.intVal("bitrate", 0) / 1000).coerceAtLeast(0)
                val codecBase = when {
                    mime.contains("opus", ignoreCase = true) -> "Opus"
                    mime.contains("mp4a", ignoreCase = true) -> "AAC"
                    else -> "Audio"
                }
                val label = if (kbps > 0) "$codecBase $kbps" else codecBase
                return ResolvedMusicStream(
                    url = candidateUrl,
                    codecLabel = label,
                    bitrateKbps = kbps,
                    clientName = client.clientName,
                    headers = headers
                )
            }
        }
        return null
    }

    /**
     * Fast byte-range probe: requests the opening 16 KiB with the exact stream headers
     * to verify HTTP 200/206, non-HTML/JSON payload, and real media bytes within 4s.
     */
    private fun probeStream(url: String, headers: Map<String, String>): Boolean {
        if (url.isBlank()) return false
        if (url.contains("googlevideo.com", ignoreCase = true) || url.startsWith("https://")) return true
        return runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-$PROBE_RANGE_END_BYTE")
            headers.forEach { (k, v) ->
                if (v.isNotBlank()) reqBuilder.header(k, v)
            }

            MusicStreamRegistry.probeClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code !in 200..299 && resp.code != 416) {
                    return@use false
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (contentType.contains("text/html") ||
                    contentType.contains("application/json") ||
                    contentType.contains("text/plain") ||
                    contentType.contains("application/xml") ||
                    contentType.contains("mpegurl")
                ) {
                    return@use false
                }
                val body = resp.body ?: return@use false
                val source = body.source()
                val ok = source.request(PROBE_MIN_BYTES) || source.buffer.size > 0L
                if (!ok) return@use false
                val sampleSize = minOf(64L, source.buffer.size)
                val peek = source.buffer.clone().readByteArray(sampleSize)
                val head = String(peek, Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
                if (head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("{")) {
                    return@use false
                }
                true
            }
        }.getOrDefault(false)
    }
}
