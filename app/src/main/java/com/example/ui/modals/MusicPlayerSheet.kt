package com.example.ui.modals

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.music.MusicLyricsEntry
import com.example.data.music.MusicLyricsSearchCandidate
import com.example.data.music.MusicPlayerUiState
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicRepeatMode
import com.example.data.music.MusicTrack
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.io.File
import java.util.Locale

@Composable
fun MusicMiniPlayerBar(
    playerState: MusicPlayerUiState,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val kuro = LocalKuroColors.current
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenFullPlayer)
            .testTag("music_mini_player")
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp)
            ) {
                MusicCoverThumbnail(
                    coverPath = track.coverPath,
                    size = 44.dp,
                    cornerRadius = 10.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { onToggleFavorite(track.id) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorita",
                        tint = if (track.isFavorite) kuro.accent else kuro.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(kuro.accent)
                        .testTag("music_mini_play_pause")
                ) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pausar" else "Reproducir",
                            tint = Color.White
                        )
                    }
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.SkipNext, "Siguiente", tint = kuro.textPrimary)
                }
                IconButton(
                    onClick = onStop,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Default.Close, "Detener música", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = kuro.accent,
                trackColor = kuro.bgElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }
    }
}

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
    onSaveLyricsManual: (trackId: String, text: String) -> Unit,
    onApplySearchedLyrics: (trackId: String, candidate: MusicLyricsSearchCandidate) -> Unit,
    onDeleteLyrics: (trackId: String) -> Unit,
    onSearchLyricsOnline: (title: String, artist: String, customQuery: String) -> Unit,
    onClearLyricsSearch: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val track = playerState.currentTrack
    if (track == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    var showLyricsPane by remember(track.id, initialShowLyrics) { mutableStateOf(initialShowLyrics) }
    var showQueueDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showLyricsEditDialog by remember { mutableStateOf(false) }
    var showLyricsSearchDialog by remember { mutableStateOf(false) }
    var showDeleteLyricsConfirm by remember { mutableStateOf(false) }
    var pendingOverwriteCandidate by remember { mutableStateOf<MusicLyricsSearchCandidate?>(null) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val durationMs = playerState.durationMs.coerceAtLeast(1L)
    val liveFraction = (playerState.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val sliderFraction = if (isScrubbing) scrubFraction else liveFraction
    val displayPosMs = if (isScrubbing) (scrubFraction * durationMs).toLong() else playerState.positionMs

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        kuro.accent.copy(alpha = 0.24f),
                        kuro.bgBase,
                        kuro.bgBase
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("music_full_player_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, "Minimizar reproductor", tint = kuro.textPrimary, modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showLyricsPane) "LETRA DE LA CANCIÓN" else "REPRODUCIENDO",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = track.album.ifBlank { "Biblioteca Kuro" },
                        style = MaterialTheme.typography.labelMedium,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showLyricsPane = !showLyricsPane },
                        modifier = Modifier.size(44.dp).testTag("music_toggle_lyrics_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lyrics,
                            contentDescription = "Letra",
                            tint = if (showLyricsPane) kuro.accent else kuro.textSecondary
                        )
                    }
                    IconButton(
                        onClick = { showQueueDialog = true },
                        modifier = Modifier.size(44.dp).testTag("music_open_queue_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Cola",
                            tint = kuro.textSecondary
                        )
                    }
                }
            }

            if (!showLyricsPane) {
                // Main Player Layout
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        MusicCoverThumbnail(
                            coverPath = track.coverPath,
                            size = null,
                            cornerRadius = 22.dp,
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .aspectRatio(1f)
                                .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Title + artist + quick icons
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = kuro.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { showPlaylistDialog = true },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Añadir a playlist", tint = kuro.textSecondary)
                            }
                            IconButton(
                                onClick = { onToggleFavorite(track.id) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorita",
                                    tint = if (track.isFavorite) kuro.accent else kuro.textSecondary
                                )
                            }
                        }

                        playerState.errorMessage?.let { err ->
                            Surface(
                                color = kuro.danger.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.danger,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        // Seek slider + time labels
                        Column {
                            Slider(
                                value = sliderFraction,
                                onValueChange = {
                                    isScrubbing = true
                                    scrubFraction = it
                                },
                                onValueChangeFinished = {
                                    onSeekTo((scrubFraction * durationMs).toLong())
                                    isScrubbing = false
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = kuro.accent,
                                    inactiveTrackColor = kuro.bgElevated
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = formatMusicTime(displayPosMs),
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                                Text(
                                    text = formatMusicTime(playerState.durationMs),
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted
                                )
                            }
                        }

                        // Playback transport controls
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Shuffle,
                                    contentDescription = "Aleatorio",
                                    tint = if (playerState.shuffleEnabled) kuro.accent else kuro.textMuted
                                )
                            }
                            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.Default.SkipPrevious, "Anterior", tint = kuro.textPrimary, modifier = Modifier.size(34.dp))
                            }
                            Surface(
                                color = kuro.accent,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onTogglePlayPause)
                                    .testTag("music_full_play_pause")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (playerState.isBuffering) {
                                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                                    } else {
                                        Icon(
                                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (playerState.isPlaying) "Pausar" else "Reproducir",
                                            tint = Color.White,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.Default.SkipNext, "Siguiente", tint = kuro.textPrimary, modifier = Modifier.size(34.dp))
                            }
                            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                    contentDescription = "Repetir",
                                    tint = if (playerState.repeatMode != MusicRepeatMode.OFF) kuro.accent else kuro.textMuted
                                )
                            }
                        }

                        // Compact Lyrics preview card at bottom
                        Surface(
                            color = kuro.bgCard.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showLyricsPane = true }
                                .testTag("music_lyrics_preview_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(Icons.Default.Lyrics, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            currentLyrics?.hasSyncedLyrics == true -> "Letra sincronizada"
                                            currentLyrics?.hasAnyLyrics == true -> "Letra guardada"
                                            else -> "Letra de la canción"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    val previewLine = currentLyrics?.let { entry ->
                                        if (entry.hasSyncedLyrics) {
                                            findActiveSyncedLineIndex(entry.syncedLines, playerState.positionMs)
                                                .let { idx -> entry.syncedLines.getOrNull(idx)?.text }
                                                ?: entry.syncedLines.firstOrNull()?.text
                                        } else {
                                            entry.plainLyrics.lineSequence().firstOrNull { it.isNotBlank() }
                                        }
                                    }
                                    Text(
                                        text = previewLine ?: "Añadir manualmente o buscar en línea",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Abrir",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                            }
                        }
                    }
                }
            } else {
                // Full Lyrics Pane (synchronized LRC + plain + management)
                MusicLyricsFullPane(
                    track = track,
                    lyrics = currentLyrics,
                    isLoading = isLoadingLyrics,
                    positionMs = playerState.positionMs,
                    isPlaying = playerState.isPlaying,
                    onSeekTo = onSeekTo,
                    onTogglePlayPause = onTogglePlayPause,
                    onOpenEditDialog = { showLyricsEditDialog = true },
                    onOpenSearchDialog = {
                        onClearLyricsSearch()
                        onSearchLyricsOnline(track.title, track.artist, "")
                        showLyricsSearchDialog = true
                    },
                    onRequestDelete = { showDeleteLyricsConfirm = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }
        }
    }

    // Queue Sheet Dialog
    if (showQueueDialog) {
        AlertDialog(
            onDismissRequest = { showQueueDialog = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    text = "Cola de reproducción (${playerState.queue.size})",
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            },
            text = {
                if (playerState.queue.isEmpty()) {
                    Text("No hay canciones en la cola.", color = kuro.textSecondary)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                    ) {
                        itemsIndexed(playerState.queue, key = { i, item -> "${i}_${item.id}" }) { idx, item ->
                            val isCurrent = idx == playerState.currentIndex
                            Surface(
                                color = if (isCurrent) kuro.accentSubtle.copy(alpha = 0.45f) else kuro.bgElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isCurrent) kuro.accent else kuro.border,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onJumpQueueIndex(idx) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    MusicCoverThumbnail(item.coverPath, size = 38.dp, cornerRadius = 8.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isCurrent) kuro.accent else kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.artist,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (idx > 0) {
                                        IconButton(onClick = { onMoveQueueItem(idx, idx - 1) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.ArrowUpward, "Subir", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    if (idx < playerState.queue.lastIndex) {
                                        IconButton(onClick = { onMoveQueueItem(idx, idx + 1) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.ArrowDownward, "Bajar", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    IconButton(onClick = { onRemoveQueueIndex(idx) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Close, "Quitar", tint = kuro.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQueueDialog = false }) {
                    Text("Cerrar", color = kuro.accent)
                }
            }
        )
    }

    // Add to Playlist Dialog
    if (showPlaylistDialog) {
        var newPlName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPlaylistDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Añadir a playlist", fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newPlName,
                            onValueChange = { newPlName = it },
                            label = { Text("Nueva playlist") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = newPlName.isNotBlank(),
                            onClick = {
                                onCreatePlaylistWithTrack(newPlName.trim(), track.id)
                                showPlaylistDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                        ) {
                            Icon(Icons.Default.Add, null)
                        }
                    }
                    if (playlists.isNotEmpty()) {
                        HorizontalDivider(color = kuro.border)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            playlists.forEach { pl ->
                                val alreadyIn = track.id in pl.trackIds
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onAddTrackToPlaylist(pl.id, track.id)
                                            showPlaylistDialog = false
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Text(pl.name, color = kuro.textPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (alreadyIn) "Añadida" else "${pl.trackIds.size} pistas",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (alreadyIn) kuro.accent else kuro.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPlaylistDialog = false }) { Text("Cerrar", color = kuro.textSecondary) }
            }
        )
    }

    // Manual Add/Edit Lyrics Dialog
    if (showLyricsEditDialog) {
        var lyricsDraft by remember(track.id, currentLyrics) {
            mutableStateOf(
                currentLyrics?.rawLrc?.takeIf { it.isNotBlank() }
                    ?: currentLyrics?.plainLyrics
                    ?: ""
            )
        }
        AlertDialog(
            onDismissRequest = { showLyricsEditDialog = false },
            containerColor = kuro.bgCard,
            title = {
                Text(
                    text = if (currentLyrics?.hasAnyLyrics == true) "Editar letra" else "Añadir letra",
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pega texto normal o formato LRC con marcas de tiempo (ej. [00:15.20] Verso) para sincronización.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                    OutlinedTextField(
                        value = lyricsDraft,
                        onValueChange = { lyricsDraft = it },
                        placeholder = { Text("Escribe o pega la letra aquí...") },
                        minLines = 8,
                        maxLines = 14,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = lyricsDraft.isNotBlank(),
                    onClick = {
                        onSaveLyricsManual(track.id, lyricsDraft)
                        showLyricsEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLyricsEditDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    // Online Lyrics Search Dialog ("Buscar letra")
    if (showLyricsSearchDialog) {
        var queryField by remember(track.id) {
            val cleanArtist = if (track.artist.equals("Artista desconocido", true)) "" else track.artist
            mutableStateOf(listOf(track.title, cleanArtist).filter { it.isNotBlank() }.joinToString(" "))
        }
        AlertDialog(
            onDismissRequest = { showLyricsSearchDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Buscar letra en línea", fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = queryField,
                            onValueChange = { queryField = it },
                            label = { Text("Canción y artista") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            enabled = queryField.isNotBlank() && !isSearchingLyrics,
                            onClick = { onSearchLyricsOnline(track.title, track.artist, queryField) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.accent)
                        ) {
                            Icon(Icons.Default.Search, "Buscar", tint = Color.White)
                        }
                    }

                    if (isSearchingLyrics) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = kuro.accent, modifier = Modifier.size(18.dp))
                            Text("Buscando coincidencias…", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        }
                    } else if (!lyricsSearchError.isNullOrBlank()) {
                        Text(lyricsSearchError, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                    } else if (lyricsSearchResults.isEmpty()) {
                        Text(
                            "No se encontraron resultados. Prueba acortando el título o quitando etiquetas extra.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp)
                        ) {
                            itemsIndexed(lyricsSearchResults, key = { i, c -> "${c.id}_$i" }) { _, cand ->
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (currentLyrics?.isManualEdited == true || currentLyrics?.hasAnyLyrics == true) {
                                                pendingOverwriteCandidate = cand
                                            } else {
                                                onApplySearchedLyrics(track.id, cand)
                                                showLyricsSearchDialog = false
                                            }
                                        }
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = cand.trackName,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                color = if (cand.isSynced) kuro.accentSubtle else kuro.bgCard,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = if (cand.isSynced) "Sincronizada" else "Texto",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (cand.isSynced) kuro.accent else kuro.textMuted,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = buildString {
                                                append(cand.artistName)
                                                if (cand.albumName.isNotBlank()) append(" · ${cand.albumName}")
                                                if (cand.durationSec > 0) {
                                                    append(" (${formatMusicTime(cand.durationSec * 1000L)})")
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val snippet = (cand.plainLyrics.ifBlank { cand.syncedLyrics })
                                            .lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" / ")
                                        if (snippet.isNotBlank()) {
                                            Text(
                                                text = snippet,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLyricsSearchDialog = false }) { Text("Cerrar", color = kuro.textSecondary) }
            }
        )
    }

    // Overwrite protection dialog when track already has saved/manual lyrics
    pendingOverwriteCandidate?.let { cand ->
        AlertDialog(
            onDismissRequest = { pendingOverwriteCandidate = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Reemplazar letra guardada?", color = kuro.textPrimary) },
            text = {
                Text(
                    text = if (currentLyrics?.isManualEdited == true) {
                        "Esta canción ya tiene una letra editada manualmente. ¿Quieres sobrescribirla con el resultado de \"${cand.trackName}\"?"
                    } else {
                        "Esta canción ya tiene una letra guardada offline. ¿Quieres reemplazarla con este resultado?"
                    },
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplySearchedLyrics(track.id, cand)
                        pendingOverwriteCandidate = null
                        showLyricsSearchDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Reemplazar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwriteCandidate = null }) {
                    Text("Mantener actual", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showDeleteLyricsConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteLyricsConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar letra", color = kuro.textPrimary) },
            text = { Text("Se borrará la letra guardada offline de \"${track.title}\".", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteLyrics(track.id)
                        showDeleteLyricsConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteLyricsConfirm = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun MusicLyricsFullPane(
    track: MusicTrack,
    lyrics: MusicLyricsEntry?,
    isLoading: Boolean,
    positionMs: Long,
    isPlaying: Boolean,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenEditDialog: () -> Unit,
    onOpenSearchDialog: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        // Track mini summary + lyrics actions bar
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MusicCoverThumbnail(track.coverPath, size = 40.dp, cornerRadius = 8.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(track.artist)
                                if (lyrics != null && lyrics.hasAnyLyrics) {
                                    append(" · ")
                                    append(lyrics.sourceLabel)
                                    if (lyrics.isManualEdited) append(" (Editada)")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = kuro.accent
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onOpenSearchDialog,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("lyrics_search_online_btn")
                    ) {
                        Icon(Icons.Default.Search, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Buscar letra", maxLines = 1, color = kuro.textPrimary)
                    }
                    OutlinedButton(
                        onClick = onOpenEditDialog,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("lyrics_edit_manual_btn")
                    ) {
                        Icon(Icons.Default.Edit, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (lyrics?.hasAnyLyrics == true) "Editar" else "Añadir", maxLines = 1, color = kuro.textPrimary)
                    }
                    AnimatedVisibility(visible = lyrics?.hasAnyLyrics == true) {
                        IconButton(
                            onClick = onRequestDelete,
                            modifier = Modifier
                                .size(44.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                        ) {
                            Icon(Icons.Default.Delete, "Eliminar letra", tint = kuro.danger, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Body
        Surface(
            color = kuro.bgCard.copy(alpha = 0.72f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
        ) {
            when {
                isLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = kuro.accent)
                    }
                }
                lyrics != null && lyrics.hasSyncedLyrics -> {
                    val activeIdx = findActiveSyncedLineIndex(lyrics.syncedLines, positionMs)
                    val listState = rememberLazyListState()
                    LaunchedEffect(activeIdx) {
                        if (activeIdx >= 0 && !listState.isScrollInProgress) {
                            val target = (activeIdx - 2).coerceAtLeast(0)
                            listState.animateScrollToItem(target)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(lyrics.syncedLines, key = { i, l -> "${i}_${l.timeMs}" }) { idx, line ->
                            val isActive = idx == activeIdx
                            Text(
                                text = line.text,
                                style = if (isActive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                                color = if (isActive) Color.White else kuro.textMuted.copy(alpha = 0.68f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSeekTo(line.timeMs) }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }
                lyrics != null && lyrics.plainLyrics.isNotBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    ) {
                        Text(
                            text = lyrics.plainLyrics,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                            color = kuro.textPrimary
                        )
                    }
                }
                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Icon(Icons.Default.Lyrics, null, tint = kuro.accent.copy(alpha = 0.7f), modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Aún no hay letra guardada",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Puedes escribir o pegar la letra manualmente, o buscarla en línea y guardarla offline para esta canción.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MusicCoverThumbnail(
    coverPath: String?,
    size: androidx.compose.ui.unit.Dp?,
    cornerRadius: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val baseMod = if (size != null) modifier.size(size) else modifier
    val file = remember(coverPath) {
        coverPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = baseMod
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        kuro.accent.copy(alpha = 0.35f),
                        kuro.bgElevated
                    )
                )
            )
    ) {
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = kuro.accent,
                modifier = Modifier.size(if (size != null) size * 0.45f else 54.dp)
            )
        }
    }
}

private fun findActiveSyncedLineIndex(lines: List<com.example.data.music.SyncedLyricLine>, posMs: Long): Int {
    if (lines.isEmpty()) return -1
    var active = -1
    for (i in lines.indices) {
        if (lines[i].timeMs <= posMs + 120L) active = i else break
    }
    return active
}

fun formatMusicTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
