package com.example.ui.reader

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.data.model.VideoItem
import com.example.ui.components.KuroHairlineChip
import com.example.ui.screens.formatVideoDuration
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale

@OptIn(UnstableApi::class)
enum class VideoAspectMode(
    val labelEs: String,
    val resizeMode: Int,
    val forcedRatio: Float?
) {
    FIT("Ajustar", AspectRatioFrameLayout.RESIZE_MODE_FIT, null),
    FILL("Rellenar", AspectRatioFrameLayout.RESIZE_MODE_FILL, null),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, null),
    RATIO_16_9("16:9", AspectRatioFrameLayout.RESIZE_MODE_FILL, 16f / 9f),
    RATIO_4_3("4:3", AspectRatioFrameLayout.RESIZE_MODE_FILL, 4f / 3f);

    fun next(): VideoAspectMode {
        val entriesList = entries
        return entriesList[(ordinal + 1) % entriesList.size]
    }
}

enum class VideoSleepOption(val labelEs: String, val minutes: Int) {
    OFF("Desactivado", 0),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_45("45 min", 45),
    MIN_60("60 min", 60),
    END_OF_VIDEO("Al terminar vídeo", -1)
}

@Composable
internal fun VideoGestureFeedbackOverlay(
    brightnessRatio: Float?,
    volumeRatio: Float?,
    scrubDeltaMs: Long?,
    scrubTargetMs: Long?,
    totalDurationMs: Long,
    doubleTapLabel: String?,
    isBoost2xActive: Boolean,
    zoomRatio: Float? = null
) {
    val kuro = LocalKuroColors.current
    Box(modifier = Modifier.fillMaxSize()) {
        // Left vertical brightness bar
        AnimatedVisibility(
            visible = brightnessRatio != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp)
        ) {
            val ratio = (brightnessRatio ?: 0.5f).coerceIn(0f, 1f)
            VerticalMetricHudPill(
                icon = Icons.Default.BrightnessHigh,
                ratio = ratio,
                label = "${(ratio * 100).toInt()}%"
            )
        }

        // Right vertical volume bar
        AnimatedVisibility(
            visible = volumeRatio != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 24.dp)
        ) {
            val ratio = (volumeRatio ?: 0.5f).coerceIn(0f, 1f)
            VerticalMetricHudPill(
                icon = Icons.Default.VolumeUp,
                ratio = ratio,
                label = "${(ratio * 100).toInt()}%"
            )
        }

        // Top 2.0x boost badge
        AnimatedVisibility(
            visible = isBoost2xActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.80f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(0.75.dp, kuro.accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(Icons.Default.FastForward, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Velocidad 2.0x",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Top Zoom ratio badge
        AnimatedVisibility(
            visible = zoomRatio != null && !isBoost2xActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            val z = zoomRatio ?: 1.0f
            Surface(
                color = Color.Black.copy(alpha = 0.80f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(0.75.dp, kuro.accent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(Icons.Default.ZoomIn, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Zoom ${String.format(Locale.US, "%.2fx", z)}",
                        color = Color.White,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Center scrub preview or double tap ripple
        if (scrubDeltaMs != null && scrubTargetMs != null) {
            val sign = if (scrubDeltaMs >= 0L) "+" else "-"
            val absSec = kotlin.math.abs(scrubDeltaMs) / 1000L
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "$sign${absSec}s",
                        color = kuro.accent,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${formatVideoDuration(scrubTargetMs)} / ${formatVideoDuration(totalDurationMs)}",
                        color = Color.White,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else if (doubleTapLabel != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = doubleTapLabel,
                    color = Color.White,
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun VerticalMetricHudPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    ratio: Float,
    label: String
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = Color.Black.copy(alpha = 0.76f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(104.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(ratio.coerceIn(0f, 1f))
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(4.dp))
                        .background(kuro.accent)
                )
            }
            Text(
                text = label,
                color = Color.White,
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
internal fun VideoPlayerLockOverlay(
    visible: Boolean,
    onUnlock: () -> Unit
) {
    val kuro = LocalKuroColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = Color.Black.copy(alpha = 0.80f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
                    .border(0.75.dp, kuro.accent.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onUnlock)
                    .testTag("video_player_unlock_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.LockOpen, "Desbloquear", tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Pantalla bloqueada · Toca para desbloquear",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
internal fun VideoPlayerHudOverlay(
    visible: Boolean,
    title: String,
    subtitleLabel: String?,
    isPlaying: Boolean,
    currentPosMs: Long,
    totalDurationMs: Long,
    bufferedRatio: Float,
    speed: Float,
    zoomScale: Float,
    aspectMode: VideoAspectMode,
    isLandscapeLocked: Boolean,
    loopStartMs: Long?,
    loopEndMs: Long?,
    sleepSecondsLeft: Long?,
    sleepAtEndOfVideo: Boolean,
    hasPreviousVideo: Boolean,
    hasNextVideo: Boolean,
    pipSupported: Boolean,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStepBackward: () -> Unit,
    onStepForward: () -> Unit,
    onPreviousVideo: () -> Unit,
    onNextVideo: () -> Unit,
    onToggleOrientationLock: () -> Unit,
    onCycleAspectMode: () -> Unit,
    onToggleLockControls: () -> Unit,
    onOpenSpeedSheet: () -> Unit,
    onOpenZoomSheet: () -> Unit,
    onResetZoom: () -> Unit,
    onOpenTracksSheet: () -> Unit,
    onToggleAbLoop: () -> Unit,
    onOpenSleepSheet: () -> Unit,
    onOpenPlaylistSheet: () -> Unit,
    onOpenInfoSheet: () -> Unit,
    onEnterPip: () -> Unit
) {
    val kuro = LocalKuroColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top Gradient Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.92f),
                                Color.Black.copy(alpha = 0.50f),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .testTag("video_player_back")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Volver",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitleLabel.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(kuro.accentSubtle)
                                    .border(0.5.dp, kuro.accent.copy(alpha = 0.40f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = subtitleLabel,
                                    color = kuro.accent,
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HudTopCircleButton(
                        icon = Icons.Default.Lock,
                        description = "Bloquear pantalla",
                        onClick = onToggleLockControls,
                        testTag = "video_player_lock_button"
                    )
                    if (pipSupported) {
                        HudTopCircleButton(
                            icon = Icons.Default.PictureInPictureAlt,
                            description = "Imagen en imagen (PiP)",
                            onClick = onEnterPip,
                            testTag = "video_player_pip_button"
                        )
                    }
                    HudTopCircleButton(
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        description = "Lista de reproducción",
                        onClick = onOpenPlaylistSheet,
                        testTag = "video_player_playlist_button"
                    )
                    HudTopCircleButton(
                        icon = Icons.Default.Info,
                        description = "Información del archivo",
                        onClick = onOpenInfoSheet,
                        testTag = "video_player_info_button"
                    )
                }
            }

            // Center Symmetrical Transport Controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                // Previous Video
                IconButton(
                    onClick = onPreviousVideo,
                    enabled = hasPreviousVideo,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = if (hasPreviousVideo) 0.55f else 0.20f))
                        .border(
                            1.dp,
                            if (hasPreviousVideo) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                            CircleShape
                        )
                        .testTag("video_player_prev_video")
                ) {
                    Icon(
                        Icons.Default.SkipPrevious,
                        contentDescription = "Vídeo anterior",
                        tint = if (hasPreviousVideo) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Step -10s
                IconButton(
                    onClick = onStepBackward,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .testTag("video_player_rewind_10")
                ) {
                    Icon(
                        Icons.Default.Replay10,
                        contentDescription = "-10s",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Main Play / Pause Button
                Surface(
                    color = Color(0xFF14131F).copy(alpha = 0.90f),
                    shape = CircleShape,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .size(76.dp)
                        .border(2.dp, kuro.accent.copy(alpha = 0.85f), CircleShape)
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePlayPause)
                        .testTag("video_player_play_pause")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                            tint = Color.White,
                            modifier = Modifier.size(42.dp)
                        )
                    }
                }

                // Step +10s
                IconButton(
                    onClick = onStepForward,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .testTag("video_player_forward_10")
                ) {
                    Icon(
                        Icons.Default.Forward10,
                        contentDescription = "+10s",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Next Video
                IconButton(
                    onClick = onNextVideo,
                    enabled = hasNextVideo,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = if (hasNextVideo) 0.55f else 0.20f))
                        .border(
                            1.dp,
                            if (hasNextVideo) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                            CircleShape
                        )
                        .testTag("video_player_next_video")
                ) {
                    Icon(
                        Icons.Default.SkipNext,
                        contentDescription = "Siguiente vídeo",
                        tint = if (hasNextVideo) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Bottom Gradient Bar & Utility Row
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.60f),
                                Color.Black.copy(alpha = 0.94f)
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .align(Alignment.BottomCenter),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Active mode badges (Zoom, A-B Loop, Sleep Timer)
                if (zoomScale > 1.02f || loopStartMs != null || sleepSecondsLeft != null || sleepAtEndOfVideo) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 2.dp)
                    ) {
                        if (zoomScale > 1.02f) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onResetZoom)
                                    .testTag("video_player_zoom_reset_badge")
                            ) {
                                HudStatusBadge(
                                    text = "Zoom ${String.format(Locale.US, "%.2fx", zoomScale)} · Restablecer",
                                    color = kuro.accent
                                )
                            }
                        }
                        if (loopStartMs != null) {
                            val txt = if (loopEndMs != null) {
                                "Bucle A–B: ${formatVideoDuration(loopStartMs)} → ${formatVideoDuration(loopEndMs)}"
                            } else {
                                "Punto A fijado: ${formatVideoDuration(loopStartMs)} (pulsa A-B para B)"
                            }
                            HudStatusBadge(text = txt, color = kuro.accent)
                        }
                        if (sleepSecondsLeft != null && sleepSecondsLeft > 0L) {
                            val min = sleepSecondsLeft / 60L
                            val sec = sleepSecondsLeft % 60L
                            HudStatusBadge(
                                text = "Sueño: ${min}:${sec.toString().padStart(2, '0')}",
                                color = kuro.infoAccent
                            )
                        } else if (sleepAtEndOfVideo) {
                            HudStatusBadge(text = "Sueño: al terminar", color = kuro.infoAccent)
                        }
                    }
                }

                // Timeline: Scrubber Slider + Dedicated Time Labels
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val safeTotal = totalDurationMs.coerceAtLeast(1L)
                    Slider(
                        value = (currentPosMs.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac -> onSeekTo((frac * safeTotal).toLong()) },
                        colors = SliderDefaults.colors(
                            thumbColor = kuro.accent,
                            activeTrackColor = kuro.accent,
                            inactiveTrackColor = Color.White.copy(alpha = (0.24f + bufferedRatio * 0.25f).coerceIn(0.24f, 0.5f))
                        ),
                        modifier = Modifier.fillMaxWidth().height(26.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = formatVideoDuration(currentPosMs),
                            fontFamily = KuroMonoFont,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val remainingMs = (totalDurationMs - currentPosMs).coerceAtLeast(0L)
                        Text(
                            text = "-${formatVideoDuration(remainingMs)}  ·  ${formatVideoDuration(totalDurationMs)}",
                            fontFamily = KuroMonoFont,
                            color = Color.White.copy(alpha = 0.70f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                // Scrollable Quick Utility Bar (Comfortable touch targets, never squished!)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 2.dp, bottom = 4.dp)
                ) {
                    HudQuickPill(
                        icon = Icons.Default.Speed,
                        label = if (speed == 1.0f) "Velocidad" else "${speed}x",
                        active = speed != 1.0f,
                        onClick = onOpenSpeedSheet
                    )
                    HudQuickPill(
                        icon = Icons.Default.AspectRatio,
                        label = aspectMode.labelEs,
                        active = aspectMode != VideoAspectMode.FIT,
                        onClick = onCycleAspectMode
                    )
                    HudQuickPill(
                        icon = Icons.Default.ZoomIn,
                        label = if (zoomScale > 1.02f) String.format(Locale.US, "%.1fx", zoomScale) else "Zoom",
                        active = zoomScale > 1.02f,
                        onClick = onOpenZoomSheet
                    )
                    HudQuickPill(
                        icon = Icons.Default.Repeat,
                        label = if (loopEndMs != null) "Bucle A-B" else if (loopStartMs != null) "Punto A…" else "Bucle A-B",
                        active = loopStartMs != null,
                        onClick = onToggleAbLoop
                    )
                    HudQuickPill(
                        icon = Icons.Default.Bedtime,
                        label = if (sleepSecondsLeft != null || sleepAtEndOfVideo) "Sueño activo" else "Temporizador",
                        active = sleepSecondsLeft != null || sleepAtEndOfVideo,
                        onClick = onOpenSleepSheet
                    )
                    HudQuickPill(
                        icon = Icons.Default.Subtitles,
                        label = "Pistas",
                        active = false,
                        onClick = onOpenTracksSheet
                    )
                    HudQuickPill(
                        icon = Icons.Default.ScreenLockRotation,
                        label = if (isLandscapeLocked) "Horizontal" else "Rotación",
                        active = isLandscapeLocked,
                        onClick = onToggleOrientationLock
                    )
                }
            }
        }
    }
}

@Composable
private fun HudTopCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    testTag: String = ""
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun HudStatusBadge(text: String, color: Color) {
    Surface(
        color = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = text,
            color = color,
            fontFamily = KuroMonoFont,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun HudQuickPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (active) kuro.accentSubtle else Color.Black.copy(alpha = 0.50f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 40.dp)
            .border(
                if (active) 1.25.dp else 0.75.dp,
                if (active) kuro.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(10.dp)
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) kuro.accent else Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = if (active) kuro.accent else Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Velocidad de reproducción", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { sp ->
                    KuroHairlineChip(
                        label = "${sp}x",
                        selected = kotlin.math.abs(currentSpeed - sp) < 0.01f,
                        onClick = { onSelectSpeed(sp); onDismiss() }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun VideoZoomSheet(
    currentZoom: Float,
    onUpdateZoom: (Float) -> Unit,
    onResetZoom: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Zoom del vídeo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Text(
                    text = String.format(Locale.US, "%.2fx", currentZoom),
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent
                )
            }
            Text(
                text = "Pellizca con dos dedos en la pantalla para ajustar el zoom y arrastrar la imagen.",
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
            Slider(
                value = currentZoom.coerceIn(1.0f, 4.0f),
                onValueChange = onUpdateZoom,
                valueRange = 1.0f..4.0f,
                colors = SliderDefaults.colors(
                    thumbColor = kuro.accent,
                    activeTrackColor = kuro.accent
                ),
                modifier = Modifier.testTag("video_zoom_slider")
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 4.0f).forEach { z ->
                    KuroHairlineChip(
                        label = "${z}x",
                        selected = kotlin.math.abs(currentZoom - z) < 0.05f,
                        onClick = { onUpdateZoom(z) }
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    onResetZoom()
                    onDismiss()
                },
                enabled = currentZoom > 1.02f,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("video_zoom_sheet_reset")
            ) {
                Text("Restablecer zoom (1.0x)", color = kuro.accent, maxLines = 1, softWrap = false)
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSleepTimerSheet(
    currentSecondsLeft: Long?,
    sleepAtEndOfVideo: Boolean,
    onSelectOption: (VideoSleepOption) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Temporizador de apagado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            if (currentSecondsLeft != null && currentSecondsLeft > 0L) {
                Text(
                    text = "Tiempo restante: ${currentSecondsLeft / 60}m ${currentSecondsLeft % 60}s",
                    color = kuro.accent,
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (sleepAtEndOfVideo) {
                Text("Se detendrá al finalizar este vídeo.", color = kuro.accent, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                VideoSleepOption.entries.forEach { opt ->
                    val selected = when (opt) {
                        VideoSleepOption.OFF -> currentSecondsLeft == null && !sleepAtEndOfVideo
                        VideoSleepOption.END_OF_VIDEO -> sleepAtEndOfVideo
                        else -> false
                    }
                    KuroHairlineChip(
                        label = opt.labelEs,
                        selected = selected,
                        onClick = { onSelectOption(opt); onDismiss() }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoTracksAndSubtitleStyleDialog(
    currentTracks: Tracks,
    exoPlayer: Player,
    subtitleFontSp: Float,
    subtitleBgAlpha: Float,
    subtitleBottomFraction: Float,
    onUpdateSubtitleFontSp: (Float) -> Unit,
    onUpdateSubtitleBgAlpha: (Float) -> Unit,
    onUpdateSubtitleBottomFraction: (Float) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val audioGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val textGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Audio, subtítulos y estilo", color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Pistas de audio (${audioGroups.size})", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                if (audioGroups.isEmpty()) {
                    Text("Pista predeterminada", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                }
                audioGroups.forEachIndexed { idx, grp ->
                    for (i in 0 until grp.length) {
                        val fmt = grp.getTrackFormat(i)
                        val label = fmt.label ?: fmt.language?.uppercase() ?: "Audio ${idx + 1}"
                        TextButton(
                            onClick = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, i))
                                    .build()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = label + if (grp.isTrackSelected(i)) " ✓" else "",
                                color = if (grp.isTrackSelected(i)) kuro.accent else kuro.textPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Text("Subtítulos (${textGroups.size})", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                TextButton(
                    onClick = {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                ) {
                    Text("Desactivar subtítulos", color = kuro.textSecondary, modifier = Modifier.fillMaxWidth())
                }

                textGroups.forEachIndexed { idx, grp ->
                    for (i in 0 until grp.length) {
                        val fmt = grp.getTrackFormat(i)
                        val label = fmt.label ?: fmt.language?.uppercase() ?: "Subtítulo ${idx + 1}"
                        TextButton(
                            onClick = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, i))
                                    .build()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = label + if (grp.isTrackSelected(i)) " ✓" else "",
                                color = if (grp.isTrackSelected(i)) kuro.accent else kuro.textPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Button(
                    onClick = { onDismiss(); onPickExternalSubtitle() },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp)
                ) {
                    Text("Cargar subtítulo .SRT / .VTT / .ASS", maxLines = 1, softWrap = false)
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Text("Apariencia de subtítulos", fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text("Tamaño: ${subtitleFontSp.toInt()} sp", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Slider(
                    value = subtitleFontSp,
                    onValueChange = onUpdateSubtitleFontSp,
                    valueRange = 14f..32f,
                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                )
                Text("Fondo oscuro: ${(subtitleBgAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Slider(
                    value = subtitleBgAlpha,
                    onValueChange = onUpdateSubtitleBgAlpha,
                    valueRange = 0f..0.9f,
                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                )
                Text("Altura inferior: ${(subtitleBottomFraction * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Slider(
                    value = subtitleBottomFraction,
                    onValueChange = onUpdateSubtitleBottomFraction,
                    valueRange = 0.04f..0.24f,
                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar", color = kuro.accent) }
        }
    )
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoPlaylistSheet(
    playlist: List<VideoItem>,
    currentVideoId: String,
    autoPlayNext: Boolean,
    onToggleAutoPlayNext: (Boolean) -> Unit,
    onSelectVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Cola y episodios (${playlist.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            ) {
                Text("Reproducción automática del siguiente", style = MaterialTheme.typography.bodyMedium, color = kuro.textSecondary)
                Switch(checked = autoPlayNext, onCheckedChange = onToggleAutoPlayNext)
            }
            HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 360.dp)
            ) {
                itemsIndexed(playlist, key = { _, it -> it.id }) { idx, item ->
                    val current = item.id == currentVideoId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (current) kuro.accentSubtle else kuro.bgElevated)
                            .border(if (current) 1.25.dp else 0.75.dp, if (current) kuro.accent else kuro.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable {
                                if (!current) onSelectVideo(item)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (current) kuro.accent else kuro.textMuted
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                                color = if (current) kuro.accent else kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatVideoDuration(item.durationMs),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        if (current) {
                            Icon(Icons.Default.CheckCircle, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
internal fun VideoMediaInfoDialog(
    video: VideoItem,
    videoFormat: Format?,
    audioFormat: Format?,
    totalDurationMs: Long,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val sizeMb = if (video.fileSize > 0L) String.format("%.2f MB", video.fileSize / (1024f * 1024f)) else "Desconocido"
    val resText = if ((videoFormat?.width ?: 0) > 0 && (videoFormat?.height ?: 0) > 0) {
        "${videoFormat?.width} x ${videoFormat?.height}"
    } else if (video.width > 0 && video.height > 0) {
        "${video.width} x ${video.height}"
    } else "Desconocida"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Información multimedia", color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text("Archivo: ${video.originalFilename}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Text("Duración: ${formatVideoDuration(totalDurationMs)}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Text("Tamaño: $sizeMb", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Text("Resolución: $resText", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                Text(
                    text = "Códec de vídeo: ${videoFormat?.codecs ?: videoFormat?.sampleMimeType ?: "N/D"} (${if ((videoFormat?.frameRate ?: 0f) > 0f) "${videoFormat?.frameRate?.toInt()} fps" else "fps N/D"})",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = "Códec de audio: ${audioFormat?.codecs ?: audioFormat?.sampleMimeType ?: "N/D"} · ${audioFormat?.channelCount ?: 0} ch",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                Text(
                    text = "Ubicación: ${video.internalPath ?: video.fileUri ?: "Referencia externa"}",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) { Text("Cerrar", color = kuro.accent, maxLines = 1, softWrap = false) }
        }
    )
}
