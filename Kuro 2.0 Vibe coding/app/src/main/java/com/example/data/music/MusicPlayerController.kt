/*
 * Contains playback retry & resolving data-source integration patterns adapted from BitChord
 * (https://github.com/kushagrasinghx/BitChord), licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music

import android.content.Context
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.music.bitchord.BitChordPlaybackTracker
import com.example.data.music.bitchord.BitChordStreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

@Serializable
private data class PersistedMusicPlaybackState(
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatModeName: String = MusicRepeatMode.OFF.name,
    val autoPlayEnabled: Boolean = true,
    val equalizerPresetName: String = KuroMusicEqualizerPreset.FLAT.name
)

/**
 * Dedicated Kuro Music player controller powered by Media3 ExoPlayer.
 * Uses [KuroMusicDataSourceFactory] for chunked HTTP streaming with per-client headers,
 * supports local offline audio files & live YouTube Music streams, automatic mid-stream
 * fallback retry on 403/404 refusals, 5-band Equalizer presets, Sleep Timer, AutoPlay radio,
 * 120ms lyric sync, and playback state persistence.
 */
@OptIn(UnstableApi::class)
class MusicPlayerController private constructor(
    context: Context
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stateFile = File(File(appContext.filesDir, "kuro_music").apply { mkdirs() }, "playback_state.json")

    private var positionTickerJob: Job? = null
    private var streamLoadJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var autoPlayJob: Job? = null
    private var persistDebounceJob: Job? = null
    private var equalizer: Equalizer? = null

    private var retriedCurrentTrackOnError = false
    private var pendingSeekPositionMs: Long = 0L

    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    var onTrackPlayedCallback: ((trackId: String, resolvedDurationMs: Long) -> Unit)? = null
    var streamResolver: (suspend (MusicTrack) -> ResolvedMusicStream?)? = null
    var streamUrlResolver: (suspend (MusicTrack) -> Pair<String, String>?)? = null
    var autoPlayTracksProvider: (suspend (MusicTrack) -> List<MusicTrack>)? = null

    private val exoPlayer: ExoPlayer by lazy {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val mediaSourceFactory = DefaultMediaSourceFactory(KuroMusicDataSourceFactory(appContext))
        ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                addListener(playerListener)
            }
    }

    internal fun getExoPlayerInstance(): ExoPlayer = exoPlayer

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { cur ->
                cur.copy(
                    isPlaying = isPlaying,
                    isMiniPlayerDismissed = if (isPlaying) false else cur.isMiniPlayerDismissed
                )
            }
            syncServiceNotification()
            if (isPlaying) {
                val vid = _state.value.currentTrack?.sourceVideoId.orEmpty()
                if (vid.isNotBlank() && exoPlayer.playbackState == Player.STATE_READY) {
                    BitChordPlaybackTracker.onPlaying(vid)
                }
                startPositionTicker()
            } else {
                stopPositionTicker()
                schedulePersistState(immediate = true)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            initOrApplyEqualizer(audioSessionId, _state.value.equalizerPreset)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                ?: _state.value.currentTrack?.durationMs ?: 0L
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true, durationMs = dur) }
                Player.STATE_READY -> {
                    retriedCurrentTrackOnError = false
                    _state.update { it.copy(isBuffering = false, durationMs = dur, errorMessage = null) }
                    _state.value.currentTrack?.let { tr ->
                        onTrackPlayedCallback?.invoke(tr.id, dur)
                        if (exoPlayer.isPlaying && tr.sourceVideoId.isNotBlank()) {
                            BitChordPlaybackTracker.onPlaying(tr.sourceVideoId)
                        }
                    }
                    initOrApplyEqualizer(exoPlayer.audioSessionId, _state.value.equalizerPreset)
                    syncServiceNotification()
                    schedulePersistState(immediate = false)
                }
                Player.STATE_ENDED -> {
                    val endSec = (exoPlayer.currentPosition.coerceAtLeast(0L) / 1000L)
                    BitChordPlaybackTracker.onPlaybackFinished(endSec)
                    _state.update { it.copy(isBuffering = false) }
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _state.value.currentTrack
            val isLocalFile = track?.filePath?.isNotBlank() == true && File(track.filePath).exists()
            val permanentMsg = track?.sourceVideoId?.takeIf { it.isNotBlank() }?.let {
                BitChordStreamResolver.isPermanentUnplayable(it)
            }
            if (permanentMsg != null) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        audioCodecLabel = "",
                        errorMessage = permanentMsg
                    )
                }
                syncServiceNotification()
                return
            }
            if (track != null && !isLocalFile && track.sourceVideoId.isNotBlank() && !retriedCurrentTrackOnError) {
                retriedCurrentTrackOnError = true
                val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                MusicStreamRegistry.forget(track.sourceVideoId)
                BitChordStreamResolver.forgetTrack(track.sourceVideoId)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = true,
                        errorMessage = null,
                        audioCodecLabel = "RECONECTANDO…"
                    )
                }
                loadAndPlayCurrent(resumePositionMs = resumeAt, forceFreshResolve = true)
                return
            }

            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.message ?: "Error al reproducir la pista de audio."
                )
            }
            syncServiceNotification()
        }
    }

    fun restorePersistedState() {
        scope.launch {
            if (_state.value.currentTrack != null || _state.value.queue.isNotEmpty()) return@launch
            val saved = withContext(Dispatchers.IO) {
                if (!stateFile.exists()) return@withContext null
                runCatching {
                    persistJson.decodeFromString<PersistedMusicPlaybackState>(stateFile.readText())
                }.getOrNull()
            } ?: return@launch

            if (_state.value.currentTrack != null || _state.value.queue.isNotEmpty()) return@launch

            val cleanQueue = saved.queue.mapNotNull { t ->
                val hasLocal = t.filePath.isNotBlank() && File(t.filePath).let { it.exists() && it.length() > 0L }
                when {
                    hasLocal -> t
                    t.sourceVideoId.isNotBlank() -> t.copy(filePath = "", isStreamOnly = true)
                    else -> null
                }
            }
            if (cleanQueue.isEmpty()) return@launch

            val idx = saved.currentIndex.coerceIn(0, cleanQueue.lastIndex)
            val current = cleanQueue[idx]
            val repeatMode = runCatching { MusicRepeatMode.valueOf(saved.repeatModeName) }
                .getOrDefault(MusicRepeatMode.OFF)
            val eqPreset = runCatching { KuroMusicEqualizerPreset.valueOf(saved.equalizerPresetName) }
                .getOrDefault(KuroMusicEqualizerPreset.FLAT)

            pendingSeekPositionMs = saved.positionMs.coerceAtLeast(0L)
            _state.update {
                it.copy(
                    queue = cleanQueue,
                    currentIndex = idx,
                    currentTrack = current,
                    positionMs = pendingSeekPositionMs,
                    durationMs = current.durationMs,
                    shuffleEnabled = saved.shuffleEnabled,
                    repeatMode = repeatMode,
                    autoPlayEnabled = saved.autoPlayEnabled,
                    equalizerPreset = eqPreset,
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = null
                )
            }
        }
    }

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val prev = _state.value.currentTrack
        val prevPosSec = if (prev != null && exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.currentPosition.coerceAtLeast(0L) / 1000L
        } else 0L
        if (prev != null) {
            BitChordPlaybackTracker.onTrackChanged(prevPosSec)
        }
        val ordered = if (shuffle) {
            val selected = tracks.getOrNull(startIndex)
            val rest = tracks.filterIndexed { i, _ -> i != startIndex }.shuffled()
            if (selected != null) listOf(selected) + rest else tracks.shuffled()
        } else {
            tracks
        }
        val targetIdx = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        val nextTrack = ordered[targetIdx]
        pendingSeekPositionMs = 0L
        retriedCurrentTrackOnError = false
        _state.update { cur ->
            val updatedHistory = if (prev != null && prev.id != nextTrack.id) {
                (listOf(prev) + cur.history.filterNot { it.id == prev.id }).take(40)
            } else cur.history
            cur.copy(
                queue = ordered,
                history = updatedHistory,
                currentIndex = targetIdx,
                currentTrack = nextTrack,
                shuffleEnabled = shuffle,
                positionMs = 0L,
                durationMs = nextTrack.durationMs,
                errorMessage = null,
                isMiniPlayerDismissed = false
            )
        }
        schedulePersistState(immediate = false)
        loadAndPlayCurrent()
    }

    fun addNextInQueue(track: MusicTrack) {
        val cur = _state.value
        if (cur.currentTrack == null) {
            playTracks(listOf(track), 0)
            return
        }
        val mutable = cur.queue.toMutableList()
        val insertIdx = (cur.currentIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertIdx, track)
        _state.update { it.copy(queue = mutable) }
        schedulePersistState(immediate = false)
    }

    fun addToQueueEnd(track: MusicTrack) {
        val cur = _state.value
        if (cur.currentTrack == null) {
            playTracks(listOf(track), 0)
            return
        }
        _state.update { it.copy(queue = it.queue + track) }
        schedulePersistState(immediate = false)
    }

    fun jumpToQueueIndex(index: Int) {
        val cur = _state.value
        if (index !in cur.queue.indices) return
        val prev = cur.currentTrack
        val prevPosSec = if (prev != null && exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.currentPosition.coerceAtLeast(0L) / 1000L
        } else 0L
        if (prev != null) {
            BitChordPlaybackTracker.onTrackChanged(prevPosSec)
        }
        val nextTrack = cur.queue[index]
        pendingSeekPositionMs = 0L
        retriedCurrentTrackOnError = false
        _state.update { st ->
            val updatedHistory = if (prev != null && prev.id != nextTrack.id) {
                (listOf(prev) + st.history.filterNot { it.id == prev.id }).take(40)
            } else st.history
            st.copy(
                history = updatedHistory,
                currentIndex = index,
                currentTrack = nextTrack,
                positionMs = 0L,
                durationMs = nextTrack.durationMs,
                errorMessage = null,
                isMiniPlayerDismissed = false
            )
        }
        schedulePersistState(immediate = false)
        loadAndPlayCurrent()
    }

    fun removeFromQueue(index: Int) {
        val cur = _state.value
        if (index !in cur.queue.indices) return
        val mutable = cur.queue.toMutableList()
        mutable.removeAt(index)
        if (mutable.isEmpty()) {
            stopPlayback()
            return
        }
        if (index == cur.currentIndex) {
            val nextIdx = index.coerceAtMost(mutable.lastIndex)
            pendingSeekPositionMs = 0L
            retriedCurrentTrackOnError = false
            _state.update {
                it.copy(
                    queue = mutable,
                    currentIndex = nextIdx,
                    currentTrack = mutable[nextIdx],
                    positionMs = 0L
                )
            }
            schedulePersistState(immediate = false)
            loadAndPlayCurrent()
        } else {
            val adjustedIdx = if (index < cur.currentIndex) cur.currentIndex - 1 else cur.currentIndex
            _state.update { it.copy(queue = mutable, currentIndex = adjustedIdx) }
            schedulePersistState(immediate = false)
        }
    }

    fun moveQueueItem(fromIdx: Int, toIdx: Int) {
        val cur = _state.value
        if (fromIdx !in cur.queue.indices || toIdx !in cur.queue.indices || fromIdx == toIdx) return
        val mutable = cur.queue.toMutableList()
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        val curTrack = cur.currentTrack
        val newCurIdx = if (curTrack != null) mutable.indexOfFirst { it.id == curTrack.id } else cur.currentIndex
        _state.update { it.copy(queue = mutable, currentIndex = newCurIdx.coerceAtLeast(0)) }
        schedulePersistState(immediate = false)
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (cur.currentTrack == null) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            _state.update { it.copy(isMiniPlayerDismissed = false) }
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            } else if (exoPlayer.playbackState == Player.STATE_IDLE) {
                val resumeAt = pendingSeekPositionMs.coerceAtLeast(cur.positionMs)
                loadAndPlayCurrent(resumePositionMs = resumeAt)
                return
            }
            exoPlayer.play()
        }
    }

    fun dismissMiniPlayer() {
        _state.update { it.copy(isMiniPlayerDismissed = true) }
    }

    fun playNext() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        val nextIdx = when {
            cur.currentIndex + 1 <= cur.queue.lastIndex -> cur.currentIndex + 1
            cur.repeatMode == MusicRepeatMode.ALL -> 0
            else -> {
                if (cur.autoPlayEnabled && cur.currentTrack != null) {
                    triggerAutoPlayRadio(cur.currentTrack)
                }
                return
            }
        }
        jumpToQueueIndex(nextIdx)
    }

    fun playPrevious() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        val pos = if (exoPlayer.playbackState != Player.STATE_IDLE) exoPlayer.currentPosition else cur.positionMs
        if (pos > 3_500L) {
            seekTo(0L)
            return
        }
        val prevIdx = when {
            cur.currentIndex - 1 >= 0 -> cur.currentIndex - 1
            cur.repeatMode == MusicRepeatMode.ALL -> cur.queue.lastIndex
            else -> {
                seekTo(0L)
                return
            }
        }
        jumpToQueueIndex(prevIdx)
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        if (exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.seekTo(safePos)
        } else {
            pendingSeekPositionMs = safePos
        }
        _state.update { it.copy(positionMs = safePos) }
    }

    fun toggleShuffle() {
        val cur = _state.value
        val nextShuffle = !cur.shuffleEnabled
        val currentTrack = cur.currentTrack
        if (nextShuffle && cur.queue.size > 1 && currentTrack != null) {
            val others = cur.queue.filter { it.id != currentTrack.id }.shuffled()
            _state.update {
                it.copy(
                    shuffleEnabled = true,
                    queue = listOf(currentTrack) + others,
                    currentIndex = 0
                )
            }
        } else {
            _state.update { it.copy(shuffleEnabled = nextShuffle) }
        }
        schedulePersistState(immediate = false)
    }

    fun cycleRepeatMode() {
        _state.update { cur ->
            val next = when (cur.repeatMode) {
                MusicRepeatMode.OFF -> MusicRepeatMode.ALL
                MusicRepeatMode.ALL -> MusicRepeatMode.ONE
                MusicRepeatMode.ONE -> MusicRepeatMode.OFF
            }
            cur.copy(repeatMode = next)
        }
        schedulePersistState(immediate = false)
    }

    fun toggleAutoPlay() {
        _state.update { it.copy(autoPlayEnabled = !it.autoPlayEnabled) }
        schedulePersistState(immediate = false)
    }

    fun setEqualizerPreset(preset: KuroMusicEqualizerPreset) {
        _state.update { it.copy(equalizerPreset = preset) }
        initOrApplyEqualizer(exoPlayer.audioSessionId, preset)
        schedulePersistState(immediate = false)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerEndElapsedMs = null) }
            return
        }
        val durationMs = minutes * 60_000L
        val targetElapsed = SystemClock.elapsedRealtime() + durationMs
        _state.update { it.copy(sleepTimerEndElapsedMs = targetElapsed) }
        sleepTimerJob = scope.launch {
            delay(durationMs)
            _state.update { it.copy(sleepTimerEndElapsedMs = null) }
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            }
        }
    }

    fun updateCurrentStreamFavoriteFlag(isFavorite: Boolean) {
        _state.update { cur ->
            val curTrack = cur.currentTrack ?: return@update cur
            val updated = curTrack.copy(isFavorite = isFavorite)
            val newQueue = cur.queue.map { if (it.id == curTrack.id) it.copy(isFavorite = isFavorite) else it }
            cur.copy(currentTrack = updated, queue = newQueue)
        }
    }

    fun refreshTrackMetadata(updatedTracks: List<MusicTrack>) {
        val map = updatedTracks.associateBy { it.id }
        val byVideoId = updatedTracks.filter { it.sourceVideoId.isNotBlank() }.associateBy { it.sourceVideoId }
        _state.update { cur ->
            val newQueue = cur.queue.mapNotNull { t ->
                map[t.id] ?: byVideoId[t.sourceVideoId] ?: t.takeIf { it.isStreamOnly }
            }
            val curT = cur.currentTrack
            val newCur = curT?.let {
                map[it.id] ?: byVideoId[it.sourceVideoId] ?: it.takeIf { tr -> tr.isStreamOnly }
            }
            val newIdx = if (newCur != null) newQueue.indexOfFirst { it.id == newCur.id } else -1
            cur.copy(
                queue = newQueue,
                currentTrack = newCur,
                currentIndex = newIdx
            )
        }
        if (_state.value.currentTrack == null) {
            stopPlayback()
        } else {
            syncServiceNotification()
        }
    }

    fun stopPlayback() {
        val endPosSec = if (exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.currentPosition.coerceAtLeast(0L) / 1000L
        } else 0L
        BitChordPlaybackTracker.onPlaybackFinished(endPosSec)
        streamLoadJob?.cancel()
        autoPlayJob?.cancel()
        sleepTimerJob?.cancel()
        persistDebounceJob?.cancel()
        stopPositionTicker()
        runCatching {
            equalizer?.release()
            equalizer = null
        }
        runCatching {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
        _state.value = MusicPlayerUiState()
        runCatching { stateFile.delete() }
        MusicPlaybackService.stopService(appContext)
    }

    private fun handleTrackEnded() {
        val cur = _state.value
        when (cur.repeatMode) {
            MusicRepeatMode.ONE -> {
                exoPlayer.seekTo(0L)
                exoPlayer.play()
            }
            MusicRepeatMode.ALL -> {
                if (cur.queue.isNotEmpty()) {
                    val next = (cur.currentIndex + 1) % cur.queue.size
                    jumpToQueueIndex(next)
                }
            }
            MusicRepeatMode.OFF -> {
                if (cur.currentIndex + 1 <= cur.queue.lastIndex) {
                    jumpToQueueIndex(cur.currentIndex + 1)
                } else if (cur.autoPlayEnabled && cur.currentTrack != null) {
                    triggerAutoPlayRadio(cur.currentTrack)
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    syncServiceNotification()
                }
            }
        }
    }

    private fun triggerAutoPlayRadio(seedTrack: MusicTrack) {
        val provider = autoPlayTracksProvider ?: return
        autoPlayJob?.cancel()
        autoPlayJob = scope.launch {
            _state.update { it.copy(isBuffering = true) }
            val nextTracks = runCatching { provider(seedTrack) }.getOrDefault(emptyList())
            val cur = _state.value
            val existingKeys = cur.queue.mapTo(HashSet()) { it.sourceVideoId.ifBlank { it.id } }
            val fresh = nextTracks.filter { existingKeys.add(it.sourceVideoId.ifBlank { it.id }) }
            if (fresh.isEmpty()) {
                _state.update { it.copy(isBuffering = false, isPlaying = false) }
                syncServiceNotification()
                return@launch
            }
            val startIdx = cur.queue.size
            _state.update { it.copy(queue = it.queue + fresh, isBuffering = false) }
            jumpToQueueIndex(startIdx)
        }
    }

    private fun buildMediaItem(track: MusicTrack, uri: Uri): MediaItem {
        val artworkUri = track.coverPath?.takeIf { it.isNotBlank() && File(it).exists() }
            ?.let { Uri.fromFile(File(it)) }
            ?: track.thumbnailUrl.takeIf { it.startsWith("http", ignoreCase = true) }?.let(Uri::parse)

        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .apply {
                if (artworkUri != null) setArtworkUri(artworkUri)
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(meta)
            .apply {
                val urlStr = uri.toString()
                if (BitChordStreamResolver.isLiveUrl(urlStr) || urlStr.contains(".m3u8", ignoreCase = true)) {
                    setMimeType(MimeTypes.APPLICATION_M3U8)
                }
            }
            .build()
    }

    private fun loadAndPlayCurrent(resumePositionMs: Long = 0L, forceFreshResolve: Boolean = false) {
        streamLoadJob?.cancel()
        val track = _state.value.currentTrack ?: return
        val localFile = track.filePath.takeIf { it.isNotBlank() }?.let { File(it) }
        if (localFile != null && localFile.exists() && localFile.length() > 0L) {
            val ext = localFile.extension.ifBlank { "m4a" }.uppercase(Locale.ROOT)
            _state.update { it.copy(audioCodecLabel = "OFFLINE · $ext", isBuffering = false, errorMessage = null) }
            val mediaItem = buildMediaItem(track, Uri.fromFile(localFile))
            exoPlayer.setMediaItem(mediaItem)
            if (resumePositionMs > 0L) exoPlayer.seekTo(resumePositionMs)
            exoPlayer.prepare()
            exoPlayer.play()
            syncServiceNotification()
            return
        }

        if (track.sourceVideoId.isBlank()) {
            _state.update { it.copy(errorMessage = "La pista no tiene archivo local ni enlace reproducible.") }
            return
        }

        streamLoadJob = scope.launch {
            _state.update {
                it.copy(
                    isBuffering = true,
                    isPlaying = false,
                    errorMessage = null,
                    audioCodecLabel = "CONECTANDO…"
                )
            }
            if (forceFreshResolve) {
                MusicStreamRegistry.forget(track.sourceVideoId)
                BitChordStreamResolver.forgetTrack(track.sourceVideoId)
            }

            val resolved: ResolvedMusicStream? = runCatching {
                streamResolver?.invoke(track) ?: streamUrlResolver?.invoke(track)?.let { (u, codec) ->
                    ResolvedMusicStream(
                        url = u,
                        codecLabel = codec,
                        clientName = "",
                        headers = BitChordStreamResolver.mediaHeadersFor(u)
                    )
                }
            }.getOrNull()

            // Guard against rapid skips while resolving
            if (_state.value.currentTrack?.id != track.id) return@launch

            if (resolved == null || resolved.url.isBlank()) {
                val reason = BitChordStreamResolver.isPermanentUnplayable(track.sourceVideoId)
                    ?: "No se pudo obtener la transmisión de audio."
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        audioCodecLabel = "",
                        errorMessage = reason
                    )
                }
                return@launch
            }

            MusicStreamRegistry.putResolved(track.sourceVideoId, resolved)
            _state.update {
                it.copy(
                    audioCodecLabel = "STREAM · ${resolved.codecLabel.uppercase(Locale.ROOT)}",
                    errorMessage = null
                )
            }
            val mediaItem = buildMediaItem(track, Uri.parse(resolved.url))
            exoPlayer.setMediaItem(mediaItem)
            if (resumePositionMs > 0L) exoPlayer.seekTo(resumePositionMs)
            exoPlayer.prepare()
            exoPlayer.play()
            syncServiceNotification()
        }
    }

    private fun initOrApplyEqualizer(audioSessionId: Int, preset: KuroMusicEqualizerPreset) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        runCatching {
            val eq = equalizer ?: Equalizer(0, audioSessionId).also { equalizer = it }
            val isFlat = preset == KuroMusicEqualizerPreset.FLAT
            eq.enabled = !isFlat
            if (!isFlat) {
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val targetGains = preset.bandGainsDb
                for (bandIdx in 0 until bands) {
                    val gainDb = targetGains[bandIdx.coerceAtMost(targetGains.lastIndex)]
                    val millibel = (gainDb * 100).coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(bandIdx.toShort(), millibel)
                }
            }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            var tickCount = 0
            while (true) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: _state.value.durationMs
                _state.update { it.copy(positionMs = pos, durationMs = dur) }
                val vid = _state.value.currentTrack?.sourceVideoId.orEmpty()
                if (vid.isNotBlank() && exoPlayer.isPlaying) {
                    BitChordPlaybackTracker.onProgress(vid, pos / 1000L)
                }
                if (tickCount % 25 == 0) {
                    schedulePersistState(immediate = false)
                }
                tickCount++
                delay(120L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun schedulePersistState(immediate: Boolean) {
        persistDebounceJob?.cancel()
        val snapshot = _state.value
        val curTrack = snapshot.currentTrack ?: return
        val payload = PersistedMusicPlaybackState(
            queue = snapshot.queue.take(100),
            currentIndex = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex.coerceAtLeast(0)),
            positionMs = snapshot.positionMs,
            shuffleEnabled = snapshot.shuffleEnabled,
            repeatModeName = snapshot.repeatMode.name,
            autoPlayEnabled = snapshot.autoPlayEnabled,
            equalizerPresetName = snapshot.equalizerPreset.name
        )
        persistDebounceJob = scope.launch {
            if (!immediate) delay(600L)
            withContext(Dispatchers.IO) {
                runCatching {
                    if (payload.queue.isNotEmpty() && curTrack.id.isNotBlank()) {
                        val tmp = File(stateFile.parentFile, "playback_state.json.tmp")
                        tmp.writeText(persistJson.encodeToString(payload))
                        if (!tmp.renameTo(stateFile)) {
                            tmp.copyTo(stateFile, overwrite = true)
                            tmp.delete()
                        }
                    }
                }
            }
        }
    }

    private fun syncServiceNotification() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        val artworkUrlOrPath = track.coverPath?.takeIf { it.isNotBlank() && File(it).exists() }
            ?: track.thumbnailUrl
        MusicPlaybackService.updateNotification(
            context = appContext,
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUri = artworkUrlOrPath,
            isPlaying = cur.isPlaying
        )
    }

    companion object {
        @Volatile
        private var INSTANCE: MusicPlayerController? = null

        fun getInstance(context: Context): MusicPlayerController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MusicPlayerController(context).also { INSTANCE = it }
            }
        }
    }
}
