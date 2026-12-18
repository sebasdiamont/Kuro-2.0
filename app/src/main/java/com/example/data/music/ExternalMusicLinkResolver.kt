package com.example.data.music

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.web.HiddenWebViewHost
import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.OnlineVideoDownloaderService
import com.example.data.web.YoutubeHybridExtractor
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

enum class ExternalAudioFormat(
    val id: String,
    val label: String,
    val ext: String,
    val mimeType: String
) {
    M4A("m4a", "M4A / AAC", "m4a", "audio/mp4"),
    MP3("mp3", "MP3", "mp3", "audio/mpeg"),
    OPUS("opus", "Opus / WebM", "webm", "audio/webm")
}

data class ExternalMusicTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Long = 0L,
    val thumbnailUrl: String = "",
    val directStreamUrl: String = "",
    val youtubeWatchUrl: String = "",
    val youtubeVideoId: String = "",
    val platformSource: String = ""
)

data class ExternalMusicCollectionResult(
    val sourceUrl: String,
    val platformLabel: String,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val isCollection: Boolean = false,
    val tracks: List<ExternalMusicTrackItem> = emptyList()
)

/**
 * Resolves external music links — single tracks, albums, and playlists — across
 * Spotify, YouTube Music, YouTube playlists, Deezer, Apple Music, SoundCloud,
 * Bandcamp, Mixcloud, and direct audio URLs without requiring user API keys.
 */
object ExternalMusicLinkResolver {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject?.str(key: String): String =
        this?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()
    private fun JsonObject?.longVal(key: String, fallback: Long = 0L): Long =
        this?.get(key)?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() }
            ?: this?.get(key)?.let { runCatching { it.jsonPrimitive.doubleOrNull?.toLong() }.getOrNull() }
            ?: str(key).toLongOrNull()
            ?: fallback

    fun isLikelyDirectAudioUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
        return lower.endsWith(".mp3") ||
            lower.endsWith(".m4a") ||
            lower.endsWith(".aac") ||
            lower.endsWith(".flac") ||
            lower.endsWith(".ogg") ||
            lower.endsWith(".opus") ||
            lower.endsWith(".wav")
    }

    /**
     * Checks whether a pasted URL belongs to a music platform or playlist so both
     * the standalone Music downloader and the general URL downloader can route it cleanly.
     */
    fun isLikelyMusicOrPlaylistUrl(rawUrl: String, forceMusicMode: Boolean = false): Boolean {
        val clean = OnlineVideoDownloaderService.normalizeInputUrl(rawUrl)
        if (clean.isBlank()) return false
        val lower = clean.lowercase(Locale.ROOT)
        if (isLikelyDirectAudioUrl(lower)) return true
        if (lower.contains("open.spotify.com") ||
            lower.contains("spotify.link") ||
            lower.contains("spoti.fi") ||
            lower.contains("music.youtube.com") ||
            lower.contains("soundcloud.com") ||
            lower.contains("bandcamp.com") ||
            lower.contains("mixcloud.com") ||
            lower.contains("deezer.com") ||
            lower.contains("deezer.page.link") ||
            lower.contains("music.apple.com") ||
            lower.contains("audiomack.com")
        ) {
            return true
        }
        val hasPlaylist = lower.contains("youtube.com/playlist") ||
            (lower.contains("youtube.com") && Regex("""[?&]list=(PL|OLAK5uy_|UU|LL|FL)""", RegexOption.IGNORE_CASE).containsMatchIn(clean) &&
                !Regex("""[?&]v=[a-zA-Z0-9_-]{6,}""").containsMatchIn(clean))
        if (hasPlaylist) return true
        if (forceMusicMode && (lower.contains("youtube.com/") || lower.contains("youtu.be/"))) {
            return true
        }
        return false
    }

    suspend fun resolveExternalMusicLink(
        context: Context,
        rawInputUrl: String,
        innertubeService: KuroMusicInnertubeService,
        onStatus: (String) -> Unit = {}
    ): Result<ExternalMusicCollectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val initialUrl = OnlineVideoDownloaderService.normalizeInputUrl(rawInputUrl)
            if (initialUrl.isBlank() || (!initialUrl.startsWith("http://", true) && !initialUrl.startsWith("https://", true))) {
                throw IllegalArgumentException("Pega un enlace HTTP/HTTPS válido de música o playlist.")
            }

            onStatus("Analizando enlace musical…")
            val expandedUrl = expandShortMusicUrl(initialUrl)
            val lower = expandedUrl.lowercase(Locale.ROOT)

            // 1. Direct audio file probe
            if (isLikelyDirectAudioUrl(lower)) {
                val probe = runCatching {
                    HighSpeedDownloadEngine.probeRemoteResource(
                        urlStr = expandedUrl,
                        userAgent = DESKTOP_UA,
                        connectTimeoutMs = 3_500,
                        readTimeoutMs = 4_500
                    )
                }.getOrNull()
                val rawName = expandedUrl.substringAfterLast('/').substringBefore('?')
                    .let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                    .substringBeforeLast('.')
                    .ifBlank { "Pista de audio" }
                return@runCatching ExternalMusicCollectionResult(
                    sourceUrl = expandedUrl,
                    platformLabel = "Audio directo",
                    title = rawName,
                    isCollection = false,
                    tracks = listOf(
                        ExternalMusicTrackItem(
                            id = "direct_${expandedUrl.hashCode()}",
                            title = rawName,
                            artist = "Enlace directo",
                            directStreamUrl = probe?.finalUrl?.ifBlank { expandedUrl } ?: expandedUrl,
                            platformSource = "Directo"
                        )
                    )
                )
            }

            // 2. Spotify (track, album, playlist)
            if (lower.contains("open.spotify.com")) {
                onStatus("Leyendo contenido de Spotify…")
                return@runCatching resolveSpotifyLink(context, expandedUrl, onStatus)
            }

            // 3. Deezer (track, album, playlist)
            if (lower.contains("deezer.com")) {
                onStatus("Leyendo contenido de Deezer…")
                resolveDeezerLink(expandedUrl)?.let { return@runCatching it }
            }

            // 4. Apple Music (track, album, playlist)
            if (lower.contains("music.apple.com")) {
                onStatus("Leyendo contenido de Apple Music…")
                resolveAppleMusicLink(expandedUrl)?.let { return@runCatching it }
            }

            // 5. YouTube Music / YouTube Playlists, Albums, and Tracks
            if (lower.contains("music.youtube.com") || lower.contains("youtube.com") || lower.contains("youtu.be")) {
                onStatus("Cargando desde YouTube / YouTube Music…")
                resolveYoutubeMusicOrPlaylist(context, expandedUrl, innertubeService, onStatus)?.let {
                    return@runCatching it
                }
            }

            // 6. SoundCloud / Bandcamp / Mixcloud / Audiomack / Universal yt-dlp flat-playlist
            onStatus("Extrayendo pistas con motor multimedia…")
            resolveWithYtdlpCollection(context, expandedUrl)
                ?: run {
                    // Last check: remote resource with audio/* MIME header
                    val probe = runCatching {
                        HighSpeedDownloadEngine.probeRemoteResource(expandedUrl, userAgent = DESKTOP_UA)
                    }.getOrNull()
                    val mime = probe?.mimeType?.lowercase(Locale.ROOT).orEmpty()
                    if (mime.startsWith("audio/")) {
                        val title = expandedUrl.substringAfterLast('/').substringBefore('?').substringBeforeLast('.')
                            .ifBlank { "Audio externo" }
                        ExternalMusicCollectionResult(
                            sourceUrl = expandedUrl,
                            platformLabel = "Audio web",
                            title = title,
                            isCollection = false,
                            tracks = listOf(
                                ExternalMusicTrackItem(
                                    id = "probe_${expandedUrl.hashCode()}",
                                    title = title,
                                    artist = "Web",
                                    directStreamUrl = probe?.finalUrl?.ifBlank { expandedUrl } ?: expandedUrl,
                                    platformSource = "Web"
                                )
                            )
                        )
                    } else {
                        throw IllegalStateException("No se pudieron extraer canciones desde ese enlace. Prueba con Spotify, YouTube Music, YouTube, SoundCloud, Deezer, Bandcamp o un archivo de audio.")
                    }
                }
        }
    }

    /**
     * Resolves a single item into an actionable download URL: either direct audio URL
     * or a YouTube Music watch URL ready for YoutubeHybridExtractor / HighSpeedDownloadEngine.
     */
    suspend fun resolveTrackDownloadSource(
        track: ExternalMusicTrackItem,
        innertubeService: KuroMusicInnertubeService
    ): ResolvedExternalAudioSource = withContext(Dispatchers.IO) {
        if (track.directStreamUrl.startsWith("http", ignoreCase = true)) {
            return@withContext ResolvedExternalAudioSource(
                targetUrl = track.directStreamUrl,
                isDirectAudioFile = true,
                matchedYoutubeVideoId = "",
                thumbnailUrl = track.thumbnailUrl
            )
        }
        if (track.youtubeVideoId.isNotBlank()) {
            return@withContext ResolvedExternalAudioSource(
                targetUrl = track.youtubeWatchUrl.ifBlank { "https://music.youtube.com/watch?v=${track.youtubeVideoId}" },
                isDirectAudioFile = false,
                matchedYoutubeVideoId = track.youtubeVideoId,
                thumbnailUrl = track.thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/${track.youtubeVideoId}/hqdefault.jpg" }
            )
        }
        if (track.youtubeWatchUrl.startsWith("http", ignoreCase = true)) {
            return@withContext ResolvedExternalAudioSource(
                targetUrl = track.youtubeWatchUrl,
                isDirectAudioFile = false,
                matchedYoutubeVideoId = extractYoutubeVideoId(track.youtubeWatchUrl).orEmpty(),
                thumbnailUrl = track.thumbnailUrl
            )
        }

        // Cross-platform metadata match (Spotify / Deezer / Apple Music -> YouTube Music)
        val queryParts = listOf(track.title, track.artist)
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("Artista desconocido", true) && !it.equals("Spotify", true) }
        val primaryQuery = queryParts.joinToString(" ").ifBlank { track.title }

        val songResp = runCatching {
            innertubeService.searchKuroMusic(primaryQuery, KuroMusicSearchFilter.SONGS).getOrNull()
        }.getOrNull()
        val allCandidates = buildList {
            songResp?.results?.filter { it.type == MusicSearchResultType.TRACK }?.let(::addAll)
            if (isEmpty()) {
                val broad = runCatching {
                    innertubeService.searchKuroMusic(primaryQuery, KuroMusicSearchFilter.ALL).getOrNull()
                }.getOrNull()
                broad?.results?.filter { it.type == MusicSearchResultType.TRACK }?.let(::addAll)
            }
        }
        val best = pickBestYoutubeMatch(track, allCandidates)
            ?: throw IllegalStateException("No se encontró equivalente reproducible para \"${track.title}\".")

        ResolvedExternalAudioSource(
            targetUrl = "https://music.youtube.com/watch?v=${best.id}",
            isDirectAudioFile = false,
            matchedYoutubeVideoId = best.id,
            thumbnailUrl = track.thumbnailUrl.ifBlank { best.thumbnailUrl }
        )
    }

    data class ResolvedExternalAudioSource(
        val targetUrl: String,
        val isDirectAudioFile: Boolean,
        val matchedYoutubeVideoId: String,
        val thumbnailUrl: String
    )

    private fun pickBestYoutubeMatch(
        track: ExternalMusicTrackItem,
        candidates: List<MusicSearchResult>
    ): MusicSearchResult? {
        if (candidates.isEmpty()) return null
        val normTitle = normalizeSearchTokens(track.title)
        val normArtist = normalizeSearchTokens(track.artist)
        return candidates.maxByOrNull { cand ->
            var score = 0
            val cTitle = normalizeSearchTokens(cand.title)
            val cArtist = normalizeSearchTokens(cand.artist)
            if (cTitle == normTitle) score += 50
            else if (cTitle.contains(normTitle) || normTitle.contains(cTitle)) score += 30
            val titleOverlap = normTitle.split(' ').count { it.length > 2 && cTitle.contains(it) }
            score += titleOverlap * 8
            if (normArtist.isNotBlank() && (cArtist.contains(normArtist) || normArtist.contains(cArtist) || cTitle.contains(normArtist))) {
                score += 35
            } else {
                val artistOverlap = normArtist.split(' ').count { it.length > 2 && (cArtist.contains(it) || cTitle.contains(it)) }
                score += artistOverlap * 12
            }
            if (track.durationSec > 0L && cand.durationSec > 0L) {
                val diff = abs(track.durationSec - cand.durationSec)
                score += when {
                    diff <= 4L -> 25
                    diff <= 12L -> 12
                    diff > 45L -> -20
                    else -> 0
                }
            }
            score
        }
    }

    private fun normalizeSearchTokens(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
            .replace(Regex("""[^a-z0-9áéíóúüñ\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    // -------------------------------------------------------------------------
    // Redirect & HTTP Helpers
    // -------------------------------------------------------------------------

    private fun expandShortMusicUrl(urlStr: String): String {
        val lower = urlStr.lowercase(Locale.ROOT)
        val needsExpand = lower.contains("spotify.link") ||
            lower.contains("spoti.fi") ||
            lower.contains("deezer.page.link") ||
            lower.contains("on.soundcloud.com") ||
            lower.contains("apple.co")
        if (!needsExpand) return urlStr

        var current = urlStr
        repeat(6) {
            if (!current.startsWith("http://", true) && !current.startsWith("https://", true)) {
                return current
            }
            val next = runCatching {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 4_500
                    readTimeout = 5_000
                    setRequestProperty("User-Agent", DESKTOP_UA)
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location").orEmpty().trim()
                        if (loc.isNotBlank()) URL(URL(current), loc).toString() else null
                    } else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: return current
            if (!next.startsWith("http://", true) && !next.startsWith("https://", true)) {
                return current
            }
            current = next
        }
        return current
    }

    private fun httpGetText(urlStr: String, userAgent: String = DESKTOP_UA): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 7_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching null
            val baos = ByteArrayOutputStream()
            conn.inputStream.use { inp ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    baos.write(buf, 0, n)
                    if (baos.size() > 6 * 1024 * 1024) break
                }
            }
            baos.toString("UTF-8")
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    // -------------------------------------------------------------------------
    // Spotify Extractor (Embed __NEXT_DATA__ -> Page HTML / oEmbed -> WebView)
    // -------------------------------------------------------------------------

    private suspend fun resolveSpotifyLink(
        context: Context,
        spotifyUrl: String,
        onStatus: (String) -> Unit
    ): ExternalMusicCollectionResult {
        val match = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(track|playlist|album)/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(spotifyUrl)
            ?: throw IllegalArgumentException("Enlace de Spotify no reconocido. Usa un link de canción, álbum o playlist.")

        val kind = match.groupValues[1].lowercase(Locale.ROOT)
        val spotifyId = match.groupValues[2]
        val canonicalUrl = "https://open.spotify.com/$kind/$spotifyId"
        val embedUrl = "https://open.spotify.com/embed/$kind/$spotifyId"

        val embedHtml = httpGetText(embedUrl)
        if (!embedHtml.isNullOrBlank()) {
            parseSpotifyEmbedHtml(embedHtml, canonicalUrl, kind, spotifyId)?.let { parsed ->
                if (parsed.tracks.isNotEmpty()) return parsed
            }
        }

        // Fallback 2: Fetch main open.spotify.com page + oEmbed metadata for track/collection
        val pageHtml = httpGetText(canonicalUrl)
        if (!pageHtml.isNullOrBlank()) {
            parseSpotifyEmbedHtml(pageHtml, canonicalUrl, kind, spotifyId)?.let { parsed ->
                if (parsed.tracks.isNotEmpty()) return parsed
            }
            parseSpotifyPageMeta(pageHtml, canonicalUrl, kind, spotifyId)?.let { parsed ->
                if (parsed.tracks.isNotEmpty()) return parsed
            }
        }

        // Fallback 3: HiddenWebView rendering of Spotify page/embed
        onStatus("Cargando lista de Spotify en vista web…")
        scrapeSpotifyViaHiddenWebView(context, embedUrl, canonicalUrl, kind, spotifyId)?.let { parsed ->
            if (parsed.tracks.isNotEmpty()) return parsed
        }

        // Fallback 4: oEmbed title for single track
        if (kind == "track") {
            val oembedRaw = httpGetText("https://open.spotify.com/oembed?url=${URLEncoder.encode(canonicalUrl, "UTF-8")}")
            val oembedObj = oembedRaw?.let { runCatching { json.parseToJsonElement(it).asObj() }.getOrNull() }
            val title = oembedObj.str("title").trim()
            if (title.isNotBlank()) {
                return ExternalMusicCollectionResult(
                    sourceUrl = canonicalUrl,
                    platformLabel = "Spotify",
                    title = title,
                    coverUrl = oembedObj.str("thumbnail_url"),
                    isCollection = false,
                    tracks = listOf(
                        ExternalMusicTrackItem(
                            id = "sp_$spotifyId",
                            title = title,
                            artist = "",
                            thumbnailUrl = oembedObj.str("thumbnail_url"),
                            platformSource = "Spotify"
                        )
                    )
                )
            }
        }

        throw IllegalStateException("No se pudieron leer las pistas de este enlace de Spotify (puede ser privado o estar restringido).")
    }

    private fun parseSpotifyEmbedHtml(
        html: String,
        canonicalUrl: String,
        kind: String,
        spotifyId: String
    ): ExternalMusicCollectionResult? {
        val nextDataRaw = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.getOrNull(1)?.trim() ?: return null

        val root = runCatching { json.parseToJsonElement(nextDataRaw).asObj() }.getOrNull() ?: return null
        val entity = root["props"].asObj()
            ?.get("pageProps").asObj()
            ?.get("state").asObj()
            ?.get("data").asObj()
            ?.get("entity").asObj()
            ?: return null

        val entityTitle = entity.str("title").ifBlank { entity.str("name") }.trim()
        val entitySubtitle = entity.str("subtitle").trim()
        val coverUrl = extractSpotifyCover(entity)

        if (kind == "track") {
            val artists = extractSpotifyArtists(entity).ifBlank { entitySubtitle }
            val durMs = entity.longVal("duration", 0L)
            if (entityTitle.isBlank()) return null
            return ExternalMusicCollectionResult(
                sourceUrl = canonicalUrl,
                platformLabel = "Spotify",
                title = entityTitle,
                subtitle = artists,
                coverUrl = coverUrl,
                isCollection = false,
                tracks = listOf(
                    ExternalMusicTrackItem(
                        id = "sp_$spotifyId",
                        title = entityTitle,
                        artist = artists,
                        durationSec = (durMs / 1000L).coerceAtLeast(0L),
                        thumbnailUrl = coverUrl,
                        platformSource = "Spotify"
                    )
                )
            )
        }

        val trackListArr = entity["trackList"].asArr()
            ?: entity["tracks"].asObj()?.get("items").asArr()
            ?: return null

        val tracks = ArrayList<ExternalMusicTrackItem>(trackListArr.size)
        for ((idx, el) in trackListArr.withIndex()) {
            val tObj = el.asObj()?.get("track").asObj() ?: el.asObj() ?: continue
            val tTitle = tObj.str("title").ifBlank { tObj.str("name") }.trim()
            if (tTitle.isBlank()) continue
            val tArtist = extractSpotifyArtists(tObj)
                .ifBlank { tObj.str("subtitle").trim() }
                .ifBlank { if (kind == "album") entitySubtitle else "" }
            val durMs = tObj.longVal("duration", tObj.longVal("duration_ms", 0L))
            val uriId = tObj.str("uri").substringAfterLast(':').ifBlank { "${spotifyId}_$idx" }
            tracks.add(
                ExternalMusicTrackItem(
                    id = "sp_$uriId",
                    title = tTitle,
                    artist = tArtist,
                    album = if (kind == "album") entityTitle else "",
                    durationSec = (durMs / 1000L).coerceAtLeast(0L),
                    thumbnailUrl = extractSpotifyCover(tObj).ifBlank { coverUrl },
                    platformSource = "Spotify"
                )
            )
        }
        if (tracks.isEmpty()) return null
        return ExternalMusicCollectionResult(
            sourceUrl = canonicalUrl,
            platformLabel = if (kind == "album") "Spotify Álbum" else "Spotify Playlist",
            title = entityTitle.ifBlank { if (kind == "album") "Álbum de Spotify" else "Playlist de Spotify" },
            subtitle = "${tracks.size} canciones" + if (entitySubtitle.isNotBlank()) " · $entitySubtitle" else "",
            coverUrl = coverUrl,
            isCollection = true,
            tracks = tracks
        )
    }

    private fun extractSpotifyArtists(obj: JsonObject): String {
        val arr = obj["artists"].asArr() ?: return ""
        return arr.mapNotNull { it.asObj()?.str("name")?.takeIf { n -> n.isNotBlank() } }
            .joinToString(", ")
    }

    private fun extractSpotifyCover(obj: JsonObject): String {
        val sources = obj["coverArt"].asObj()?.get("sources").asArr()
            ?: obj["visualIdentity"].asObj()?.get("image").asArr()
            ?: obj["album"].asObj()?.get("images").asArr()
            ?: return ""
        return sources.lastOrNull()?.asObj()?.str("url")
            ?: sources.firstOrNull()?.asObj()?.str("url")
            ?: ""
    }

    private fun parseSpotifyPageMeta(
        html: String,
        canonicalUrl: String,
        kind: String,
        spotifyId: String
    ): ExternalMusicCollectionResult? {
        val ogTitle = extractMetaTag(html, "og:title")
        val ogDesc = extractMetaTag(html, "og:description")
        val ogImg = extractMetaTag(html, "og:image")
        if (kind == "track" && ogTitle.isNotBlank()) {
            val artist = ogDesc.substringAfter("·", "").substringBefore("·").trim()
                .ifBlank { ogDesc.substringBefore(" - ", "").trim() }
            return ExternalMusicCollectionResult(
                sourceUrl = canonicalUrl,
                platformLabel = "Spotify",
                title = ogTitle,
                subtitle = artist,
                coverUrl = ogImg,
                isCollection = false,
                tracks = listOf(
                    ExternalMusicTrackItem(
                        id = "sp_$spotifyId",
                        title = ogTitle,
                        artist = artist,
                        thumbnailUrl = ogImg,
                        platformSource = "Spotify"
                    )
                )
            )
        }
        return null
    }

    private suspend fun scrapeSpotifyViaHiddenWebView(
        context: Context,
        embedUrl: String,
        canonicalUrl: String,
        kind: String,
        spotifyId: String
    ): ExternalMusicCollectionResult? = withTimeoutOrNull(10_000L) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val attached = runCatching {
                    HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
                }.getOrNull()
                if (attached == null) {
                    if (cont.isActive) cont.resume(null)
                    return@suspendCancellableCoroutine
                }
                val handler = Handler(Looper.getMainLooper())
                var finished = false
                fun finish(res: ExternalMusicCollectionResult?) {
                    if (finished) return
                    finished = true
                    handler.post { runCatching { attached.cleanup() } }
                    if (cont.isActive) cont.resume(res)
                }
                cont.invokeOnCancellation {
                    handler.post { runCatching { attached.cleanup() } }
                }

                val jsExtract = """
                    (function(){
                      try {
                        var nd = document.getElementById('__NEXT_DATA__');
                        if (nd && nd.textContent) {
                          return JSON.stringify({nextData: nd.textContent});
                        }
                        var rows = Array.prototype.slice.call(document.querySelectorAll('[data-testid="tracklist-row"]'));
                        var items = rows.map(function(r, i){
                          var texts = Array.prototype.slice.call(r.querySelectorAll('a, span, div'))
                            .map(function(el){ return (el.innerText || '').trim(); })
                            .filter(function(t){ return t.length > 0 && t.indexOf('\n') === -1; });
                          return { title: texts[0] || '', artist: texts[1] || '' };
                        }).filter(function(x){ return x.title; });
                        var title = document.title || '';
                        return JSON.stringify({ title: title, items: items });
                      } catch(e) { return '{}'; }
                    })();
                """.trimIndent()

                attached.webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val s = request?.url?.scheme?.lowercase(Locale.ROOT).orEmpty()
                        return s != "http" && s != "https"
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        handler.postDelayed({
                            if (finished) return@postDelayed
                            attached.webView.evaluateJavascript(jsExtract) { raw ->
                                val parsed = runCatching {
                                    val unquoted = if (raw.trim().startsWith("\"")) {
                                        json.parseToJsonElement(raw).jsonPrimitive.content
                                    } else raw
                                    val obj = json.parseToJsonElement(unquoted).asObj() ?: return@runCatching null
                                    val nextRaw = obj.str("nextData")
                                    if (nextRaw.isNotBlank()) {
                                        val fakeHtml = "<script id=\"__NEXT_DATA__\">$nextRaw</script>"
                                        return@runCatching parseSpotifyEmbedHtml(fakeHtml, canonicalUrl, kind, spotifyId)
                                    }
                                    val itemsArr = obj["items"].asArr() ?: return@runCatching null
                                    val list = itemsArr.mapIndexedNotNull { idx, el ->
                                        val io = el.asObj() ?: return@mapIndexedNotNull null
                                        val t = io.str("title").trim()
                                        if (t.isBlank()) return@mapIndexedNotNull null
                                        ExternalMusicTrackItem(
                                            id = "sp_${spotifyId}_$idx",
                                            title = t,
                                            artist = io.str("artist").trim(),
                                            platformSource = "Spotify"
                                        )
                                    }
                                    if (list.isEmpty()) null else ExternalMusicCollectionResult(
                                        sourceUrl = canonicalUrl,
                                        platformLabel = "Spotify",
                                        title = obj.str("title").substringBefore(" | ").ifBlank { "Spotify" },
                                        subtitle = "${list.size} canciones",
                                        isCollection = list.size > 1 || kind != "track",
                                        tracks = list
                                    )
                                }.getOrNull()
                                finish(parsed)
                            }
                        }, 900L)
                    }
                }
                attached.webView.loadUrl(embedUrl)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Deezer & Apple Music Extractors
    // -------------------------------------------------------------------------

    private fun resolveDeezerLink(url: String): ExternalMusicCollectionResult? {
        val m = Regex("""deezer\.com/(?:[a-z]{2}/)?(track|album|playlist)/(\d+)""", RegexOption.IGNORE_CASE)
            .find(url) ?: return null
        val kind = m.groupValues[1].lowercase(Locale.ROOT)
        val id = m.groupValues[2]
        val raw = httpGetText("https://api.deezer.com/$kind/$id?limit=250") ?: return null
        val root = runCatching { json.parseToJsonElement(raw).asObj() }.getOrNull() ?: return null
        if (root.containsKey("error")) return null

        val title = root.str("title").trim()
        val cover = root.str("cover_xl")
            .ifBlank { root.str("picture_xl") }
            .ifBlank { root["album"].asObj()?.str("cover_xl").orEmpty() }

        if (kind == "track") {
            val artist = root["artist"].asObj()?.str("name").orEmpty()
            val album = root["album"].asObj()?.str("title").orEmpty()
            val dur = root.longVal("duration", 0L)
            if (title.isBlank()) return null
            return ExternalMusicCollectionResult(
                sourceUrl = url,
                platformLabel = "Deezer",
                title = title,
                subtitle = artist,
                coverUrl = cover,
                isCollection = false,
                tracks = listOf(
                    ExternalMusicTrackItem(
                        id = "dz_$id",
                        title = title,
                        artist = artist,
                        album = album,
                        durationSec = dur,
                        thumbnailUrl = cover,
                        platformSource = "Deezer"
                    )
                )
            )
        }

        val itemsArr = root["tracks"].asObj()?.get("data").asArr() ?: return null
        val collectionArtist = root["artist"].asObj()?.str("name").orEmpty()
        val tracks = itemsArr.mapNotNull { el ->
            val t = el.asObj() ?: return@mapNotNull null
            val tTitle = t.str("title").trim()
            if (tTitle.isBlank()) return@mapNotNull null
            val tArtist = t["artist"].asObj()?.str("name").orEmpty().ifBlank { collectionArtist }
            val tAlbum = t["album"].asObj()?.str("title").orEmpty().ifBlank { if (kind == "album") title else "" }
            val tCover = t["album"].asObj()?.str("cover_xl").orEmpty().ifBlank { cover }
            ExternalMusicTrackItem(
                id = "dz_${t.str("id").ifBlank { tTitle.hashCode().toString() }}",
                title = tTitle,
                artist = tArtist,
                album = tAlbum,
                durationSec = t.longVal("duration", 0L),
                thumbnailUrl = tCover,
                platformSource = "Deezer"
            )
        }
        if (tracks.isEmpty()) return null
        return ExternalMusicCollectionResult(
            sourceUrl = url,
            platformLabel = "Deezer",
            title = title.ifBlank { "Deezer" },
            subtitle = "${tracks.size} canciones",
            coverUrl = cover,
            isCollection = true,
            tracks = tracks
        )
    }

    private fun resolveAppleMusicLink(url: String): ExternalMusicCollectionResult? {
        val html = httpGetText(url) ?: return null
        val ogTitle = extractMetaTag(html, "og:title").ifBlank { "Apple Music" }
        val ogImg = extractMetaTag(html, "og:image")

        // Try serialized-server-data track items JSON inside Apple Music web app
        val tracks = ArrayList<ExternalMusicTrackItem>()
        val seen = HashSet<String>()
        val trackJsonRegex = Regex(
            """"title"\s*:\s*"([^"]{1,160})"[^\}]{0,600}?"artistName"\s*:\s*"([^"]{1,120})"""",
            RegexOption.DOT_MATCHES_ALL
        )
        for (m in trackJsonRegex.findAll(html)) {
            val t = unescapeJsonText(m.groupValues[1]).trim()
            val a = unescapeJsonText(m.groupValues[2]).trim()
            if (t.isNotBlank() && a.isNotBlank() && !t.equals(ogTitle, true) && seen.add("$t|$a")) {
                tracks.add(
                    ExternalMusicTrackItem(
                        id = "am_${tracks.size}_${t.hashCode()}",
                        title = t,
                        artist = a,
                        album = ogTitle.substringBefore(" - "),
                        thumbnailUrl = ogImg,
                        platformSource = "Apple Music"
                    )
                )
            }
            if (tracks.size >= 150) break
        }

        if (tracks.isEmpty()) {
            // Try LD+JSON structured tracks
            val ldMatches = Regex(
                """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            ).findAll(html)
            for (ld in ldMatches) {
                val obj = runCatching { json.parseToJsonElement(ld.groupValues[1]).asObj() }.getOrNull() ?: continue
                val ldTracks = obj["track"].asArr() ?: obj["tracks"].asArr() ?: continue
                for ((idx, el) in ldTracks.withIndex()) {
                    val to = el.asObj() ?: continue
                    val name = to.str("name").trim()
                    if (name.isBlank()) continue
                    val artist = to["byArtist"].asObj()?.str("name").orEmpty()
                        .ifBlank { ogTitle.substringAfter(" - ", "").trim() }
                    if (seen.add("$name|$artist")) {
                        tracks.add(
                            ExternalMusicTrackItem(
                                id = "am_ld_$idx",
                                title = name,
                                artist = artist,
                                thumbnailUrl = ogImg,
                                platformSource = "Apple Music"
                            )
                        )
                    }
                }
            }
        }

        if (tracks.isEmpty() && url.contains("?i=")) {
            val cleanTitle = ogTitle.substringBefore(" - ").substringBefore(" by ").trim()
            val artist = extractMetaTag(html, "music:musician_description").ifBlank { "" }
            if (cleanTitle.isNotBlank()) {
                tracks.add(
                    ExternalMusicTrackItem(
                        id = "am_single_${url.hashCode()}",
                        title = cleanTitle,
                        artist = artist,
                        thumbnailUrl = ogImg,
                        platformSource = "Apple Music"
                    )
                )
            }
        }

        if (tracks.isEmpty()) return null
        return ExternalMusicCollectionResult(
            sourceUrl = url,
            platformLabel = "Apple Music",
            title = ogTitle,
            subtitle = if (tracks.size > 1) "${tracks.size} canciones" else tracks.first().artist,
            coverUrl = ogImg,
            isCollection = tracks.size > 1,
            tracks = tracks
        )
    }

    // -------------------------------------------------------------------------
    // YouTube Music & YouTube Playlists / Tracks
    // -------------------------------------------------------------------------

    private suspend fun resolveYoutubeMusicOrPlaylist(
        context: Context,
        cleanUrl: String,
        innertubeService: KuroMusicInnertubeService,
        onStatus: (String) -> Unit
    ): ExternalMusicCollectionResult? {
        val listId = Regex("""[?&]list=([a-zA-Z0-9_-]+)""").find(cleanUrl)?.groupValues?.getOrNull(1)
        val browseId = Regex("""music\.youtube\.com/browse/([a-zA-Z0-9_-]+)""").find(cleanUrl)?.groupValues?.getOrNull(1)
        val videoId = extractYoutubeVideoId(cleanUrl)

        val collectionBrowseId = when {
            !browseId.isNullOrBlank() -> browseId
            !listId.isNullOrBlank() && videoId.isNullOrBlank() -> if (listId.startsWith("VL")) listId else "VL$listId"
            !listId.isNullOrBlank() && cleanUrl.contains("music.youtube.com", true) ->
                if (listId.startsWith("VL")) listId else "VL$listId"
            else -> null
        }

        if (!collectionBrowseId.isNullOrBlank()) {
            onStatus("Cargando playlist desde YouTube Music…")
            val detail = innertubeService.fetchDetailPage(collectionBrowseId, maxPages = 6).getOrNull()
            if (detail != null && detail.tracks.isNotEmpty()) {
                val mapped = detail.tracks.map { t ->
                    ExternalMusicTrackItem(
                        id = "yt_${t.id}",
                        title = t.title,
                        artist = t.artist,
                        album = t.album.ifBlank { detail.title },
                        durationSec = t.durationSec,
                        thumbnailUrl = t.thumbnailUrl.ifBlank { detail.thumbnailUrl },
                        youtubeWatchUrl = "https://music.youtube.com/watch?v=${t.id}",
                        youtubeVideoId = t.id,
                        platformSource = "YouTube Music"
                    )
                }
                return ExternalMusicCollectionResult(
                    sourceUrl = cleanUrl,
                    platformLabel = if (detail.isAlbum) "YT Music Álbum" else "YT Music Playlist",
                    title = detail.title.ifBlank { "Playlist de YouTube Music" },
                    subtitle = "${mapped.size} canciones" + if (detail.subtitle.isNotBlank()) " · ${detail.subtitle}" else "",
                    coverUrl = detail.thumbnailUrl,
                    isCollection = true,
                    tracks = mapped
                )
            }
            // Fallback to yt-dlp --flat-playlist when Innertube browse returns empty (e.g., Mixes / RD)
            onStatus("Extrayendo playlist con motor yt-dlp…")
            resolveWithYtdlpCollection(context, cleanUrl)?.let { return it }
        }

        if (!videoId.isNullOrBlank()) {
            val oembedRaw = httpGetText(
                "https://www.youtube.com/oembed?url=${URLEncoder.encode("https://www.youtube.com/watch?v=$videoId", "UTF-8")}&format=json"
            )
            val oembedObj = oembedRaw?.let { runCatching { json.parseToJsonElement(it).asObj() }.getOrNull() }
            val oembedTitle = oembedObj.str("title").trim()
            val oembedAuthor = oembedObj.str("author_name").removeSuffix(" - Topic").trim()
            val oembedThumb = oembedObj.str("thumbnail_url").ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }
            if (oembedTitle.isNotBlank()) {
                return ExternalMusicCollectionResult(
                    sourceUrl = cleanUrl,
                    platformLabel = "YouTube Music",
                    title = oembedTitle,
                    subtitle = oembedAuthor,
                    coverUrl = oembedThumb,
                    isCollection = false,
                    tracks = listOf(
                        ExternalMusicTrackItem(
                            id = "yt_$videoId",
                            title = oembedTitle,
                            artist = oembedAuthor.ifBlank { "YouTube Music" },
                            thumbnailUrl = oembedThumb,
                            youtubeWatchUrl = "https://music.youtube.com/watch?v=$videoId",
                            youtubeVideoId = videoId,
                            platformSource = "YouTube Music"
                        )
                    )
                )
            }
            val watchRes = YoutubeHybridExtractor.resolveWatchPageOnly(context, videoId)
            if (watchRes != null && watchRes.title.isNotBlank()) {
                return ExternalMusicCollectionResult(
                    sourceUrl = cleanUrl,
                    platformLabel = "YouTube Music",
                    title = watchRes.title,
                    coverUrl = watchRes.thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                    isCollection = false,
                    tracks = listOf(
                        ExternalMusicTrackItem(
                            id = "yt_$videoId",
                            title = watchRes.title,
                            artist = "YouTube Music",
                            thumbnailUrl = watchRes.thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                            youtubeWatchUrl = "https://music.youtube.com/watch?v=$videoId",
                            youtubeVideoId = videoId,
                            platformSource = "YouTube Music"
                        )
                    )
                )
            }
            resolveWithYtdlpCollection(context, "https://music.youtube.com/watch?v=$videoId")?.let {
                if (it.tracks.isNotEmpty()) return it
            }
            val title = "Audio de YouTube ($videoId)"
            return ExternalMusicCollectionResult(
                sourceUrl = cleanUrl,
                platformLabel = "YouTube Music",
                title = title,
                coverUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                isCollection = false,
                tracks = listOf(
                    ExternalMusicTrackItem(
                        id = "yt_$videoId",
                        title = title,
                        artist = "YouTube Music",
                        thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                        youtubeWatchUrl = "https://music.youtube.com/watch?v=$videoId",
                        youtubeVideoId = videoId,
                        platformSource = "YouTube Music"
                    )
                )
            )
        }
        return null
    }

    // -------------------------------------------------------------------------
    // Universal Flat-Playlist / Track Extractor via yt-dlp (SoundCloud, Bandcamp, Mixcloud, etc.)
    // -------------------------------------------------------------------------

    private suspend fun resolveWithYtdlpCollection(
        context: Context,
        cleanUrl: String
    ): ExternalMusicCollectionResult? = withContext(Dispatchers.IO) {
        if (!YoutubeHybridExtractor.ensureYtdlpInitialized(context)) return@withContext null
        val resp = withTimeoutOrNull(22_000L) {
            runCatching {
                val req = YoutubeDLRequest(cleanUrl).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                    addOption("--no-update")
                    addOption("--force-ipv4")
                    addOption("--socket-timeout", "10")
                }
                YoutubeDL.getInstance().execute(req) { _, _, _ -> }
            }.getOrNull()
        } ?: return@withContext null

        val outText = resp.out?.trim().orEmpty()
        if (outText.isBlank()) return@withContext null
        val root = runCatching { json.parseToJsonElement(outText).asObj() }.getOrNull() ?: return@withContext null

        val platform = root.str("extractor_key")
            .ifBlank { OnlineVideoDownloaderService.detectPlatformLabel(cleanUrl) }
            .ifBlank { "Multimedia" }
        val rootTitle = root.str("title").trim()
        val rootThumb = root.str("thumbnail").ifBlank {
            root["thumbnails"].asArr()?.lastOrNull()?.asObj()?.str("url").orEmpty()
        }
        val entries = root["entries"].asArr()

        if (entries != null && entries.isNotEmpty()) {
            val items = ArrayList<ExternalMusicTrackItem>(entries.size)
            for ((idx, el) in entries.withIndex()) {
                val e = el.asObj() ?: continue
                val tTitle = e.str("title").trim()
                if (tTitle.isBlank() || tTitle.equals("[Deleted video]", true) || tTitle.equals("[Private video]", true)) {
                    continue
                }
                val entryId = e.str("id").ifBlank { "item_$idx" }
                val entryUrl = e.str("webpage_url").ifBlank { e.str("url") }.let { u ->
                    when {
                        u.startsWith("http") -> u
                        cleanUrl.contains("youtube", true) && entryId.length == 11 ->
                            "https://www.youtube.com/watch?v=$entryId"
                        else -> ""
                    }
                }
                if (entryUrl.isBlank()) continue
                val ytId = extractYoutubeVideoId(entryUrl).orEmpty()
                val tArtist = e.str("artist")
                    .ifBlank { e.str("uploader") }
                    .ifBlank { e.str("channel") }
                    .ifBlank { root.str("uploader") }
                    .ifBlank { platform }
                val tThumb = e.str("thumbnail").ifBlank {
                    e["thumbnails"].asArr()?.lastOrNull()?.asObj()?.str("url").orEmpty()
                }.ifBlank {
                    if (ytId.isNotBlank()) "https://i.ytimg.com/vi/$ytId/hqdefault.jpg" else rootThumb
                }
                items.add(
                    ExternalMusicTrackItem(
                        id = "${platform.lowercase(Locale.ROOT)}_$entryId",
                        title = tTitle,
                        artist = tArtist,
                        album = e.str("album").ifBlank { rootTitle },
                        durationSec = e.longVal("duration", 0L),
                        thumbnailUrl = tThumb,
                        youtubeWatchUrl = entryUrl,
                        youtubeVideoId = ytId,
                        platformSource = platform
                    )
                )
            }
            if (items.isEmpty()) return@withContext null
            return@withContext ExternalMusicCollectionResult(
                sourceUrl = cleanUrl,
                platformLabel = platform,
                title = rootTitle.ifBlank { "Playlist de $platform" },
                subtitle = "${items.size} pistas",
                coverUrl = rootThumb.ifBlank { items.firstOrNull()?.thumbnailUrl.orEmpty() },
                isCollection = true,
                tracks = items
            )
        }

        // Single track response
        if (rootTitle.isBlank()) return@withContext null
        val singleId = root.str("id").ifBlank { cleanUrl.hashCode().toString() }
        val singleArtist = root.str("artist")
            .ifBlank { root.str("creator") }
            .ifBlank { root.str("uploader") }
            .ifBlank { root.str("channel") }
            .ifBlank { platform }
        val webpage = root.str("webpage_url").ifBlank { cleanUrl }
        val ytId = extractYoutubeVideoId(webpage).orEmpty()
        return@withContext ExternalMusicCollectionResult(
            sourceUrl = cleanUrl,
            platformLabel = platform,
            title = rootTitle,
            subtitle = singleArtist,
            coverUrl = rootThumb,
            isCollection = false,
            tracks = listOf(
                ExternalMusicTrackItem(
                    id = "${platform.lowercase(Locale.ROOT)}_$singleId",
                    title = rootTitle,
                    artist = singleArtist,
                    album = root.str("album"),
                    durationSec = root.longVal("duration", 0L),
                    thumbnailUrl = rootThumb,
                    youtubeWatchUrl = webpage,
                    youtubeVideoId = ytId,
                    platformSource = platform
                )
            )
        )
    }

    private fun extractMetaTag(html: String, propertyOrName: String): String {
        val esc = Regex.escape(propertyOrName)
        val p1 = Regex(
            """<meta[^>]+(?:property|name)=["']$esc["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        val p2 = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$esc["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        return (p1 ?: p2).orEmpty()
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .trim()
    }

    private fun unescapeJsonText(raw: String): String =
        raw.replace("\\\"", "\"")
            .replace("\\/", "/")
            .replace("\\n", " ")
            .replace("\\u0026", "&")

    private fun extractYoutubeVideoId(url: String): String? {
        return Regex("""(?:v=|youtu\.be/|shorts/|embed/)([a-zA-Z0-9_-]{11})""")
            .find(url)?.groupValues?.getOrNull(1)
    }
}
