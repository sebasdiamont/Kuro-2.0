package com.example.ui.modals

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.music.KuroMusicEqualizerPreset
import com.example.data.music.MusicLyricsEntry
import com.example.data.music.MusicLyricsSearchCandidate
import com.example.data.music.MusicPlayerUiState
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicRepeatMode
import com.example.data.music.MusicTrack
import com.example.ui.components.KuroMusicAccentRed
import com.example.ui.components.KuroMusicMeshBackdrop
import com.example.ui.components.KuroMusicPillSegmentedControl
import com.example.ui.components.KuroMusicThinSlider
import com.example.ui.components.LiquidGlassBox
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.rememberKuroMusicColors
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating pill MiniPlayer modeled directly on Kuro Music's MiniPlayer (`56.dp` capsule,
 * `40.dp` `8.dp`-rounded cover art, horizontal swipe left/right to skip Next/Previous,
 * crisp 32dp transport glyphs).
 */
@Composable
fun MusicMiniPlayerBar(
    playerState: MusicPlayerUiState,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onStop: () -> Unit,
    onPrevious: () -> Unit = {},
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val bc = rememberKuroMusicColors(isDark = kuro.isDark)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val dragOffsetX = remember { Animatable(0f) }

    val pillShape = RoundedCornerShape(if (liquidGlassActive) 22.dp else 14.dp)
    val pillBg = if (bc.isDark) Color(0xFF17171B).copy(alpha = 0.94f) else Color(0xFFFBFBFD).copy(alpha = 0.96f)
    val rimColor = if (bc.isDark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)

    val miniContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(track.id) {
                    var totalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                            scope.launch {
                                dragOffsetX.snapTo((dragOffsetX.value + dragAmount * 0.45f).coerceIn(-120f, 120f))
                            }
                        },
                        onDragEnd = {
                            if (abs(totalDrag) > 110f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (totalDrag < 0f) onNext() else onPrevious()
                            }
                            scope.launch {
                                dragOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dragOffsetX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium))
                            }
                        }
                    )
                }
                .clickable { onOpenFullPlayer() }
                .testTag("music_mini_player")
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
            MusicCoverThumbnail(
                coverPath = track.coverPath,
                thumbnailUrl = track.thumbnailUrl,
                modifier = Modifier.size(40.dp),
                cornerRadius = 8.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = bc.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (playerState.errorMessage != null) {
                        playerState.errorMessage
                    } else {
                        buildString {
                            append(track.artist)
                            if (track.isStreamOnly) append(" · En línea")
                        }
                    },
                    fontSize = 12.sp,
                    color = if (playerState.errorMessage != null) KuroMusicAccentRed else bc.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTogglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                if (playerState.isBuffering) {
                    CircularProgressIndicator(
                        color = bc.onBackground,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pausar" else "Reproducir",
                        tint = bc.onBackground,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onNext() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Siguiente",
                    tint = bc.onBackground,
                    modifier = Modifier.size(26.dp)
                )
            }
            AnimatedVisibility(
                visible = !playerState.isPlaying && !playerState.isBuffering,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(bc.onBackground.copy(alpha = 0.08f))
                            .border(0.5.dp, rimColor, CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onDismiss() }
                            .testTag("music_mini_player_dismiss"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Ocultar mini reproductor",
                            tint = bc.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        }
    }

    if (liquidGlassActive) {
        LiquidGlassBox(
            shape = pillShape,
            cornerRadius = 22.dp,
            tintColor = if (bc.isDark) Color(0xFF17171B) else Color(0xFFFBFBFD),
            borderHighlight = Color.White,
            borderLowlight = kuro.accent.copy(alpha = 0.30f),
            blurRadius = 22.dp,
            refractionPx = 18f,
            dispersionPx = 2.6f,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) }
                .shadow(
                    elevation = if (bc.isDark) 16.dp else 8.dp,
                    shape = pillShape,
                    ambientColor = Color.Black.copy(alpha = 0.38f),
                    spotColor = kuro.accent.copy(alpha = 0.20f)
                )
        ) {
            miniContent()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .offset { IntOffset(dragOffsetX.value.roundToInt(), 0) }
                .shadow(
                    elevation = if (bc.isDark) 14.dp else 8.dp,
                    shape = pillShape,
                    ambientColor = Color.Black.copy(alpha = 0.4f),
                    spotColor = Color.Black.copy(alpha = 0.4f)
                )
                .clip(pillShape)
                .background(pillBg)
                .border(0.75.dp, rimColor, pillShape)
        ) {
            miniContent()
        }
    }
}

private enum class NowPlayingDockMode {
    PLAYER,
    LYRICS,
    QUEUE
}

/**
 * Full-screen Kuro Music NowPlaying experience with dynamic artwork mesh backdrop,
 * Apple Music style cover scale physics, thin capsule scrub bar, synchronized LRC + YT Music
 * lyrics with millisecond offset tuning, Queue + AutoPlay Radio + History, Equalizer, and Sleep Timer.
 */
@Composable
fun MusicPlayerSheet(
    playerState: MusicPlayerUiState,
    playlists: List<MusicPlaylist>,
    currentLyrics: MusicLyricsEntry?,
    isLoadingLyrics: Boolean,
    lyricsSearchResults: List<MusicLyricsSearchCandidate>,
    isSearchingLyrics: Boolean,
    lyricsSearchError: String?,
    initialShowLyrics: Boolean = false,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onAddTrackToPlaylist: (playlistId: String, trackId: String) -> Unit,
    onCreatePlaylistWithTrack: (name: String, trackId: String) -> Unit,
    onSaveLyricsManual: (trackId: String, rawLrcOrPlain: String) -> Unit,
    onApplySearchedLyrics: (trackId: String, candidate: MusicLyricsSearchCandidate) -> Unit,
    onDeleteLyrics: (trackId: String) -> Unit,
    onSearchLyricsOnline: (track: MusicTrack, customQuery: String) -> Unit,
    onClearLyricsSearch: () -> Unit,
    onToggleAutoPlay: () -> Unit = {},
    onSelectEqualizerPreset: (KuroMusicEqualizerPreset) -> Unit = {},
    onSetSleepTimer: (Int?) -> Unit = {},
    onDownloadCurrentStream: (MusicTrack) -> Unit = {},
    onAdjustLyricsOffset: (trackId: String, newOffsetMs: Long) -> Unit = { _, _ -> },
    onUpdateTrackMetadata: (trackId: String, title: String, artist: String, album: String) -> Unit = { _, _, _, _ -> }
) {
    val track = playerState.currentTrack
    if (track == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    var dockMode by remember(initialShowLyrics) {
        mutableStateOf(if (initialShowLyrics) NowPlayingDockMode.LYRICS else NowPlayingDockMode.PLAYER)
    }
    var showAudioToolsSheet by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showLyricsSearchDialog by remember { mutableStateOf(false) }
    var showLyricsEditorDialog by remember { mutableStateOf(false) }
    var showEditMetaDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    var sheetDragY by remember { mutableFloatStateOf(0f) }

    // Live remaining sleep timer string
    var sleepTimerRemainingMin by remember { mutableIntStateOf(0) }
    LaunchedEffect(playerState.sleepTimerEndElapsedMs) {
        val target = playerState.sleepTimerEndElapsedMs
        if (target == null) {
            sleepTimerRemainingMin = 0
        } else {
            while (true) {
                val remMs = (target - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                sleepTimerRemainingMin = ((remMs + 59_999L) / 60_000L).toInt()
                if (remMs <= 0L) break
                delay(15_000L)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, sheetDragY.roundToInt().coerceAtLeast(0)) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        if (dragAmount > 0f || sheetDragY > 0f) {
                            change.consume()
                            sheetDragY = (sheetDragY + dragAmount).coerceAtLeast(0f)
                        }
                    },
                    onDragEnd = {
                        if (sheetDragY > 210f) onDismiss()
                        sheetDragY = 0f
                    },
                    onDragCancel = { sheetDragY = 0f }
                )
            }
            .testTag("music_full_player_sheet")
    ) {
        // Kuro Music live Artwork Mesh background
        KuroMusicMeshBackdrop(
            coverPath = track.coverPath,
            thumbnailUrl = track.thumbnailUrl,
            isPlaying = playerState.isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            // Top Apple-style drag capsule + Collapse / Quality badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(38.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.36f))
                        .clickable { onDismiss() }
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimizar reproductor",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(26.dp)
                    )
                }
                if (playerState.audioCodecLabel.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                            .clickable { showAudioToolsSheet = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (sleepTimerRemainingMin > 0) {
                                "${playerState.audioCodecLabel} · ${sleepTimerRemainingMin}m"
                            } else {
                                playerState.audioCodecLabel
                            },
                            fontSize = 10.sp,
                            fontFamily = KuroMonoFont,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.90f),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Main center content switches cleanly across Player / Lyrics / Queue
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = dockMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "nowPlayingMode"
                ) { mode ->
                    when (mode) {
                        NowPlayingDockMode.PLAYER -> KuroMusicPlayerBody(
                            track = track,
                            playerState = playerState,
                            playlistsCount = playlists.size,
                            showOverflowMenu = showOverflowMenu,
                            onShowOverflowChange = { showOverflowMenu = it },
                            onTogglePlayPause = onTogglePlayPause,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onSeekTo = onSeekTo,
                            onToggleFavorite = { onToggleFavorite(track.id) },
                            onOpenAddToPlaylist = { showAddToPlaylistDialog = true },
                            onDownloadStream = { onDownloadCurrentStream(track) },
                            onOpenAudioTools = { showAudioToolsSheet = true },
                            onOpenEditMetadata = { showEditMetaDialog = true }
                        )

                        NowPlayingDockMode.LYRICS -> KuroMusicLyricsPanel(
                            track = track,
                            positionMs = playerState.positionMs,
                            isPlaying = playerState.isPlaying,
                            lyrics = currentLyrics,
                            isLoading = isLoadingLyrics,
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            onOpenSearchOnline = {
                                showLyricsSearchDialog = true
                                onSearchLyricsOnline(track, "")
                            },
                            onOpenManualEditor = { showLyricsEditorDialog = true },
                            onAdjustOffset = { delta ->
                                val next = ((currentLyrics?.offsetMs ?: 0L) + delta).coerceIn(-15_000L, 15_000L)
                                onAdjustLyricsOffset(track.id, next)
                            },
                            onCollapseToPlayer = { dockMode = NowPlayingDockMode.PLAYER }
                        )

                        NowPlayingDockMode.QUEUE -> KuroMusicQueuePanel(
                            playerState = playerState,
                            onTogglePlayPause = onTogglePlayPause,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onToggleAutoPlay = onToggleAutoPlay,
                            onJumpQueueIndex = onJumpQueueIndex,
                            onRemoveQueueIndex = onRemoveQueueIndex,
                            onMoveQueueItem = onMoveQueueItem,
                            onOpenAudioTools = { showAudioToolsSheet = true }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Kuro Music Bottom Dock (Lyrics · Audio/Download · Queue)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                KuroMusicDockIcon(
                    icon = Icons.Rounded.Lyrics,
                    label = "Letras",
                    selected = dockMode == NowPlayingDockMode.LYRICS,
                    onClick = {
                        dockMode = if (dockMode == NowPlayingDockMode.LYRICS) {
                            NowPlayingDockMode.PLAYER
                        } else {
                            NowPlayingDockMode.LYRICS
                        }
                    }
                )

                if (track.isStreamOnly) {
                    KuroMusicDockIcon(
                        icon = Icons.Rounded.Download,
                        label = "Descargar",
                        selected = false,
                        onClick = { onDownloadCurrentStream(track) }
                    )
                } else {
                    KuroMusicDockIcon(
                        icon = Icons.Rounded.Equalizer,
                        label = if (sleepTimerRemainingMin > 0) "${sleepTimerRemainingMin}m" else "Audio",
                        selected = showAudioToolsSheet || playerState.equalizerPreset != KuroMusicEqualizerPreset.FLAT || sleepTimerRemainingMin > 0,
                        onClick = { showAudioToolsSheet = true }
                    )
                }

                KuroMusicDockIcon(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = "Cola (${playerState.queue.size})",
                    selected = dockMode == NowPlayingDockMode.QUEUE,
                    onClick = {
                        dockMode = if (dockMode == NowPlayingDockMode.QUEUE) {
                            NowPlayingDockMode.PLAYER
                        } else {
                            NowPlayingDockMode.QUEUE
                        }
                    }
                )
            }
        }
    }

    // Audio Tools Modal (5-Band Equalizer Presets + Sleep Timer + AutoPlay)
    if (showAudioToolsSheet) {
        KuroMusicAudioSettingsDialog(
            equalizerPreset = playerState.equalizerPreset,
            sleepTimerRemainingMin = sleepTimerRemainingMin,
            autoPlayEnabled = playerState.autoPlayEnabled,
            isStreamTrack = track.isStreamOnly,
            onSelectPreset = onSelectEqualizerPreset,
            onSetSleepTimer = onSetSleepTimer,
            onToggleAutoPlay = onToggleAutoPlay,
            onDownloadStream = { onDownloadCurrentStream(track) },
            onDismiss = { showAudioToolsSheet = false }
        )
    }

    // Add to Playlist Dialog
    if (showAddToPlaylistDialog) {
        AddToPlaylistModal(
            track = track,
            playlists = playlists,
            onAddToExisting = { playlistId ->
                onAddTrackToPlaylist(playlistId, track.id)
                showAddToPlaylistDialog = false
            },
            onCreateAndAdd = { newName ->
                onCreatePlaylistWithTrack(newName, track.id)
                showAddToPlaylistDialog = false
            },
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    // Search Online Lyrics Modal (LRCLIB + YouTube Music)
    if (showLyricsSearchDialog) {
        LyricsOnlineSearchDialog(
            track = track,
            results = lyricsSearchResults,
            isSearching = isSearchingLyrics,
            error = lyricsSearchError,
            onSearch = { query -> onSearchLyricsOnline(track, query) },
            onSelectCandidate = { candidate ->
                onApplySearchedLyrics(track.id, candidate)
                showLyricsSearchDialog = false
                onClearLyricsSearch()
            },
            onDismiss = {
                showLyricsSearchDialog = false
                onClearLyricsSearch()
            }
        )
    }

    // Manual Lyrics / LRC Editor Modal
    if (showLyricsEditorDialog) {
        ManualLyricsEditorDialog(
            track = track,
            initialText = currentLyrics?.rawLrc?.ifBlank { currentLyrics.plainLyrics }.orEmpty(),
            hasExistingLyrics = currentLyrics?.hasAnyLyrics == true,
            onSave = { rawText ->
                onSaveLyricsManual(track.id, rawText)
                showLyricsEditorDialog = false
            },
            onDelete = {
                onDeleteLyrics(track.id)
                showLyricsEditorDialog = false
            },
            onDismiss = { showLyricsEditorDialog = false }
        )
    }

    // Metadata Editor Modal (only for offline tracks)
    if (showEditMetaDialog && !track.isStreamOnly) {
        EditTrackMetaInSheetDialog(
            track = track,
            onSave = { title, artist, album ->
                onUpdateTrackMetadata(track.id, title, artist, album)
                showEditMetaDialog = false
            },
            onDismiss = { showEditMetaDialog = false }
        )
    }
}

@Composable
private fun KuroMusicPlayerBody(
    track: MusicTrack,
    playerState: MusicPlayerUiState,
    playlistsCount: Int,
    showOverflowMenu: Boolean,
    onShowOverflowChange: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onDownloadStream: () -> Unit,
    onOpenAudioTools: () -> Unit,
    onOpenEditMetadata: () -> Unit
) {
    val durMs = playerState.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(0L)
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val liveFraction = if (durMs > 0L) (playerState.positionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownMs = if (scrubFraction != null) (scrubFraction!! * durMs).toLong() else playerState.positionMs

    val coverScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "coverScale"
    )

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Large centered square cover art (scales gently like Apple Music)
        Box(
            modifier = Modifier
                .weight(1f, fill = true)
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            MusicCoverThumbnail(
                coverPath = track.coverPath,
                thumbnailUrl = track.thumbnailUrl,
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    }
                    .shadow(
                        elevation = if (playerState.isPlaying) 28.dp else 10.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
            )
        }

        // Title + Artist + Favorite + More Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = track.title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (track.isExplicit) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White.copy(alpha = 0.25f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text("E", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(track.artist)
                        if (track.album.isNotBlank() && !track.album.equals("Sencillos", true) && !track.album.equals("YouTube Music", true)) {
                            append(" — ")
                            append(track.album)
                        }
                    },
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.74f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!track.isStreamOnly) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorita",
                        tint = if (track.isFavorite) KuroMusicAccentRed else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }

            Box {
                IconButton(
                    onClick = { onShowOverflowChange(true) },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Opciones",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { onShowOverflowChange(false) }
                ) {
                    if (track.isStreamOnly) {
                        DropdownMenuItem(
                            text = { Text("Descargar offline") },
                            leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            onClick = {
                                onShowOverflowChange(false)
                                onDownloadStream()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Añadir a playlist ($playlistsCount)") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
                            onClick = {
                                onShowOverflowChange(false)
                                onOpenAddToPlaylist()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Editar información") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = {
                                onShowOverflowChange(false)
                                onOpenEditMetadata()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Ecualizador y temporizador") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                        onClick = {
                            onShowOverflowChange(false)
                            onOpenAudioTools()
                        }
                    )
                }
            }
        }

        if (!playerState.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = playerState.errorMessage,
                color = KuroMusicAccentRed,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(10.dp))

        // Kuro Music ThinSlider + Elapsed / -Remaining timestamps
        Column(modifier = Modifier.fillMaxWidth()) {
            KuroMusicThinSlider(
                fraction = liveFraction,
                onSeekCommitted = { frac ->
                    if (durMs > 0L) onSeekTo((frac * durMs).toLong())
                },
                onScrubFraction = { scrubFraction = it },
                activeColor = Color.White,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMusicTime(shownMs),
                    fontFamily = KuroMonoFont,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.72f)
                )
                val remaining = (durMs - shownMs).coerceAtLeast(0L)
                Text(
                    text = if (durMs > 0L) "-${formatMusicTime(remaining)}" else "--:--",
                    fontFamily = KuroMonoFont,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Centered Transport Row (Kuro Music style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastRewind,
                    contentDescription = "Anterior",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onTogglePlayPause() },
                contentAlignment = Alignment.Center
            ) {
                if (playerState.isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playerState.isPlaying) "Pausar" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }

            IconButton(
                onClick = onNext,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Siguiente",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun KuroMusicLyricsPanel(
    track: MusicTrack,
    positionMs: Long,
    isPlaying: Boolean,
    lyrics: MusicLyricsEntry?,
    isLoading: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenSearchOnline: () -> Unit,
    onOpenManualEditor: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onCollapseToPlayer: () -> Unit
) {
    val listState = rememberLazyListState()
    val synced = lyrics?.syncedLines.orEmpty()
    val offsetMs = lyrics?.offsetMs ?: 0L
    val effectivePosMs = positionMs + offsetMs

    val activeIdx = remember(synced, effectivePosMs) {
        if (synced.isEmpty()) -1
        else synced.indexOfLast { it.timeMs <= effectivePosMs + 180L }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && synced.isNotEmpty()) {
            runCatching {
                listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact Top Dock matching Kuro Music's SyncedLyricsPanel header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicCoverThumbnail(
                coverPath = track.coverPath,
                thumbnailUrl = track.thumbnailUrl,
                cornerRadius = 8.dp,
                modifier = Modifier
                    .size(44.dp)
                    .clickable { onCollapseToPlayer() }
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(track.artist)
                        if (lyrics != null) {
                            append(" · ")
                            append(lyrics.sourceLabel)
                        }
                    },
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Reproducir / Pausar",
                    tint = Color.White
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Main Lyrics Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Buscando letra sincronizada…", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
                    }
                }
                synced.isNotEmpty() -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(synced) { idx, line ->
                            val isActive = idx == activeIdx
                            val scale by animateFloatAsState(
                                targetValue = if (isActive) 1.03f else 1f,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "lyricScale_$idx"
                            )
                            Text(
                                text = line.text,
                                fontSize = if (isActive) 24.sp else 21.sp,
                                lineHeight = if (isActive) 31.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) Color.White else Color.White.copy(alpha = 0.36f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSeekTo((line.timeMs - offsetMs).coerceAtLeast(0L))
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                lyrics != null && lyrics.plainLyrics.isNotBlank() -> {
                    Text(
                        text = lyrics.plainLyrics,
                        fontSize = 20.sp,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp)
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Sin letra guardada todavía",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = Color.White
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Busca automáticamente en LRCLIB / YouTube Music o escribe tu letra LRC manualmente.",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.68f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Bottom Lyrics Control Row (Search LRCLIB+YTM · Sync Offset ±ms · Edit Manual)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LyricsPillButton(
                label = "Buscar letra",
                icon = Icons.Rounded.Search,
                onClick = onOpenSearchOnline,
                modifier = Modifier.weight(1f)
            )
            LyricsPillButton(
                label = "Editar",
                icon = Icons.Rounded.Edit,
                onClick = onOpenManualEditor,
                modifier = Modifier.weight(1f)
            )
            if (synced.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "-250ms",
                        fontSize = 11.sp,
                        fontFamily = KuroMonoFont,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onAdjustOffset(-250L) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = if (offsetMs == 0L) "0ms" else "${if (offsetMs > 0) "+" else ""}${offsetMs}ms",
                        fontSize = 10.sp,
                        fontFamily = KuroMonoFont,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    Text(
                        text = "+250ms",
                        fontSize = 11.sp,
                        fontFamily = KuroMonoFont,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onAdjustOffset(250L) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.13f))
            .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun KuroMusicQueuePanel(
    playerState: MusicPlayerUiState,
    onTogglePlayPause: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onOpenAudioTools: () -> Unit
) {
    val track = playerState.currentTrack ?: return
    var showHistoryTab by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Mini header track pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicCoverThumbnail(
                coverPath = track.coverPath,
                thumbnailUrl = track.thumbnailUrl,
                cornerRadius = 8.dp,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Pausar / Reproducir",
                    tint = Color.White
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Kuro Music Shuffle / Repeat / AutoPlay pills row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QueueModePill(
                icon = Icons.Rounded.Shuffle,
                label = "Aleatorio",
                active = playerState.shuffleEnabled,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f)
            )
            QueueModePill(
                icon = if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = when (playerState.repeatMode) {
                    MusicRepeatMode.OFF -> "Repetir"
                    MusicRepeatMode.ALL -> "Lista"
                    MusicRepeatMode.ONE -> "1 pista"
                },
                active = playerState.repeatMode != MusicRepeatMode.OFF,
                onClick = onCycleRepeat,
                modifier = Modifier.weight(1f)
            )
            QueueModePill(
                icon = Icons.Rounded.AutoAwesome,
                label = "AutoPlay",
                active = playerState.autoPlayEnabled,
                onClick = onToggleAutoPlay,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable { onOpenAudioTools() }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Tune, "EQ y Timer", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(10.dp))

        // Segmented toggle between Next Up Queue vs Recent History
        KuroMusicPillSegmentedControl(
            options = listOf(
                "Continuar (${playerState.queue.size})",
                "Historial (${playerState.history.size})"
            ),
            selectedIndex = if (showHistoryTab) 1 else 0,
            onSelect = { showHistoryTab = it == 1 },
            colors = rememberKuroMusicColors(isDark = true),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        if (!showHistoryTab) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(playerState.queue) { idx, item ->
                    val isCurrent = idx == playerState.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onJumpQueueIndex(idx) }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicCoverThumbnail(
                            coverPath = item.coverPath,
                            thumbnailUrl = item.thumbnailUrl,
                            cornerRadius = 8.dp,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isCurrent) KuroMusicAccentRed else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (idx > 0) {
                            IconButton(
                                onClick = { onMoveQueueItem(idx, idx - 1) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                            }
                        }
                        if (idx < playerState.queue.lastIndex) {
                            IconButton(
                                onClick = { onMoveQueueItem(idx, idx + 1) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                            }
                        }
                        if (playerState.queue.size > 1) {
                            IconButton(
                                onClick = { onRemoveQueueIndex(idx) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Close, null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        } else {
            if (playerState.history.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Las pistas reproducidas recientemente aparecerán aquí.",
                        color = Color.White.copy(alpha = 0.60f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(playerState.history) { _, histTrack ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicCoverThumbnail(
                                coverPath = histTrack.coverPath,
                                thumbnailUrl = histTrack.thumbnailUrl,
                                cornerRadius = 8.dp,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = histTrack.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = histTrack.artist,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Rounded.History, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Color.White else Color.White.copy(alpha = 0.13f))
            .border(0.75.dp, Color.White.copy(alpha = if (active) 0.85f else 0.18f), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) KuroMusicAccentRed else Color.White,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Color.Black else Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun KuroMusicDockIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (selected) Modifier.background(Color.White.copy(alpha = 0.18f)) else Modifier
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Color.White else Color.White.copy(alpha = 0.70f),
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.70f),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun KuroMusicAudioSettingsDialog(
    equalizerPreset: KuroMusicEqualizerPreset,
    sleepTimerRemainingMin: Int,
    autoPlayEnabled: Boolean,
    isStreamTrack: Boolean,
    onSelectPreset: (KuroMusicEqualizerPreset) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onToggleAutoPlay: () -> Unit,
    onDownloadStream: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Equalizer, null, tint = KuroMusicAccentRed)
                Text("Audio y Temporizador", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ecualizador (5 bandas)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(KuroMusicEqualizerPreset.entries) { preset ->
                        val active = preset == equalizerPreset
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) KuroMusicAccentRed else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onSelectPreset(preset) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.labelEs,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp)

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Bedtime, null, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (sleepTimerRemainingMin > 0) {
                            "Temporizador activo (${sleepTimerRemainingMin} min restantes)"
                        } else {
                            "Temporizador de apagado"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                val timerChoices = listOf(null to "Apagado", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(timerChoices) { (mins, label) ->
                        val isSet = (mins == null && sleepTimerRemainingMin == 0) ||
                            (mins != null && sleepTimerRemainingMin in (mins - 14)..mins)
                        Box(
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSet) KuroMusicAccentRed else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onSetSleepTimer(mins) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSet) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.75.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AutoPlay Kuro Music Radio", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Añade pistas similares al finalizar la cola.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = autoPlayEnabled,
                        onCheckedChange = { onToggleAutoPlay() },
                        colors = SwitchDefaults.colors(checkedTrackColor = KuroMusicAccentRed)
                    )
                }

                if (isStreamTrack) {
                    OutlinedButton(
                        onClick = {
                            onDownloadStream()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar pista offline en Kuro")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Listo", color = KuroMusicAccentRed) }
        }
    )
}

@Composable
private fun AddToPlaylistModal(
    track: MusicTrack,
    playlists: List<MusicPlaylist>,
    onAddToExisting: (String) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Añadir a playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(track.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("Nueva playlist…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (newName.isNotBlank()) onCreateAndAdd(newName.trim()) },
                        enabled = newName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
                    ) {
                        Icon(Icons.Rounded.Add, null)
                    }
                }
                HorizontalDivider(thickness = 0.75.dp)
                if (playlists.isEmpty()) {
                    Text("Crea tu primera playlist arriba.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(playlists.size) { i ->
                            val pl = playlists[i]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAddToExisting(pl.id) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pl.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.trackIds.size} pistas", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar", color = KuroMusicAccentRed) }
        }
    )
}

@Composable
private fun LyricsOnlineSearchDialog(
    track: MusicTrack,
    results: List<MusicLyricsSearchCandidate>,
    isSearching: Boolean,
    error: String?,
    onSearch: (String) -> Unit,
    onSelectCandidate: (MusicLyricsSearchCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember(track.id) { mutableStateOf("${track.artist} ${track.title}".trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Buscar letra (LRCLIB + YT Music)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text("Canción / artista") },
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSearch(query) },
                        enabled = !isSearching,
                        colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
                    ) {
                        Icon(Icons.Rounded.Search, null)
                    }
                }
                if (isSearching) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = KuroMusicAccentRed, modifier = Modifier.size(28.dp))
                    }
                } else if (!error.isNullOrBlank()) {
                    Text(error, color = KuroMusicAccentRed, style = MaterialTheme.typography.bodySmall)
                } else if (results.isEmpty()) {
                    Text("No se encontraron coincidencias exactas. Ajusta la búsqueda arriba.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(results.size) { i ->
                            val c = results[i]
                            Surface(
                                tonalElevation = 2.dp,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectCandidate(c) }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = c.trackName,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${c.sourceTag} · ${if (c.isSynced) "SYNC LRC" else "PLANA"}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (c.isSynced) KuroMusicAccentRed else Color.Gray
                                        )
                                    }
                                    Text(
                                        text = buildString {
                                            append(c.artistName)
                                            if (c.albumName.isNotBlank()) append(" · ${c.albumName}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar", color = KuroMusicAccentRed) }
        }
    )
}

@Composable
private fun ManualLyricsEditorDialog(
    track: MusicTrack,
    initialText: String,
    hasExistingLyrics: Boolean,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(track.id, initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Editar letra — ${track.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Admite letra normal o formato LRC sincronizado ([mm:ss.xx] Línea).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("[00:12.40] Pega o escribe la letra aquí…") },
                    minLines = 7,
                    maxLines = 13,
                    modifier = Modifier.fillMaxWidth()
                )
                if (hasExistingLyrics) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = KuroMusicAccentRed)
                    ) {
                        Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Eliminar letra guardada")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun EditTrackMetaInSheetDialog(
    track: MusicTrack,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Editar metadatos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artista") }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Álbum") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, artist, album) },
                colors = ButtonDefaults.buttonColors(containerColor = KuroMusicAccentRed)
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/**
 * Shared Kuro Music artwork cover composable with 8dp/14dp corner radius and subtle rim border.
 */
@Composable
fun MusicCoverThumbnail(
    coverPath: String?,
    modifier: Modifier = Modifier,
    thumbnailUrl: String = "",
    cornerRadius: Dp = 8.dp
) {
    val kuro = LocalKuroColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val localFile = remember(coverPath) {
        coverPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
    }
    val model: Any? = localFile ?: thumbnailUrl.takeIf { it.startsWith("http", ignoreCase = true) }

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF23232A),
                        Color(0xFF141418)
                    )
                )
            )
            .border(0.5.dp, Color.White.copy(alpha = if (kuro.isDark) 0.10f else 0.08f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.50f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

fun formatMusicTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
