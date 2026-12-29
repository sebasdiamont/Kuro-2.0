package com.example.data.music

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Offline persistent manager for Kuro's downloaded Music library, cover artwork,
 * and custom playlists under `filesDir/kuro_music/`.
 */
class MusicLibraryManager(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val writeMutex = Mutex()

    private val rootDir = File(appContext.filesDir, "kuro_music").apply { mkdirs() }
    val audioDir = File(rootDir, "audio").apply { mkdirs() }
    val coverDir = File(rootDir, "covers").apply { mkdirs() }
    val stagingDir = File(rootDir, "staging").apply { mkdirs() }
    private val indexFile = File(rootDir, "music_library.json")

    private val _tracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val tracks: StateFlow<List<MusicTrack>> = _tracks.asStateFlow()

    private val _playlists = MutableStateFlow<List<MusicPlaylist>>(emptyList())
    val playlists: StateFlow<List<MusicPlaylist>> = _playlists.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    suspend fun loadInitial() {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                // Sweep any interrupted staging files
                runCatching {
                    stagingDir.listFiles()?.forEach { f ->
                        if (f.isFile && System.currentTimeMillis() - f.lastModified() > 30_000L) {
                            f.delete()
                        }
                    }
                }
                if (!indexFile.exists()) {
                    _tracks.value = emptyList()
                    _playlists.value = emptyList()
                    _searchHistory.value = emptyList()
                    return@withContext
                }
                val parsed = runCatching {
                    json.decodeFromString<MusicLibraryIndex>(indexFile.readText())
                }.getOrDefault(MusicLibraryIndex())
                val validTracks = parsed.tracks.filter { track ->
                    track.filePath.isNotBlank() && File(track.filePath).let { it.exists() && it.length() > 0L }
                }
                val validTrackIds = validTracks.mapTo(HashSet()) { it.id }
                val cleanedPlaylists = parsed.playlists.map { pl ->
                    pl.copy(trackIds = pl.trackIds.filter { it in validTrackIds })
                }
                _tracks.value = validTracks
                _playlists.value = cleanedPlaylists
                _searchHistory.value = parsed.searchHistory.distinct().take(20)
                if (validTracks.size != parsed.tracks.size || cleanedPlaylists != parsed.playlists) {
                    persistLocked()
                }
            }
        }
    }

    private fun persistLocked() {
        runCatching {
            val payload = MusicLibraryIndex(
                tracks = _tracks.value,
                playlists = _playlists.value,
                searchHistory = _searchHistory.value
            )
            val tmp = File(rootDir, "music_library.json.tmp")
            tmp.writeText(json.encodeToString(payload))
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun hasTrackForSource(videoId: String, sourceUrl: String): MusicTrack? {
        val current = _tracks.value
        if (videoId.isNotBlank()) {
            current.firstOrNull { it.sourceVideoId == videoId }?.let { return it }
        }
        if (sourceUrl.isNotBlank()) {
            current.firstOrNull { it.sourceUrl == sourceUrl }?.let { return it }
        }
        return null
    }

    suspend fun addDownloadedTrack(
        trackId: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        audioFile: File,
        coverFile: File?,
        mimeType: String,
        sourceUrl: String,
        sourceVideoId: String,
        targetPlaylistId: String? = null,
        thumbnailUrl: String = "",
        isExplicit: Boolean = false
    ): MusicTrack = writeMutex.withLock {
        withContext(Dispatchers.IO) {
            val cleanAlbum = album.trim().ifBlank { "Sencillos" }
            val cleanArtist = artist.trim().ifBlank { "Artista desconocido" }
            val cleanTitle = title.trim().ifBlank { "Pista sin título" }
            val entry = MusicTrack(
                id = trackId,
                title = cleanTitle,
                artist = cleanArtist,
                album = cleanAlbum,
                durationMs = durationMs.coerceAtLeast(0L),
                filePath = audioFile.absolutePath,
                coverPath = coverFile?.takeIf { it.exists() && it.length() > 0L }?.absolutePath,
                thumbnailUrl = thumbnailUrl,
                mimeType = mimeType,
                fileSize = audioFile.length(),
                sourceUrl = sourceUrl,
                sourceVideoId = sourceVideoId,
                isExplicit = isExplicit,
                isStreamOnly = false,
                addedAt = System.currentTimeMillis()
            )
            _tracks.value = listOf(entry) + _tracks.value.filterNot { it.id == trackId }
            if (!targetPlaylistId.isNullOrBlank()) {
                _playlists.value = _playlists.value.map { pl ->
                    if (pl.id == targetPlaylistId && entry.id !in pl.trackIds) {
                        pl.copy(trackIds = pl.trackIds + entry.id, updatedAt = System.currentTimeMillis())
                    } else pl
                }
            }
            persistLocked()
            entry
        }
    }

    suspend fun importLocalAudioUris(uris: List<Uri>): List<MusicTrack> {
        if (uris.isEmpty()) return emptyList()
        val imported = ArrayList<MusicTrack>()
        withContext(Dispatchers.IO) {
            for (uri in uris) {
                runCatching {
                    val doc = DocumentFile.fromSingleUri(appContext, uri)
                    val rawName = doc?.name?.trim().orEmpty().ifBlank { "audio_${UUID.randomUUID().toString().take(6)}.m4a" }
                    val ext = rawName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        .takeIf { it in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "webm") }
                        ?: "m4a"
                    val trackId = "loc_${UUID.randomUUID().toString().take(10)}"
                    val destAudio = File(audioDir, "$trackId.$ext")
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        destAudio.outputStream().use { out -> input.copyTo(out) }
                    } ?: return@runCatching

                    if (!destAudio.exists() || destAudio.length() <= 0L) {
                        destAudio.delete()
                        return@runCatching
                    }

                    var metaTitle = ""
                    var metaArtist = ""
                    var metaAlbum = ""
                    var metaDurationMs = 0L
                    var coverFile: File? = null

                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(destAudio.absolutePath)
                        metaTitle = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                        metaArtist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                            .ifBlank { mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty().trim() }
                        metaAlbum = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
                        metaDurationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        mmr.embeddedPicture?.takeIf { it.isNotEmpty() }?.let { artBytes ->
                            val outCover = File(coverDir, "${trackId}.jpg")
                            outCover.writeBytes(artBytes)
                            if (outCover.exists() && outCover.length() > 0L) coverFile = outCover
                        }
                    } catch (_: Throwable) {
                        // Fall back cleanly to filename metadata
                    } finally {
                        runCatching { mmr.release() }
                    }

                    val baseTitle = metaTitle.ifBlank { rawName.substringBeforeLast('.').ifBlank { rawName } }
                    val mime = when (ext) {
                        "mp3" -> "audio/mpeg"
                        "flac" -> "audio/flac"
                        "ogg", "opus" -> "audio/ogg"
                        "wav" -> "audio/wav"
                        "webm" -> "audio/webm"
                        else -> "audio/mp4"
                    }

                    val entry = addDownloadedTrack(
                        trackId = trackId,
                        title = baseTitle,
                        artist = metaArtist.ifBlank { "Archivo local" },
                        album = metaAlbum.ifBlank { "Música del dispositivo" },
                        durationMs = metaDurationMs,
                        audioFile = destAudio,
                        coverFile = coverFile,
                        mimeType = mime,
                        sourceUrl = uri.toString(),
                        sourceVideoId = "",
                        targetPlaylistId = null,
                        thumbnailUrl = "",
                        isExplicit = false
                    )
                    imported.add(entry)
                }
            }
        }
        return imported
    }

    suspend fun addSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _searchHistory.value = (listOf(clean) + _searchHistory.value.filterNot {
                    it.equals(clean, ignoreCase = true)
                }).take(20)
                persistLocked()
            }
        }
    }

    suspend fun removeSearchHistory(query: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _searchHistory.value = _searchHistory.value.filterNot { it == query }
                persistLocked()
            }
        }
    }

    suspend fun clearSearchHistory() {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _searchHistory.value = emptyList()
                persistLocked()
            }
        }
    }

    suspend fun toggleFavorite(trackId: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _tracks.value = _tracks.value.map { t ->
                    if (t.id == trackId) t.copy(isFavorite = !t.isFavorite) else t
                }
                persistLocked()
            }
        }
    }

    suspend fun recordPlayback(trackId: String, resolvedDurationMs: Long = 0L) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                _tracks.value = _tracks.value.map { t ->
                    if (t.id == trackId) {
                        t.copy(
                            lastPlayedAt = now,
                            playCount = t.playCount + 1,
                            durationMs = if (resolvedDurationMs > 0L && t.durationMs <= 0L) resolvedDurationMs else t.durationMs
                        )
                    } else t
                }
                persistLocked()
            }
        }
    }

    suspend fun updateTrackMetadata(trackId: String, title: String, artist: String, album: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _tracks.value = _tracks.value.map { t ->
                    if (t.id == trackId) {
                        t.copy(
                            title = title.trim().ifBlank { t.title },
                            artist = artist.trim().ifBlank { t.artist },
                            album = album.trim().ifBlank { "Sencillos" }
                        )
                    } else t
                }
                persistLocked()
            }
        }
    }

    suspend fun deleteTracks(trackIds: Set<String>, lyricsStore: MusicLyricsStore? = null) {
        if (trackIds.isEmpty()) return
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                val toDelete = _tracks.value.filter { it.id in trackIds }
                toDelete.forEach { t ->
                    runCatching { if (t.filePath.isNotBlank()) File(t.filePath).delete() }
                    runCatching { if (!t.coverPath.isNullOrBlank()) File(t.coverPath).delete() }
                    lyricsStore?.deleteLyricsSync(t.id)
                }
                _tracks.value = _tracks.value.filterNot { it.id in trackIds }
                _playlists.value = _playlists.value.map { pl ->
                    val remaining = pl.trackIds.filterNot { it in trackIds }
                    if (remaining.size != pl.trackIds.size) {
                        pl.copy(trackIds = remaining, updatedAt = System.currentTimeMillis())
                    } else pl
                }
                persistLocked()
            }
        }
    }

    suspend fun createPlaylist(name: String, description: String = "", initialTrackIds: List<String> = emptyList()): MusicPlaylist {
        return writeMutex.withLock {
            withContext(Dispatchers.IO) {
                val cleanName = name.trim().ifBlank { "Mi Playlist" }
                val pl = MusicPlaylist(
                    id = "pl_${UUID.randomUUID().toString().take(8)}",
                    name = cleanName,
                    description = description.trim(),
                    trackIds = initialTrackIds.distinct()
                )
                _playlists.value = listOf(pl) + _playlists.value
                persistLocked()
                pl
            }
        }
    }

    suspend fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _playlists.value = _playlists.value.map { pl ->
                    if (pl.id == playlistId) pl.copy(name = clean, updatedAt = System.currentTimeMillis()) else pl
                }
                persistLocked()
            }
        }
    }

    suspend fun deletePlaylist(playlistId: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _playlists.value = _playlists.value.filterNot { it.id == playlistId }
                persistLocked()
            }
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, trackId: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _playlists.value = _playlists.value.map { pl ->
                    if (pl.id == playlistId && trackId !in pl.trackIds) {
                        pl.copy(trackIds = pl.trackIds + trackId, updatedAt = System.currentTimeMillis())
                    } else pl
                }
                persistLocked()
            }
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _playlists.value = _playlists.value.map { pl ->
                    if (pl.id == playlistId) {
                        pl.copy(trackIds = pl.trackIds.filterNot { it == trackId }, updatedAt = System.currentTimeMillis())
                    } else pl
                }
                persistLocked()
            }
        }
    }

    suspend fun reorderPlaylistTrack(playlistId: String, fromIdx: Int, toIdx: Int) {
        writeMutex.withLock {
            withContext(Dispatchers.IO) {
                _playlists.value = _playlists.value.map { pl ->
                    if (pl.id == playlistId && fromIdx in pl.trackIds.indices && toIdx in pl.trackIds.indices && fromIdx != toIdx) {
                        val mutable = pl.trackIds.toMutableList()
                        val item = mutable.removeAt(fromIdx)
                        mutable.add(toIdx, item)
                        pl.copy(trackIds = mutable, updatedAt = System.currentTimeMillis())
                    } else pl
                }
                persistLocked()
            }
        }
    }

    fun groupArtists(tracks: List<MusicTrack> = _tracks.value): List<MusicArtistSummary> {
        return tracks
            .groupBy { it.artist.trim().ifBlank { "Artista desconocido" }.lowercase(Locale.ROOT) }
            .values
            .map { group ->
                val displayName = group.first().artist.trim().ifBlank { "Artista desconocido" }
                val albumsCount = group.map { it.album.trim().ifBlank { "Sencillos" }.lowercase(Locale.ROOT) }.distinct().size
                val cover = group.firstNotNullOfOrNull { it.coverPath?.takeIf { p -> File(p).exists() } }
                MusicArtistSummary(
                    name = displayName,
                    trackCount = group.size,
                    albumCount = albumsCount,
                    coverPath = cover
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun groupAlbums(tracks: List<MusicTrack> = _tracks.value): List<MusicAlbumSummary> {
        return tracks
            .groupBy {
                val alb = it.album.trim().ifBlank { "Sencillos" }.lowercase(Locale.ROOT)
                val art = it.artist.trim().ifBlank { "Artista desconocido" }.lowercase(Locale.ROOT)
                "$alb||$art"
            }
            .values
            .map { group ->
                val first = group.first()
                MusicAlbumSummary(
                    title = first.album.trim().ifBlank { "Sencillos" },
                    artist = first.artist.trim().ifBlank { "Artista desconocido" },
                    trackCount = group.size,
                    totalDurationMs = group.sumOf { it.durationMs.coerceAtLeast(0L) },
                    coverPath = group.firstNotNullOfOrNull { it.coverPath?.takeIf { p -> File(p).exists() } }
                )
            }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    fun topPlayedTracks(limit: Int = 10): List<MusicTrack> =
        _tracks.value.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(limit)

    fun estimatedTotalPlayMs(): Long =
        _tracks.value.sumOf { it.playCount.toLong() * it.durationMs.coerceAtLeast(120_000L) }

    fun totalMusicBytes(): Long = _tracks.value.sumOf { t ->
        val af = if (t.filePath.isNotBlank()) File(t.filePath).length() else 0L
        val cf = if (!t.coverPath.isNullOrBlank()) File(t.coverPath).length() else 0L
        af + cf
    }
}
