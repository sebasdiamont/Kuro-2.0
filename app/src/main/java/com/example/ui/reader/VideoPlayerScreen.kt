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
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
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
import com.example.data.model.VideoItem
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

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
    val activity = context as? Activity
    val componentActivity = context as? ComponentActivity
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val pipSupported = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    var isInPipMode by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(video.lastPositionMs) }
    var totalDurationMs by remember { mutableLongStateOf(video.durationMs) }
    var bufferedRatio by remember { mutableFloatStateOf(0f) }

    var speed by remember { mutableFloatStateOf(1.0f) }
    var isBoost2xActive by remember { mutableStateOf(false) }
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
    var showSleepSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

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

    val exoPlayer = remember(video.id) {
        ExoPlayer.Builder(context).build()
    }

    fun buildMediaItem(subUri: Uri?): MediaItem {
        val sourceUri = when {
            !video.internalPath.isNullOrBlank() -> Uri.fromFile(File(video.internalPath))
            !video.fileUri.isNullOrBlank() -> Uri.parse(video.fileUri)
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
        val resumeAt = exoPlayer.currentPosition.takeIf { it > 0L } ?: video.lastPositionMs
        exoPlayer.setMediaItem(buildMediaItem(externalSubUri))
        exoPlayer.prepare()
        exoPlayer.setPlaybackSpeed(speed)
        if (resumeAt > 1_500L) exoPlayer.seekTo(resumeAt)
        exoPlayer.playWhenReady = true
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
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    onSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                videoFormat = exoPlayer.videoFormat
                audioFormat = exoPlayer.audioFormat
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    if (sleepAtEndOfVideo) {
                        sleepAtEndOfVideo = false
                        exoPlayer.pause()
                    } else if (loopStartMs != null && loopEndMs != null) {
                        exoPlayer.seekTo(loopStartMs!!)
                        exoPlayer.play()
                    } else if (autoPlayNext && resolvedHasNext) {
                        if (currentPlaylistIndex + 1 < effectivePlaylist.size) {
                            onSelectVideo(effectivePlaylist[currentPlaylistIndex + 1])
                        } else {
                            onNextVideo()
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                KuroDiagnostics.recordError("video_player", "EXO_PLAYBACK", error)
                playbackErrorMsg = "No se pudo reproducir este archivo o códec (${error.errorCodeName}). ${error.localizedMessage.orEmpty()}"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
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
            !showSleepSheet &&
            !showTracksSheet &&
            !showPlaylistSheet &&
            !showInfoDialog
        ) {
            delay(3_800L)
            showHud = false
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

    BackHandler(onBack = onClose)

    val containerGestureModifier = Modifier
        .pointerInput(isControlsLocked, speed) {
            detectTapGestures(
                onTap = {
                    if (isControlsLocked) {
                        showUnlockPill = !showUnlockPill
                    } else {
                        showHud = !showHud
                    }
                },
                onDoubleTap = { offset ->
                    if (!isControlsLocked) {
                        if (offset.x < size.width / 2f) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            doubleTapLabel = "-10s"
                        } else {
                            exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                            doubleTapLabel = "+10s"
                        }
                    }
                },
                onPress = {
                    if (!isControlsLocked) {
                        val boostJob = scope.launch {
                            delay(420L)
                            isBoost2xActive = true
                            exoPlayer.setPlaybackSpeed(2.0f)
                        }
                        tryAwaitRelease()
                        boostJob.cancel()
                        if (isBoost2xActive) {
                            isBoost2xActive = false
                            exoPlayer.setPlaybackSpeed(speed)
                        }
                    }
                }
            )
        }
        .pointerInput(isControlsLocked) {
            detectVerticalDragGestures { change, dragAmount ->
                if (isControlsLocked) return@detectVerticalDragGestures
                change.consume()
                val isLeft = change.position.x < size.width / 2f
                if (isLeft) {
                    val cur = if (tempBrightness < 0f) 0.5f else tempBrightness
                    val next = (cur - dragAmount / 550f).coerceIn(0.05f, 1.0f)
                    tempBrightness = next
                    hudBrightnessRatio = next
                } else {
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    val delta = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                    val next = if (delta != 0) {
                        (curVol + delta).coerceIn(0, maxVol).also {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
                        }
                    } else curVol
                    hudVolumeRatio = next.toFloat() / maxVol.toFloat()
                }
            }
        }
        .pointerInput(isControlsLocked, totalDurationMs) {
            detectHorizontalDragGestures(
                onDragStart = {
                    if (!isControlsLocked) {
                        scrubBaseMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        scrubDeltaMs = 0L
                        scrubTargetMs = scrubBaseMs
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (isControlsLocked) return@detectHorizontalDragGestures
                    change.consume()
                    val msPerPx = (totalDurationMs.coerceAtLeast(30_000L).toFloat() / (size.width.toFloat() * 1.3f))
                        .coerceIn(45f, 220f)
                    val nextDelta = (scrubDeltaMs ?: 0L) + (dragAmount * msPerPx).toLong()
                    val clampedTarget = (scrubBaseMs + nextDelta).coerceIn(0L, totalDurationMs.coerceAtLeast(0L))
                    scrubDeltaMs = clampedTarget - scrubBaseMs
                    scrubTargetMs = clampedTarget
                },
                onDragEnd = {
                    if (!isControlsLocked) {
                        scrubTargetMs?.let {
                            currentPosMs = it
                            exoPlayer.seekTo(it)
                        }
                    }
                    scrubDeltaMs = null
                    scrubTargetMs = null
                },
                onDragCancel = {
                    scrubDeltaMs = null
                    scrubTargetMs = null
                }
            )
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(containerGestureModifier)
    ) {
        val playerModifier = if (aspectMode.forcedRatio != null) {
            Modifier
                .aspectRatio(aspectMode.forcedRatio!!)
                .align(Alignment.Center)
        } else {
            Modifier.fillMaxSize()
        }

        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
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
            modifier = playerModifier
        )

        if (!isInPipMode) {
            VideoGestureFeedbackOverlay(
                brightnessRatio = hudBrightnessRatio,
                volumeRatio = hudVolumeRatio,
                scrubDeltaMs = scrubDeltaMs,
                scrubTargetMs = scrubTargetMs,
                totalDurationMs = totalDurationMs,
                doubleTapLabel = doubleTapLabel,
                isBoost2xActive = isBoost2xActive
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
                }.takeIf { it.isNotBlank() },
                isPlaying = isPlaying,
                currentPosMs = currentPosMs,
                totalDurationMs = totalDurationMs,
                bufferedRatio = bufferedRatio,
                speed = speed,
                aspectMode = aspectMode,
                isLandscapeLocked = isLandscapeLocked,
                loopStartMs = loopStartMs,
                loopEndMs = loopEndMs,
                sleepSecondsLeft = sleepSecondsLeft,
                sleepAtEndOfVideo = sleepAtEndOfVideo,
                hasPreviousVideo = hasPrev,
                hasNextVideo = resolvedHasNext,
                pipSupported = pipSupported,
                onClose = onClose,
                onTogglePlayPause = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onSeekTo = { target ->
                    currentPosMs = target
                    exoPlayer.seekTo(target)
                },
                onStepBackward = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                onStepForward = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                onPreviousVideo = {
                    if (currentPlaylistIndex > 0) {
                        onSelectVideo(effectivePlaylist[currentPlaylistIndex - 1])
                    }
                },
                onNextVideo = {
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
            onSelectVideo = onSelectVideo,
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
            title = { Text("Códec o formato no soportado") },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { playbackErrorMsg = null; onClose() }) { Text("Entendido") }
            }
        )
    }
}
