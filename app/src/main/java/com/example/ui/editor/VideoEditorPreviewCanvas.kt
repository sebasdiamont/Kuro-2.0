package com.example.ui.editor

import android.graphics.ColorMatrix
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.editor.EditorAspectRatio
import com.example.data.editor.EditorBackgroundPattern
import com.example.data.editor.EditorBlendMode
import com.example.data.editor.EditorClip
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorLutPreset
import com.example.data.editor.EditorMaskType
import com.example.data.editor.EditorShapeType
import com.example.data.editor.EditorTextAlign
import com.example.data.editor.EditorTextAnimation
import com.example.data.editor.EditorTextFontStyle
import com.example.data.editor.EditorTrackType
import com.example.data.editor.VideoEditorProject
import com.example.data.editor.computeAnimationVisual
import com.example.data.editor.formatEditorTimecode
import com.example.data.editor.parseColorSafe
import com.example.data.editor.resolveMediaAlphaAt
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun VideoEditorTopBar(
    project: VideoEditorProject,
    canUndo: Boolean,
    canRedo: Boolean,
    onOpenProjects: () -> Unit,
    onOpenImportSheet: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectAspectRatio: (EditorAspectRatio) -> Unit,
    onOpenExport: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var showRatioMenu by remember { mutableStateOf(false) }

    Surface(
        color = kuro.bgSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, kuro.border)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            // Left: Project Pill + Media Import
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenProjects() }
                        .testTag("editor_projects_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Default.FolderOpen,
                            contentDescription = "Proyectos",
                            tint = kuro.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = project.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(88.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenImportSheet,
                    modifier = Modifier
                        .size(42.dp)
                        .testTag("editor_import_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Añadir multimedia", tint = kuro.accent)
                }

                Box {
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showRatioMenu = true }
                            .testTag("editor_aspect_ratio_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.AspectRatio, null, tint = kuro.textSecondary, modifier = Modifier.size(14.dp))
                            Text(
                                text = project.aspectRatio.label,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary
                            )
                        }
                    }
                    DropdownMenu(expanded = showRatioMenu, onDismissRequest = { showRatioMenu = false }) {
                        EditorAspectRatio.entries.forEach { ratio ->
                            DropdownMenuItem(
                                text = { Text("${ratio.label} · ${ratio.shortDesc}") },
                                onClick = {
                                    showRatioMenu = false
                                    onSelectAspectRatio(ratio)
                                }
                            )
                        }
                    }
                }
            }

            // Right: Undo/Redo + Export
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    enabled = canUndo,
                    onClick = onUndo,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("editor_undo_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Deshacer",
                        tint = if (canUndo) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    enabled = canRedo,
                    onClick = onRedo,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("editor_redo_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Rehacer",
                        tint = if (canRedo) kuro.textPrimary else kuro.textMuted.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Button(
                    enabled = project.totalDurationMs > 0L,
                    onClick = onOpenExport,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = kuro.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("editor_export_btn")
                ) {
                    Icon(Icons.Default.Publish, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Exportar",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorPreviewStage(
    project: VideoEditorProject,
    playheadMs: Long,
    isPlaying: Boolean,
    selectedClipId: String?,
    onPlayheadTick: (Long) -> Unit,
    onPlaybackStopped: () -> Unit,
    onTogglePlaying: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onToggleSafeZones: () -> Unit,
    onSelectClip: (String) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

    val mainTrack = remember(project) { project.tracks.firstOrNull { it.type == EditorTrackType.MAIN_VIDEO } }
    val overlayTrack = remember(project) { project.tracks.firstOrNull { it.type == EditorTrackType.OVERLAY_PIP } }
    val audioTrack = remember(project) { project.tracks.firstOrNull { it.type == EditorTrackType.AUDIO } }
    val textTrack = remember(project) { project.tracks.firstOrNull { it.type == EditorTrackType.TEXT_SUBTITLE } }
    val gfxTrack = remember(project) { project.tracks.firstOrNull { it.type == EditorTrackType.GRAPHICS } }

    val activeMainClip = remember(mainTrack, playheadMs) {
        if (mainTrack?.isHidden == true) null
        else mainTrack?.clips?.firstOrNull { playheadMs >= it.startTimeMs && playheadMs <= it.endTimeMs }
            ?: mainTrack?.clips?.firstOrNull()
    }
    val activeOverlayClips = remember(overlayTrack, playheadMs) {
        if (overlayTrack?.isHidden == true) emptyList()
        else overlayTrack?.clips?.filter { playheadMs in it.startTimeMs..it.endTimeMs }.orEmpty()
    }
    val activeAudioClip = remember(audioTrack, playheadMs) {
        if (audioTrack?.isMuted == true) null
        else audioTrack?.clips?.firstOrNull { playheadMs in it.startTimeMs..it.endTimeMs }
    }
    val activeTextClips = remember(textTrack, playheadMs) {
        if (textTrack?.isHidden == true) emptyList()
        else textTrack?.clips?.filter { playheadMs in it.startTimeMs..it.endTimeMs }.orEmpty()
    }
    val activeGfxClips = remember(gfxTrack, playheadMs) {
        if (gfxTrack?.isHidden == true) emptyList()
        else gfxTrack?.clips?.filter { playheadMs in it.startTimeMs..it.endTimeMs }.orEmpty()
    }

    // Main video ExoPlayer synced with playhead & trim/speed
    val videoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }
    // Companion audio track ExoPlayer
    val audioPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            videoPlayer.release()
            audioPlayer.release()
        }
    }

    // Bind main video clip into ExoPlayer
    var loadedVideoClipKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(activeMainClip?.id, activeMainClip?.sourceUri, activeMainClip?.trimStartMs, activeMainClip?.trimEndMs) {
        val clip = activeMainClip
        if (clip != null && clip.kind == EditorClipKind.VIDEO && !clip.sourceUri.isNullOrBlank()) {
            val key = "${clip.id}_${clip.sourceUri}_${clip.trimStartMs}_${clip.trimEndMs}"
            if (loadedVideoClipKey != key) {
                loadedVideoClipKey = key
                val uri = Uri.parse(clip.sourceUri)
                val item = MediaItem.Builder()
                    .setUri(uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 250L))
                            .build()
                    )
                    .build()
                videoPlayer.setMediaItem(item)
                videoPlayer.prepare()
                val relPos = ((playheadMs - clip.startTimeMs).coerceAtLeast(0L) * clip.speed).toLong()
                videoPlayer.seekTo(relPos)
            }
        } else {
            loadedVideoClipKey = null
            videoPlayer.clearMediaItems()
        }
    }

    // Sync audio track clip
    var loadedAudioKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(activeAudioClip?.id, activeAudioClip?.sourceUri, activeAudioClip?.trimStartMs, activeAudioClip?.trimEndMs) {
        val clip = activeAudioClip
        if (clip != null && !clip.sourceUri.isNullOrBlank()) {
            val key = "${clip.id}_${clip.sourceUri}_${clip.trimStartMs}_${clip.trimEndMs}"
            if (loadedAudioKey != key) {
                loadedAudioKey = key
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(clip.sourceUri))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                            .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 250L))
                            .build()
                    )
                    .build()
                audioPlayer.setMediaItem(item)
                audioPlayer.prepare()
            }
        } else {
            loadedAudioKey = null
            audioPlayer.clearMediaItems()
        }
    }

    // Sync play/pause, speed curves, volume, and scrub position
    LaunchedEffect(
        isPlaying,
        activeMainClip?.id,
        activeMainClip?.speed,
        activeMainClip?.speedCurvePreset,
        activeMainClip?.audio?.muted,
        activeMainClip?.audio?.volume,
        mainTrack?.isMuted
    ) {
        val clip = activeMainClip
        if (clip != null && clip.kind == EditorClipKind.VIDEO) {
            val trackMuted = mainTrack?.isMuted == true
            videoPlayer.volume = if (trackMuted || clip.audio.muted) 0f else clip.audio.volume.coerceIn(0f, 1f)
            val progress = ((playheadMs - clip.startTimeMs).toFloat() / clip.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            videoPlayer.playbackParameters = PlaybackParameters(clip.effectiveSpeedAt(progress))
            if (isPlaying && playheadMs in clip.startTimeMs..clip.endTimeMs && !clip.isReversed) {
                videoPlayer.playWhenReady = true
            } else {
                videoPlayer.playWhenReady = false
            }
        } else {
            videoPlayer.playWhenReady = false
        }
    }

    LaunchedEffect(isPlaying, activeAudioClip?.id, activeAudioClip?.audio?.volume, activeAudioClip?.audio?.muted, audioTrack?.isMuted) {
        val clip = activeAudioClip
        if (clip != null) {
            audioPlayer.volume = if (audioTrack?.isMuted == true || clip.audio.muted) 0f else clip.audio.volume.coerceIn(0f, 1f)
            audioPlayer.playbackParameters = PlaybackParameters(clip.speed.coerceIn(0.25f, 4f))
            audioPlayer.playWhenReady = isPlaying
        } else {
            audioPlayer.playWhenReady = false
        }
    }

    // Seek ExoPlayer cleanly when scrubbed while paused (or on large jump / reverse clip scrub)
    LaunchedEffect(playheadMs, isPlaying, activeMainClip?.id, activeMainClip?.isReversed) {
        val clip = activeMainClip
        if (clip != null && clip.kind == EditorClipKind.VIDEO && playheadMs in clip.startTimeMs..clip.endTimeMs) {
            val spanLocal = ((playheadMs - clip.startTimeMs) * clip.speed).toLong().coerceAtLeast(0L)
            val targetLocalMs = if (clip.isReversed) {
                (clip.trimmedSourceSpanMs - spanLocal).coerceAtLeast(0L)
            } else spanLocal
            if (!isPlaying || clip.isReversed || abs(videoPlayer.currentPosition - targetLocalMs) > 260L) {
                videoPlayer.seekTo(targetLocalMs)
            }
        }
        val aClip = activeAudioClip
        if (aClip != null && playheadMs in aClip.startTimeMs..aClip.endTimeMs) {
            val targetLocalMs = ((playheadMs - aClip.startTimeMs) * aClip.speed).toLong().coerceAtLeast(0L)
            if (!isPlaying || abs(audioPlayer.currentPosition - targetLocalMs) > 280L) {
                audioPlayer.seekTo(targetLocalMs)
            }
        }
    }

    // Master timeline playback loop (~30fps playhead tick across video, image, text, graphics)
    LaunchedEffect(isPlaying, project.totalDurationMs) {
        if (!isPlaying) return@LaunchedEffect
        val total = project.totalDurationMs
        if (total <= 0L) {
            onPlaybackStopped()
            return@LaunchedEffect
        }
        var lastTick = System.currentTimeMillis()
        var current = playheadMs
        while (isActive && isPlaying) {
            delay(33L)
            val now = System.currentTimeMillis()
            val dt = (now - lastTick).coerceIn(10L, 100L)
            lastTick = now
            current += dt
            if (current >= total) {
                onPlayheadTick(total)
                onPlaybackStopped()
                break
            } else {
                onPlayheadTick(current)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(kuro.bgBase)
    ) {
        // Canvas container
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            val bgColorInt = parseColorSafe(project.backgroundColorHex, android.graphics.Color.rgb(11, 11, 15))
            val bgSecondaryInt = parseColorSafe(project.backgroundSecondaryHex, android.graphics.Color.rgb(30, 41, 59))
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                val frameBg = Color(bgColorInt)
                val frameBgSecondary = Color(bgSecondaryInt)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .aspectRatio(project.aspectRatio.ratio, matchHeightConstraintsFirst = (maxWidth.value / maxHeight.value.coerceAtLeast(1f)) > project.aspectRatio.ratio)
                        .clip(RoundedCornerShape(8.dp))
                        .background(frameBg)
                        .border(1.dp, kuro.border.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clipToBounds()
                ) {
                    // Dynamic Canvas Background Pattern (SOLID, GRADIENT, RADIAL_MESH, GRID, DOTS, STRIPES)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        when (project.backgroundPattern) {
                            EditorBackgroundPattern.SOLID -> drawRect(frameBg)
                            EditorBackgroundPattern.LINEAR_GRADIENT -> drawRect(
                                brush = Brush.linearGradient(colors = listOf(frameBg, frameBgSecondary))
                            )
                            EditorBackgroundPattern.RADIAL_MESH -> drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(frameBgSecondary, frameBg),
                                    radius = max(size.width, size.height) * 0.75f
                                )
                            )
                            EditorBackgroundPattern.GRID -> {
                                drawRect(frameBg)
                                val step = max(18f, min(size.width, size.height) / 14f)
                                var x = 0f
                                while (x <= size.width) {
                                    drawLine(frameBgSecondary.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.2f)
                                    x += step
                                }
                                var y = 0f
                                while (y <= size.height) {
                                    drawLine(frameBgSecondary.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2f)
                                    y += step
                                }
                            }
                            EditorBackgroundPattern.DOTS -> {
                                drawRect(frameBg)
                                val step = max(18f, min(size.width, size.height) / 12f)
                                var y = step * 0.5f
                                while (y < size.height) {
                                    var x = step * 0.5f
                                    while (x < size.width) {
                                        drawCircle(frameBgSecondary.copy(alpha = 0.6f), radius = 2.5f, center = Offset(x, y))
                                        x += step
                                    }
                                    y += step
                                }
                            }
                            EditorBackgroundPattern.STRIPES -> {
                                drawRect(frameBg)
                                val step = max(22f, min(size.width, size.height) / 11f)
                                var offset = -size.height
                                while (offset < size.width + size.height) {
                                    drawLine(
                                        color = frameBgSecondary.copy(alpha = 0.35f),
                                        start = Offset(offset, 0f),
                                        end = Offset(offset + size.height, size.height),
                                        strokeWidth = step * 0.35f
                                    )
                                    offset += step
                                }
                            }
                        }
                    }

                    if (project.totalDurationMs <= 0L) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clickable { onOpenImport() }
                                .padding(16.dp)
                        ) {
                            Icon(Icons.Default.MovieFilter, null, tint = kuro.accent, modifier = Modifier.size(36.dp))
                            Text(
                                text = "Toca + para añadir vídeo, fotos o texto",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        // Layer 1: Main Track (V1)
                        activeMainClip?.let { clip ->
                            val elapsed = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                            val tf = clip.evaluateTransformAt(elapsed)
                            val alpha = resolveMediaAlphaAt(clip, elapsed)
                            val colorFilter = remember(clip.color) { buildComposeColorFilter(clip) }
                            val maskClipShape = when (tf.maskType) {
                                EditorMaskType.CIRCLE -> CircleShape
                                EditorMaskType.ROUNDED -> RoundedCornerShape(24.dp)
                                else -> RoundedCornerShape(0.dp)
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        translationX = tf.posX * size.width * 0.5f
                                        translationY = tf.posY * size.height * 0.5f
                                        scaleX = tf.scale * (if (tf.flipHorizontal) -1f else 1f) *
                                            (if (tf.maskType != EditorMaskType.NONE && tf.maskType != EditorMaskType.RADIAL_SPOT) tf.maskScale else 1f)
                                        scaleY = tf.scale * (if (tf.flipVertical) -1f else 1f) *
                                            (if (tf.maskType != EditorMaskType.NONE && tf.maskType != EditorMaskType.RADIAL_SPOT) tf.maskScale else 1f)
                                        rotationZ = tf.rotationDeg
                                        rotationX = tf.perspectiveX
                                        rotationY = tf.perspectiveY
                                        cameraDistance = 14f * density
                                    }
                                    .clip(maskClipShape)
                                    .clickable { onSelectClip(clip.id) }
                            ) {
                                if (clip.kind == EditorClipKind.VIDEO) {
                                    AndroidView(
                                        factory = { ctx ->
                                            PlayerView(ctx).apply {
                                                useController = false
                                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                                layoutParams = ViewGroup.LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT
                                                )
                                                player = videoPlayer
                                            }
                                        },
                                        update = { pv ->
                                            if (pv.player !== videoPlayer) pv.player = videoPlayer
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (!clip.sourceUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = Uri.parse(clip.sourceUri),
                                        contentDescription = clip.displayName,
                                        contentScale = ContentScale.Crop,
                                        colorFilter = colorFilter,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                // Mask Radial Spot / Linear Split live preview overlay
                                if (tf.maskType == EditorMaskType.RADIAL_SPOT) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val r = (min(size.width, size.height) * 0.5f * tf.maskScale).coerceAtLeast(20f)
                                        val colors = if (tf.maskInvert) listOf(frameBg, Color.Transparent) else listOf(Color.Transparent, frameBg)
                                        drawRect(
                                            brush = Brush.radialGradient(colors = colors, radius = r)
                                        )
                                    }
                                } else if (tf.maskType == EditorMaskType.LINEAR_SPLIT) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val splitX = size.width * tf.maskScale.coerceIn(0.15f, 0.9f)
                                        if (tf.maskInvert) {
                                            drawRect(frameBg, Offset.Zero, Size(splitX, size.height))
                                        } else {
                                            drawRect(frameBg, Offset(splitX, 0f), Size(size.width - splitX, size.height))
                                        }
                                    }
                                }

                                // Live LUT/Color tint overlay hint on top of SurfaceView video
                                if (!clip.color.isIdentity()) {
                                    val presetColor = lutPreviewTint(clip.color.lutPreset, clip.color.temperature)
                                    if (presetColor != Color.Transparent) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(presetColor)
                                        )
                                    }
                                    if (clip.color.vignette > 0.02f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.radialGradient(
                                                        colors = listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = (clip.color.vignette * 0.72f).coerceIn(0f, 0.85f))
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }

                        // Layer 2: Overlay / PiP clips (V2)
                        activeOverlayClips.forEach { clip ->
                            val elapsed = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                            val tf = clip.evaluateTransformAt(elapsed)
                            val alpha = resolveMediaAlphaAt(clip, elapsed)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize(0.42f)
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        translationX = tf.posX * size.width
                                        translationY = tf.posY * size.height
                                        scaleX = tf.scale * if (tf.flipHorizontal) -1f else 1f
                                        scaleY = tf.scale * if (tf.flipVertical) -1f else 1f
                                        rotationZ = tf.rotationDeg
                                    }
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (clip.id == selectedClipId) 2.dp else 1.dp,
                                        color = if (clip.id == selectedClipId) kuro.accent else Color.White.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onSelectClip(clip.id) }
                            ) {
                                val thumb = clip.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                                val model: Any? = thumb ?: clip.sourceUri?.let { Uri.parse(it) }
                                AsyncImage(
                                    model = model,
                                    contentDescription = clip.displayName,
                                    contentScale = ContentScale.Crop,
                                    colorFilter = buildComposeColorFilter(clip),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // Layer 3: Shapes & Stickers (G1)
                        activeGfxClips.forEach { clip ->
                            val elapsed = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                            val tf = clip.evaluateTransformAt(elapsed)
                            val style = clip.shapeStyle ?: return@forEach
                            val anim = computeAnimationVisual(style.animation, elapsed, clip.durationMs)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize(0.32f)
                                    .graphicsLayer {
                                        alpha = (tf.opacity * anim.alpha).coerceIn(0f, 1f)
                                        translationX = (tf.posX + anim.offsetX) * size.width * 1.4f
                                        translationY = (tf.posY + anim.offsetY) * size.height * 1.4f
                                        scaleX = tf.scale * anim.scale
                                        scaleY = tf.scale * anim.scale
                                        rotationZ = tf.rotationDeg + anim.rotationDeg
                                    }
                                    .clickable { onSelectClip(clip.id) }
                            ) {
                                if (!style.stickerEmoji.isNullOrBlank()) {
                                    Text(
                                        text = style.stickerEmoji,
                                        fontSize = 46.sp
                                    )
                                } else {
                                    val fillCol = Color(parseColorSafe(style.fillColorHex, android.graphics.Color.RED))
                                    val strokeCol = Color(parseColorSafe(style.strokeColorHex, android.graphics.Color.WHITE))
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val w = size.width
                                        val h = size.height
                                        val strokePx = style.strokeWidth.dp.toPx()
                                        when (style.shapeType) {
                                            EditorShapeType.RECTANGLE -> {
                                                drawRoundRect(
                                                    color = fillCol,
                                                    cornerRadius = CornerRadius(style.cornerRadius, style.cornerRadius)
                                                )
                                                if (strokePx > 0f) {
                                                    drawRoundRect(
                                                        color = strokeCol,
                                                        cornerRadius = CornerRadius(style.cornerRadius, style.cornerRadius),
                                                        style = Stroke(width = strokePx)
                                                    )
                                                }
                                            }
                                            EditorShapeType.CIRCLE -> {
                                                drawCircle(color = fillCol)
                                                if (strokePx > 0f) {
                                                    drawCircle(color = strokeCol, style = Stroke(width = strokePx))
                                                }
                                            }
                                            EditorShapeType.LINE -> {
                                                drawLine(
                                                    color = fillCol,
                                                    start = Offset(0f, h / 2f),
                                                    end = Offset(w, h / 2f),
                                                    strokeWidth = (style.strokeWidth * 2.5f).coerceAtLeast(6f)
                                                )
                                            }
                                            EditorShapeType.TRIANGLE -> {
                                                val p = Path().apply {
                                                    moveTo(w / 2f, h * 0.08f)
                                                    lineTo(w * 0.92f, h * 0.92f)
                                                    lineTo(w * 0.08f, h * 0.92f)
                                                    close()
                                                }
                                                drawPath(p, color = fillCol)
                                                if (strokePx > 0f) drawPath(p, color = strokeCol, style = Stroke(strokePx))
                                            }
                                            EditorShapeType.ARROW -> {
                                                val p = Path().apply {
                                                    moveTo(w * 0.05f, h * 0.35f)
                                                    lineTo(w * 0.6f, h * 0.35f)
                                                    lineTo(w * 0.6f, h * 0.15f)
                                                    lineTo(w * 0.95f, h * 0.5f)
                                                    lineTo(w * 0.6f, h * 0.85f)
                                                    lineTo(w * 0.6f, h * 0.65f)
                                                    lineTo(w * 0.05f, h * 0.65f)
                                                    close()
                                                }
                                                drawPath(p, color = fillCol)
                                                if (strokePx > 0f) drawPath(p, color = strokeCol, style = Stroke(strokePx))
                                            }
                                            EditorShapeType.STAR -> {
                                                val p = buildPolygonStarPath(w / 2f, h / 2f, min(w, h) * 0.45f, min(w, h) * 0.2f, 5)
                                                drawPath(p, color = fillCol)
                                                if (strokePx > 0f) drawPath(p, color = strokeCol, style = Stroke(strokePx))
                                            }
                                            EditorShapeType.POLYGON -> {
                                                val p = buildRegularPolygonPath(w / 2f, h / 2f, min(w, h) * 0.45f, 6)
                                                drawPath(p, color = fillCol)
                                                if (strokePx > 0f) drawPath(p, color = strokeCol, style = Stroke(strokePx))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Layer 4: Text & Karaoke Subtitles (T1)
                        activeTextClips.forEach { clip ->
                            val elapsed = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
                            val tf = clip.evaluateTransformAt(elapsed)
                            val style = clip.textStyle ?: return@forEach
                            val anim = computeAnimationVisual(style.animation, elapsed, clip.durationMs)
                            val activeCue = clip.subtitleCues.firstOrNull { elapsed in it.startMs..it.endMs }
                            val rawText = if (clip.kind == EditorClipKind.SUBTITLE) {
                                activeCue?.text ?: if (clip.subtitleCues.isEmpty()) style.text else ""
                            } else {
                                style.text
                            }
                            if (rawText.isBlank()) return@forEach

                            val visibleText = if (style.animation == EditorTextAnimation.TYPEWRITER) {
                                val p = (elapsed.toFloat() / min(1200L, clip.durationMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                                rawText.take((rawText.length * p).toInt().coerceAtLeast(1))
                            } else rawText

                            val baseCol = Color(parseColorSafe(style.colorHex, android.graphics.Color.WHITE))
                            val karaokeCol = Color(parseColorSafe(style.karaokeActiveColorHex, android.graphics.Color.YELLOW))
                            val bgCol = Color(parseColorSafe(style.bgColorHex, android.graphics.Color.argb(170, 18, 18, 24)))
                            val cueSpan = activeCue?.let { (it.endMs - it.startMs).coerceAtLeast(1L) } ?: clip.durationMs.coerceAtLeast(1L)
                            val cueElapsed = activeCue?.let { (elapsed - it.startMs).coerceAtLeast(0L) } ?: elapsed
                            val karaokeFrac = (cueElapsed.toFloat() / cueSpan.toFloat()).coerceIn(0f, 1f)

                            val defaultY = if (clip.kind == EditorClipKind.SUBTITLE && tf.posY == 0f) 0.34f else tf.posY
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth(0.9f)
                                    .graphicsLayer {
                                        alpha = (tf.opacity * anim.alpha).coerceIn(0f, 1f)
                                        translationX = (tf.posX + anim.offsetX) * size.width * 0.45f
                                        translationY = (defaultY + anim.offsetY) * size.height * 0.9f
                                        scaleX = tf.scale * anim.scale
                                        scaleY = tf.scale * anim.scale
                                        rotationZ = tf.rotationDeg + anim.rotationDeg
                                    }
                                    .then(
                                        if (style.bgPillEnabled) {
                                            Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(bgCol)
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        } else Modifier
                                    )
                                    .clickable { onSelectClip(clip.id) }
                            ) {
                                val family = when (style.fontStyle) {
                                    EditorTextFontStyle.SERIF -> FontFamily.Serif
                                    EditorTextFontStyle.MONO -> FontFamily.Monospace
                                    EditorTextFontStyle.SANS,
                                    EditorTextFontStyle.DISPLAY -> FontFamily.SansSerif
                                }
                                val align = when (style.align) {
                                    EditorTextAlign.LEFT -> TextAlign.Start
                                    EditorTextAlign.CENTER -> TextAlign.Center
                                    EditorTextAlign.RIGHT -> TextAlign.End
                                }
                                val textShadow = if (style.shadowEnabled) {
                                    Shadow(color = Color.Black.copy(alpha = 0.85f), offset = Offset(2f, 2f), blurRadius = 6f)
                                } else null

                                if (style.karaokeEnabled) {
                                    val words = visibleText.split(Regex("\\s+")).filter { it.isNotBlank() }
                                    val activeCount = (words.size * karaokeFrac).toInt().coerceIn(0, words.size)
                                    Text(
                                        text = buildAnnotatedString {
                                            words.forEachIndexed { idx, w ->
                                                if (idx > 0) append(" ")
                                                withStyle(
                                                    SpanStyle(
                                                        color = if (idx <= activeCount) karaokeCol else baseCol
                                                    )
                                                ) {
                                                    append(w)
                                                }
                                            }
                                        },
                                        style = TextStyle(
                                            fontFamily = family,
                                            fontSize = (style.fontSizeSp * 0.72f).coerceIn(11f, 44f).sp,
                                            fontWeight = if (style.bold) FontWeight.ExtraBold else FontWeight.Normal,
                                            fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
                                            textAlign = align,
                                            shadow = textShadow
                                        ),
                                        textAlign = align
                                    )
                                } else {
                                    Text(
                                        text = visibleText,
                                        style = TextStyle(
                                            color = baseCol,
                                            fontFamily = family,
                                            fontSize = (style.fontSizeSp * 0.72f).coerceIn(11f, 44f).sp,
                                            fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                                            fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
                                            textAlign = align,
                                            shadow = textShadow
                                        ),
                                        textAlign = align
                                    )
                                }
                            }
                        }

                        // Optional Safe Zones Grid
                        if (project.showSafeZones) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val padX = size.width * 0.08f
                                val padY = size.height * 0.08f
                                drawRect(
                                    color = Color.White.copy(alpha = 0.35f),
                                    topLeft = Offset(padX, padY),
                                    size = Size(size.width - padX * 2f, size.height - padY * 2f),
                                    style = Stroke(width = 1.5f)
                                )
                                drawLine(
                                    color = Color.Cyan.copy(alpha = 0.28f),
                                    start = Offset(size.width / 2f, 0f),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = 1f
                                )
                                drawLine(
                                    color = Color.Cyan.copy(alpha = 0.28f),
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = 1f
                                )
                            }
                        }
                    }
                }
            }
        }

        // Playback Transport Bar
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, kuro.border)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = formatEditorTimecode(playheadMs),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent
                    )
                    Text(
                        text = " / ${formatEditorTimecode(project.totalDurationMs)}",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { onSeekMs(0L) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.SkipPrevious, "Inicio", tint = kuro.textSecondary, modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { onSeekMs((playheadMs - 5000L).coerceAtLeast(0L)) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.Replay5, "-5s", tint = kuro.textSecondary, modifier = Modifier.size(20.dp))
                    }
                    Surface(
                        color = kuro.accent,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onTogglePlaying() }
                            .testTag("editor_play_pause_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { onSeekMs((playheadMs + 5000L).coerceAtMost(project.totalDurationMs)) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.Forward5, "+5s", tint = kuro.textSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                IconButton(
                    onClick = onToggleSafeZones,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        Icons.Default.GridOn,
                        contentDescription = "Guías de encuadre",
                        tint = if (project.showSafeZones) kuro.accent else kuro.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun lutPreviewTint(preset: EditorLutPreset, temperature: Float): Color {
    val lutTint = when (preset) {
        EditorLutPreset.NONE -> Color.Transparent
        EditorLutPreset.CINE_TEAL_ORANGE -> Color(0x2200B4D8)
        EditorLutPreset.VINTAGE_WARM -> Color(0x26FF9E44)
        EditorLutPreset.NOIR_BW -> Color(0x33121212)
        EditorLutPreset.CYBERPUNK -> Color(0x28D500F9)
        EditorLutPreset.PASTEL -> Color(0x1FFFC1E3)
        EditorLutPreset.VIBRANT_POP -> Color(0x16FF5252)
        EditorLutPreset.SEPIA -> Color(0x33795548)
        EditorLutPreset.BLEACH_BYPASS -> Color(0x2B455A64)
    }
    if (lutTint != Color.Transparent) return lutTint
    return when {
        temperature > 0.08f -> Color(0xFFFF9800).copy(alpha = (temperature * 0.16f).coerceIn(0f, 0.25f))
        temperature < -0.08f -> Color(0xFF29B6F6).copy(alpha = (-temperature * 0.16f).coerceIn(0f, 0.25f))
        else -> Color.Transparent
    }
}

private fun buildComposeColorFilter(clip: EditorClip): ColorFilter? {
    if (clip.color.isIdentity()) return null
    val col = clip.color
    val cm = ColorMatrix()
    val sat = (1f + col.saturation).coerceIn(0f, 2f)
    cm.setSaturation(sat)
    val c = 1f + col.contrast * 0.5f + (col.toneHighlights - col.toneShadows) * 0.15f
    val b = (col.brightness * 75f) + (col.exposure * 55f) + (col.luminance * 50f) + (col.toneMids * 35f)
    val scale = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, b + col.colorWheel.liftR * 60f,
            0f, c, 0f, 0f, b + col.colorWheel.liftG * 60f,
            0f, 0f, c, 0f, b + col.colorWheel.liftB * 60f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(scale)
    return ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(cm.array))
}

private fun buildRegularPolygonPath(cx: Float, cy: Float, radius: Float, sides: Int): Path {
    val path = Path()
    for (i in 0 until sides) {
        val angle = (-PI / 2.0) + (2.0 * PI * i / sides)
        val x = cx + (radius * cos(angle)).toFloat()
        val y = cy + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

private fun buildPolygonStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float, points: Int): Path {
    val path = Path()
    val total = points * 2
    for (i in 0 until total) {
        val r = if (i % 2 == 0) outerR else innerR
        val angle = (-PI / 2.0) + (PI * i / points)
        val x = cx + (r * cos(angle)).toFloat()
        val y = cy + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}
