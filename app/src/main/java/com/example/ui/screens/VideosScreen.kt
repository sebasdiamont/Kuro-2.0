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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.data.model.VideoStorageMode
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.KuroHairlineChip
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.liquidGlassSurface
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.KuroStrings
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class VideoSortOrder(val labelEs: String, val labelEn: String) {
    RECENT("Recientes", "Recent"),
    TITLE("Título", "Title"),
    DURATION("Duración", "Duration"),
    SIZE("Tamaño", "Size");

    fun label(s: KuroStrings): String = s.t(labelEs, labelEn)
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
    onOpenEditor: () -> Unit = {},
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveVideosToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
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

    val liquidGlassActive = LocalLiquidGlassActive.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (liquidGlassActive) Modifier else Modifier.background(kuro.bgBase))
    ) {
        // Unified Video Studio Header with atmospheric ambient wash
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        if (liquidGlassActive) {
                            listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent)
                        } else {
                            listOf(kuro.accent.copy(alpha = 0.09f), kuro.bgBase)
                        }
                    )
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(listOf(kuro.accent, kuro.accentSecondary))
                            )
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (selectionMode) s.t("${selectedIds.size} vídeo(s)", "${selectedIds.size} video(s)") else s.tabVideos,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = s.t(
                                "${filtered.size} ARCHIVO(S) · ${Formatter.formatShortFileSize(context, totalInternalBytes)}",
                                "${filtered.size} FILE(S) · ${Formatter.formatShortFileSize(context, totalInternalBytes)}"
                            ),
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = kuro.accent.copy(alpha = 0.86f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!selectionMode) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var sortMenuOpen by remember { mutableStateOf(false) }
                        Box {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(kuro.bgSurface)
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                    .clickable { sortMenuOpen = true }
                            ) {
                                Icon(Icons.Default.Sort, s.t("Ordenar vídeos", "Sort videos"), tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                                containerColor = kuro.bgCard
                            ) {
                                VideoSortOrder.entries.forEach { ord ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                ord.label(s),
                                                color = if (ord == sortOrder) kuro.accent else kuro.textPrimary,
                                                fontWeight = if (ord == sortOrder) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = { sortOrder = ord; sortMenuOpen = false }
                                    )
                                }
                            }
                        }

                        if (videos.isNotEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(kuro.bgSurface)
                                    .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                    .clickable { selectionMode = true }
                            ) {
                                Icon(Icons.Default.CheckBox, s.t("Seleccionar múltiples", "Multi-select"), tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(kuro.bgSurface)
                                .border(0.75.dp, kuro.border.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                                .clickable { showNewFolderDialog = true }
                                .testTag("videos_new_folder_btn")
                        ) {
                            Icon(Icons.Default.CreateNewFolder, s.t("Nueva carpeta", "New folder"), tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                                )
                                .clickable { showImportModeDialog = true }
                                .testTag("videos_fab_import")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = s.t("Importar vídeo", "Import video"), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (!selectionMode) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.bgInput)
                        .border(0.85.dp, if (searchQuery.isNotBlank()) kuro.accent else kuro.border.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = if (searchQuery.isNotBlank()) kuro.accent else kuro.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = s.t("Buscar vídeos por título o archivo...", "Search videos by title or file..."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                            cursorBrush = SolidColor(kuro.accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("videos_search_input")
                        )
                    }
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, s.t("Limpiar búsqueda", "Clear search"), tint = kuro.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // Studio Quick Bar: Descargar por URL + Editor de Vídeo + Mover a Bóveda
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        VideoStudioActionChip(
                            icon = Icons.Default.CloudDownload,
                            label = s.t("Descargar URL", "Download URL"),
                            accent = kuro.accent,
                            highlighted = true,
                            onClick = { onOpenUrlDownloader(selectedFolderId) },
                            testTag = "videos_url_download_btn"
                        )
                    }
                    if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                        item {
                            VideoStudioActionChip(
                                icon = Icons.Default.MovieFilter,
                                label = s.t("Editor de Vídeo", "Video Editor"),
                                accent = kuro.accentSecondary,
                                onClick = onOpenEditor,
                                testTag = "videos_open_editor_btn"
                            )
                        }
                    }
                    item {
                        VideoStudioActionChip(
                            icon = Icons.Default.Lock,
                            label = s.t("Baúl Privado", "Private Vault"),
                            accent = kuro.warning,
                            onClick = onGoToPrivateVault,
                            testTag = "videos_open_vault_btn"
                        )
                    }
                }
            }

            AnimatedVisibility(visible = selectionMode) {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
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
                                Icon(Icons.Default.SelectAll, s.t("Seleccionar todos", "Select all"), tint = kuro.textPrimary)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showMoveDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.DriveFileMove, s.t("Mover a carpeta o Baúl", "Move to folder or Vault"), tint = kuro.accent)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Delete, s.t("Eliminar", "Delete"), tint = kuro.danger)
                            }
                            IconButton(
                                onClick = { selectionMode = false; selectedIds = emptySet() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Close, s.t("Salir de selección", "Exit selection"), tint = kuro.textMuted)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

        // Folder Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                KuroHairlineChip(
                    label = "${s.allLabel} (${videos.size})",
                    selected = selectedFolderId == null,
                    onClick = { selectedFolderId = null }
                )
            }
            items(folders, key = { it.id }) { folder ->
                val count = videos.count { it.folderId == folder.id }
                val isSelected = selectedFolderId == folder.id
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) kuro.accent.copy(alpha = 0.14f) else kuro.bgSurface)
                        .border(
                            width = if (isSelected) 1.dp else 0.75.dp,
                            color = if (isSelected) kuro.accent.copy(alpha = 0.85f) else kuro.border.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { selectedFolderId = if (isSelected) null else folder.id }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = if (isSelected) kuro.accent else kuro.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${folder.name} ($count)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) kuro.accent else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = s.t("Eliminar carpeta", "Delete folder"),
                            tint = kuro.accent,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { deleteFolderTarget = folder }
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                KuroEmptyStateCard(
                    icon = Icons.Default.VideoLibrary,
                    title = s.t("Sin vídeos aquí", "No videos here"),
                    subtitle = s.t(
                        "Importa vídeos MP4, MKV o WebM como copia interna offline o descárgalos por URL con soporte de pistas y subtítulos.",
                        "Import MP4, MKV, or WebM videos as offline internal copies or download by URL with audio tracks and subtitles."
                    ),
                    primaryLabel = s.t("Descargar por URL", "Download by URL"),
                    onPrimary = { onOpenUrlDownloader(selectedFolderId) },
                    secondaryLabel = s.t("Importar vídeos", "Import videos"),
                    onSecondary = { showImportModeDialog = true }
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val columns = (maxWidth / 210.dp).toInt().coerceIn(1, 4)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp + LocalFloatingGlassDockBottomPadding.current),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }, contentType = { "video_card" }) { video ->
                        val isSelected = video.id in selectedIds
                        var itemMenu by remember { mutableStateOf(false) }

                        Surface(
                            color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.28f) else kuro.bgSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.75.dp,
                                    color = if (isSelected) kuro.accent else kuro.border.copy(alpha = 0.72f),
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
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(38.dp)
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

                                    Surface(
                                        color = if (isSelected) kuro.accent else Color.Black.copy(alpha = 0.62f),
                                        shape = CircleShape,
                                        modifier = Modifier.align(Alignment.Center)
                                    ) {
                                        Icon(
                                            if (isSelected) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                                            contentDescription = if (isSelected) s.t("Seleccionado", "Selected") else s.t("Reproducir", "Play"),
                                            tint = Color.White,
                                            modifier = Modifier
                                                .padding(9.dp)
                                                .size(24.dp)
                                        )
                                    }

                                    if (video.durationMs > 0L) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.78f),
                                            shape = RoundedCornerShape(7.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                        ) {
                                            Text(
                                                text = formatVideoDuration(video.durationMs),
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Surface(
                                        color = if (video.storageMode == VideoStorageMode.INTERNAL) kuro.accent.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(7.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = if (video.storageMode == VideoStorageMode.INTERNAL) s.t("Interno", "Internal") else s.originalRefShort,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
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
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.5.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp)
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
                                            color = kuro.textMuted,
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
                                                Icon(Icons.Default.MoreVert, s.t("Opciones de vídeo", "Video options"), tint = kuro.textMuted)
                                            }
                                            DropdownMenu(
                                                expanded = itemMenu,
                                                onDismissRequest = { itemMenu = false },
                                                containerColor = kuro.bgCard
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(s.t("Reproducir", "Play"), color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = kuro.accent) },
                                                    onClick = {
                                                        itemMenu = false
                                                        onPlayVideo(video)
                                                    }
                                                )
                                                if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                                                    DropdownMenuItem(
                                                        text = { Text(s.t("Editar en Editor", "Edit in Editor"), color = kuro.textPrimary) },
                                                        leadingIcon = { Icon(Icons.Default.MovieFilter, null, tint = kuro.accent) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onEditInEditor(video)
                                                        }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text(s.t("Guardar en dispositivo", "Save to device"), color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.SaveAlt, null, tint = kuro.accent) },
                                                    onClick = {
                                                        itemMenu = false
                                                        onExportVideoToDevice(video)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(s.t("Renombrar", "Rename"), color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                    onClick = {
                                                        itemMenu = false
                                                        renameTarget = video
                                                        renameText = video.title
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(s.t("Mover a / Baúl Privado", "Move to / Private Vault"), color = kuro.textPrimary) },
                                                    leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accent) },
                                                    onClick = {
                                                        itemMenu = false
                                                        selectedIds = setOf(video.id)
                                                        showMoveDialog = true
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(s.t("Eliminar", "Delete"), color = kuro.danger) },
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

    if (showImportModeDialog) {
        AlertDialog(
            onDismissRequest = { showImportModeDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Importar vídeos", "Import videos"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        s.t("Elige cómo gestionar los vídeos seleccionados:", "Choose how to handle the selected videos:"),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Surface(
                        color = if (pendingImportMode == VideoStorageMode.INTERNAL) kuro.accentSubtle.copy(alpha = 0.5f) else kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, if (pendingImportMode == VideoStorageMode.INTERNAL) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pendingImportMode = VideoStorageMode.INTERNAL }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                            RadioButton(selected = pendingImportMode == VideoStorageMode.INTERNAL, onClick = { pendingImportMode = VideoStorageMode.INTERNAL })
                            Column {
                                Text(s.t("Copia interna en Kuro", "Internal copy in Kuro"), fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text(
                                    s.t("Disponible siempre offline aunque borres el original.", "Always available offline even if you delete the original."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                    Surface(
                        color = if (pendingImportMode == VideoStorageMode.REFERENCE) kuro.accentSubtle.copy(alpha = 0.5f) else kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, if (pendingImportMode == VideoStorageMode.REFERENCE) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pendingImportMode = VideoStorageMode.REFERENCE }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                            RadioButton(selected = pendingImportMode == VideoStorageMode.REFERENCE, onClick = { pendingImportMode = VideoStorageMode.REFERENCE })
                            Column {
                                Text(s.t("Referencia directa (sin duplicar)", "Direct reference (no duplicate)"), fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text(
                                    s.t("No ocupa espacio extra dentro de Kuro.", "Does not take extra space inside Kuro."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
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
                    Text(s.t("Seleccionar vídeos", "Select videos"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportModeDialog = false }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) }
            }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Nueva carpeta de vídeos", "New video folder"), color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text(s.t("Nombre de la carpeta", "Folder name")) },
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
                ) { Text(s.t("Crear", "Create")) }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) } }
        )
    }

    deleteFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("¿Eliminar carpeta \"${folder.name}\"?", "Delete folder \"${folder.name}\"?"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Los vídeos de esta carpeta no se borrarán; volverán a la lista general.",
                        "Videos in this folder will not be deleted; they will return to the main list."
                    ),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder.id)
                        if (selectedFolderId == folder.id) selectedFolderId = null
                        deleteFolderTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Eliminar carpeta", "Delete folder")) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Renombrar vídeo", "Rename video"), color = kuro.textPrimary) },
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
                ) { Text(s.t("Guardar", "Save")) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) } }
        )
    }

    if (showMoveDialog) {
        var inlineVaultPass by remember { mutableStateOf("") }
        var inlineVaultError by remember { mutableStateOf(false) }
        var inlineShowPass by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Mover ${selectedIds.size} vídeo(s) a...", "Move ${selectedIds.size} video(s) to..."), color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        s.t("Carpetas de Vídeos", "Video Folders"),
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
                            .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onMoveVideos(selectedIds, null)
                                showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                            }
                    ) {
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(s.t("Vídeos · Sin carpeta (Raíz)", "Videos · No folder (Root)"), color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    folders.forEach { f ->
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .border(0.75.dp, kuro.border, RoundedCornerShape(10.dp))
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
                        s.t("Baúl Privado (Cifrado AES-256-GCM)", "Private Vault (AES-256-GCM Encrypted)"),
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
                                    .border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        s.t(
                                            "El Baúl Privado aún no tiene contraseña configurada. Configúralo en Privado para cifrar y trasladar vídeos aquí.",
                                            "The Private Vault does not have a password set up yet. Configure it in Private to encrypt and move videos here."
                                        ),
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
                                        Text(s.t("Configurar Privado", "Set up Private"), maxLines = 1, softWrap = false)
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
                                    .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        s.t(
                                            "Desbloquea el baúl privado para elegir carpeta privada de destino:",
                                            "Unlock the private vault to choose a destination folder:"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                    OutlinedTextField(
                                        value = inlineVaultPass,
                                        onValueChange = { inlineVaultPass = it; inlineVaultError = false },
                                        label = { Text(s.t("Contraseña privada", "Private password")) },
                                        singleLine = true,
                                        visualTransformation = if (inlineShowPass) VisualTransformation.None else PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                        trailingIcon = {
                                            IconButton(onClick = { inlineShowPass = !inlineShowPass }, modifier = Modifier.size(48.dp)) {
                                                Icon(if (inlineShowPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, s.t("Mostrar/ocultar", "Show/hide"))
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (inlineVaultError) {
                                        Text(s.t("Contraseña incorrecta.", "Incorrect password."), color = kuro.danger, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val ok = onUnlockVault(inlineVaultPass.toCharArray())
                                                if (!ok) inlineVaultError = true else inlineVaultPass = ""
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(s.t("Desbloquear baúl", "Unlock vault"), maxLines = 1, softWrap = false)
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
                                    .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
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
                                    Text(s.t("Baúl Privado (Raíz)", "Private Vault (Root)"), color = kuro.textPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            vaultFolders.forEach { vf ->
                                Surface(
                                    color = kuro.accentSubtle.copy(alpha = 0.32f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .border(0.75.dp, kuro.accent.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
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
                                        Text("${s.tabPrivate} · ${vf.name}", color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text(s.t("Cerrar", "Close"), color = kuro.textSecondary) } }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text(s.t("Eliminar ${selectedIds.size} vídeo(s)", "Delete ${selectedIds.size} video(s)"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Se eliminarán de Kuro y se borrarán sus copias internas asociadas.",
                        "They will be removed from Kuro and their internal copies will be deleted."
                    ),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteVideos(selectedIds)
                        showDeleteConfirm = false; selectionMode = false; selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Eliminar", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) } }
        )
    }
}

@Composable
private fun VideoStudioActionChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (highlighted) accent.copy(alpha = 0.14f) else kuro.bgCard,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .heightIn(min = 44.dp)
            .border(
                0.75.dp,
                if (highlighted) accent.copy(alpha = 0.6f) else kuro.border,
                RoundedCornerShape(10.dp)
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun LibrarySectionSwitcherStrip(
    activeSection: String, // "all" | "manga" | "books" | "private" | "series" | "collections" | "history"
    onSelectSection: (String) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    val tabs = remember(s.isEnglish) {
        listOf(
            Triple("all", s.allLabel, Icons.Default.Apps),
            Triple("manga", "Manga", Icons.Default.AutoStories),
            Triple("books", s.t("Libros", "Books"), Icons.AutoMirrored.Filled.MenuBook),
            Triple("series", s.tabSeries, Icons.Default.CollectionsBookmark),
            Triple("collections", s.tabCollections, Icons.Default.FolderSpecial),
            Triple("private", s.tabPrivate, Icons.Default.Lock),
            Triple("history", s.tabHistory, Icons.Default.History)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (liquidGlassActive) Modifier else Modifier.background(kuro.bgBase))
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(tabs, key = { it.first }) { (key, label, icon) ->
                val selected = activeSection == key
                val pillShape = RoundedCornerShape(if (liquidGlassActive) 999.dp else 12.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .then(
                            if (liquidGlassActive) {
                                Modifier.liquidGlassSurface(
                                    active = true,
                                    shape = pillShape,
                                    tintColor = if (selected) kuro.accentSubtle else kuro.bgSurface,
                                    borderHighlight = Color.White,
                                    borderLowlight = if (selected) kuro.accent.copy(alpha = 0.78f) else kuro.border,
                                    cornerRadius = 999.dp,
                                    accentGlow = if (selected) kuro.accent else kuro.infoAccent,
                                    isDark = kuro.isDark,
                                    elevated = selected
                                )
                            } else {
                                Modifier
                                    .clip(pillShape)
                                    .background(if (selected) kuro.accentSubtle else kuro.bgSurface)
                                    .border(
                                        width = if (selected) 1.dp else 0.75.dp,
                                        color = if (selected) kuro.accent.copy(alpha = 0.75f) else kuro.border.copy(alpha = 0.65f),
                                        shape = pillShape
                                    )
                            }
                        )
                        .clickable { onSelectSection(key) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("shelf_tab_$key")
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) (if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent) else kuro.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) (if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent) else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(
                    if (liquidGlassActive) Color.White.copy(alpha = if (kuro.isDark) 0.14f else 0.40f)
                    else kuro.borderSubtle.copy(alpha = 0.6f)
                )
        )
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
