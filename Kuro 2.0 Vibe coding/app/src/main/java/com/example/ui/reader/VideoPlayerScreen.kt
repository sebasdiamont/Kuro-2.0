package com.example.ui.reader

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.LocalKuroColors
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.model.VideoItem
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    video: VideoItem,
    hasNextVideo: Boolean,
    onSavePosition: (positionMs: Long, durationMs: Long) -> Unit,
    onAttachSubtitle: (Uri) -> Unit,
    onNextVideo: () -> Unit,
    onClose: () -> Unit,
    playlist: List<VideoItem> = listOf(video),
    onSelectVideo: (VideoItem) -> Unit = {}
) {
    val context = LocalContext.current
    val kuro = LocalKuroColors.current
    val activity = context as? Activity
    val componentActivity = context as? ComponentActivity
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val latestOnSavePosition by rememberUpdatedState(onSavePosition)

    val pipSupported = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    var isInPipMode by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isFirstFrameRendered by remember(video.id) { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var lastProcessedVideoId by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember { mutableLongStateOf(video.lastPositionMs) }
    var totalDurationMs by remember { mutableLongStateOf(video.durationMs) }
    var bufferedRatio by remember { mutableFloatStateOf(0f) }

    var speed by remember { mutableFloatStateOf(1.0f) }
    var isBoost2xActive by remember { mutableStateOf(false) }
    var videoScale by remember(video.id) { mutableFloatStateOf(1.0f) }
    var videoOffsetX by remember(video.id) { mutableFloatStateOf(0f) }
    var videoOffsetY by remember(video.id) { mutableFloatStateOf(0f) }
    var hudZoomRatio by remember { mutableStateOf<Float?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
    var isLandscapeLocked by remember { mutableStateOf(false) }
    var autoPlayNext by remember { mutableStateOf(true) }

    var tempBrightness by remember { mutableFloatStateOf(-1f) }
    var hudBrightnessRatio by remember { mutableStateOf<Float?>(null) }
    var hudVolumeRatio by remember { mutableStateOf<Float?>(null) }
    var doubleTapLabel by remember { mutableStateOf<String?>(null) }
    var scrubBaseMs by remember { mutableLongStateOf(0L) }
    var scrubDeltaMs by remember { mutableStateOf<Long?>(null) }
    var scrubTargetMs by remember { mutableStateOf<Long?>(null) }

    var loopStartMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var loopEndMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var sleepSecondsLeft by remember { mutableStateOf<Long?>(null) }
    var sleepAtEndOfVideo by remember { mutableStateOf(false) }

    var subtitleFontSp by remember { mutableFloatStateOf(19f) }
    var subtitleBgAlpha by remember { mutableFloatStateOf(0.55f) }
    var subtitleBottomFraction by remember { mutableFloatStateOf(0.08f) }

    var playbackErrorMsg by remember { mutableStateOf<String?>(null) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var videoFormat by remember(video.id) { mutableStateOf<Format?>(null) }
    var audioFormat by remember(video.id) { mutableStateOf<Format?>(null) }

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showZoomSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    fun applyVideoZoom(newScale: Float, newOffsetX: Float = videoOffsetX, newOffsetY: Float = videoOffsetY) {
        val clampedScale = newScale.coerceIn(1.0f, 4.0f)
        if (clampedScale <= 1.02f) {
            videoScale = 1.0f
            videoOffsetX = 0f
            videoOffsetY = 0f
        } else {
            val maxX = ((clampedScale - 1f) * containerSize.width.toFloat()) / 2f
            val maxY = ((clampedScale - 1f) * containerSize.height.toFloat()) / 2f
            videoScale = clampedScale
            videoOffsetX = newOffsetX.coerceIn(-maxX, maxX)
            videoOffsetY = newOffsetY.coerceIn(-maxY, maxY)
        }
    }

    var externalSubUri by remember(video.id) {
        mutableStateOf(video.externalSubtitleUri?.let { Uri.parse(it) })
    }

    val effectivePlaylist = remember(playlist, video) {
        if (playlist.any { it.id == video.id }) playlist else listOf(video) + playlist
    }
    val currentPlaylistIndex = remember(effectivePlaylist, video.id) {
        effectivePlaylist.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
    }
    val hasPrev = currentPlaylistIndex > 0
    val resolvedHasNext = hasNextVideo || currentPlaylistIndex + 1 < effectivePlaylist.size

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            externalSubUri = uri
            onAttachSubtitle(uri)
        }
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    fun buildMediaItem(targetVideo: VideoItem, subUri: Uri?): MediaItem {
        val sourceUri = when {
            !targetVideo.internalPath.isNullOrBlank() && File(targetVideo.internalPath).exists() ->
                Uri.fromFile(File(targetVideo.internalPath))
            !targetVideo.fileUri.isNullOrBlank() ->
                Uri.parse(targetVideo.fileUri)
            !targetVideo.internalPath.isNullOrBlank() ->
                Uri.fromFile(File(targetVideo.internalPath))
            else -> Uri.EMPTY
        }
        val builder = MediaItem.Builder().setUri(sourceUri)
        if (subUri != null) {
            val lower = subUri.toString().lowercase()
            val subMime = when {
                lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val config = MediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(subMime)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(config))
        }
        return builder.build()
    }

    LaunchedEffect(video.id, externalSubUri) {
        val isSameVideo = lastProcessedVideoId == video.id
        val startPosMs = if (isSameVideo) {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        } else {
            if (video.lastPositionMs > 1_500L) video.lastPositionMs else 0L
        }
        lastProcessedVideoId = video.id

        // Reset video-specific display and playback state
        isFirstFrameRendered = false
        isBuffering = true
        currentPosMs = startPosMs
        totalDurationMs = video.durationMs
        bufferedRatio = 0f
        playbackErrorMsg = null
        currentTracks = Tracks.EMPTY
        if (!isSameVideo) {
            videoScale = 1.0f
            videoOffsetX = 0f
            videoOffsetY = 0f
            hudZoomRatio = null
            loopStartMs = null
            loopEndMs = null
            videoFormat = null
            audioFormat = null
        }

        // Stop current media, attach new media item with exact start position, then prepare & play
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(buildMediaItem(video, externalSubUri), startPosMs)
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Safety guard: never stay stuck on the loading shutter once ExoPlayer reaches STATE_READY
    LaunchedEffect(video.id, isFirstFrameRendered, playbackErrorMsg) {
        if (!isFirstFrameRendered && playbackErrorMsg == null) {
            while (!isFirstFrameRendered && playbackErrorMsg == null) {
                if (exoPlayer.playbackState == Player.STATE_READY) {
                    delay(650L)
                    if (!isFirstFrameRendered && exoPlayer.playbackState == Player.STATE_READY) {
                        isFirstFrameRendered = true
                        isBuffering = false
                    }
                    break
                }
                delay(120L)
            }
        }
    }

    DisposableEffect(componentActivity) {
        if (componentActivity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                isInPipMode = info.isInPictureInPictureMode
                if (info.isInPictureInPictureMode) {
                    showHud = false
                }
            }
            componentActivity.addOnPictureInPictureModeChangedListener(listener)
            onDispose { componentActivity.removeOnPictureInPictureModeChangedListener(listener) }
        } else {
            onDispose { }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                isFirstFrameRendered = true
                isBuffering = false
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                videoFormat = exoPlayer.videoFormat
                audioFormat = exoPlayer.audioFormat
                val hasVideoTrack = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                if (!hasVideoTrack && tracks.groups.isNotEmpty()) {
                    isFirstFrameRendered = true
                    isBuffering = false
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = (playbackState == Player.STATE_BUFFERING)
                if (playbackState == Player.STATE_READY) {
                    val hasVideoTrack = currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.length > 0 }
                    if (!hasVideoTrack && currentTracks.groups.isNotEmpty()) {
                        isFirstFrameRendered = true
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    if (sleepAtEndOfVideo) {
                        sleepAtEndOfVideo = false
                        exoPlayer.pause()
                    } else if (loopStartMs != null && loopEndMs != null) {
                        exoPlayer.seekTo(loopStartMs!!)
                        exoPlayer.play()
                    } else if (autoPlayNext && resolvedHasNext) {
                        latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                        if (currentPlaylistIndex + 1 < effectivePlaylist.size) {
                            onSelectVideo(effectivePlaylist[currentPlaylistIndex + 1])
                        } else {
                            onNextVideo()
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                KuroDiagnostics.recordError("video_player", "EXO_PLAYBACK", error)
                playbackErrorMsg = "No se pudo reproducir este archivo o códec (${error.errorCodeName}). ${error.localizedMessage.orEmpty()}"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
        }
    }

    // Apply immersive bars & restore window attributes on exit
    DisposableEffect(activity) {
        val window = activity?.window
        val origBrightness = window?.attributes?.screenBrightness ?: -1f
        val origOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = origBrightness
                window.attributes = lp
            }
            activity?.requestedOrientation = origOrientation
        }
    }

    LaunchedEffect(tempBrightness) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = tempBrightness
        window.attributes = lp
    }

    LaunchedEffect(isLandscapeLocked) {
        activity?.requestedOrientation = if (isLandscapeLocked) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Position ticker + A-B loop guard
    LaunchedEffect(exoPlayer, isPlaying, loopStartMs, loopEndMs) {
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            currentPosMs = pos
            val dur = exoPlayer.duration
            if (dur > 0L) {
                totalDurationMs = dur
                bufferedRatio = (exoPlayer.bufferedPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            }
            val start = loopStartMs
            val end = loopEndMs
            if (start != null && end != null && end > start + 300L && pos >= end) {
                exoPlayer.seekTo(start)
            }
            delay(280L)
        }
    }

    // Sleep timer countdown
    LaunchedEffect(sleepSecondsLeft) {
        val left = sleepSecondsLeft ?: return@LaunchedEffect
        if (left <= 0L) {
            sleepSecondsLeft = null
            exoPlayer.pause()
        } else {
            delay(1_000L)
            sleepSecondsLeft = left - 1L
        }
    }

    // Auto-hide HUD after 3.8s when playing and no overlay sheet is open
    LaunchedEffect(
        showHud,
        isPlaying,
        showSpeedSheet,
        showZoomSheet,
        showSleepSheet,
        showTracksSheet,
        showPlaylistSheet,
        showInfoDialog,
        isControlsLocked
    ) {
        if (
            showHud &&
            isPlaying &&
            !isControlsLocked &&
            !showSpeedSheet &&
            !showZoomSheet &&
            !showSleepSheet &&
            !showTracksSheet &&
            !showPlaylistSheet &&
            !showInfoDialog
        ) {
            delay(3_800L)
            showHud = false
        }
    }

    LaunchedEffect(hudZoomRatio) {
        if (hudZoomRatio != null) {
            delay(1_100L)
            hudZoomRatio = null
        }
    }
    LaunchedEffect(hudBrightnessRatio) {
        if (hudBrightnessRatio != null) {
            delay(1_100L)
            hudBrightnessRatio = null
        }
    }
    LaunchedEffect(hudVolumeRatio) {
        if (hudVolumeRatio != null) {
            delay(1_100L)
            hudVolumeRatio = null
        }
    }
    LaunchedEffect(doubleTapLabel) {
        if (doubleTapLabel != null) {
            delay(900L)
            doubleTapLabel = null
        }
    }
    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(2_600L)
            showUnlockPill = false
        }
    }

    BackHandler(onBack = {
        latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
        onClose()
    })

    val containerGestureModifier = Modifier
        .onSizeChanged { containerSize = it }
        .pointerInput(isControlsLocked, speed, totalDurationMs) {
            val touchSlop = viewConfiguration.touchSlop
            val holdSlop = (touchSlop * 1.6f).coerceAtLeast(18f)
            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                if (isControlsLocked) {
                    var moved = false
                    var lastPos = firstDown.position
                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        val cur = pressed.first().position
                        if (hypot(cur.x - firstDown.position.x, cur.y - firstDown.position.y) > touchSlop) {
                            moved = true
                        }
                        lastPos = cur
                    }
                    if (!moved) {
                        showUnlockPill = !showUnlockPill
                    }
                    return@awaitEachGesture
                }

                val startPos = firstDown.position
                var gestureMode = 0 // 0=NONE, 1=VERT_LEFT, 2=VERT_RIGHT, 3=HORIZ_SCRUB, 4=PINCH_ZOOM, 5=BOOST_2X
                var lastUpPos = startPos

                val boostJob = scope.launch {
                    delay(320L)
                    if (gestureMode == 0) {
                        gestureMode = 5
                        isBoost2xActive = true
                        exoPlayer.setPlaybackSpeed(2.0f)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }

                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        event.changes.firstOrNull()?.let { lastUpPos = it.position }
                        break
                    }

                    if (pressed.size >= 2) {
                        boostJob.cancel()
                        if (isBoost2xActive) {
                            isBoost2xActive = false
                            exoPlayer.setPlaybackSpeed(speed)
                        }
                        if (gestureMode == 3) {
                            scrubDeltaMs = null
                            scrubTargetMs = null
                        }
                        gestureMode = 4
                        val zoomDelta = event.calculateZoom()
                        val panDelta = event.calculatePan()
                        if (zoomDelta != 1f || panDelta.x != 0f || panDelta.y != 0f) {
                            applyVideoZoom(
                                newScale = videoScale * zoomDelta,
                                newOffsetX = videoOffsetX + panDelta.x,
                                newOffsetY = videoOffsetY + panDelta.y
                            )
                            hudZoomRatio = videoScale
                        }
                        event.changes.forEach { it.consume() }
                    } else {
                        val change = pressed.first()
                        if (gestureMode == 5) {
                            change.consume()
                        } else if (gestureMode == 4) {
                            change.consume()
                        } else if (gestureMode == 0) {
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            val dist = hypot(dx, dy)
                            val threshold = if (boostJob.isActive) holdSlop else touchSlop
                            if (dist > threshold) {
                                boostJob.cancel()
                                if (abs(dx) > abs(dy)) {
                                    gestureMode = 3
                                    scrubBaseMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                    scrubDeltaMs = 0L
                                    scrubTargetMs = scrubBaseMs
                                } else {
                                    gestureMode = if (startPos.x < size.width / 2f) 1 else 2
                                }
                            }
                        }

                        when (gestureMode) {
                            1 -> {
                                val dragY = change.positionChange().y
                                change.consume()
                                val cur = if (tempBrightness < 0f) 0.5f else tempBrightness
                                val next = (cur - dragY / 550f).coerceIn(0.05f, 1.0f)
                                tempBrightness = next
                                hudBrightnessRatio = next
                            }
                            2 -> {
                                val dragY = change.positionChange().y
                                change.consume()
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val delta = if (dragY < -18f) 1 else if (dragY > 18f) -1 else 0
                                val next = if (delta != 0) {
                                    (curVol + delta).coerceIn(0, maxVol).also {
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
                                    }
                                } else curVol
                                hudVolumeRatio = next.toFloat() / maxVol.toFloat()
                            }
                            3 -> {
                                val dragX = change.positionChange().x
                                change.consume()
                                val msPerPx = (totalDurationMs.coerceAtLeast(30_000L).toFloat() / (size.width.toFloat() * 1.3f))
                                    .coerceIn(45f, 220f)
                                val nextDelta = (scrubDeltaMs ?: 0L) + (dragX * msPerPx).toLong()
                                val clampedTarget = (scrubBaseMs + nextDelta).coerceIn(0L, totalDurationMs.coerceAtLeast(0L))
                                scrubDeltaMs = clampedTarget - scrubBaseMs
                                scrubTargetMs = clampedTarget
                            }
                        }
                    }
                }

                boostJob.cancel()
                if (isBoost2xActive) {
                    isBoost2xActive = false
                    exoPlayer.setPlaybackSpeed(speed)
                    return@awaitEachGesture
                }
                if (gestureMode == 3) {
                    scrubTargetMs?.let {
                        currentPosMs = it
                        exoPlayer.seekTo(it)
                    }
                    scrubDeltaMs = null
                    scrubTargetMs = null
                    return@awaitEachGesture
                }
                if (gestureMode == 0) {
                    // Clean tap — wait briefly to distinguish double tap from single tap
                    val secondDown = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                        awaitFirstDown(requireUnconsumed = false)
                    }
                    if (secondDown != null &&
                        hypot(secondDown.position.x - lastUpPos.x, secondDown.position.y - lastUpPos.y) <= touchSlop * 5f
                    ) {
                        val releasedQuickly = withTimeoutOrNull<Boolean>(280L) {
                            while (true) {
                                val ev2 = awaitPointerEvent()
                                if (ev2.changes.none { it.pressed }) break
                            }
                            true
                        } == true
                        if (releasedQuickly) {
                            if (secondDown.position.x < size.width / 2f) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                doubleTapLabel = "-10s"
                            } else {
                                exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                                doubleTapLabel = "+10s"
                            }
                            return@awaitEachGesture
                        }
                    }
                    showHud = !showHud
                }
            }
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .then(containerGestureModifier)
    ) {
        val basePlayerModifier = if (aspectMode.forcedRatio != null) {
            Modifier
                .aspectRatio(aspectMode.forcedRatio!!)
                .align(Alignment.Center)
        } else {
            Modifier.fillMaxSize()
        }
        val playerModifier = basePlayerModifier.graphicsLayer {
            scaleX = videoScale
            scaleY = videoScale
            translationX = videoOffsetX
            translationY = videoOffsetY
        }

        key(video.id) {
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.kuro_player_view, null) as PlayerView).apply {
                        useController = false
                        player = exoPlayer
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    view.resizeMode = aspectMode.resizeMode
                    view.subtitleView?.apply {
                        setApplyEmbeddedStyles(false)
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleFontSp)
                        setBottomPaddingFraction(subtitleBottomFraction)
                        val bgArgb = android.graphics.Color.argb((subtitleBgAlpha * 255).toInt(), 0, 0, 0)
                        setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                bgArgb,
                                android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                android.graphics.Color.BLACK,
                                null
                            )
                        )
                    }
                },
                onRelease = { view ->
                    if (view.player === exoPlayer) {
                        view.player = null
                    }
                },
                modifier = playerModifier
            )
        }

        // Shutter & loading transition between videos: guarantees previous frozen frame is NEVER shown
        AnimatedVisibility(
            visible = !isFirstFrameRendered && playbackErrorMsg == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(42.dp)
                    )
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = Color.White.copy(alpha = 0.75f),
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                }
            }
        }

        // In-video buffering indicator (when video has started but is re-buffering)
        if (isFirstFrameRendered && isBuffering && !isPlaying) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = CircleShape
                ) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(36.dp)
                    )
                }
            }
        }

        if (!isInPipMode) {
            VideoGestureFeedbackOverlay(
                brightnessRatio = hudBrightnessRatio,
                volumeRatio = hudVolumeRatio,
                scrubDeltaMs = scrubDeltaMs,
                scrubTargetMs = scrubTargetMs,
                totalDurationMs = totalDurationMs,
                doubleTapLabel = doubleTapLabel,
                isBoost2xActive = isBoost2xActive,
                zoomRatio = hudZoomRatio
            )

            VideoPlayerLockOverlay(
                visible = isControlsLocked && showUnlockPill,
                onUnlock = {
                    isControlsLocked = false
                    showUnlockPill = false
                    showHud = true
                }
            )

            VideoPlayerHudOverlay(
                visible = showHud && !isControlsLocked,
                title = video.title,
                subtitleLabel = buildString {
                    if (effectivePlaylist.size > 1) {
                        append("Episodio ${currentPlaylistIndex + 1} de ${effectivePlaylist.size}")
                    }
                    if (aspectMode != VideoAspectMode.FIT) {
                        if (isNotEmpty()) append(" · ")
                        append(aspectMode.labelEs)
                    }
                    if (videoScale > 1.02f) {
                        if (isNotEmpty()) append(" · ")
                        append("Zoom ${String.format(Locale.US, "%.2fx", videoScale)}")
                    }
                }.takeIf { it.isNotBlank() },
                isPlaying = isPlaying,
                currentPosMs = currentPosMs,
                totalDurationMs = totalDurationMs,
                bufferedRatio = bufferedRatio,
                speed = speed,
                zoomScale = videoScale,
                aspectMode = aspectMode,
                isLandscapeLocked = isLandscapeLocked,
                loopStartMs = loopStartMs,
                loopEndMs = loopEndMs,
                sleepSecondsLeft = sleepSecondsLeft,
                sleepAtEndOfVideo = sleepAtEndOfVideo,
                hasPreviousVideo = hasPrev,
                hasNextVideo = resolvedHasNext,
                pipSupported = pipSupported,
                onClose = {
                    latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                    onClose()
                },
                onTogglePlayPause = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onSeekTo = { target ->
                    currentPosMs = target
                    exoPlayer.seekTo(target)
                },
                onStepBackward = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                onStepForward = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                onPreviousVideo = {
                    latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                    if (currentPlaylistIndex > 0) {
                        onSelectVideo(effectivePlaylist[currentPlaylistIndex - 1])
                    }
                },
                onNextVideo = {
                    latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                    if (currentPlaylistIndex + 1 < effectivePlaylist.size) {
                        onSelectVideo(effectivePlaylist[currentPlaylistIndex + 1])
                    } else {
                        onNextVideo()
                    }
                },
                onToggleOrientationLock = { isLandscapeLocked = !isLandscapeLocked },
                onCycleAspectMode = { aspectMode = aspectMode.next() },
                onToggleLockControls = {
                    isControlsLocked = true
                    showHud = false
                    showUnlockPill = true
                },
                onOpenSpeedSheet = { showSpeedSheet = true },
                onOpenZoomSheet = { showZoomSheet = true },
                onResetZoom = {
                    applyVideoZoom(1.0f, 0f, 0f)
                    hudZoomRatio = 1.0f
                },
                onOpenTracksSheet = { showTracksSheet = true },
                onToggleAbLoop = {
                    when {
                        loopStartMs == null -> loopStartMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        loopEndMs == null -> {
                            val end = exoPlayer.currentPosition.coerceAtLeast(0L)
                            if (end > loopStartMs!! + 400L) {
                                loopEndMs = end
                            } else {
                                loopStartMs = null
                            }
                        }
                        else -> {
                            loopStartMs = null
                            loopEndMs = null
                        }
                    }
                },
                onOpenSleepSheet = { showSleepSheet = true },
                onOpenPlaylistSheet = { showPlaylistSheet = true },
                onOpenInfoSheet = { showInfoDialog = true },
                onEnterPip = {
                    if (pipSupported && activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val w = (videoFormat?.width ?: video.width).takeIf { it > 0 } ?: 16
                        val h = (videoFormat?.height ?: video.height).takeIf { it > 0 } ?: 9
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(w, h))
                            .build()
                        showHud = false
                        activity.enterPictureInPictureMode(params)
                    }
                }
            )
        }
    }

    if (showSpeedSheet) {
        VideoSpeedSheet(
            currentSpeed = speed,
            onSelectSpeed = { sp ->
                speed = sp
                exoPlayer.setPlaybackSpeed(sp)
            },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showZoomSheet) {
        VideoZoomSheet(
            currentZoom = videoScale,
            onUpdateZoom = { z ->
                applyVideoZoom(z)
                hudZoomRatio = videoScale
            },
            onResetZoom = {
                applyVideoZoom(1.0f, 0f, 0f)
                hudZoomRatio = 1.0f
            },
            onDismiss = { showZoomSheet = false }
        )
    }

    if (showSleepSheet) {
        VideoSleepTimerSheet(
            currentSecondsLeft = sleepSecondsLeft,
            sleepAtEndOfVideo = sleepAtEndOfVideo,
            onSelectOption = { opt ->
                when (opt) {
                    VideoSleepOption.OFF -> {
                        sleepSecondsLeft = null
                        sleepAtEndOfVideo = false
                    }
                    VideoSleepOption.END_OF_VIDEO -> {
                        sleepSecondsLeft = null
                        sleepAtEndOfVideo = true
                    }
                    else -> {
                        sleepAtEndOfVideo = false
                        sleepSecondsLeft = opt.minutes * 60L
                    }
                }
            },
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showTracksSheet) {
        VideoTracksAndSubtitleStyleDialog(
            currentTracks = currentTracks,
            exoPlayer = exoPlayer,
            subtitleFontSp = subtitleFontSp,
            subtitleBgAlpha = subtitleBgAlpha,
            subtitleBottomFraction = subtitleBottomFraction,
            onUpdateSubtitleFontSp = { subtitleFontSp = it },
            onUpdateSubtitleBgAlpha = { subtitleBgAlpha = it },
            onUpdateSubtitleBottomFraction = { subtitleBottomFraction = it },
            onPickExternalSubtitle = { subtitlePicker.launch(arrayOf("*/*")) },
            onDismiss = { showTracksSheet = false }
        )
    }

    if (showPlaylistSheet) {
        VideoPlaylistSheet(
            playlist = effectivePlaylist,
            currentVideoId = video.id,
            autoPlayNext = autoPlayNext,
            onToggleAutoPlayNext = { autoPlayNext = it },
            onSelectVideo = { target ->
                latestOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                onSelectVideo(target)
            },
            onDismiss = { showPlaylistSheet = false }
        )
    }

    if (showInfoDialog) {
        VideoMediaInfoDialog(
            video = video,
            videoFormat = videoFormat,
            audioFormat = audioFormat,
            totalDurationMs = totalDurationMs,
            onDismiss = { showInfoDialog = false }
        )
    }

    playbackErrorMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { playbackErrorMsg = null; onClose() },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Códec o formato no soportado", color = kuro.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(msg, color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = { playbackErrorMsg = null; onClose() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Entendido", maxLines = 1, softWrap = false) }
            }
        )
    }
}
