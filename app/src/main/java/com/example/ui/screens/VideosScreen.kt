package com.example.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class VideoSortOrder(val label: String) {
    RECENT("Recientes"),
    TITLE("Título"),
    DURATION("Duración"),
    SIZE("Tamaño")
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun VideosScreen(
    videos: List<VideoItem>,
    folders: List<VideoFolder>,
    totalInternalBytes: Long,
    onImportVideos: (uris: List<android.net.Uri>, mode: VideoStorageMode, folderId: String?) -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onRenameVideo: (String, String) -> Unit,
    onMoveVideos: (Set<String>, String?) -> Unit,
    onDeleteVideos: (Set<String>) -> Unit,
    onSwitchShelf: (String) -> Unit,
    onBack: () -> Unit,
    onOpenUrlDownloader: (folderId: String?) -> Unit = {},
    onExportVideoToDevice: (VideoItem) -> Unit = {},
    onEditInEditor: (VideoItem) -> Unit = {},
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveVideosToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    var searchQuery by remember { mutableStateOf("") }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var sortOrder by remember { mutableStateOf(VideoSortOrder.RECENT) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }

    var showImportModeDialog by remember { mutableStateOf(false) }
    var pendingImportMode by remember { mutableStateOf(VideoStorageMode.INTERNAL) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var deleteFolderTarget by remember { mutableStateOf<VideoFolder?>(null) }
    var renameTarget by remember { mutableStateOf<VideoItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportVideos(uris, pendingImportMode, selectedFolderId)
        }
    }

    val filtered = remember(videos, searchQuery, selectedFolderId, sortOrder) {
        val base = videos.filter { v ->
            val matchFolder = selectedFolderId == null || v.folderId == selectedFolderId
            val matchSearch = searchQuery.isBlank() ||
                v.title.contains(searchQuery, ignoreCase = true) ||
                v.originalFilename.contains(searchQuery, ignoreCase = true)
            matchFolder && matchSearch
        }
        when (sortOrder) {
            VideoSortOrder.RECENT -> base.sortedByDescending { maxOf(it.lastPlayedAt, it.addedAt) }
            VideoSortOrder.TITLE -> base.sortedBy { it.title.lowercase(Locale.ROOT) }
            VideoSortOrder.DURATION -> base.sortedByDescending { it.durationMs }
            VideoSortOrder.SIZE -> base.sortedByDescending { it.fileSize }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        var fabOffsetX by remember { mutableFloatStateOf(0f) }
        var fabOffsetY by remember { mutableFloatStateOf(0f) }

        Column(modifier = Modifier.fillMaxSize()) {
            LibrarySectionSwitcherStrip(
                activeSection = "videos",
                onSelectSection = onSwitchShelf
            )

            // Kuro 2.0 Video Studio Header Card
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (selectionMode) "${selectedIds.size} vídeo(s) seleccionados" else "Sala de Vídeos",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${filtered.size} archivo(s) · Interno: ${Formatter.formatShortFileSize(context, totalInternalBytes)}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!selectionMode) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var sortMenuOpen by remember { mutableStateOf(false) }
                                Box {
                                    Surface(
                                        color = kuro.bgElevated,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { sortMenuOpen = true }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Icon(Icons.Default.Sort, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = sortOrder.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                        VideoSortOrder.entries.forEach { ord ->
                                            DropdownMenuItem(
                                                text = { Text(ord.label) },
                                                onClick = { sortOrder = ord; sortMenuOpen = false }
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    onClick = { selectionMode = true },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.CheckBox, "Seleccionar múltiples", tint = kuro.textSecondary)
                                }

                                IconButton(
                                    onClick = { showNewFolderDialog = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("videos_new_folder_btn")
                                ) {
                                    Icon(Icons.Default.CreateNewFolder, "Nueva carpeta", tint = kuro.accent)
                                }
                            }
                        }
                    }

                    if (!selectionMode) {
                        Surface(
                            color = kuro.accentSubtle.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenUrlDownloader(selectedFolderId) }
                                .testTag("videos_url_download_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "Descargar vídeo por enlace (URL)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "YouTube · TikTok · X",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = selectionMode) {
                        Surface(
                            color = kuro.accentSubtle.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${selectedIds.size}/${filtered.size}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.accent
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            selectedIds = if (selectedIds.size == filtered.size && filtered.isNotEmpty()) {
                                                emptySet()
                                            } else {
                                                filtered.map { it.id }.toSet()
                                            }
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.SelectAll, "Seleccionar todos", tint = kuro.textPrimary)
                                    }
                                    IconButton(
                                        enabled = selectedIds.isNotEmpty(),
                                        onClick = { showMoveDialog = true },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.DriveFileMove, "Mover a", tint = kuro.accent)
                                    }
                                    IconButton(
                                        enabled = selectedIds.isNotEmpty(),
                                        onClick = { showDeleteConfirm = true },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, "Eliminar", tint = kuro.danger)
                                    }
                                    IconButton(
                                        onClick = { selectionMode = false; selectedIds = emptySet() },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.Close, "Salir de selección", tint = kuro.textMuted)
                                    }
                                }
                            }
                        }
                    }

                    // Search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar vídeos por título o archivo...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = kuro.textMuted) },
                        trailingIcon = if (searchQuery.isNotBlank()) {
                            {
                                IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Close, "Limpiar búsqueda", tint = kuro.textMuted)
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("videos_search_input")
                    )
                }
            }

            // Folder Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text("Todos (${videos.size})", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = kuro.accentSubtle,
                            selectedLabelColor = kuro.accent
                        )
                    )
                }
                items(folders, key = { it.id }) { folder ->
                    val count = videos.count { it.folderId == folder.id }
                    val isSelected = selectedFolderId == folder.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFolderId = if (isSelected) null else folder.id },
                        label = { Text("${folder.name} ($count)", maxLines = 1, softWrap = false) },
                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Eliminar carpeta",
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { deleteFolderTarget = folder }
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = kuro.accentSubtle,
                            selectedLabelColor = kuro.accent
                        )
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp)
                ) {
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(kuro.accentSubtle)
                            ) {
                                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(34.dp))
                            }
                            Text(
                                text = "Sin vídeos aquí",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "Importa vídeos MP4, MKV o WebM como copia interna offline o referencia directa con soporte de pistas de audio y subtítulos.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = { onOpenUrlDownloader(selectedFolderId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("videos_empty_url_download_btn")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Descargar por URL", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { showImportModeDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("videos_empty_import_btn")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Importar vídeos", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val columns = (maxWidth / 210.dp).toInt().coerceIn(1, 4)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 168.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }, contentType = { "video_card" }) { video ->
                            val isSelected = video.id in selectedIds
                            var itemMenu by remember { mutableStateOf(false) }

                            Surface(
                                color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.28f) else kuro.bgCard,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) kuro.accent else kuro.border,
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clip(RoundedCornerShape(18.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                selectedIds = if (isSelected) selectedIds - video.id else selectedIds + video.id
                                            } else {
                                                onPlayVideo(video)
                                            }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selectedIds = selectedIds + video.id
                                        }
                                    )
                                    .testTag("video_card_${video.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .background(kuro.bgElevated)
                                    ) {
                                        val thumbPath = video.thumbnailPath
                                        var thumbFailed by remember(thumbPath) { mutableStateOf(false) }
                                        if (!thumbPath.isNullOrBlank() && !thumbFailed) {
                                            val thumbRequest = remember(thumbPath) {
                                                coil.request.ImageRequest.Builder(context)
                                                    .data(File(thumbPath))
                                                    .size(480, 270)
                                                    .precision(coil.size.Precision.INEXACT)
                                                    .build()
                                            }
                                            AsyncImage(
                                                model = thumbRequest,
                                                contentDescription = video.title,
                                                contentScale = ContentScale.Crop,
                                                onError = { thumbFailed = true },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                Icons.Default.VideoLibrary,
                                                contentDescription = null,
                                                tint = kuro.textMuted,
                                                modifier = Modifier.align(Alignment.Center).size(38.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Black.copy(alpha = 0.25f),
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.65f)
                                                        )
                                                    )
                                                )
                                        )

                                        // Play / Selection center badge
                                        Surface(
                                            color = if (isSelected) kuro.accent else Color.Black.copy(alpha = 0.62f),
                                            shape = CircleShape,
                                            modifier = Modifier.align(Alignment.Center)
                                        ) {
                                            Icon(
                                                if (isSelected) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                                                contentDescription = if (isSelected) "Seleccionado" else "Reproducir",
                                                tint = Color.White,
                                                modifier = Modifier.padding(10.dp).size(26.dp)
                                            )
                                        }

                                        // Duration pill
                                        if (video.durationMs > 0L) {
                                            Surface(
                                                color = Color.Black.copy(alpha = 0.78f),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                                            ) {
                                                Text(
                                                    text = formatVideoDuration(video.durationMs),
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        // Storage mode pill
                                        Surface(
                                            color = if (video.storageMode == VideoStorageMode.INTERNAL) kuro.accent.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                        ) {
                                            Text(
                                                text = if (video.storageMode == VideoStorageMode.INTERNAL) "Interno" else "Ref.",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }

                                        if (selectionMode) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = if (isSelected) kuro.accent else Color.White,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp)
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.65f))
                                            )
                                        }
                                    }

                                    if (video.durationMs > 0L && video.lastPositionMs > 0L) {
                                        LinearProgressIndicator(
                                            progress = { (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f) },
                                            color = kuro.accent,
                                            trackColor = kuro.bgElevated,
                                            modifier = Modifier.fillMaxWidth().height(4.dp)
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = video.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val resStr = if (video.width > 0 && video.height > 0) "${video.width}×${video.height} · " else ""
                                            Text(
                                                text = resStr + Formatter.formatShortFileSize(context, video.fileSize),
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (!selectionMode) {
                                            Box {
                                                IconButton(
                                                    onClick = { itemMenu = true },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("video_item_menu_btn_${video.id}")
                                                ) {
                                                    Icon(Icons.Default.MoreVert, "Opciones de vídeo", tint = kuro.textMuted)
                                                }
                                                DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                                                    DropdownMenuItem(
                                                        text = { Text("Reproducir") },
                                                        leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = kuro.accent) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onPlayVideo(video)
                                                        }
                                                    )
                                                    if (com.example.data.model.KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                                                        DropdownMenuItem(
                                                            text = { Text("Editar en Editor") },
                                                            leadingIcon = { Icon(Icons.Default.Edit, null, tint = kuro.accent) },
                                                            onClick = {
                                                                itemMenu = false
                                                                onEditInEditor(video)
                                                            }
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("Guardar en dispositivo") },
                                                        leadingIcon = { Icon(Icons.Default.SaveAlt, null, tint = kuro.accent) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onExportVideoToDevice(video)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Renombrar") },
                                                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            renameTarget = video
                                                            renameText = video.title
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Mover a") },
                                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accent) },
                                                        onClick = {
                                                            itemMenu = false
                                                            selectedIds = setOf(video.id)
                                                            showMoveDialog = true
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Eliminar", color = kuro.danger) },
                                                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
                                                        onClick = {
                                                            itemMenu = false
                                                            selectedIds = setOf(video.id)
                                                            showDeleteConfirm = true
                                                        }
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
        }

        Surface(
            color = kuro.bgCard.copy(alpha = 0.92f),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .offset { IntOffset(fabOffsetX.roundToInt(), fabOffsetY.roundToInt()) }
                .zIndex(4f)
                .shadow(10.dp, RoundedCornerShape(22.dp))
                .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
                .pointerInput(maxW, maxH) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragDeltaX = 0f
                        var dragDeltaY = 0f
                        val overSlop = awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            dragDeltaX = over.x
                            dragDeltaY = over.y
                        }
                        if (overSlop != null) {
                            fabOffsetX = (fabOffsetX + dragDeltaX).coerceIn(-(maxW - 180f).coerceAtLeast(0f), 16f)
                            fabOffsetY = (fabOffsetY + dragDeltaY).coerceIn(-(maxH - 260f).coerceAtLeast(0f), 16f)
                            drag(overSlop.id) { change ->
                                val delta = change.positionChange()
                                change.consume()
                                fabOffsetX = (fabOffsetX + delta.x).coerceIn(-(maxW - 180f).coerceAtLeast(0f), 16f)
                                fabOffsetY = (fabOffsetY + delta.y).coerceIn(-(maxH - 260f).coerceAtLeast(0f), 16f)
                            }
                        }
                    }
                }
                .testTag("videos_floating_dock")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = "Arrastrar botones flotantes",
                        tint = kuro.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                FloatingActionButton(
                    onClick = { onOpenUrlDownloader(selectedFolderId) },
                    containerColor = kuro.bgElevated,
                    contentColor = kuro.accent,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 52.dp, minHeight = 52.dp)
                        .border(1.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .testTag("videos_fab_url_download")
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = "Descargar vídeo por enlace")
                }

                FloatingActionButton(
                    onClick = { showImportModeDialog = true },
                    containerColor = kuro.accent,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                        .testTag("videos_fab_import")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Importar vídeo")
                }
            }
        }
    }

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Importar vídeos", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Elige cómo gestionar los vídeos seleccionados:", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                    Surface(
                        color = if (pendingImportMode == VideoStorageMode.INTERNAL) kuro.accentSubtle.copy(alpha = 0.5f) else kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, if (pendingImportMode == VideoStorageMode.INTERNAL) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pendingImportMode = VideoStorageMode.INTERNAL }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                            RadioButton(selected = pendingImportMode == VideoStorageMode.INTERNAL, onClick = { pendingImportMode = VideoStorageMode.INTERNAL })
                            Column {
                                Text("Copia interna en Kuro", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text("Disponible siempre offline aunque borres el original.", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            }
                        }
                    }
                    Surface(
                        color = if (pendingImportMode == VideoStorageMode.REFERENCE) kuro.accentSubtle.copy(alpha = 0.5f) else kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, if (pendingImportMode == VideoStorageMode.REFERENCE) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pendingImportMode = VideoStorageMode.REFERENCE }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                            RadioButton(selected = pendingImportMode == VideoStorageMode.REFERENCE, onClick = { pendingImportMode = VideoStorageMode.REFERENCE })
                            Column {
                                Text("Referencia directa (sin duplicar)", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text("No ocupa espacio extra dentro de Kuro.", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportModeDialog = false
                        videoPicker.launch(arrayOf("video/*"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) {
                    Text("Seleccionar vídeos", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportModeDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Nueva carpeta de vídeos", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Nombre de la carpeta") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newFolderName.isNotBlank(),
                    onClick = {
                        if (newFolderName.isNotBlank()) onCreateFolder(newFolderName.trim())
                        newFolderName = ""
                        showNewFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancelar", color = kuro.textSecondary) } }
        )
    }

    deleteFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar carpeta \"${folder.name}\"?", color = kuro.textPrimary) },
            text = { Text("Los vídeos de esta carpeta no se borrarán; volverán a la lista general.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder.id)
                        if (selectedFolderId == folder.id) selectedFolderId = null
                        deleteFolderTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar carpeta") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Renombrar vídeo", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRenameVideo(target.id, renameText.trim())
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar", color = kuro.textSecondary) } }
        )
    }

    if (showMoveDialog) {
        var inlineVaultPass by remember { mutableStateOf("") }
        var inlineVaultError by remember { mutableStateOf(false) }
        var inlineShowPass by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Mover ${selectedIds.size} vídeo(s) a...", color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "Carpetas de Vídeos",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textSecondary
                    )
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onMoveVideos(selectedIds, null)
                                showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                            }
                    ) {
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text("Vídeos · Sin carpeta (Raíz)", color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    folders.forEach { f ->
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onMoveVideos(selectedIds, f.id)
                                    showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Folder, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Text(f.name, color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Baúl Privado (Cifrado AES-256-GCM)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent
                    )
                    when {
                        !vaultConfigured -> {
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        "El Baúl Privado aún no tiene contraseña configurada. Configúralo en Privado para cifrar y trasladar vídeos aquí.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            showMoveDialog = false
                                            onGoToPrivateVault()
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Configurar Privado")
                                    }
                                }
                            }
                        }

                        !vaultUnlocked -> {
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        "Desbloquea el baúl privado para elegir carpeta privada de destino:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    OutlinedTextField(
                                        value = inlineVaultPass,
                                        onValueChange = { inlineVaultPass = it; inlineVaultError = false },
                                        label = { Text("Contraseña privada") },
                                        singleLine = true,
                                        visualTransformation = if (inlineShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        trailingIcon = {
                                            IconButton(onClick = { inlineShowPass = !inlineShowPass }, modifier = Modifier.size(48.dp)) {
                                                Icon(if (inlineShowPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Mostrar/ocultar")
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (inlineVaultError) {
                                        Text("Contraseña incorrecta.", color = kuro.danger, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val ok = onUnlockVault(inlineVaultPass.toCharArray())
                                                if (!ok) inlineVaultError = true else inlineVaultPass = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Desbloquear baúl")
                                    }
                                }
                            }
                        }

                        else -> {
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveVideosToVault(selectedIds, null)
                                        showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                    }
                                    .testTag("move_video_to_vault_root")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Text("Baúl Privado (Raíz)", color = kuro.textPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            vaultFolders.forEach { vf ->
                                Surface(
                                    color = kuro.accentSubtle.copy(alpha = 0.32f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onMoveVideosToVault(selectedIds, vf.id)
                                            showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Text("Privado · ${vf.name}", color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Cerrar", color = kuro.textSecondary) } }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar ${selectedIds.size} vídeo(s)", color = kuro.textPrimary) },
            text = { Text("Se eliminarán de Kuro y se borrarán sus copias internas asociadas.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVideos(selectedIds)
                        showDeleteConfirm = false; selectionMode = false; selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar", color = kuro.textSecondary) } }
        )
    }
}

@Composable
fun LibrarySectionSwitcherStrip(
    activeSection: String, // "all" | "manga" | "books" | "videos" | "private" | "series" | "collections" | "history"
    onSelectSection: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgSurface,
        shape = RoundedCornerShape(99.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(99.dp))
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val tabs = listOf(
                "all" to "Todo",
                "manga" to "Manga",
                "books" to "Libros",
                "videos" to "Vídeos",
                "private" to "Privado",
                "series" to "Series",
                "collections" to "Colecciones",
                "history" to "Historial"
            )
            items(tabs, key = { it.first }) { (key, label) ->
                val selected = activeSection == key
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (selected) kuro.accent else Color.Transparent)
                        .clickable { onSelectSection(key) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("shelf_tab_$key")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

fun formatVideoDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
