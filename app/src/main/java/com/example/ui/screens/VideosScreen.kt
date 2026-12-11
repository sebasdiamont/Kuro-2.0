package com.example.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.ui.theme.LocalKuroColors
import java.io.File
import java.util.Locale

private enum class VideoSortOrder(val label: String) {
    RECENT("Recientes"),
    TITLE("Título"),
    DURATION("Duración"),
    SIZE("Tamaño")
}

@OptIn(ExperimentalFoundationApi::class)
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
    onBack: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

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

    Box(modifier = Modifier.fillMaxSize().background(kuro.bgBase)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Library Hub Strip (Todo | Manga | Libros | Vídeos | Privado)
            LibrarySectionSwitcherStrip(
                activeSection = "videos",
                onSelectSection = onSwitchShelf
            )

            // Stats + Multi-select / Sort Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column {
                    Text(
                        text = if (selectionMode) "${selectedIds.size} seleccionado(s)" else "Vídeos (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Espacio interno: ${Formatter.formatShortFileSize(context, totalInternalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }

                if (selectionMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { showMoveDialog = true }) {
                            Icon(Icons.Default.DriveFileMove, "Mover a carpeta", tint = kuro.accent)
                        }
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, "Eliminar", tint = kuro.danger)
                        }
                        IconButton(onClick = { selectionMode = false; selectedIds = emptySet() }) {
                            Icon(Icons.Default.Close, "Salir de selección", tint = kuro.textMuted)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        var sortMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { sortMenuOpen = true }) {
                                Text(sortOrder.label, style = MaterialTheme.typography.labelMedium)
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
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier.testTag("videos_new_folder_btn")
                        ) {
                            Icon(Icons.Default.CreateNewFolder, "Nueva carpeta", tint = kuro.accent)
                        }
                    }
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar vídeos...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("videos_search_input")
            )

            // Folder Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedFolderId == null,
                        onClick = { selectedFolderId = null },
                        label = { Text("Todos (${videos.size})") }
                    )
                }
                items(folders, key = { it.id }) { folder ->
                    val count = videos.count { it.folderId == folder.id }
                    FilterChip(
                        selected = selectedFolderId == folder.id,
                        onClick = { selectedFolderId = if (selectedFolderId == folder.id) null else folder.id },
                        label = { Text("${folder.name} ($count)") },
                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        trailingIcon = if (selectedFolderId == folder.id) {
                            {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Eliminar carpeta",
                                    modifier = Modifier.size(16.dp).clickable {
                                        onDeleteFolder(folder.id)
                                        selectedFolderId = null
                                    }
                                )
                            }
                        } else null
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(56.dp))
                        Text("Sin vídeos aquí", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text(
                            "Importa vídeos MP4, MKV o WebM como copia interna offline o referencia directa con soporte de pistas y subtítulos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        Button(
                            onClick = { showImportModeDialog = true },
                            modifier = Modifier.testTag("videos_empty_import_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Importar vídeos")
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(168.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.id }) { video ->
                        val isSelected = video.id in selectedIds
                        var itemMenu by remember { mutableStateOf(false) }

                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) kuro.accent else kuro.border,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (isSelected) selectedIds - video.id else selectedIds + video.id
                                            if (selectedIds.isEmpty()) selectionMode = false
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
                                    if (!video.thumbnailPath.isNullOrBlank() && File(video.thumbnailPath).exists()) {
                                        AsyncImage(
                                            model = File(video.thumbnailPath),
                                            contentDescription = video.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.VideoLibrary,
                                            contentDescription = null,
                                            tint = kuro.textMuted,
                                            modifier = Modifier.align(Alignment.Center).size(36.dp)
                                        )
                                    }

                                    // Play pill
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.58f),
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.align(Alignment.Center)
                                    ) {
                                        Icon(
                                            if (isSelected) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                                            contentDescription = "Reproducir",
                                            tint = if (isSelected) kuro.accent else Color.White,
                                            modifier = Modifier.padding(6.dp).size(24.dp)
                                        )
                                    }

                                    // Duration pill
                                    if (video.durationMs > 0L) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                        ) {
                                            Text(
                                                text = formatVideoDuration(video.durationMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    // Storage mode pill
                                    Surface(
                                        color = if (video.storageMode == VideoStorageMode.INTERNAL) kuro.accent.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                    ) {
                                        Text(
                                            text = if (video.storageMode == VideoStorageMode.INTERNAL) "Interno" else "Ref.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                if (video.durationMs > 0L && video.lastPositionMs > 0L) {
                                    LinearProgressIndicator(
                                        progress = { (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f) },
                                        color = kuro.accent,
                                        trackColor = kuro.border,
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = video.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val resStr = if (video.width > 0 && video.height > 0) "${video.width}x${video.height} · " else ""
                                        Text(
                                            text = resStr + Formatter.formatShortFileSize(context, video.fileSize),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { itemMenu = true }) {
                                            Icon(Icons.Default.MoreVert, "Opciones", tint = kuro.textMuted)
                                        }
                                        DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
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
                                                text = { Text("Mover a carpeta") },
                                                leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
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

        FloatingActionButton(
            onClick = { showImportModeDialog = true },
            containerColor = kuro.accent,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("videos_fab_import")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Importar vídeo")
        }
    }

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            title = { Text("Importar vídeos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Elige cómo gestionar los vídeos seleccionados:", style = MaterialTheme.typography.bodySmall)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { pendingImportMode = VideoStorageMode.INTERNAL }
                    ) {
                        RadioButton(selected = pendingImportMode == VideoStorageMode.INTERNAL, onClick = { pendingImportMode = VideoStorageMode.INTERNAL })
                        Column {
                            Text("Copia interna en Kuro", fontWeight = FontWeight.SemiBold)
                            Text("Disponible siempre offline aunque borres el original.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { pendingImportMode = VideoStorageMode.REFERENCE }
                    ) {
                        RadioButton(selected = pendingImportMode == VideoStorageMode.REFERENCE, onClick = { pendingImportMode = VideoStorageMode.REFERENCE })
                        Column {
                            Text("Referencia directa (sin duplicar)", fontWeight = FontWeight.SemiBold)
                            Text("No ocupa espacio extra en Kuro.", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showImportModeDialog = false
                    videoPicker.launch(arrayOf("video/*"))
                }) {
                    Text("Seleccionar vídeos")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportModeDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Nueva carpeta de vídeos") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Nombre de la carpeta") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newFolderName.isNotBlank()) onCreateFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancelar") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Renombrar vídeo") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameVideo(target.id, renameText)
                    renameTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar") } }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Mover a carpeta") },
            text = {
                Column {
                    TextButton(onClick = {
                        onMoveVideos(selectedIds, null)
                        showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                    }) { Text("Sin carpeta (Raíz)") }
                    folders.forEach { f ->
                        TextButton(onClick = {
                            onMoveVideos(selectedIds, f.id)
                            showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                        }) { Text(f.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Cerrar") } }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Eliminar vídeos") },
            text = { Text("Se eliminarán ${selectedIds.size} vídeo(s) de Kuro y sus copias internas asociadas.") },
            confirmButton = {
                Button(onClick = {
                    onDeleteVideos(selectedIds)
                    showDeleteConfirm = false; selectionMode = false; selectedIds = emptySet()
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun LibrarySectionSwitcherStrip(
    activeSection: String, // "all" | "manga" | "books" | "videos" | "private" | "series" | "collections" | "history"
    onSelectSection: (String) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            FilterChip(
                selected = selected,
                onClick = { onSelectSection(key) },
                label = {
                    Text(
                        text = label,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                },
                modifier = Modifier.testTag("shelf_tab_$key")
            )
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
