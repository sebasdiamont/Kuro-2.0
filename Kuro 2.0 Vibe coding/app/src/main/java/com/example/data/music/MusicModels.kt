package com.example.data.music

import kotlinx.serialization.Serializable

@Serializable
data class MusicTrack(
    val id: String,
    val title: String,
    val artist: String = "Artista desconocido",
    val album: String = "Sencillos",
    val durationMs: Long = 0L,
    val filePath: String = "",
    val coverPath: String? = null,
    val thumbnailUrl: String = "",
    val mimeType: String = "audio/mp4",
    val fileSize: Long = 0L,
    val sourceUrl: String = "",
    val sourceVideoId: String = "",
    val isFavorite: Boolean = false,
    val isExplicit: Boolean = false,
    val isStreamOnly: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0L,
    val playCount: Int = 0
)

@Serializable
data class MusicPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val trackIds: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class MusicArtistSummary(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val coverPath: String?,
    val thumbnailUrl: String = ""
)

data class MusicAlbumSummary(
    val title: String,
    val artist: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val coverPath: String?,
    val thumbnailUrl: String = ""
)

@Serializable
enum class MusicSearchResultType {
    TRACK,
    ALBUM,
    PLAYLIST,
    ARTIST
}

data class MusicSearchResult(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationSec: Long = 0L,
    val durationText: String = "",
    val thumbnailUrl: String = "",
    val sourceUrl: String = "",
    val type: MusicSearchResultType = MusicSearchResultType.TRACK,
    val browseId: String = "",
    val itemCountHint: Int = 0,
    val isExplicit: Boolean = false
)

enum class MusicDownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class MusicDownloadTask(
    val id: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String,
    val sourceUrl: String,
    val thumbnailUrl: String,
    val durationSec: Long = 0L,
    val status: MusicDownloadStatus = MusicDownloadStatus.QUEUED,
    val progressPercent: Float? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val statusMessage: String = "En cola…",
    val errorMessage: String? = null,
    val targetPlaylistId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
data class SyncedLyricLine(
    val timeMs: Long,
    val text: String
)

@Serializable
data class MusicLyricsEntry(
    val trackId: String,
    val plainLyrics: String = "",
    val rawLrc: String = "",
    val syncedLines: List<SyncedLyricLine> = emptyList(),
    val isManualEdited: Boolean = false,
    val sourceLabel: String = "Manual",
    val offsetMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val hasSyncedLyrics: Boolean get() = syncedLines.isNotEmpty()
    val hasAnyLyrics: Boolean get() = plainLyrics.isNotBlank() || syncedLines.isNotEmpty()
}

data class MusicLyricsSearchCandidate(
    val id: String,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val plainLyrics: String,
    val syncedLyrics: String,
    val instrumental: Boolean = false,
    val sourceTag: String = "LRCLIB"
) {
    val isSynced: Boolean get() = syncedLyrics.isNotBlank()
}

enum class MusicRepeatMode {
    OFF,
    ALL,
    ONE
}

enum class KuroMusicEqualizerPreset(val labelEs: String, val bandGainsDb: IntArray) {
    FLAT("Plano", intArrayOf(0, 0, 0, 0, 0)),
    BASS_BOOST("Graves +", intArrayOf(6, 4, 0, -1, 1)),
    VOCAL("Voces", intArrayOf(-2, 0, 4, 4, 2)),
    POP("Pop", intArrayOf(2, 3, 1, 2, 3)),
    ROCK("Rock", intArrayOf(4, 2, -1, 3, 4)),
    LATE_NIGHT("Nocturno", intArrayOf(-3, 2, 3, 2, -2))
}

data class MusicPlayerUiState(
    val queue: List<MusicTrack> = emptyList(),
    val history: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: MusicTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val autoPlayEnabled: Boolean = true,
    val sleepTimerEndElapsedMs: Long? = null,
    val equalizerPreset: KuroMusicEqualizerPreset = KuroMusicEqualizerPreset.FLAT,
    val audioCodecLabel: String = "",
    val errorMessage: String? = null,
    val isMiniPlayerDismissed: Boolean = false
)

@Serializable
data class MusicLibraryIndex(
    val tracks: List<MusicTrack> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val searchHistory: List<String> = emptyList()
)

// -----------------------------------------------------------------------------
// Kuro Music Browse / Explore / Home / Detail Models
// -----------------------------------------------------------------------------

enum class KuroMusicTab(val labelEs: String) {
    HOME("Inicio"),
    EXPLORE("Explorar"),
    SEARCH("Buscar"),
    LIBRARY("Biblioteca"),
    VIDEOS("Vídeos")
}

enum class KuroMusicSearchFilter(val labelEs: String, val ytmParams: String?) {
    ALL("Todo", null),
    SONGS("Canciones", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"),
    ALBUMS("Álbumes", "EgWKAQIYAWoKEAMQBBAJEAoQBQ%3D%3D"),
    ARTISTS("Artistas", "EgWKAQIgAWoKEAMQBBAJEAoQBQ%3D%3D"),
    PLAYLISTS("Playlists", "EgWKAQIoAWoKEAMQBBAJEAoQBQ%3D%3D"),
    VIDEOS("Vídeos", "EgWKAQIQAWoKEAMQBBAJEAoQBQ%3D%3D")
}

data class KuroMusicHomeChip(
    val title: String,
    val browseId: String = "FEmusic_home",
    val params: String
)

data class KuroMusicShelfItem(
    val title: String,
    val subtitle: String = "",
    val thumbnailUrl: String = "",
    val videoId: String? = null,
    val browseId: String? = null,
    val params: String? = null,
    val isArtist: Boolean = false,
    val isExplicit: Boolean = false,
    val durationSec: Long = 0L
) {
    val isSong: Boolean get() = !videoId.isNullOrBlank()
    fun toMusicTrack(): MusicTrack? {
        val vid = videoId?.takeIf { it.isNotBlank() } ?: return null
        val cleanArtist = subtitle.substringBefore("•").trim().ifBlank { "Artista desconocido" }
        return MusicTrack(
            id = "stream_$vid",
            title = title.ifBlank { "Pista" },
            artist = cleanArtist,
            album = "YouTube Music",
            durationMs = durationSec * 1000L,
            filePath = "",
            coverPath = null,
            thumbnailUrl = thumbnailUrl,
            mimeType = "audio/mp4",
            fileSize = 0L,
            sourceUrl = "https://music.youtube.com/watch?v=$vid",
            sourceVideoId = vid,
            isExplicit = isExplicit,
            isStreamOnly = true
        )
    }

    fun toSearchResult(): MusicSearchResult = MusicSearchResult(
        id = videoId ?: browseId ?: "${title.hashCode()}",
        title = title,
        artist = subtitle.substringBefore("•").trim().ifBlank { "YouTube Music" },
        album = "",
        durationSec = durationSec,
        durationText = if (durationSec > 0L) "%d:%02d".format(durationSec / 60L, durationSec % 60L) else "",
        thumbnailUrl = thumbnailUrl,
        sourceUrl = when {
            !videoId.isNullOrBlank() -> "https://music.youtube.com/watch?v=$videoId"
            !browseId.isNullOrBlank() -> "https://music.youtube.com/browse/$browseId"
            else -> ""
        },
        type = when {
            !videoId.isNullOrBlank() -> MusicSearchResultType.TRACK
            isArtist -> MusicSearchResultType.ARTIST
            browseId?.startsWith("MPREb_") == true -> MusicSearchResultType.ALBUM
            else -> MusicSearchResultType.PLAYLIST
        },
        browseId = browseId.orEmpty(),
        isExplicit = isExplicit
    )
}

data class KuroMusicHomeShelf(
    val title: String,
    val subtitle: String = "",
    val items: List<KuroMusicShelfItem>,
    val isQuickPicks: Boolean = false,
    val browseId: String? = null,
    val params: String? = null
)

data class KuroMusicHomeFeed(
    val chips: List<KuroMusicHomeChip> = emptyList(),
    val shelves: List<KuroMusicHomeShelf> = emptyList(),
    val continuationToken: String? = null
)

data class KuroMusicMoodGenre(
    val title: String,
    val browseId: String,
    val params: String,
    val stripeColorLong: Long? = null,
    val thumbnailUrl: String? = null
)

data class KuroMusicMoodSection(
    val title: String,
    val items: List<KuroMusicMoodGenre>
)

data class KuroMusicDetailPage(
    val browseId: String,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val thumbnailUrl: String = "",
    val isArtist: Boolean = false,
    val isAlbum: Boolean = false,
    val isPlaylist: Boolean = false,
    val tracks: List<MusicSearchResult> = emptyList(),
    val sections: List<KuroMusicHomeShelf> = emptyList()
)

data class KuroMusicSearchResponse(
    val topResult: KuroMusicShelfItem? = null,
    val results: List<MusicSearchResult> = emptyList()
)

data class YtmAccountSession(
    val isSignedIn: Boolean = false,
    val accountName: String = "",
    val accountHandle: String = "",
    val accountEmail: String = "",
    val avatarUrl: String = "",
    val lastSyncedMs: Long = 0L
)

data class YtmAccountLibraryState(
    val likedPlaylistBrowseId: String = "VLLM",
    val likedSongsCountHint: String = "",
    val playlists: List<KuroMusicShelfItem> = emptyList(),
    val albums: List<KuroMusicShelfItem> = emptyList(),
    val artists: List<KuroMusicShelfItem> = emptyList(),
    val historyTracks: List<KuroMusicShelfItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

