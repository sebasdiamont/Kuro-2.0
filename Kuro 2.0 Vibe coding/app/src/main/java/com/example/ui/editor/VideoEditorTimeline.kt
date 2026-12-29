package com.example.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.editor.EditorClipKind
import com.example.data.editor.EditorTrack
import com.example.data.editor.EditorTrackType
import com.example.data.editor.VideoEditorProject
import com.example.ui.theme.KuroColors
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun VideoEditorTimelineSection(
    project: VideoEditorProject,
    playheadMs: Long,
    selectedClipId: String?,
    timelineZoom: Float,
    snapEnabled: Boolean,
    filmstripsByClipId: Map<String, List<String>>,
    onSeekMs: (Long) -> Unit,
    onSelectClip: (String?) -> Unit,
    onMoveClip: (String, Long) -> Unit,
    onSplitClip: () -> Unit,
    onDuplicateClip: () -> Unit,
    onDeleteClip: (ripple: Boolean) -> Unit,
    onAddKeyframe: () -> Unit,
    onAddMarker: () -> Unit,
    onDetectBeats: () -> Unit,
    onToggleSnap: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onToggleTrackHidden: (String) -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val density = LocalDensity.current
    val pxPerSecDp = (58f * timelineZoom).dp
    val pxPerMs = with(density) { pxPerSecDp.toPx() / 1000f }.coerceAtLeast(0.02f)

    val totalTimelineMs = max(project.totalDurationMs + 4000L, 16000L)
    val contentWidthDp = (totalTimelineMs / 1000f * (58f * timelineZoom)).dp
    val horizontalScroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(kuro.bgBase)
    ) {
        // Quick Timeline Action Toolbar
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.border)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                TimelineActionChip(
                    icon = Icons.Default.Add,
                    label = "Media",
                    active = true,
                    onClick = onOpenImport,
                    testTag = "timeline_add_media_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.ContentCut,
                    label = "Dividir",
                    enabled = selectedClipId != null,
                    onClick = onSplitClip,
                    testTag = "timeline_split_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.ContentCopy,
                    label = "Duplicar",
                    enabled = selectedClipId != null,
                    onClick = onDuplicateClip,
                    testTag = "timeline_duplicate_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.Diamond,
                    label = "Keyframe",
                    enabled = selectedClipId != null,
                    onClick = onAddKeyframe,
                    testTag = "timeline_keyframe_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.BookmarkAdd,
                    label = "+ Marcador",
                    enabled = project.totalDurationMs > 0L,
                    onClick = onAddMarker,
                    testTag = "timeline_add_marker_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.GraphicEq,
                    label = "Beats",
                    enabled = project.totalDurationMs > 0L,
                    active = project.beatMarkersMs.isNotEmpty(),
                    onClick = onDetectBeats,
                    testTag = "timeline_detect_beats_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.DeleteSweep,
                    label = "Ripple",
                    enabled = selectedClipId != null,
                    onClick = { onDeleteClip(true) },
                    testTag = "timeline_ripple_delete_btn"
                )
                TimelineActionChip(
                    icon = Icons.Default.Delete,
                    label = "Borrar",
                    enabled = selectedClipId != null,
                    danger = true,
                    onClick = { onDeleteClip(false) },
                    testTag = "timeline_delete_btn"
                )
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = onToggleSnap,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.GridOn,
                        contentDescription = "Ajuste magnético (Snap)",
                        tint = if (snapEnabled) kuro.accent else kuro.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onZoomChange(timelineZoom - 0.25f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.ZoomOut, "Alejar línea de tiempo", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = { onZoomChange(timelineZoom + 0.25f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.ZoomIn, "Acercar línea de tiempo", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Ruler + Tracks area
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Left Sticky Track Headers
            Column(
                modifier = Modifier
                    .width(86.dp)
                    .fillMaxHeight()
                    .background(kuro.bgSurface)
                    .border(0.75.dp, kuro.border)
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(kuro.bgElevated)
                        .border(0.75.dp, kuro.border)
                ) {
                    Text(
                        text = "PISTAS",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }

                project.tracks.forEach { track ->
                    val shortTag = when (track.type) {
                        EditorTrackType.MAIN_VIDEO -> "V1"
                        EditorTrackType.OVERLAY_PIP -> "V2"
                        EditorTrackType.AUDIO -> "A1"
                        EditorTrackType.TEXT_SUBTITLE -> "T1"
                        EditorTrackType.GRAPHICS -> "G1"
                    }
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .border(0.75.dp, kuro.border.copy(alpha = 0.7f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = shortTag,
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = trackAccentColor(track.type, kuro)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (track.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Silenciar pista",
                                tint = if (track.isMuted) kuro.danger else kuro.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onToggleTrackMute(track.id) }
                            )
                            Icon(
                                imageVector = if (track.isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Ocultar pista",
                                tint = if (track.isHidden) kuro.warning else kuro.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onToggleTrackHidden(track.id) }
                            )
                            Icon(
                                imageVector = if (track.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = "Bloquear pista",
                                tint = if (track.isLocked) kuro.accent else kuro.textMuted,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onToggleTrackLock(track.id) }
                            )
                        }
                    }
                }
            }

            // Right Scrollable Multi-Track Canvas + Scrubbable Ruler + Markers + Beats + Playhead
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(horizontalScroll)
            ) {
                Box(
                    modifier = Modifier
                        .width(contentWidthDp)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Time Ruler (Tap or Drag to Scrub Playhead)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .background(kuro.bgElevated)
                                .pointerInput(pxPerMs, totalTimelineMs) {
                                    detectTapGestures { pos ->
                                        onSeekMs((pos.x / pxPerMs).toLong().coerceIn(0L, project.totalDurationMs))
                                    }
                                }
                                .pointerInput(pxPerMs, totalTimelineMs) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        onSeekMs((change.position.x / pxPerMs).toLong().coerceIn(0L, project.totalDurationMs))
                                    }
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val secPx = pxPerMs * 1000f
                                val totalSec = (totalTimelineMs / 1000L).toInt()
                                for (s in 0..totalSec) {
                                    val x = s * secPx
                                    drawLine(
                                        color = kuro.textSecondary.copy(alpha = 0.55f),
                                        start = Offset(x, size.height * 0.38f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 1.5f
                                    )
                                    val halfX = x + secPx * 0.5f
                                    if (halfX < size.width) {
                                        drawLine(
                                            color = kuro.textMuted.copy(alpha = 0.28f),
                                            start = Offset(halfX, size.height * 0.65f),
                                            end = Offset(halfX, size.height),
                                            strokeWidth = 1f
                                        )
                                    }
                                }
                                // Detected Musical Beat Ticks on Ruler
                                project.beatMarkersMs.forEach { beatMs ->
                                    val bx = beatMs * pxPerMs
                                    if (bx in 0f..size.width) {
                                        drawCircle(
                                            color = kuro.infoAccent,
                                            radius = 3.5f,
                                            center = Offset(bx, size.height * 0.28f)
                                        )
                                    }
                                }
                                // User Markers on Ruler
                                project.markers.forEach { m ->
                                    val mx = m.timeMs * pxPerMs
                                    if (mx in 0f..size.width) {
                                        drawLine(
                                            color = kuro.warning,
                                            start = Offset(mx, 0f),
                                            end = Offset(mx, size.height),
                                            strokeWidth = 2.5f
                                        )
                                    }
                                }
                            }
                        }

                        // Track Lanes
                        project.tracks.forEach { track ->
                            TimelineTrackLane(
                                track = track,
                                pxPerMs = pxPerMs,
                                selectedClipId = selectedClipId,
                                filmstripsByClipId = filmstripsByClipId,
                                beatMarkersMs = project.beatMarkersMs,
                                onSelectClip = onSelectClip,
                                onMoveClip = onMoveClip
                            )
                        }
                    }

                    // Theme-adapted Playhead Needle across all tracks
                    val playheadPx = (playheadMs * pxPerMs).roundToInt()
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(playheadPx, 0) }
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(kuro.accent)
                    )
                    Box(
                        modifier = Modifier
                            .offset { IntOffset((playheadPx - with(density) { 6.dp.toPx() }).roundToInt(), 0) }
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(kuro.accent)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineTrackLane(
    track: EditorTrack,
    pxPerMs: Float,
    selectedClipId: String?,
    filmstripsByClipId: Map<String, List<String>>,
    beatMarkersMs: List<Long>,
    onSelectClip: (String?) -> Unit,
    onMoveClip: (String, Long) -> Unit
) {
    val kuro = LocalKuroColors.current
    val density = LocalDensity.current
    val laneAccent = trackAccentColor(track.type, kuro)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(if (track.isHidden) kuro.bgBase.copy(alpha = 0.45f) else kuro.bgBase)
            .border(0.75.dp, kuro.border.copy(alpha = 0.55f))
    ) {
        // Subtle vertical beat guide lines inside lane
        if (beatMarkersMs.isNotEmpty()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                beatMarkersMs.forEach { beatMs ->
                    val bx = beatMs * pxPerMs
                    if (bx in 0f..size.width) {
                        drawLine(
                            color = kuro.infoAccent.copy(alpha = 0.16f),
                            start = Offset(bx, 0f),
                            end = Offset(bx, size.height),
                            strokeWidth = 1f
                        )
                    }
                }
            }
        }

        track.clips.forEach { clip ->
            val leftPx = (clip.startTimeMs * pxPerMs).roundToInt()
            val widthDp = with(density) { (clip.durationMs * pxPerMs).coerceAtLeast(28f).toDp() }
            val isSelected = clip.id == selectedClipId
            var dragAccPx by remember(clip.id, clip.startTimeMs) { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .offset { IntOffset((leftPx + dragAccPx).roundToInt().coerceAtLeast(0), 3) }
                    .width(widthDp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(laneAccent.copy(alpha = if (isSelected) 0.34f else 0.18f))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) kuro.accent else laneAccent.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clipToBounds()
                    .clickable { onSelectClip(clip.id) }
                    .then(
                        if (!track.isLocked && track.type != EditorTrackType.MAIN_VIDEO) {
                            Modifier.pointerInput(clip.id, clip.startTimeMs, pxPerMs) {
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragAccPx += dragAmount.x
                                    },
                                    onDragEnd = {
                                        val deltaMs = (dragAccPx / pxPerMs).toLong()
                                        dragAccPx = 0f
                                        onMoveClip(clip.id, (clip.startTimeMs + deltaMs).coerceAtLeast(0L))
                                    },
                                    onDragCancel = { dragAccPx = 0f }
                                )
                            }
                        } else Modifier
                    )
            ) {
                val frames = filmstripsByClipId[clip.id].orEmpty()
                if (frames.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        frames.forEach { path ->
                            AsyncImage(
                                model = File(path),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f))
                    )
                }

                val wave = clip.audio.waveformSamples
                if (wave.isNotEmpty() && (clip.kind == EditorClipKind.AUDIO || clip.kind == EditorClipKind.VIDEO)) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(vertical = 4.dp)) {
                        val barCount = wave.size
                        val step = size.width / barCount.coerceAtLeast(1)
                        val barW = (step * 0.65f).coerceAtLeast(1.5f)
                        wave.forEachIndexed { idx, amp ->
                            val h = (amp * size.height * 0.9f).coerceAtLeast(2f)
                            drawRect(
                                color = Color.White.copy(alpha = if (clip.kind == EditorClipKind.AUDIO) 0.78f else 0.42f),
                                topLeft = Offset(idx * step, (size.height - h) / 2f),
                                size = Size(barW, h)
                            )
                        }
                    }
                }

                if (clip.keyframes.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        clip.keyframes.forEach { kf ->
                            val kx = (kf.relativeTimeMs * pxPerMs).coerceIn(6f, size.width - 6f)
                            val ky = size.height - 8f
                            drawCircle(
                                color = kuro.warning,
                                radius = 4f,
                                center = Offset(kx, ky)
                            )
                        }
                    }
                }

                Text(
                    text = clip.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun TimelineActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    danger: Boolean = false,
    testTag: String = "",
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val tint = when {
        !enabled -> kuro.textMuted.copy(alpha = 0.4f)
        danger -> kuro.danger
        active -> kuro.accent
        else -> kuro.textPrimary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) kuro.accentSubtle else kuro.bgCard)
            .border(0.75.dp, kuro.border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .let { if (testTag.isNotEmpty()) it.testTag(testTag) else it }
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun trackAccentColor(type: EditorTrackType, kuro: KuroColors): Color = when (type) {
    EditorTrackType.MAIN_VIDEO -> kuro.accent
    EditorTrackType.OVERLAY_PIP -> kuro.accentSecondary
    EditorTrackType.AUDIO -> kuro.infoAccent
    EditorTrackType.TEXT_SUBTITLE -> kuro.warning
    EditorTrackType.GRAPHICS -> kuro.danger
}
