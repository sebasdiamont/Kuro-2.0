package com.example.ui.reader

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.VideoItem
import com.example.data.system.KuroDiagnostics
import com.example.ui.screens.formatVideoDuration
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.delay
import java.io.File

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    video: VideoItem,
    hasNextVideo: Boolean,
    onSavePosition: (positionMs: Long, durationMs: Long) -> Unit,
    onAttachSubtitle: (Uri) -> Unit,
    onNextVideo: () -> Unit,
    onClose: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var showHud by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(video.lastPositionMs) }
    var totalDurationMs by remember { mutableLongStateOf(video.durationMs) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var isLandscapeLocked by remember { mutableStateOf(false) }
    var tempBrightness by remember { mutableFloatStateOf(-1f) }
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var playbackErrorMsg by remember { mutableStateOf<String?>(null) }
    var currentTracks by remember { mutableStateOf<Tracks>(Tracks.EMPTY) }
    var showTracksDialog by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var externalSubUri by remember(video.id) { mutableStateOf(video.externalSubtitleUri?.let { Uri.parse(it) }) }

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
            val subMime = if (subUri.toString().lowercase().endsWith(".vtt")) "text/vtt" else "application/x-subrip"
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
        if (resumeAt > 1_500L) exoPlayer.seekTo(resumeAt)
        exoPlayer.playWhenReady = true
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
            }

            override fun onPlayerError(error: PlaybackException) {
                KuroDiagnostics.recordError("video_player", "EXO_PLAYBACK", error)
                playbackErrorMsg = "No se pudo decodificar este archivo o códec (${error.errorCodeName}). ${error.localizedMessage.orEmpty()}"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Apply temporary window brightness & orientation lock cleanly and ALWAYS restore on exit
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

    LaunchedEffect(exoPlayer, isPlaying) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0L) totalDurationMs = dur
            delay(450L)
        }
    }

    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(1_200L)
            gestureHudLabel = null
        }
    }

    BackHandler(onBack = onClose)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showHud = !showHud },
                    onDoubleTap = { offset ->
                        if (offset.x < size.width / 2f) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            gestureHudLabel = "-10s"
                        } else {
                            exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L)
                            gestureHudLabel = "+10s"
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val isLeft = change.position.x < size.width / 2f
                    if (isLeft) {
                        val cur = if (tempBrightness < 0f) 0.5f else tempBrightness
                        val next = (cur - dragAmount / 600f).coerceIn(0.05f, 1.0f)
                        tempBrightness = next
                        gestureHudLabel = "Brillo: ${(next * 100).toInt()}%"
                    } else {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val delta = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                        if (delta != 0) {
                            val next = (curVol + delta).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            gestureHudLabel = "Volumen: ${(next * 100) / maxVol}%"
                        }
                    }
                }
            }
    ) {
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
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        gestureHudLabel?.let { label ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp).testTag("video_player_back")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
                    }
                    Text(
                        text = video.title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { isLandscapeLocked = !isLandscapeLocked },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(
                            Icons.Default.ScreenLockRotation,
                            "Bloquear horizontal",
                            tint = if (isLandscapeLocked) kuro.accent else Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            resizeMode = when (resizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(Icons.Default.AspectRatio, "Relación de aspecto", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showTracksDialog = true },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(Icons.Default.Subtitles, "Audio y subtítulos", tint = Color.White)
                    }
                }

                // Center Play/Seek controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    IconButton(
                        onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(Icons.Default.Replay10, "-10s", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    IconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                        modifier = Modifier.size(68.dp).testTag("video_player_play_pause")
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            "Reproducir / Pausar",
                            tint = Color.White,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    IconButton(
                        onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(Icons.Default.Forward10, "+10s", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }

                // Bottom Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .align(Alignment.BottomCenter)
                ) {
                    val safeTotal = totalDurationMs.coerceAtLeast(1L)
                    Slider(
                        value = (currentPosMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            val target = (frac * safeTotal).toLong()
                            currentPosMs = target
                            exoPlayer.seekTo(target)
                        },
                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${formatVideoDuration(currentPosMs)} / ${formatVideoDuration(totalDurationMs)}",
                            fontFamily = com.example.ui.theme.KuroMonoFont,
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box {
                                TextButton(
                                    onClick = { showSpeedMenu = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Speed, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${speed}x", color = Color.White, maxLines = 1, softWrap = false)
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false },
                                    containerColor = kuro.bgCard
                                ) {
                                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                        DropdownMenuItem(
                                            text = { Text("${sp}x", color = kuro.textPrimary) },
                                            onClick = {
                                                speed = sp
                                                exoPlayer.setPlaybackSpeed(sp)
                                                showSpeedMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            if (hasNextVideo) {
                                IconButton(
                                    onClick = onNextVideo,
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.SkipNext, "Siguiente vídeo", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTracksDialog) {
        val audioGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val textGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

        AlertDialog(
            onDismissRequest = { showTracksDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Pistas de audio y subtítulos", color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                ) {
                    Text("Audio (${audioGroups.size})", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    if (audioGroups.isEmpty()) Text("Pista por defecto", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                    audioGroups.forEachIndexed { idx, grp ->
                        for (i in 0 until grp.length) {
                            val fmt = grp.getTrackFormat(i)
                            val label = fmt.language ?: fmt.label ?: "Audio ${idx + 1}"
                            TextButton(
                                onClick = {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, i))
                                        .build()
                                    showTracksDialog = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(label + if (grp.isTrackSelected(i)) " ✓" else "", color = if (grp.isTrackSelected(i)) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }

                    Text("Subtítulos (${textGroups.size})", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    TextButton(
                        onClick = {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showTracksDialog = false
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("Desactivar subtítulos", color = kuro.textSecondary) }

                    textGroups.forEachIndexed { idx, grp ->
                        for (i in 0 until grp.length) {
                            val fmt = grp.getTrackFormat(i)
                            val label = fmt.language ?: fmt.label ?: "Subtítulo ${idx + 1}"
                            TextButton(
                                onClick = {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, i))
                                        .build()
                                    showTracksDialog = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(label + if (grp.isTrackSelected(i)) " ✓" else "", color = if (grp.isTrackSelected(i)) kuro.accent else kuro.textPrimary)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            showTracksDialog = false
                            subtitlePicker.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Cargar archivo .SRT / .VTT", maxLines = 1, softWrap = false)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTracksDialog = false }) { Text("Cerrar", color = kuro.accent) }
            }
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
