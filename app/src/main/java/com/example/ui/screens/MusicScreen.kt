package com.example.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.music.MusicAlbumSummary
import com.example.data.music.MusicArtistSummary
import com.example.data.music.MusicDownloadStatus
import com.example.data.music.MusicDownloadTask
import com.example.data.music.MusicPlayerUiState
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicSearchResult
import com.example.data.music.MusicSearchResultType
import com.example.data.music.MusicTrack
import com.example.data.web.HighSpeedDownloadEngine
import com.example.ui.modals.MusicCoverThumbnail
import com.example.ui.modals.formatMusicTime
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale

private enum class MusicSubTab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Default.Home),
    SONGS("Canciones", Icons.Default.LibraryMusic),
    ARTISTS("Artistas", Icons.Default.Person),
    ALBUMS("Álbumes", Icons.Default.Album),
    PLAYLISTS("Playlists", Icons.Default.PlaylistPlay)
}

@Composable
fun MusicScreen(
    tracks: List<MusicTrack>,
    playlists: List<MusicPlaylist>,
    artists: List<MusicArtistSummary>,
    albums: List<MusicAlbumSummary>,
    lyricsTrackIds: Set<String>,
    playerState: MusicPlayerUiState,
    downloadQueue: List<MusicDownloadTask>,
    searchQuery: String,
    searchResults: List<MusicSearchResult>,
    isSearching: Boolean,
    searchError: String?,
    totalMusicBytes: Long,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String, MusicSearchResultType?) -> Unit,
    onClearSearch: () -> Unit,
    onDownloadSearchResult: (MusicSearchResult, targetPlaylistId: String?) -> Unit,
    onExpandAndDownloadCollection: (MusicSearchResult, createPlaylist: Boolean) -> Unit,
    onCancelDownloadTask: (String) -> Unit,
    onRetryDownloadTask: (String) -> Unit,
    onClearFinishedDownloads: () -> Unit,
    onPlayTracks: (List<MusicTrack>, startIndex: Int, shuffle: Boolean) -> Unit,
    onAddNextInQueue: (MusicTrack) -> Unit,
    onAddToQueueEnd: (MusicTrack) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onUpdateTrackMeta: (String, String, String, String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onOpenLyricsForTrack: (MusicTrack) -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

    var subTab by remember { mutableStateOf(MusicSubTab.HOME) }
    var searchFilter by remember { mutableStateOf<MusicSearchResultType?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedAlbum by remember { mutableStateOf<MusicAlbumSummary?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var showQueueCardExpanded by remember { mutableStateOf(true) }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renamePlaylistTarget by remember { mutableStateOf<MusicPlaylist?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var editTrackMetaTarget by remember { mutableStateOf<MusicTrack?>(null) }
    var deleteTrackTarget by remember { mutableStateOf<MusicTrack?>(null) }

    val selectedPlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    val inDrillDown = selectedArtist != null || selectedAlbum != null || selectedPlaylist != null
    BackHandler(enabled = inDrillDown || searchResults.isNotEmpty()) {
        when {
            selectedArtist != null -> selectedArtist = null
            selectedAlbum != null -> selectedAlbum = null
            selectedPlaylist != null -> selectedPlaylistId = null
            searchResults.isNotEmpty() -> onClearSearch()
        }
    }

    val activeDownloadCount = remember(downloadQueue) {
        downloadQueue.count { it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(kuro.bgBase)
            .testTag("music_screen_root")
    ) {
        // Search & URL input bar
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(kuro.bgInput)
                    .border(1.dp, if (searchQuery.isNotBlank()) kuro.accent else kuro.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp)
            ) {
                Icon(Icons.Default.Search, null, tint = if (searchQuery.isNotBlank()) kuro.accent else kuro.textMuted, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Buscar música o pegar enlace YouTube / YTM...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = kuro.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                        cursorBrush = SolidColor(kuro.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (searchQuery.isNotBlank()) onSubmitSearch(searchQuery, searchFilter)
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_search_input")
                    )
                }
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = onClearSearch, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, "Limpiar", tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                    }
                }
                Button(
                    enabled = searchQuery.isNotBlank() && !isSearching,
                    onClick = { onSubmitSearch(searchQuery, searchFilter) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp).testTag("music_search_submit_btn")
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.size(15.dp))
                    } else {
                        Text("Buscar", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Online search filter pills when searching or results active
            AnimatedVisibility(visible = searchQuery.isNotBlank() || searchResults.isNotEmpty() || isSearching) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val filters = listOf(
                        null to "Todo",
                        MusicSearchResultType.TRACK to "Canciones",
                        MusicSearchResultType.ALBUM to "Álbumes",
                        MusicSearchResultType.PLAYLIST to "Playlists"
                    )
                    items(filters) { (type, lbl) ->
                        FilterChip(
                            selected = searchFilter == type,
                            onClick = {
                                searchFilter = type
                                if (searchQuery.isNotBlank()) onSubmitSearch(searchQuery, type)
                            },
                            label = { Text(lbl) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            )
                        )
                    }
                }
            }
        }

        // Live Multi-Download Queue Strip
        if (downloadQueue.isNotEmpty()) {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showQueueCardExpanded = !showQueueCardExpanded }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (activeDownloadCount > 0) {
                                    "Cola de descargas ($activeDownloadCount activas)"
                                } else {
                                    "Descargas (${downloadQueue.size})"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (downloadQueue.any { it.status != MusicDownloadStatus.QUEUED && it.status != MusicDownloadStatus.DOWNLOADING }) {
                                TextButton(onClick = onClearFinishedDownloads, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("Limpiar", style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                                }
                            }
                            Text(
                                text = if (showQueueCardExpanded) "Ocultar" else "Ver",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                    }

                    AnimatedVisibility(visible = showQueueCardExpanded) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            downloadQueue.forEach { task ->
                                Surface(
                                    color = kuro.bgElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(8.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = task.title,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = buildString {
                                                        append(task.artist)
                                                        append(" · ")
                                                        append(task.errorMessage ?: task.statusMessage)
                                                        if (task.speedBytesPerSec > 0L) {
                                                            append(" · ${HighSpeedDownloadEngine.formatSpeedLabel(task.speedBytesPerSec)}")
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (task.status == MusicDownloadStatus.FAILED) kuro.danger else kuro.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            when (task.status) {
                                                MusicDownloadStatus.QUEUED, MusicDownloadStatus.DOWNLOADING -> {
                                                    IconButton(onClick = { onCancelDownloadTask(task.id) }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Default.Close, "Cancelar", tint = kuro.danger, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                                MusicDownloadStatus.FAILED, MusicDownloadStatus.CANCELLED -> {
                                                    IconButton(onClick = { onRetryDownloadTask(task.id) }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Default.Refresh, "Reintentar", tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                                MusicDownloadStatus.COMPLETED -> {
                                                    Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                        if (task.status == MusicDownloadStatus.DOWNLOADING) {
                                            val pct = task.progressPercent
                                            if (pct != null) {
                                                LinearProgressIndicator(
                                                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                                                    color = kuro.accent,
                                                    trackColor = kuro.bgCard,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            } else {
                                                LinearProgressIndicator(
                                                    color = kuro.accent,
                                                    trackColor = kuro.bgCard,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // If active search results or search error -> show Search Results view
        if (searchResults.isNotEmpty() || searchError != null || isSearching) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Text(
                        text = if (isSearching) "Buscando en YouTube Music…" else "Resultados (${searchResults.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    TextButton(onClick = onClearSearch) {
                        Text("Volver a biblioteca", color = kuro.accent)
                    }
                }
                if (searchError != null) {
                    Surface(
                        color = kuro.danger.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    ) {
                        Text(searchError, color = kuro.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(searchResults, key = { "${it.type}_${it.id}" }) { res ->
                        val localMatch = remember(tracks, res) {
                            if (res.type == MusicSearchResultType.TRACK) {
                                tracks.firstOrNull { it.sourceVideoId == res.id || it.sourceUrl == res.sourceUrl }
                            } else null
                        }
                        val queuedItem = remember(downloadQueue, res) {
                            downloadQueue.firstOrNull {
                                it.videoId == res.id &&
                                    (it.status == MusicDownloadStatus.QUEUED || it.status == MusicDownloadStatus.DOWNLOADING)
                            }
                        }

                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                ) {
                                    if (res.thumbnailUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = res.thumbnailUrl,
                                            contentDescription = res.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.MusicNote, null, tint = kuro.accent)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = res.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(res.artist)
                                            if (res.album.isNotBlank()) append(" · ${res.album}")
                                            if (res.durationText.isNotBlank()) append(" · ${res.durationText}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val badge = when (res.type) {
                                        MusicSearchResultType.TRACK -> "Canción"
                                        MusicSearchResultType.ALBUM -> "Álbum"
                                        MusicSearchResultType.PLAYLIST -> "Playlist"
                                    }
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                }

                                if (res.type == MusicSearchResultType.TRACK) {
                                    when {
                                        localMatch != null -> {
                                            IconButton(
                                                onClick = { onPlayTracks(listOf(localMatch), 0, false) },
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(kuro.accentSubtle)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, "Reproducir offline", tint = kuro.accent)
                                            }
                                        }
                                        queuedItem != null -> {
                                            CircularProgressIndicator(strokeWidth = 2.dp, color = kuro.accent, modifier = Modifier.size(22.dp))
                                        }
                                        else -> {
                                            IconButton(
                                                onClick = { onDownloadSearchResult(res, selectedPlaylistId) },
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(kuro.accent)
                                            ) {
                                                Icon(Icons.Default.Download, "Descargar canción", tint = Color.White)
                                            }
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = { onExpandAndDownloadCollection(res, res.type == MusicSearchResultType.PLAYLIST) },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Descargar", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Sub-Navigation Pills (Inicio, Canciones, Artistas, Álbumes, Playlists)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MusicSubTab.entries) { tab ->
                    FilterChip(
                        selected = subTab == tab && !inDrillDown,
                        onClick = {
                            selectedArtist = null
                            selectedAlbum = null
                            selectedPlaylistId = null
                            subTab = tab
                        },
                        leadingIcon = { Icon(tab.icon, null, modifier = Modifier.size(16.dp)) },
                        label = { Text(tab.label, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = kuro.accentSubtle,
                            selectedLabelColor = kuro.accent
                        ),
                        modifier = Modifier.testTag("music_subtab_${tab.name.lowercase(Locale.ROOT)}")
                    )
                }
            }

            // Drill-down views OR sub-tabs
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    selectedArtist != null -> {
                        val artistTracks = remember(tracks, selectedArtist) {
                            tracks.filter { it.artist.equals(selectedArtist, ignoreCase = true) }
                        }
                        MusicDrillDownTracksView(
                            title = selectedArtist!!,
                            subtitle = "${artistTracks.size} canción(es) offline",
                            coverPath = artistTracks.firstOrNull { !it.coverPath.isNullOrBlank() }?.coverPath,
                            tracks = artistTracks,
                            lyricsTrackIds = lyricsTrackIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onBack = { selectedArtist = null },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onTrackMenuAction = { track, action ->
                                when (action) {
                                    TrackMenuAction.PLAY_NEXT -> onAddNextInQueue(track)
                                    TrackMenuAction.ADD_QUEUE -> onAddToQueueEnd(track)
                                    TrackMenuAction.ADD_PLAYLIST -> addToPlaylistTrack = track
                                    TrackMenuAction.LYRICS -> onOpenLyricsForTrack(track)
                                    TrackMenuAction.EDIT_META -> editTrackMetaTarget = track
                                    TrackMenuAction.DELETE -> deleteTrackTarget = track
                                }
                            }
                        )
                    }
                    selectedAlbum != null -> {
                        val alb = selectedAlbum!!
                        val albumTracks = remember(tracks, alb) {
                            tracks.filter {
                                it.album.trim().ifBlank { "Sencillos" }.equals(alb.title, true) &&
                                    it.artist.trim().ifBlank { "Artista desconocido" }.equals(alb.artist, true)
                            }
                        }
                        MusicDrillDownTracksView(
                            title = alb.title,
                            subtitle = "${alb.artist} · ${albumTracks.size} pista(s)",
                            coverPath = alb.coverPath,
                            tracks = albumTracks,
                            lyricsTrackIds = lyricsTrackIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onBack = { selectedAlbum = null },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onTrackMenuAction = { track, action ->
                                when (action) {
                                    TrackMenuAction.PLAY_NEXT -> onAddNextInQueue(track)
                                    TrackMenuAction.ADD_QUEUE -> onAddToQueueEnd(track)
                                    TrackMenuAction.ADD_PLAYLIST -> addToPlaylistTrack = track
                                    TrackMenuAction.LYRICS -> onOpenLyricsForTrack(track)
                                    TrackMenuAction.EDIT_META -> editTrackMetaTarget = track
                                    TrackMenuAction.DELETE -> deleteTrackTarget = track
                                }
                            }
                        )
                    }
                    selectedPlaylist != null -> {
                        val plTracks = remember(tracks, selectedPlaylist) {
                            val byId = tracks.associateBy { it.id }
                            selectedPlaylist.trackIds.mapNotNull { byId[it] }
                        }
                        MusicDrillDownTracksView(
                            title = selectedPlaylist.name,
                            subtitle = "${plTracks.size} canción(es) en playlist",
                            coverPath = plTracks.firstOrNull { !it.coverPath.isNullOrBlank() }?.coverPath,
                            tracks = plTracks,
                            lyricsTrackIds = lyricsTrackIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onBack = { selectedPlaylistId = null },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            extraActionLabel = "Quitar de playlist",
                            onRemoveFromPlaylist = { tr -> onRemoveTrackFromPlaylist(selectedPlaylist.id, tr.id) },
                            onTrackMenuAction = { track, action ->
                                when (action) {
                                    TrackMenuAction.PLAY_NEXT -> onAddNextInQueue(track)
                                    TrackMenuAction.ADD_QUEUE -> onAddToQueueEnd(track)
                                    TrackMenuAction.ADD_PLAYLIST -> addToPlaylistTrack = track
                                    TrackMenuAction.LYRICS -> onOpenLyricsForTrack(track)
                                    TrackMenuAction.EDIT_META -> editTrackMetaTarget = track
                                    TrackMenuAction.DELETE -> deleteTrackTarget = track
                                }
                            }
                        )
                    }
                    subTab == MusicSubTab.HOME -> {
                        MusicHomeView(
                            tracks = tracks,
                            playlists = playlists,
                            totalMusicBytes = totalMusicBytes,
                            lyricsTrackIds = lyricsTrackIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onOpenPlaylist = { selectedPlaylistId = it.id },
                            onCreatePlaylist = { showCreatePlaylistDialog = true },
                            onTrackMenuAction = { track, action ->
                                when (action) {
                                    TrackMenuAction.PLAY_NEXT -> onAddNextInQueue(track)
                                    TrackMenuAction.ADD_QUEUE -> onAddToQueueEnd(track)
                                    TrackMenuAction.ADD_PLAYLIST -> addToPlaylistTrack = track
                                    TrackMenuAction.LYRICS -> onOpenLyricsForTrack(track)
                                    TrackMenuAction.EDIT_META -> editTrackMetaTarget = track
                                    TrackMenuAction.DELETE -> deleteTrackTarget = track
                                }
                            }
                        )
                    }
                    subTab == MusicSubTab.SONGS -> {
                        MusicSongsListView(
                            tracks = tracks,
                            lyricsTrackIds = lyricsTrackIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onTrackMenuAction = { track, action ->
                                when (action) {
                                    TrackMenuAction.PLAY_NEXT -> onAddNextInQueue(track)
                                    TrackMenuAction.ADD_QUEUE -> onAddToQueueEnd(track)
                                    TrackMenuAction.ADD_PLAYLIST -> addToPlaylistTrack = track
                                    TrackMenuAction.LYRICS -> onOpenLyricsForTrack(track)
                                    TrackMenuAction.EDIT_META -> editTrackMetaTarget = track
                                    TrackMenuAction.DELETE -> deleteTrackTarget = track
                                }
                            }
                        )
                    }
                    subTab == MusicSubTab.ARTISTS -> {
                        MusicArtistsView(
                            artists = artists,
                            onSelectArtist = { selectedArtist = it.name }
                        )
                    }
                    subTab == MusicSubTab.ALBUMS -> {
                        MusicAlbumsView(
                            albums = albums,
                            onSelectAlbum = { selectedAlbum = it }
                        )
                    }
                    subTab == MusicSubTab.PLAYLISTS -> {
                        MusicPlaylistsView(
                            playlists = playlists,
                            tracks = tracks,
                            onCreatePlaylist = { showCreatePlaylistDialog = true },
                            onOpenPlaylist = { selectedPlaylistId = it.id },
                            onRenamePlaylist = { renamePlaylistTarget = it },
                            onDeletePlaylist = onDeletePlaylist,
                            onPlayPlaylist = { pl ->
                                val byId = tracks.associateBy { it.id }
                                val list = pl.trackIds.mapNotNull { byId[it] }
                                if (list.isNotEmpty()) onPlayTracks(list, 0, false)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Nueva playlist", fontWeight = FontWeight.Bold, color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción (opcional)") })
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreatePlaylist(name.trim(), desc.trim())
                        showCreatePlaylistDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Crear") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    renamePlaylistTarget?.let { pl ->
        var newName by remember(pl.id) { mutableStateOf(pl.name) }
        AlertDialog(
            onDismissRequest = { renamePlaylistTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Renombrar playlist", color = kuro.textPrimary) },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = {
                Button(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onRenamePlaylist(pl.id, newName.trim())
                        renamePlaylistTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { renamePlaylistTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    addToPlaylistTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { addToPlaylistTrack = null },
            containerColor = kuro.bgCard,
            title = { Text("Añadir \"${tr.title}\" a playlist", color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                if (playlists.isEmpty()) {
                    Text("Crea una playlist primero desde la pestaña Playlists.", color = kuro.textSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        playlists.forEach { pl ->
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onAddTrackToPlaylist(pl.id, tr.id)
                                        addToPlaylistTrack = null
                                    }
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(pl.name, color = kuro.textPrimary, fontWeight = FontWeight.SemiBold)
                                    Text("${pl.trackIds.size} pistas", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToPlaylistTrack = null }) { Text("Cerrar", color = kuro.textSecondary) }
            }
        )
    }

    editTrackMetaTarget?.let { tr ->
        var tTitle by remember(tr.id) { mutableStateOf(tr.title) }
        var tArtist by remember(tr.id) { mutableStateOf(tr.artist) }
        var tAlbum by remember(tr.id) { mutableStateOf(tr.album) }
        AlertDialog(
            onDismissRequest = { editTrackMetaTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Editar información", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tTitle, onValueChange = { tTitle = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = tArtist, onValueChange = { tArtist = it }, label = { Text("Artista") }, singleLine = true)
                    OutlinedTextField(value = tAlbum, onValueChange = { tAlbum = it }, label = { Text("Álbum") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = tTitle.isNotBlank(),
                    onClick = {
                        onUpdateTrackMeta(tr.id, tTitle, tArtist, tAlbum)
                        editTrackMetaTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editTrackMetaTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    deleteTrackTarget?.let { tr ->
        AlertDialog(
            onDismissRequest = { deleteTrackTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar canción", color = kuro.textPrimary) },
            text = { Text("Se eliminará \"${tr.title}\" y su archivo offline del dispositivo.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTrack(tr.id)
                        deleteTrackTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTrackTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }
}

private enum class TrackMenuAction {
    PLAY_NEXT,
    ADD_QUEUE,
    ADD_PLAYLIST,
    LYRICS,
    EDIT_META,
    DELETE
}

@Composable
private fun MusicHomeView(
    tracks: List<MusicTrack>,
    playlists: List<MusicPlaylist>,
    totalMusicBytes: Long,
    lyricsTrackIds: Set<String>,
    activeTrackId: String?,
    onPlayTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onTrackMenuAction: (MusicTrack, TrackMenuAction) -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val favorites = remember(tracks) { tracks.filter { it.isFavorite } }
    val recentPlayed = remember(tracks) { tracks.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }.take(8) }
    val recentAdded = remember(tracks) { tracks.sortedByDescending { it.addedAt }.take(10) }

    if (tracks.isEmpty()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(kuro.accentSubtle)
            ) {
                Icon(Icons.Default.MusicNote, null, tint = kuro.accent, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Tu biblioteca de Música offline",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Busca canciones, artistas, álbumes o pega un enlace de YouTube / YouTube Music arriba para descargarlos con carátula y letras.",
                style = MaterialTheme.typography.bodySmall,
                color = kuro.textSecondary
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Hero play/shuffle banner
        item {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(kuro.accent.copy(alpha = 0.25f), kuro.bgCard)
                        ),
                        RoundedCornerShape(18.dp)
                    )
                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${tracks.size} canciones offline",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "${Formatter.formatShortFileSize(context, totalMusicBytes)} · ${favorites.size} favoritas",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onPlayTracks(tracks, 0, true) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Shuffle, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Aleatorio", color = kuro.textPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                        IconButton(
                            onClick = { onPlayTracks(tracks, 0, false) },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(kuro.accent)
                        ) {
                            Icon(Icons.Default.PlayArrow, "Reproducir todo", tint = Color.White)
                        }
                    }
                }
            }
        }

        // Playlists quick strip
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Tus playlists", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                TextButton(onClick = onCreatePlaylist) {
                    Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nueva", color = kuro.accent)
                }
            }
            if (playlists.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(playlists, key = { it.id }) { pl ->
                        val firstCover = remember(tracks, pl) {
                            tracks.firstOrNull { it.id in pl.trackIds && !it.coverPath.isNullOrBlank() }?.coverPath
                        }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .width(150.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPlaylist(pl) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                MusicCoverThumbnail(firstCover, size = 130.dp, cornerRadius = 10.dp, modifier = Modifier.fillMaxWidth())
                                Text(pl.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.trackIds.size} pistas", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            }
                        }
                    }
                }
            }
        }

        if (favorites.isNotEmpty()) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tus favoritas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    TextButton(onClick = { onPlayTracks(favorites, 0, false) }) {
                        Text("Reproducir", color = kuro.accent)
                    }
                }
            }
            itemsIndexed(favorites.take(5), key = { _, t -> "fav_${t.id}" }) { idx, tr ->
                MusicTrackRow(
                    track = tr,
                    isActive = tr.id == activeTrackId,
                    hasLyrics = tr.id in lyricsTrackIds,
                    onClick = { onPlayTracks(favorites, idx, false) },
                    onToggleFavorite = { onToggleFavorite(tr.id) },
                    onMenuAction = { act -> onTrackMenuAction(tr, act) }
                )
            }
        }

        if (recentPlayed.isNotEmpty()) {
            item {
                Text("Escuchadas recientemente", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
            }
            itemsIndexed(recentPlayed.take(5), key = { _, t -> "rec_${t.id}" }) { idx, tr ->
                MusicTrackRow(
                    track = tr,
                    isActive = tr.id == activeTrackId,
                    hasLyrics = tr.id in lyricsTrackIds,
                    onClick = { onPlayTracks(recentPlayed, idx, false) },
                    onToggleFavorite = { onToggleFavorite(tr.id) },
                    onMenuAction = { act -> onTrackMenuAction(tr, act) }
                )
            }
        }

        item {
            Text("Añadidas recientemente", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
        }
        itemsIndexed(recentAdded, key = { _, t -> "add_${t.id}" }) { idx, tr ->
            MusicTrackRow(
                track = tr,
                isActive = tr.id == activeTrackId,
                hasLyrics = tr.id in lyricsTrackIds,
                onClick = { onPlayTracks(recentAdded, idx, false) },
                onToggleFavorite = { onToggleFavorite(tr.id) },
                onMenuAction = { act -> onTrackMenuAction(tr, act) }
            )
        }
    }
}

@Composable
private fun MusicSongsListView(
    tracks: List<MusicTrack>,
    lyricsTrackIds: Set<String>,
    activeTrackId: String?,
    onPlayTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onTrackMenuAction: (MusicTrack, TrackMenuAction) -> Unit
) {
    val kuro = LocalKuroColors.current
    if (tracks.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Text("No hay canciones descargadas todavía.", color = kuro.textSecondary)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
            ) {
                Button(
                    onClick = { onPlayTracks(tracks, 0, false) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reproducir todas")
                }
                OutlinedButton(
                    onClick = { onPlayTracks(tracks, 0, true) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Shuffle, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Aleatorio", color = kuro.textPrimary)
                }
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { idx, tr ->
            MusicTrackRow(
                track = tr,
                isActive = tr.id == activeTrackId,
                hasLyrics = tr.id in lyricsTrackIds,
                onClick = { onPlayTracks(tracks, idx, false) },
                onToggleFavorite = { onToggleFavorite(tr.id) },
                onMenuAction = { act -> onTrackMenuAction(tr, act) }
            )
        }
    }
}

@Composable
private fun MusicArtistsView(
    artists: List<MusicArtistSummary>,
    onSelectArtist: (MusicArtistSummary) -> Unit
) {
    val kuro = LocalKuroColors.current
    if (artists.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Text("Aún no hay artistas en tu biblioteca.", color = kuro.textSecondary)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(artists, key = { it.name }) { artist ->
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectArtist(artist) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    MusicCoverThumbnail(artist.coverPath, size = 50.dp, cornerRadius = 25.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(artist.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${artist.trackCount} canción(es) · ${artist.albumCount} álbum(es)",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicAlbumsView(
    albums: List<MusicAlbumSummary>,
    onSelectAlbum: (MusicAlbumSummary) -> Unit
) {
    val kuro = LocalKuroColors.current
    if (albums.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Text("Aún no hay álbumes en tu biblioteca.", color = kuro.textSecondary)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(155.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(albums, key = { "${it.title}_${it.artist}" }) { alb ->
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectAlbum(alb) }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MusicCoverThumbnail(
                        coverPath = alb.coverPath,
                        size = null,
                        cornerRadius = 12.dp,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                    )
                    Text(alb.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${alb.artist} · ${alb.trackCount} pistas", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MusicPlaylistsView(
    playlists: List<MusicPlaylist>,
    tracks: List<MusicTrack>,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (MusicPlaylist) -> Unit,
    onRenamePlaylist: (MusicPlaylist) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onPlayPlaylist: (MusicPlaylist) -> Unit
) {
    val kuro = LocalKuroColors.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = onCreatePlaylist,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("Crear nueva playlist", fontWeight = FontWeight.Bold)
            }
        }
        items(playlists, key = { it.id }) { pl ->
            val cover = remember(tracks, pl) {
                tracks.firstOrNull { it.id in pl.trackIds && !it.coverPath.isNullOrBlank() }?.coverPath
            }
            var menuOpen by remember { mutableStateOf(false) }
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenPlaylist(pl) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    MusicCoverThumbnail(cover, size = 54.dp, cornerRadius = 10.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pl.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${pl.trackIds.size} canción(es)", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                    }
                    IconButton(onClick = { onPlayPlaylist(pl) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.PlayArrow, "Reproducir playlist", tint = kuro.accent)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.MoreVert, "Opciones", tint = kuro.textMuted)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = kuro.bgCard) {
                            DropdownMenuItem(
                                text = { Text("Renombrar", color = kuro.textPrimary) },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                onClick = { menuOpen = false; onRenamePlaylist(pl) }
                            )
                            DropdownMenuItem(
                                text = { Text("Eliminar playlist", color = kuro.danger) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
                                onClick = { menuOpen = false; onDeletePlaylist(pl.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicDrillDownTracksView(
    title: String,
    subtitle: String,
    coverPath: String?,
    tracks: List<MusicTrack>,
    lyricsTrackIds: Set<String>,
    activeTrackId: String?,
    onBack: () -> Unit,
    onPlayTracks: (List<MusicTrack>, Int, Boolean) -> Unit,
    onToggleFavorite: (String) -> Unit,
    extraActionLabel: String? = null,
    onRemoveFromPlaylist: ((MusicTrack) -> Unit)? = null,
    onTrackMenuAction: (MusicTrack, TrackMenuAction) -> Unit
) {
    val kuro = LocalKuroColors.current
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = kuro.textPrimary)
                }
                MusicCoverThumbnail(coverPath, size = 56.dp, cornerRadius = 12.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                }
                IconButton(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, true) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.Shuffle, "Aleatorio", tint = kuro.accent)
                }
                IconButton(
                    onClick = { if (tracks.isNotEmpty()) onPlayTracks(tracks, 0, false) },
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(kuro.accent)
                ) {
                    Icon(Icons.Default.PlayArrow, "Reproducir", tint = Color.White)
                }
            }
            HorizontalDivider(color = kuro.border.copy(alpha = 0.5f))
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { idx, tr ->
            MusicTrackRow(
                track = tr,
                isActive = tr.id == activeTrackId,
                hasLyrics = tr.id in lyricsTrackIds,
                onClick = { onPlayTracks(tracks, idx, false) },
                onToggleFavorite = { onToggleFavorite(tr.id) },
                extraMenuLabel = extraActionLabel,
                onExtraMenuClick = onRemoveFromPlaylist?.let { fn -> { fn(tr) } },
                onMenuAction = { act -> onTrackMenuAction(tr, act) }
            )
        }
    }
}

@Composable
private fun MusicTrackRow(
    track: MusicTrack,
    isActive: Boolean,
    hasLyrics: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    extraMenuLabel: String? = null,
    onExtraMenuClick: (() -> Unit)? = null,
    onMenuAction: (TrackMenuAction) -> Unit
) {
    val kuro = LocalKuroColors.current
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        color = if (isActive) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isActive) kuro.accent else kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
        ) {
            MusicCoverThumbnail(track.coverPath, size = 48.dp, cornerRadius = 10.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isActive) {
                        Icon(Icons.Default.GraphicEq, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive) kuro.accent else kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = buildString {
                            append(track.artist)
                            if (track.durationMs > 0L) append(" · ${formatMusicTime(track.durationMs)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (hasLyrics) {
                        Icon(Icons.Default.Lyrics, "Con letra", tint = kuro.accent, modifier = Modifier.size(13.dp))
                    }
                }
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorita",
                    tint = if (track.isFavorite) kuro.accent else kuro.textMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.MoreVert, "Opciones", tint = kuro.textMuted)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = kuro.bgCard) {
                    DropdownMenuItem(
                        text = { Text("Reproducir siguiente", color = kuro.textPrimary) },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = kuro.accent) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.PLAY_NEXT) }
                    )
                    DropdownMenuItem(
                        text = { Text("Añadir a la cola", color = kuro.textPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.ADD_QUEUE) }
                    )
                    DropdownMenuItem(
                        text = { Text("Añadir a playlist", color = kuro.textPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = kuro.accent) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.ADD_PLAYLIST) }
                    )
                    DropdownMenuItem(
                        text = { Text("Letra", color = kuro.textPrimary) },
                        leadingIcon = { Icon(Icons.Default.Lyrics, null, tint = kuro.accent) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.LYRICS) }
                    )
                    DropdownMenuItem(
                        text = { Text("Editar información", color = kuro.textPrimary) },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.EDIT_META) }
                    )
                    if (!extraMenuLabel.isNullOrBlank() && onExtraMenuClick != null) {
                        DropdownMenuItem(
                            text = { Text(extraMenuLabel, color = kuro.warning) },
                            leadingIcon = { Icon(Icons.Default.Close, null, tint = kuro.warning) },
                            onClick = { menuOpen = false; onExtraMenuClick() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Eliminar", color = kuro.danger) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
                        onClick = { menuOpen = false; onMenuAction(TrackMenuAction.DELETE) }
                    )
                }
            }
        }
    }
}
