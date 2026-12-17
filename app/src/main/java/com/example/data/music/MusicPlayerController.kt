package com.example.data.music

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
import java.io.File

/**
 * Dedicated Music player controller powered by Media3 ExoPlayer,
 * completely independent of Kuro's video player and audiobook TTS service.
 */
class MusicPlayerController private constructor(
    context: Context
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionTickerJob: Job? = null

    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    var onTrackPlayedCallback: ((trackId: String, resolvedDurationMs: Long) -> Unit)? = null

    private val exoPlayer: ExoPlayer by lazy {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        ExoPlayer.Builder(appContext)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            syncServiceNotification()
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                ?: _state.value.currentTrack?.durationMs ?: 0L
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true, durationMs = dur) }
                Player.STATE_READY -> {
                    _state.update { it.copy(isBuffering = false, durationMs = dur, errorMessage = null) }
                    _state.value.currentTrack?.let { tr ->
                        onTrackPlayedCallback?.invoke(tr.id, dur)
                    }
                    syncServiceNotification()
                }
                Player.STATE_ENDED -> {
                    _state.update { it.copy(isBuffering = false) }
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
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

    fun playTracks(tracks: List<MusicTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) {
            val selected = tracks.getOrNull(startIndex)
            val rest = tracks.filterIndexed { i, _ -> i != startIndex }.shuffled()
            if (selected != null) listOf(selected) + rest else tracks.shuffled()
        } else {
            tracks
        }
        val targetIdx = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        _state.update {
            it.copy(
                queue = ordered,
                currentIndex = targetIdx,
                currentTrack = ordered[targetIdx],
                shuffleEnabled = shuffle,
                positionMs = 0L,
                durationMs = ordered[targetIdx].durationMs,
                errorMessage = null
            )
        }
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
    }

    fun addToQueueEnd(track: MusicTrack) {
        val cur = _state.value
        if (cur.currentTrack == null) {
            playTracks(listOf(track), 0)
            return
        }
        _state.update { it.copy(queue = it.queue + track) }
    }

    fun jumpToQueueIndex(index: Int) {
        val cur = _state.value
        if (index !in cur.queue.indices) return
        _state.update {
            it.copy(
                currentIndex = index,
                currentTrack = cur.queue[index],
                positionMs = 0L,
                durationMs = cur.queue[index].durationMs,
                errorMessage = null
            )
        }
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
            _state.update {
                it.copy(
                    queue = mutable,
                    currentIndex = nextIdx,
                    currentTrack = mutable[nextIdx],
                    positionMs = 0L
                )
            }
            loadAndPlayCurrent()
        } else {
            val adjustedIdx = if (index < cur.currentIndex) cur.currentIndex - 1 else cur.currentIndex
            _state.update { it.copy(queue = mutable, currentIndex = adjustedIdx) }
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
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (cur.currentTrack == null) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            } else if (exoPlayer.playbackState == Player.STATE_IDLE) {
                loadAndPlayCurrent()
                return
            }
            exoPlayer.play()
        }
    }

    fun playNext() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        val nextIdx = when {
            cur.currentIndex + 1 <= cur.queue.lastIndex -> cur.currentIndex + 1
            cur.repeatMode == MusicRepeatMode.ALL -> 0
            else -> return
        }
        jumpToQueueIndex(nextIdx)
    }

    fun playPrevious() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        if (exoPlayer.currentPosition > 3_500L) {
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
        exoPlayer.seekTo(safePos)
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
    }

    fun refreshTrackMetadata(updatedTracks: List<MusicTrack>) {
        val map = updatedTracks.associateBy { it.id }
        _state.update { cur ->
            val newQueue = cur.queue.mapNotNull { t -> map[t.id] }
            val newCur = cur.currentTrack?.let { map[it.id] }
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
        stopPositionTicker()
        runCatching {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
        _state.value = MusicPlayerUiState()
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
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                    syncServiceNotification()
                }
            }
        }
    }

    private fun loadAndPlayCurrent() {
        val track = _state.value.currentTrack ?: return
        val file = File(track.filePath)
        if (!file.exists() || file.length() <= 0L) {
            _state.update { it.copy(errorMessage = "El archivo de audio no existe localmente.") }
            return
        }
        val mediaItem = MediaItem.fromUri(Uri.fromFile(file))
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        exoPlayer.play()
        syncServiceNotification()
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (true) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                    ?: _state.value.durationMs
                _state.update { it.copy(positionMs = pos, durationMs = dur) }
                delay(180L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun syncServiceNotification() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        MusicPlaybackService.updateNotification(
            context = appContext,
            title = track.title,
            artist = track.artist,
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
