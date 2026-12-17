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
    val mimeType: String = "audio/mp4",
    val fileSize: Long = 0L,
    val sourceUrl: String = "",
    val sourceVideoId: String = "",
    val isFavorite: Boolean = false,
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
    val coverPath: String?
)

data class MusicAlbumSummary(
    val title: String,
    val artist: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val coverPath: String?
)

@Serializable
enum class MusicSearchResultType {
    TRACK,
    ALBUM,
    PLAYLIST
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
    val itemCountHint: Int = 0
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
    val instrumental: Boolean = false
) {
    val isSynced: Boolean get() = syncedLyrics.isNotBlank()
}

enum class MusicRepeatMode {
    OFF,
    ALL,
    ONE
}

data class MusicPlayerUiState(
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: MusicTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val errorMessage: String? = null
)

@Serializable
internal data class MusicLibraryIndex(
    val tracks: List<MusicTrack> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList()
)
