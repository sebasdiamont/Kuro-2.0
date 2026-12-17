package com.example.data.music

import android.content.Context
import android.media.MediaMetadataRetriever
import com.example.data.web.FastDownloadResult
import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.YoutubeHybridExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Kuro Music-inspired Music search, album/playlist expansion, and queued multi-download engine
 * using YouTube / YouTube Music Innertube + Kuro's HighSpeedDownloadEngine & yt-dlp hybrid core.
 */
class MusicDownloaderService(
    context: Context,
    private val libraryManager: MusicLibraryManager
) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadSemaphore = Semaphore(2)

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    private val _queue = MutableStateFlow<List<MusicDownloadTask>>(emptyList())
    val queue: StateFlow<List<MusicDownloadTask>> = _queue.asStateFlow()

    companion object {
        private const val YTM_WEB_REMIX_VERSION = "1.20241127.01.00"
        private const val YTM_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject?.str(key: String): String =
        this?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()

    private fun extractRunsText(el: JsonElement?): String {
        val obj = el.asObj() ?: return ""
        val simple = obj.str("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj["runs"].asArr() ?: return ""
        return runs.mapNotNull { it.asObj()?.str("text") }.joinToString("")
    }

    private fun extractThumbUrl(el: JsonElement?): String {
        val thumbs = el.asObj()?.get("thumbnails").asArr()
            ?: el.asObj()?.get("thumbnailRenderer").asObj()
                ?.get("musicThumbnailRenderer").asObj()
                ?.get("thumbnail").asObj()
                ?.get("thumbnails").asArr()
            ?: return ""
        val raw = thumbs.lastOrNull().asObj()?.str("url").orEmpty()
        return if (raw.startsWith("//")) "https:$raw" else raw
    }

    private fun parseDurationSec(raw: String): Long {
        val parts = raw.trim().split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    }

    fun isDirectMusicUrl(input: String): Boolean {
        val trimmed = input.trim().lowercase(Locale.ROOT)
        return trimmed.contains("youtube.com/") ||
            trimmed.contains("youtu.be/") ||
            trimmed.contains("music.youtube.com/")
    }

    suspend fun searchMusic(
        rawQuery: String,
        filterType: MusicSearchResultType? = null
    ): Result<List<MusicSearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val query = rawQuery.trim()
            if (query.isBlank()) return@runCatching emptyList()

            // Direct URL resolution if user pasted a link
            if (isDirectMusicUrl(query)) {
                val direct = resolveDirectUrlToSearchResults(query)
                if (direct.isNotEmpty()) return@runCatching direct
            }

            // 1. Try YouTube Music Innertube (WEB_REMIX)
            val ytmResults = searchYouTubeMusicInnertube(query, filterType)
            if (ytmResults.isNotEmpty()) {
                return@runCatching ytmResults
            }

            // 2. Fallback: YouTube standard WEB Innertube search
            searchYouTubeWebInnertube(query)
        }
    }

    private suspend fun resolveDirectUrlToSearchResults(rawUrl: String): List<MusicSearchResult> {
        val cleanUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawUrl)
        val listId = Regex("""[?&]list=([a-zA-Z0-9_-]+)""").find(cleanUrl)?.groupValues?.getOrNull(1)
        val browseMatch = Regex("""music\.youtube\.com/browse/(MPREb_[a-zA-Z0-9_-]+|VL[a-zA-Z0-9_-]+)""")
            .find(cleanUrl)?.groupValues?.getOrNull(1)

        val videoId = extractYoutubeVideoId(cleanUrl)
        if (!listId.isNullOrBlank() && videoId.isNullOrBlank()) {
            val tracks = expandCollectionTracks(
                MusicSearchResult(
                    id = listId,
                    title = "Playlist de YouTube",
                    artist = "YouTube",
                    sourceUrl = cleanUrl,
                    type = MusicSearchResultType.PLAYLIST,
                    browseId = if (listId.startsWith("VL")) listId else "VL$listId"
                )
            ).getOrDefault(emptyList())
            if (tracks.isNotEmpty()) return tracks
        }
        if (!browseMatch.isNullOrBlank()) {
            val tracks = expandCollectionTracks(
                MusicSearchResult(
                    id = browseMatch,
                    title = "Álbum / Playlist",
                    artist = "YouTube Music",
                    sourceUrl = cleanUrl,
                    type = if (browseMatch.startsWith("MPREb_")) MusicSearchResultType.ALBUM else MusicSearchResultType.PLAYLIST,
                    browseId = browseMatch
                )
            ).getOrDefault(emptyList())
            if (tracks.isNotEmpty()) return tracks
        }
        if (!videoId.isNullOrBlank()) {
            val (resolved, _) = YoutubeHybridExtractor.resolveYoutubeHybridWithDiagnostic(
                context = appContext,
                cleanUrl = cleanUrl,
                videoId = videoId,
                hasReachableMediaOption = { it.videos.any { v -> v.options.isNotEmpty() } },
                onStatus = {}
            )
            val vid = resolved?.videos?.firstOrNull()
            if (vid != null) {
                return listOf(
                    MusicSearchResult(
                        id = videoId,
                        title = vid.title,
                        artist = resolved.platform,
                        album = "YouTube",
                        durationSec = parseDurationSec(vid.durationText),
                        durationText = vid.durationText,
                        thumbnailUrl = vid.thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                        sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                        type = MusicSearchResultType.TRACK
                    )
                )
            }
            return listOf(
                MusicSearchResult(
                    id = videoId,
                    title = "Audio de YouTube ($videoId)",
                    artist = "YouTube",
                    album = "YouTube",
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                    sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                    type = MusicSearchResultType.TRACK
                )
            )
        }
        return emptyList()
    }

    private fun searchYouTubeMusicInnertube(
        query: String,
        filterType: MusicSearchResultType?
    ): List<MusicSearchResult> {
        val params = when (filterType) {
            MusicSearchResultType.TRACK -> "EgWKAQIIAWoMEAMQBBAJEAoQBRAV"
            MusicSearchResultType.ALBUM -> "EgWKAQIYAWoMEAMQBBAJEAoQBRAV"
            MusicSearchResultType.PLAYLIST -> "EgWKAQIoAWoMEAMQBBAJEAoQBRAV"
            MusicSearchResultType.ARTIST -> "EgWKAQIQAWoMEAMQBBAJEAoQBRAV"
            null -> null
        }
        val body = buildJsonObject {
            put("query", query)
            if (!params.isNullOrBlank()) put("params", params)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", YTM_WEB_REMIX_VERSION)
                    put("hl", "es")
                    put("gl", "US")
                })
            })
        }.toString()

        val resp = httpPostJson("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", body, "https://music.youtube.com/")
            ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(resp).asObj() }.getOrNull() ?: return emptyList()
        val out = ArrayList<MusicSearchResult>()
        val seenIds = HashSet<String>()
        collectMusicShelfItems(root, out, seenIds, filterType)
        return out.take(30)
    }

    private fun collectMusicShelfItems(
        node: JsonElement?,
        out: MutableList<MusicSearchResult>,
        seen: MutableSet<String>,
        requestedType: MusicSearchResultType?
    ) {
        when (node) {
            is JsonArray -> node.forEach { collectMusicShelfItems(it, out, seen, requestedType) }
            is JsonObject -> {
                val renderer = node["musicResponsiveListItemRenderer"].asObj()
                if (renderer != null) {
                    parseMusicResponsiveRenderer(renderer, requestedType)?.let { item ->
                        if (seen.add("${item.type}:${item.id}")) out.add(item)
                    }
                    return
                }
                val twoRow = node["musicTwoRowItemRenderer"].asObj()
                if (twoRow != null) {
                    parseMusicTwoRowRenderer(twoRow)?.let { item ->
                        if ((requestedType == null || item.type == requestedType) && seen.add("${item.type}:${item.id}")) {
                            out.add(item)
                        }
                    }
                    return
                }
                node.values.forEach { collectMusicShelfItems(it, out, seen, requestedType) }
            }
            else -> Unit
        }
    }

    private fun parseMusicResponsiveRenderer(
        obj: JsonObject,
        requestedType: MusicSearchResultType?
    ): MusicSearchResult? {
        val flexColumns = obj["flexColumns"].asArr().orEmpty()
        val colTexts = flexColumns.map { col ->
            val flexObj = col.asObj()?.get("musicResponsiveListItemFlexColumnRenderer").asObj()
            extractRunsText(flexObj?.get("text"))
        }
        val title = colTexts.getOrNull(0)?.trim().orEmpty()
        if (title.isBlank()) return null

        val subtitleRaw = colTexts.getOrNull(1).orEmpty()
        val subParts = subtitleRaw.split('•').map { it.trim() }.filter { it.isNotBlank() }

        val watchEndpoint = obj["overlay"].asObj()
            ?.get("musicItemThumbnailOverlayRenderer").asObj()
            ?.get("content").asObj()
            ?.get("musicPlayButtonRenderer").asObj()
            ?.get("playNavigationEndpoint").asObj()
            ?.get("watchEndpoint").asObj()
            ?: obj["playlistItemData"].asObj()?.let {
                buildJsonObject { put("videoId", it.str("videoId")) }
            }
        val videoId = watchEndpoint?.str("videoId").orEmpty().ifBlank {
            obj["playlistItemData"].asObj()?.str("videoId").orEmpty()
        }
        val navBrowseId = obj["navigationEndpoint"].asObj()
            ?.get("browseEndpoint").asObj()?.str("browseId").orEmpty()

        val thumb = extractThumbUrl(obj["thumbnail"])

        if (videoId.isNotBlank() && (requestedType == null || requestedType == MusicSearchResultType.TRACK)) {
            val filteredParts = subParts.filterNot {
                it.equals("Canción", true) || it.equals("Song", true) ||
                    it.equals("Vídeo", true) || it.equals("Video", true)
            }
            val durationToken = filteredParts.lastOrNull { it.matches(Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")) }.orEmpty()
            val nonDuration = filteredParts.filterNot { it == durationToken }
            val artist = nonDuration.firstOrNull().orEmpty().ifBlank { "YouTube Music" }
            val album = nonDuration.getOrNull(1).orEmpty()
            return MusicSearchResult(
                id = videoId,
                title = title,
                artist = artist,
                album = album,
                durationSec = parseDurationSec(durationToken),
                durationText = durationToken,
                thumbnailUrl = thumb.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                type = MusicSearchResultType.TRACK
            )
        }

        if (navBrowseId.isNotBlank()) {
            val isAlbum = navBrowseId.startsWith("MPREb_") ||
                subParts.any { it.contains("Álbum", true) || it.contains("Album", true) || it.contains("EP", true) || it.contains("Sencillo", true) }
            val resType = if (isAlbum) MusicSearchResultType.ALBUM else MusicSearchResultType.PLAYLIST
            if (requestedType != null && requestedType != resType) return null
            val artist = subParts.firstOrNull {
                !it.contains("Álbum", true) && !it.contains("Album", true) && !it.contains("Playlist", true) && !it.contains("Lista", true)
            }.orEmpty().ifBlank { "YouTube Music" }
            return MusicSearchResult(
                id = navBrowseId,
                title = title,
                artist = artist,
                thumbnailUrl = thumb,
                sourceUrl = "https://music.youtube.com/browse/$navBrowseId",
                type = resType,
                browseId = navBrowseId
            )
        }
        return null
    }

    private fun parseMusicTwoRowRenderer(obj: JsonObject): MusicSearchResult? {
        val title = extractRunsText(obj["title"]).trim()
        if (title.isBlank()) return null
        val subtitle = extractRunsText(obj["subtitle"]).trim()
        val nav = obj["navigationEndpoint"].asObj()
        val videoId = nav?.get("watchEndpoint").asObj()?.str("videoId").orEmpty()
        val browseId = nav?.get("browseEndpoint").asObj()?.str("browseId").orEmpty()
        val thumb = extractThumbUrl(obj["thumbnailRenderer"])

        if (videoId.isNotBlank()) {
            return MusicSearchResult(
                id = videoId,
                title = title,
                artist = subtitle.ifBlank { "YouTube Music" },
                thumbnailUrl = thumb.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                type = MusicSearchResultType.TRACK
            )
        }
        if (browseId.isNotBlank() && (browseId.startsWith("MPREb_") || browseId.startsWith("VL"))) {
            val isAlbum = browseId.startsWith("MPREb_")
            return MusicSearchResult(
                id = browseId,
                title = title,
                artist = subtitle.ifBlank { "YouTube Music" },
                thumbnailUrl = thumb,
                sourceUrl = "https://music.youtube.com/browse/$browseId",
                type = if (isAlbum) MusicSearchResultType.ALBUM else MusicSearchResultType.PLAYLIST,
                browseId = browseId
            )
        }
        return null
    }

    private fun searchYouTubeWebInnertube(query: String): List<MusicSearchResult> {
        val body = buildJsonObject {
            put("query", query)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB")
                    put("clientVersion", "2.20241126.01.00")
                    put("hl", "es")
                    put("gl", "US")
                })
            })
        }.toString()
        val resp = httpPostJson("https://www.youtube.com/youtubei/v1/search?prettyPrint=false", body, "https://www.youtube.com/")
            ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(resp).asObj() }.getOrNull() ?: return emptyList()
        val out = ArrayList<MusicSearchResult>()
        val seen = HashSet<String>()
        collectStandardYtResults(root, out, seen)
        return out.take(25)
    }

    private fun collectStandardYtResults(
        node: JsonElement?,
        out: MutableList<MusicSearchResult>,
        seen: MutableSet<String>
    ) {
        when (node) {
            is JsonArray -> node.forEach { collectStandardYtResults(it, out, seen) }
            is JsonObject -> {
                val vid = node["videoRenderer"].asObj()
                if (vid != null) {
                    val id = vid.str("videoId")
                    val title = extractRunsText(vid["title"]).trim()
                    val artist = extractRunsText(vid["ownerText"]).ifBlank { extractRunsText(vid["longBylineText"]) }.trim()
                    val durText = extractRunsText(vid["lengthText"]).trim()
                    val thumb = extractThumbUrl(vid["thumbnail"]).ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }
                    if (id.isNotBlank() && title.isNotBlank() && seen.add(id)) {
                        out.add(
                            MusicSearchResult(
                                id = id,
                                title = title,
                                artist = artist.ifBlank { "YouTube" },
                                durationSec = parseDurationSec(durText),
                                durationText = durText,
                                thumbnailUrl = thumb,
                                sourceUrl = "https://www.youtube.com/watch?v=$id",
                                type = MusicSearchResultType.TRACK
                            )
                        )
                    }
                    return
                }
                node.values.forEach { collectStandardYtResults(it, out, seen) }
            }
            else -> Unit
        }
    }

    /**
     * Expands an Album or Playlist search result into individual downloadable tracks.
     */
    suspend fun expandCollectionTracks(collection: MusicSearchResult): Result<List<MusicSearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val browseId = collection.browseId.ifBlank { collection.id }
            if (browseId.isNotBlank()) {
                val body = buildJsonObject {
                    put("browseId", browseId)
                    put("context", buildJsonObject {
                        put("client", buildJsonObject {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", YTM_WEB_REMIX_VERSION)
                            put("hl", "es")
                            put("gl", "US")
                        })
                    })
                }.toString()
                val resp = httpPostJson("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", body, "https://music.youtube.com/")
                if (!resp.isNullOrBlank()) {
                    val root = runCatching { json.parseToJsonElement(resp).asObj() }.getOrNull()
                    if (root != null) {
                        val rawItems = ArrayList<MusicSearchResult>()
                        val seen = HashSet<String>()
                        collectMusicShelfItems(root, rawItems, seen, MusicSearchResultType.TRACK)
                        val enriched = rawItems.map { item ->
                            item.copy(
                                album = item.album.ifBlank {
                                    if (collection.type == MusicSearchResultType.ALBUM) collection.title else item.album
                                },
                                artist = if (item.artist == "YouTube Music" && collection.artist.isNotBlank()) collection.artist else item.artist,
                                thumbnailUrl = item.thumbnailUrl.ifBlank { collection.thumbnailUrl }
                            )
                        }
                        if (enriched.isNotEmpty()) return@runCatching enriched
                    }
                }
            }

            // Fallback via yt-dlp --flat-playlist --dump-single-json
            val targetUrl = collection.sourceUrl.ifBlank { "https://music.youtube.com/browse/$browseId" }
            if (YoutubeHybridExtractor.ensureYtdlpInitialized(appContext)) {
                val req = YoutubeDLRequest(targetUrl).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                    addOption("--no-update")
                    addOption("--socket-timeout", "12")
                }
                val res = YoutubeDL.getInstance().execute(req)
                val outJson = res.out.orEmpty()
                if (outJson.isNotBlank()) {
                    val root = runCatching { json.parseToJsonElement(outJson).asObj() }.getOrNull()
                    val entries = root?.get("entries").asArr().orEmpty()
                    val tracks = entries.mapNotNull { el ->
                        val obj = el.asObj() ?: return@mapNotNull null
                        val id = obj.str("id")
                        if (id.isBlank()) return@mapNotNull null
                        val title = obj.str("title").ifBlank { "Pista $id" }
                        val artist = obj.str("uploader").ifBlank { obj.str("artist") }.ifBlank { collection.artist }
                        val dur = obj["duration"]?.jsonPrimitive?.intOrNull?.toLong() ?: 0L
                        MusicSearchResult(
                            id = id,
                            title = title,
                            artist = artist,
                            album = if (collection.type == MusicSearchResultType.ALBUM) collection.title else "",
                            durationSec = dur,
                            durationText = if (dur > 0L) String.format(Locale.US, "%d:%02d", dur / 60L, dur % 60L) else "",
                            thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                            sourceUrl = "https://www.youtube.com/watch?v=$id",
                            type = MusicSearchResultType.TRACK
                        )
                    }
                    if (tracks.isNotEmpty()) return@runCatching tracks
                }
            }
            throw IOException("No se pudieron cargar las pistas de \"${collection.title}\".")
        }
    }

    fun enqueueTracks(items: List<MusicSearchResult>, targetPlaylistId: String? = null) {
        val tracksToAdd = items.filter { it.type == MusicSearchResultType.TRACK }
        if (tracksToAdd.isEmpty()) return
        val newTasks = ArrayList<MusicDownloadTask>()
        val existingQueue = _queue.value
        for (item in tracksToAdd) {
            val alreadyInLibrary = libraryManager.hasTrackForSource(item.id, item.sourceUrl)
            if (alreadyInLibrary != null) {
                if (!targetPlaylistId.isNullOrBlank()) {
                    scope.launch { libraryManager.addTrackToPlaylist(targetPlaylistId, alreadyInLibrary.id) }
                }
                continue
            }
            val alreadyQueued = existingQueue.any {
                it.videoId == item.id &&
                    (it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING)
            }
            if (alreadyQueued) continue
            val task = MusicDownloadTask(
                id = "mdl_${UUID.randomUUID().toString().take(8)}",
                videoId = item.id,
                title = item.title,
                artist = item.artist.ifBlank { "Artista desconocido" },
                album = item.album.ifBlank { "Sencillos" },
                sourceUrl = item.sourceUrl.ifBlank { "https://www.youtube.com/watch?v=${item.id}" },
                thumbnailUrl = item.thumbnailUrl,
                durationSec = item.durationSec,
                status = MusicDownloadStatus.QUEUED,
                statusMessage = "En cola…",
                targetPlaylistId = targetPlaylistId
            )
            newTasks.add(task)
        }
        if (newTasks.isEmpty()) return
        _queue.update { newTasks + it }
        newTasks.forEach { launchDownloadTask(it) }
    }

    fun retryTask(taskId: String) {
        val existing = _queue.value.firstOrNull { it.id == taskId } ?: return
        if (existing.status == MusicDownloadStatus.DOWNLOADING || existing.status == MusicDownloadStatus.QUEUED) return
        cancelledIds.remove(taskId)
        val reset = existing.copy(
            status = MusicDownloadStatus.QUEUED,
            progressPercent = null,
            downloadedBytes = 0L,
            speedBytesPerSec = 0L,
            statusMessage = "Reintentando en cola…",
            errorMessage = null
        )
        _queue.update { list -> list.map { if (it.id == taskId) reset else it } }
        launchDownloadTask(reset)
    }

    fun cancelTask(taskId: String) {
        cancelledIds.add(taskId)
        activeJobs[taskId]?.cancel()
        activeJobs.remove(taskId)
        _queue.update { list ->
            list.map {
                if (it.id == taskId && (it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING)) {
                    it.copy(
                        status = MusicDownloadStatus.CANCELLED,
                        speedBytesPerSec = 0L,
                        statusMessage = "Cancelada"
                    )
                } else it
            }
        }
    }

    fun clearFinishedTasks() {
        _queue.update { list ->
            list.filter { it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING }
        }
    }

    private fun launchDownloadTask(task: MusicDownloadTask) {
        val job = scope.launch {
            try {
                downloadSemaphore.withPermit {
                    if (cancelledIds.contains(task.id)) throw CancellationException("Cancelada")
                    executeSingleAudioDownload(task)
                }
            } catch (_: CancellationException) {
                _queue.update { list ->
                    list.map {
                        if (it.id == task.id) {
                            it.copy(status = MusicDownloadStatus.CANCELLED, speedBytesPerSec = 0L, statusMessage = "Cancelada")
                        } else it
                    }
                }
            } catch (t: Throwable) {
                _queue.update { list ->
                    list.map {
                        if (it.id == task.id) {
                            it.copy(
                                status = MusicDownloadStatus.FAILED,
                                speedBytesPerSec = 0L,
                                statusMessage = "Error",
                                errorMessage = t.message?.take(200) ?: "No se pudo descargar la canción."
                            )
                        } else it
                    }
                }
            } finally {
                activeJobs.remove(task.id)
                cancelledIds.remove(task.id)
            }
        }
        activeJobs[task.id] = job
    }

    private suspend fun executeSingleAudioDownload(task: MusicDownloadTask) {
        fun updateTask(transform: (MusicDownloadTask) -> MusicDownloadTask) {
            _queue.update { list -> list.map { if (it.id == task.id) transform(it) else it } }
        }

        val trackId = "trk_${task.videoId.ifBlank { UUID.randomUUID().toString().take(8) }}"
        val stageFile = File(libraryManager.stagingDir, "stage_${task.id}.m4a")
        runCatching { stageFile.delete() }
        HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)

        try {
            updateTask {
                it.copy(
                    status = MusicDownloadStatus.DOWNLOADING,
                    progressPercent = null,
                    statusMessage = "Resolviendo pista de audio…"
                )
            }

            val videoId = extractYoutubeVideoId(task.sourceUrl).orEmpty().ifBlank { task.videoId }
            var resolvedTitle = task.title
            var resolvedThumb = task.thumbnailUrl
            var dlResult: FastDownloadResult? = null

            // Tier 1: Direct high-speed Innertube audio stream download
            if (videoId.isNotBlank()) {
                val (resolved, _) = YoutubeHybridExtractor.resolveYoutubeHybridWithDiagnostic(
                    context = appContext,
                    cleanUrl = task.sourceUrl,
                    videoId = videoId,
                    hasReachableMediaOption = { src ->
                        src.videos.firstOrNull()?.options?.any { it.isAudioOnly } == true
                    },
                    onStatus = {}
                )
                val vidItem = resolved?.videos?.firstOrNull()
                if (vidItem != null) {
                    if (resolvedTitle.startsWith("Audio de YouTube") && vidItem.title.isNotBlank()) {
                        resolvedTitle = vidItem.title
                    }
                    if (resolvedThumb.isBlank() && vidItem.thumbnailUrl.isNotBlank()) {
                        resolvedThumb = vidItem.thumbnailUrl
                    }
                    val audioOpt = vidItem.options
                        .filter { it.isAudioOnly && it.downloadUrl.startsWith("http") }
                        .sortedByDescending { if (it.ext.equals("m4a", true)) 1 else 0 }
                        .firstOrNull()

                    if (audioOpt != null && !audioOpt.preferYtdlpDownload) {
                        val extStage = File(libraryManager.stagingDir, "stage_${task.id}.${audioOpt.ext.ifBlank { "m4a" }}")
                        val attemptRes = runCatching {
                            HighSpeedDownloadEngine.downloadToFileFast(
                                urlStr = audioOpt.downloadUrl,
                                destFile = extStage,
                                initialCookies = audioOpt.cookies,
                                userAgent = audioOpt.userAgent,
                                referer = audioOpt.referer,
                                extraHeaders = audioOpt.headers,
                                maxParallelSegments = 3,
                                isCancelled = { cancelledIds.contains(task.id) },
                                allowResumeFromPart = false,
                                validateMediaPayload = false,
                                onProgress = { snap ->
                                    val pct = if (snap.totalBytes > 0L) {
                                        ((snap.downloadedBytes.toFloat() / snap.totalBytes.toFloat()) * 100f).coerceIn(0f, 100f)
                                    } else null
                                    updateTask { cur ->
                                        cur.copy(
                                            progressPercent = pct,
                                            downloadedBytes = snap.downloadedBytes,
                                            totalBytes = snap.totalBytes,
                                            speedBytesPerSec = snap.speedBytesPerSec,
                                            statusMessage = if (snap.downloadedBytes > 0L) "Descargando audio…" else "Conectando…"
                                        )
                                    }
                                }
                            )
                        }
                        dlResult = attemptRes.getOrNull()
                        if (dlResult == null) {
                            HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(extStage)
                            runCatching { extStage.delete() }
                        }
                    }
                }
            }

            // Tier 2: yt-dlp bestaudio fallback
            if (dlResult == null) {
                if (cancelledIds.contains(task.id)) throw CancellationException("Cancelada")
                dlResult = YoutubeHybridExtractor.downloadWithYtdlp(
                    context = appContext,
                    videoUrl = task.sourceUrl,
                    formatSelector = "bestaudio[ext=m4a]/bestaudio/best",
                    destFile = stageFile,
                    isAudioOnly = true,
                    isCancelled = { cancelledIds.contains(task.id) },
                    onProgress = { upd ->
                        updateTask { cur ->
                            cur.copy(
                                progressPercent = upd.percent,
                                downloadedBytes = if (upd.downloadedBytes > 0L) upd.downloadedBytes else cur.downloadedBytes,
                                totalBytes = if (upd.totalBytes > 0L) upd.totalBytes else cur.totalBytes,
                                speedBytesPerSec = if (upd.speedBytesPerSec > 0L) upd.speedBytesPerSec else cur.speedBytesPerSec,
                                statusMessage = upd.stageText.ifBlank { "Descargando audio…" }
                            )
                        }
                    }
                )
            }

            if (cancelledIds.contains(task.id)) throw CancellationException("Cancelada")
            val finalExt = dlResult.file.extension.ifBlank { "m4a" }.lowercase(Locale.ROOT)
            val savedAudio = File(libraryManager.audioDir, "${trackId}.$finalExt")
            if (savedAudio.exists()) savedAudio.delete()
            if (!dlResult.file.renameTo(savedAudio)) {
                dlResult.file.copyTo(savedAudio, overwrite = true)
                dlResult.file.delete()
            }

            // Cover art download
            updateTask { it.copy(statusMessage = "Guardando carátula…") }
            val coverFile = downloadCoverArt(trackId, resolvedThumb)

            // Probe actual audio duration using MediaMetadataRetriever
            val probedDurationMs = probeAudioDurationMs(savedAudio)
                .takeIf { it > 0L }
                ?: (task.durationSec * 1000L)

            libraryManager.addDownloadedTrack(
                trackId = trackId,
                title = resolvedTitle,
                artist = task.artist,
                album = task.album,
                durationMs = probedDurationMs,
                audioFile = savedAudio,
                coverFile = coverFile,
                mimeType = dlResult.mimeType ?: "audio/mp4",
                sourceUrl = task.sourceUrl,
                sourceVideoId = videoId,
                targetPlaylistId = task.targetPlaylistId,
                thumbnailUrl = resolvedThumb
            )

            updateTask {
                it.copy(
                    status = MusicDownloadStatus.COMPLETED,
                    progressPercent = 100f,
                    downloadedBytes = savedAudio.length(),
                    totalBytes = savedAudio.length(),
                    speedBytesPerSec = 0L,
                    statusMessage = "Completada"
                )
            }
        } finally {
            HighSpeedDownloadEngine.cleanupPartialDownloadArtifacts(stageFile)
            runCatching { stageFile.delete() }
        }
    }

    private suspend fun downloadCoverArt(trackId: String, thumbUrl: String): File? {
        if (!thumbUrl.startsWith("http", ignoreCase = true)) return null
        val bytes = HighSpeedDownloadEngine.fetchBytesFast(
            urlStr = thumbUrl,
            userAgent = YTM_UA,
            maxBytes = 4 * 1024 * 1024
        ) ?: return null
        if (bytes.size < 256) return null
        val dest = File(libraryManager.coverDir, "$trackId.jpg")
        return runCatching {
            dest.writeBytes(bytes)
            dest
        }.getOrNull()
    }

    private fun probeAudioDurationMs(file: File): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun extractYoutubeVideoId(url: String): String? {
        val patterns = listOf(
            Regex("""(?:youtube\.com|music\.youtube\.com)/watch\?(?:[^#]*&)?v=([a-zA-Z0-9_-]{11})"""),
            Regex("""youtu\.be/([a-zA-Z0-9_-]{11})"""),
            Regex("""(?:youtube\.com|music\.youtube\.com)/(?:embed|shorts|live)/([a-zA-Z0-9_-]{11})""")
        )
        for (p in patterns) {
            p.find(url)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private fun httpPostJson(targetUrl: String, jsonBody: String, referer: String): String? = runCatching {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 9_000
            readTimeout = 12_000
            doOutput = true
            setRequestProperty("User-Agent", YTM_UA)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Origin", referer.trimEnd('/'))
            setRequestProperty("Referer", referer)
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
