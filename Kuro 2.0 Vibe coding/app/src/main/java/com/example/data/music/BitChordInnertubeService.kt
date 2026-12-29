/*
 * Contains YouTube Music Innertube and multi-client stream probing patterns ported from BitChord
 * (https://github.com/kushagrasinghx/BitChord), licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music

import android.content.Context
import com.example.data.music.bitchord.BitChordHttp
import com.example.data.music.bitchord.BitChordInnertube
import com.example.data.music.bitchord.BitChordLikeStatus
import com.example.data.music.bitchord.BitChordPlaylistPrivacy
import com.example.data.music.bitchord.BitChordStreamResolver
import com.example.data.music.bitchord.normalizeDataSyncId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.util.Locale

data class YtmChannelOption(
    val name: String,
    val handle: String = "",
    val pageId: String? = null,
    val dataSyncId: String? = null,
    val authUser: String? = null,
    val isSelected: Boolean = false,
    val thumbnailUrl: String = ""
)

/**
 * Kuro Music YouTube Music Innertube + Stream Resolver façade powered directly by BitChord's core
 * (`BitChordInnertube`, `InnerTubeXResolver`, `PoTokenWebView`, `BitChordStreamResolver`, `BitChordHttp`).
 */
class KuroMusicInnertubeService(context: Context) {

    private val appContext = context.applicationContext
    val accountManager: YtmAccountManager = YtmAccountManager.getInstance(appContext)

    init {
        BitChordStreamResolver.installEarly(appContext)
        syncSessionToBitChord()
    }

    fun syncSessionToBitChord() {
        val cookies = if (accountManager.hasValidSession()) accountManager.getSessionCookies() else ""
        val clean = cookies.takeIf { it.isNotBlank() }
        if (BitChordInnertube.cookie != clean) {
            BitChordInnertube.cookie = clean
            BitChordStreamResolver.onSessionChanged()
        }
    }

    fun adoptWebViewSessionScope(
        dataSyncId: String?,
        pageId: String?,
        authUser: String?,
        visitorData: String?,
        clientVersion: String?
    ) {
        BitChordInnertube.adoptSessionScope(
            dataSyncId = normalizeDataSyncId(dataSyncId),
            pageId = pageId?.takeIf { it.isNotBlank() },
            authUser = authUser?.takeIf { it.isNotBlank() },
            visitorData = visitorData?.takeIf { it.isNotBlank() },
            clientVersion = clientVersion?.takeIf { it.isNotBlank() }
        )
    }

    fun selectChannel(option: YtmChannelOption) {
        BitChordInnertube.selectChannel(
            pageId = option.pageId,
            dataSyncId = option.dataSyncId,
            authUser = option.authUser
        )
        BitChordStreamResolver.onSessionChanged()
    }

    // -------------------------------------------------------------------------
    // JSON Helpers
    // -------------------------------------------------------------------------

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(key: String): String =
        asObj()?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()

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
            ?: obj["musicThumbnailRenderer"].asObj()?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj["thumbnailRenderer"].asObj()?.get("thumbnails").asArr()
            ?: obj["thumbnail"].asObj()?.get("musicThumbnailRenderer").asObj()?.get("thumbnail").asObj()?.get("thumbnails").asArr()
            ?: obj["thumbnail"].asObj()?.get("thumbnailRenderer").asObj()?.get("thumbnails").asArr()
            ?: return ""
        val raw = arr.lastOrNull()?.asObj()?.str("url").orEmpty()
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http") -> upscaleGoogleThumb(raw)
            else -> raw
        }
    }

    private fun upscaleGoogleThumb(url: String): String =
        url.replace(Regex("""=w\d+-h\d+[^&\s]*"""), "=w544-h544-l90-rj")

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
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val root = if (!continuation.isNullOrBlank()) {
                BitChordInnertube.browseContinuation(continuation)
            } else {
                val cleanParams = chipParams?.takeIf { it.isNotBlank() }?.let {
                    runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }
                BitChordInnertube.browse("FEmusic_home", params = cleanParams)
            }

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
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val root = BitChordInnertube.browse("FEmusic_moods_and_genres")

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
                syncSessionToBitChord()
                BitChordInnertube.ensureVisitorData()
                val decodedParams = params.takeIf { it.isNotBlank() }?.let {
                    runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }
                val root = BitChordInnertube.browse(browseId, params = decodedParams)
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
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val root = BitChordInnertube.searchSuggestions(clean)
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

            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val decodedParams = filter.ytmParams?.let {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
            }
            val root = BitChordInnertube.search(
                query = query,
                params = decodedParams,
                anonymous = !accountManager.hasValidSession()
            )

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
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val root = BitChordInnertube.browse(browseId)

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
                val contRoot = runCatching { BitChordInnertube.browseContinuation(nextToken) }.getOrNull() ?: break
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
    // 4B. YouTube Music Account Profile, Channels, Cloud Library & Write Ops
    // -------------------------------------------------------------------------

    suspend fun fetchAccountProfile(): Result<YtmAccountSession> = withContext(Dispatchers.IO) {
        runCatching {
            if (!accountManager.hasValidSession()) {
                throw IllegalStateException("No hay sesión activa de YouTube Music.")
            }
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val root = BitChordInnertube.accountMenu()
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

    suspend fun fetchAvailableChannels(): Result<List<YtmChannelOption>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!accountManager.hasValidSession()) return@runCatching emptyList()
            syncSessionToBitChord()
            val root = runCatching { BitChordInnertube.accountsList() }.getOrNull()
                ?: runCatching { BitChordInnertube.accountSwitcher() }.getOrNull()
                ?: return@runCatching emptyList()

            val items = collectRenderers(root, "accountItemRenderer")
            items.mapNotNull { item ->
                val name = runsText(item["accountName"]).trim()
                if (name.isBlank()) return@mapNotNull null
                val handle = runsText(item["channelHandle"]).trim()
                    .ifBlank { runsText(item["accountByline"]).trim() }
                val isSelected = item["isSelected"]?.let { runCatching { it.jsonPrimitive.booleanOrNull }.getOrNull() } == true
                val thumb = bestThumbUrl(item["accountPhoto"])
                val tokens = item["serviceEndpoint"].asObj()?.get("selectActiveIdentityEndpoint").asObj()
                    ?.get("supportedTokens").asArr().orEmpty()
                var pageId: String? = null
                var dataSyncId: String? = null
                var authUser: String? = null
                for (tok in tokens) {
                    val obj = tok.asObj() ?: continue
                    obj["pageIdToken"].asObj()?.str("pageId")?.takeIf { it.isNotBlank() }?.let { pageId = it }
                    obj["datasyncIdToken"].asObj()?.str("datasyncIdToken")?.takeIf { it.isNotBlank() }?.let {
                        dataSyncId = normalizeDataSyncId(it)
                    }
                    obj["accountSigninToken"].asObj()?.str("authUser")?.takeIf { it.isNotBlank() }?.let { authUser = it }
                }
                YtmChannelOption(
                    name = name,
                    handle = handle,
                    pageId = pageId,
                    dataSyncId = dataSyncId ?: pageId,
                    authUser = authUser,
                    isSelected = isSelected,
                    thumbnailUrl = thumb
                )
            }
        }
    }

    private suspend fun fetchLibraryShelfItems(browseId: String): List<KuroMusicShelfItem> {
        BitChordInnertube.ensureVisitorData()
        val root = BitChordInnertube.browse(browseId)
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
            syncSessionToBitChord()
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

    suspend fun rateTrackOnYtm(videoId: String, liked: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            syncSessionToBitChord()
            BitChordInnertube.rate(
                videoId = videoId,
                status = if (liked) BitChordLikeStatus.LIKE else BitChordLikeStatus.INDIFFERENT
            )
        }
    }

    suspend fun createYtmPlaylist(title: String, videoIds: List<String> = emptyList()): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                syncSessionToBitChord()
                BitChordInnertube.createPlaylist(
                    title = title,
                    privacy = BitChordPlaylistPrivacy.PRIVATE,
                    videoIds = videoIds
                )
            }
        }

    // -------------------------------------------------------------------------
    // 5. Up-Next Radio Queue + YTM Lyrics (Synced timedLyricsModel + Transcript)
    // -------------------------------------------------------------------------

    suspend fun fetchUpNextRadio(videoId: String, playlistId: String? = null): Result<List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                syncSessionToBitChord()
                BitChordInnertube.ensureVisitorData()
                val root = BitChordInnertube.next(videoId, playlistId)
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

    suspend fun fetchYtMusicLyrics(videoId: String): String? {
        val (synced, plain) = fetchSyncedYtMusicLyrics(videoId)
        return plain ?: synced
    }

    /**
     * Fetches synced (`[mm:ss.xx]` LRC) and plain lyrics from YouTube Music `ANDROID_MUSIC` (`timedLyricsModel`),
     * `WEB_REMIX` (`musicDescriptionShelfRenderer`), or timed transcripts.
     */
    suspend fun fetchSyncedYtMusicLyrics(videoId: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        runCatching {
            syncSessionToBitChord()
            BitChordInnertube.ensureVisitorData()
            val nextRoot = BitChordInnertube.next(videoId)
            val lyricsBrowseId = collectRenderers(nextRoot, "tabRenderer")
                .mapNotNull { tab ->
                    val bId = tab["endpoint"].asObj()?.get("browseEndpoint").asObj()?.str("browseId")
                    bId?.takeIf { it.startsWith("MPLYt") }
                }.firstOrNull()

            if (!lyricsBrowseId.isNullOrBlank()) {
                val mobileRoot = runCatching { BitChordInnertube.browseMobile(lyricsBrowseId) }.getOrNull()
                if (mobileRoot != null) {
                    val timedData = collectRenderers(mobileRoot, "timedLyricsRenderer")
                        .firstOrNull()?.get("timedLyricsData").asArr()
                    if (timedData != null && timedData.isNotEmpty()) {
                        val lrcLines = ArrayList<String>(timedData.size)
                        val plainLines = ArrayList<String>(timedData.size)
                        for (el in timedData) {
                            val obj = el.asObj() ?: continue
                            val text = obj.str("lyricLine").trim()
                            if (text.isBlank()) continue
                            val startMs = obj["cueRange"].asObj()?.str("startTimeMilliseconds")?.toLongOrNull() ?: 0L
                            lrcLines.add("${formatLrcTag(startMs)}$text")
                            plainLines.add(text)
                        }
                        if (lrcLines.isNotEmpty()) {
                            return@runCatching lrcLines.joinToString("\n") to plainLines.joinToString("\n")
                        }
                    }

                    val mobileShelf = collectRenderers(mobileRoot, "musicDescriptionShelfRenderer").firstOrNull()
                    val mobilePlain = runsText(mobileShelf?.get("description")).trim().takeIf { it.isNotBlank() }
                    if (!mobilePlain.isNullOrBlank()) {
                        return@runCatching null to mobilePlain
                    }
                }

                val webRoot = runCatching { BitChordInnertube.browse(lyricsBrowseId) }.getOrNull()
                val webShelf = collectRenderers(webRoot, "musicDescriptionShelfRenderer").firstOrNull()
                val webPlain = runsText(webShelf?.get("description")).trim().takeIf { it.isNotBlank() }
                if (!webPlain.isNullOrBlank()) {
                    return@runCatching null to webPlain
                }
            }

            // Fallback to timed YouTube transcript captions if song lacks MPLYt lyrics tab
            val trRoot = runCatching { BitChordInnertube.transcript(videoId) }.getOrNull()
            if (trRoot != null) {
                val segs = collectRenderers(trRoot, "transcriptSegmentRenderer")
                if (segs.isNotEmpty()) {
                    val lrcLines = ArrayList<String>(segs.size)
                    val plainLines = ArrayList<String>(segs.size)
                    for (seg in segs) {
                        val text = runsText(seg["snippet"]).trim()
                        if (text.isBlank()) continue
                        val startMs = seg.str("startMs").toLongOrNull() ?: 0L
                        lrcLines.add("${formatLrcTag(startMs)}$text")
                        plainLines.add(text)
                    }
                    if (lrcLines.isNotEmpty()) {
                        return@runCatching lrcLines.joinToString("\n") to plainLines.joinToString("\n")
                    }
                }
            }
            null to null
        }.getOrDefault(null to null)
    }

    private fun formatLrcTag(ms: Long): String {
        val totalSec = ms.coerceAtLeast(0L) / 1000L
        val min = totalSec / 60L
        val sec = totalSec % 60L
        val centi = (ms.coerceAtLeast(0L) % 1000L) / 10L
        return String.format(Locale.US, "[%02d:%02d.%02d]", min, sec, centi)
    }

    // -------------------------------------------------------------------------
    // 6. BitChord Stream Resolution (InnerTubeX + PoToken + NewPipe v0.26.3)
    // -------------------------------------------------------------------------

    suspend fun resolvePlayableStreamUrl(videoId: String): Pair<String, String>? {
        val resolved = resolvePlayableStream(videoId) ?: return null
        return resolved.url to resolved.codecLabel
    }

    suspend fun resolvePlayableStream(videoId: String): ResolvedMusicStream? = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return@withContext null
        syncSessionToBitChord()

        MusicStreamRegistry.getCached(cleanId)?.let { return@withContext it }

        try {
            val stream = BitChordStreamResolver.resolveStream(cleanId)
            val resolved = ResolvedMusicStream(
                url = stream.url,
                codecLabel = stream.codecLabel,
                bitrateKbps = stream.kbps,
                clientName = stream.clientName,
                headers = BitChordStreamResolver.mediaHeadersFor(stream.url)
            )
            MusicStreamRegistry.putResolved(cleanId, resolved)
            resolved
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            null
        }
    }
}
