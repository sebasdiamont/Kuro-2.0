package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import com.example.ui.components.KuroHairlineChip
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.components.LocalLiquidGlassActive
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import com.example.data.model.MangaItem
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PrivateVaultScreen(
    isConfigured: Boolean,
    isUnlocked: Boolean,
    folders: List<PrivateVaultFolder>,
    items: List<PrivateVaultItemMeta>,
    onInitializePassword: suspend (CharArray, CharArray) -> Result<Unit>,
    onUnlock: suspend (CharArray) -> Boolean,
    onLockVault: () -> Unit,
    onImportUris: (List<Uri>, String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onOpenItem: (PrivateVaultItemMeta) -> Unit,
    onRenameItem: (String, String) -> Unit,
    onDeleteItems: (Set<String>) -> Unit,
    loadThumbBytes: suspend (PrivateVaultItemMeta) -> ByteArray?,
    onSwitchShelf: (String) -> Unit,
    onBack: () -> Unit,
    onMoveItems: (Set<String>, String?) -> Unit = { _, _ -> },
    videoFolders: List<VideoFolder> = emptyList(),
    onMoveVaultItemsToNormal: (Set<String>, String?) -> Unit = { _, _ -> },
    onGoToVideos: () -> Unit = {},
    libraryMangas: List<MangaItem> = emptyList(),
    libraryVideos: List<VideoItem> = emptyList(),
    onMoveMangasToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onMoveVideosToVault: (Set<String>, String?) -> Unit = { _, _ -> }
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current

    BackHandler(onBack = onBack)

    var selectedTypeFilter by remember { mutableStateOf<PrivateContentType?>(null) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var deleteFolderTarget by remember { mutableStateOf<PrivateVaultFolder?>(null) }
    var renameTarget by remember { mutableStateOf<PrivateVaultItemMeta?>(null) }
    var renameText by remember { mutableStateOf("") }
    var singleDeleteTarget by remember { mutableStateOf<PrivateVaultItemMeta?>(null) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showLibraryPickerDialog by remember { mutableStateOf(false) }

    val vaultDocMimeTypes = remember {
        arrayOf(
            "application/pdf",
            "application/epub+zip",
            "application/zip",
            "application/x-cbz",
            "application/vnd.comicbook+zip",
            "image/*"
        )
    }

    val anyFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris, selectedFolderId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
    ) {
        LibrarySectionSwitcherStrip(
            activeSection = "private",
            onSelectSection = onSwitchShelf
        )

        if (!isConfigured) {
            VaultSetupGate(
                onInitializePassword = onInitializePassword,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else if (!isUnlocked) {
            VaultUnlockGate(
                onUnlock = onUnlock,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else {
            val filtered = remember(items, selectedTypeFilter, selectedFolderId) {
                items.filter { item ->
                    (selectedTypeFilter == null || item.contentType == selectedTypeFilter) &&
                        (selectedFolderId == null || item.folderId == selectedFolderId)
                }
            }

            fun toggleSelection(id: String) {
                selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
            }

            // Atmospheric Vault Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.accentSubtle)
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                        ) {
                            Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(19.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = if (selectionMode) "${selectedIds.size} sel." else s.t("Baúl Privado · ${filtered.size}", "Private Vault · ${filtered.size}"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.t("AES-256-GCM · OCULTO DE GALERÍA", "AES-256-GCM · HIDDEN FROM GALLERY"),
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                letterSpacing = 0.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.accent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!selectionMode) {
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
                                .border(0.75.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(13.dp))
                                .clickable { showNewFolderDialog = true }
                        ) {
                            Icon(Icons.Default.CreateNewFolder, s.t("Nueva carpeta", "New folder"), tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Surface(
                            color = kuro.accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(13.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .border(0.8.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(13.dp))
                                .clip(RoundedCornerShape(13.dp))
                                .clickable(onClick = onLockVault)
                                .testTag("vault_lock_now_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(15.dp), tint = kuro.accent)
                                Text(
                                    text = s.t("Bloquear", "Lock"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = kuro.accent
                                )
                            }
                        }
                    }
                }
                androidx.compose.material3.HorizontalDivider(
                    thickness = 0.75.dp,
                    color = kuro.borderSubtle.copy(alpha = 0.65f)
                )
            }

            AnimatedVisibility(visible = selectionMode) {
                Surface(
                    color = kuro.accentSubtle.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = s.t("${selectedIds.size}/${filtered.size} elemento(s)", "${selectedIds.size}/${filtered.size} item(s)"),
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
                                Icon(Icons.Default.SelectAll, s.t("Seleccionar todo", "Select all"), tint = kuro.textPrimary)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showMoveDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.DriveFileMove, s.t("Mover a carpeta", "Move to folder"), tint = kuro.accent)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchDeleteConfirm = true },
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

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    KuroHairlineChip(
                        label = s.allLabel,
                        selected = selectedTypeFilter == null,
                        onClick = { selectedTypeFilter = null }
                    )
                }
                val typeLabels = listOf(
                    PrivateContentType.VIDEO to s.tabVideos,
                    PrivateContentType.MANGA to "Manga/CBZ",
                    PrivateContentType.BOOK to s.t("Libros", "Books"),
                    PrivateContentType.DOCUMENT to "PDF/Docs",
                    PrivateContentType.IMAGE to s.t("Imágenes", "Images")
                )
                items(typeLabels, key = { it.first.name }) { (type, lbl) ->
                    KuroHairlineChip(
                        label = lbl,
                        selected = selectedTypeFilter == type,
                        onClick = { selectedTypeFilter = if (selectedTypeFilter == type) null else type }
                    )
                }
            }

            if (folders.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    item {
                        KuroHairlineChip(
                            label = s.t("Todas las carpetas", "All folders"),
                            selected = selectedFolderId == null,
                            onClick = { selectedFolderId = null }
                        )
                    }
                    items(folders, key = { it.id }) { f ->
                        val isSelected = selectedFolderId == f.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            KuroHairlineChip(
                                label = f.name,
                                selected = isSelected,
                                onClick = { selectedFolderId = if (isSelected) null else f.id }
                            )
                            if (isSelected) {
                                IconButton(
                                    onClick = { deleteFolderTarget = f },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = s.t("Eliminar carpeta", "Delete folder"),
                                        tint = kuro.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (filtered.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().padding(32.dp)
                    ) {
                        Surface(
                            color = kuro.bgSurface,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.85.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(kuro.accent.copy(alpha = 0.10f), Color.Transparent)
                                        )
                                    )
                                    .padding(24.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(kuro.accent.copy(alpha = 0.24f), kuro.accentSecondary.copy(alpha = 0.14f))
                                            )
                                        )
                                        .border(0.85.dp, kuro.accent.copy(alpha = 0.42f), RoundedCornerShape(20.dp))
                                ) {
                                    Icon(Icons.Default.LockOpen, null, tint = kuro.accent, modifier = Modifier.size(30.dp))
                                }
                                Text(s.t("Baúl privado vacío", "Private vault is empty"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                Text(
                                    s.t(
                                        "Mueve mangas, cómics, libros EPUB/PDF o vídeos ya guardados en tu biblioteca, o importa archivos nuevos desde tu dispositivo.",
                                        "Move manga, comics, EPUB/PDF books, or videos from your library, or import new files from your device."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                                Button(
                                    onClick = { showLibraryPickerDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("vault_empty_from_library_btn")
                                ) {
                                    Icon(Icons.Default.CollectionsBookmark, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.t("Desde biblioteca Kuro", "From Kuro library"), maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { anyFilePicker.launch(vaultDocMimeTypes) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("vault_empty_import_btn")
                                ) {
                                    Icon(Icons.Default.UploadFile, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.t("Archivos del dispositivo", "Device files"), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(164.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 96.dp + LocalFloatingGlassDockBottomPadding.current
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            val isSelected = item.id in selectedIds
                            var menuOpen by remember { mutableStateOf(false) }

                            // Decode encrypted thumbnail safely on background Dispatcher (fixes UI jank / main-thread OOM crash)
                            val decodedBmp by produceState<ImageBitmap?>(initialValue = null, item.id, isUnlocked) {
                                value = if (isUnlocked && item.encryptedThumbName != null) {
                                    withContext(Dispatchers.Default) {
                                        runCatching {
                                            loadThumbBytes(item)?.let { bytes ->
                                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                            }
                                        }.getOrNull()
                                    }
                                } else {
                                    null
                                }
                            }

                            Surface(
                                color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.34f) else kuro.bgCard,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .border(
                                        width = if (isSelected) 1.75.dp else 1.dp,
                                        color = if (isSelected) kuro.accent else kuro.border,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (selectionMode) {
                                                toggleSelection(item.id)
                                            } else {
                                                onOpenItem(item)
                                            }
                                        },
                                        onLongClick = {
                                            selectionMode = true
                                            selectedIds = selectedIds + item.id
                                        }
                                    )
                                    .testTag("vault_item_${item.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(4f / 3f)
                                            .background(kuro.bgElevated)
                                    ) {
                                        val bmp = decodedBmp
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .then(if (!isUnlocked) Modifier.blur(24.dp) else Modifier)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (item.contentType == PrivateContentType.VIDEO) Icons.Default.Movie else Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = null,
                                                tint = kuro.accent,
                                                modifier = Modifier.align(Alignment.Center).size(36.dp)
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.50f))
                                                    )
                                                )
                                        )
                                        if (selectionMode) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                contentDescription = if (isSelected) s.t("Seleccionado", "Selected") else s.t("No seleccionado", "Not selected"),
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                item.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${item.formatExt.uppercase()} · ${Formatter.formatShortFileSize(context, item.originalSizeBytes)}",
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
                                                    onClick = { menuOpen = true },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Default.MoreVert, s.t("Opciones", "Options"), tint = kuro.textMuted)
                                                }
                                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                                    DropdownMenuItem(
                                                        text = { Text(s.t("Abrir", "Open")) },
                                                        leadingIcon = { Icon(Icons.Default.LockOpen, null, tint = kuro.accent) },
                                                        onClick = {
                                                            menuOpen = false
                                                            onOpenItem(item)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(s.t("Renombrar", "Rename")) },
                                                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                        onClick = {
                                                            menuOpen = false
                                                            renameTarget = item
                                                            renameText = item.title
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(s.t("Mover a", "Move to")) },
                                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accent) },
                                                        onClick = {
                                                            menuOpen = false
                                                            selectedIds = setOf(item.id)
                                                            showMoveDialog = true
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(s.t("Eliminar", "Delete"), color = kuro.danger) },
                                                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = kuro.danger) },
                                                        onClick = {
                                                            menuOpen = false
                                                            singleDeleteTarget = item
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
                    onClick = { showAddSourceDialog = true },
                    containerColor = kuro.accent,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            start = 16.dp,
                            top = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current
                        )
                        .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                        .testTag("vault_fab_import")
                ) {
                    Icon(Icons.Default.Add, contentDescription = s.t("Añadir contenido al baúl privado", "Add content to private vault"))
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Nueva carpeta privada", "New private folder"), color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    singleLine = true,
                    label = { Text(s.t("Nombre", "Name")) },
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
            title = { Text(s.t("¿Eliminar carpeta \"${folder.name}\"?", "Delete folder \"${folder.name}\"?"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Los archivos cifrados permanecerán seguros en la raíz del baúl privado.",
                        "Encrypted files will remain safe in the private vault root."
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
            title = { Text(s.t("Renombrar elemento privado", "Rename private item"), color = kuro.textPrimary) },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRenameItem(target.id, renameText.trim())
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(s.t("Guardar", "Save")) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) } }
        )
    }

    singleDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { singleDeleteTarget = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar \"${target.title}\"?", "Delete \"${target.title}\"?"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Se destruirá permanentemente el archivo cifrado del baúl privado.",
                        "The encrypted file in the private vault will be permanently destroyed."
                    ),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItems(setOf(target.id))
                        selectedIds = selectedIds - target.id
                        singleDeleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Eliminar", "Delete")) }
            },
            dismissButton = {
                TextButton(onClick = { singleDeleteTarget = null }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) }
            }
        )
    }

    if (showMoveDialog) {
        val selectedItems = items.filter { it.id in selectedIds }
        val hasVideoItems = selectedItems.any { it.contentType == PrivateContentType.VIDEO }
        val hasLibraryDocs = selectedItems.any { it.contentType != PrivateContentType.VIDEO }

        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Mover ${selectedIds.size} elemento(s) a...", "Move ${selectedIds.size} item(s) to..."), color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(s.t("Carpetas privadas", "Private folders"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.accent)
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onMoveItems(selectedIds, null)
                                showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                            }
                    ) {
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(s.t("Baúl Privado · Sin carpeta (Raíz)", "Private Vault · No folder (Root)"), color = kuro.textPrimary)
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
                                    onMoveItems(selectedIds, f.id)
                                    showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Folder, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Text(f.name, color = kuro.textPrimary)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        s.t("Mover fuera del baúl (Biblioteca normal)", "Move out of vault (Standard library)"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textSecondary
                    )

                    if (hasVideoItems) {
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onMoveVaultItemsToNormal(selectedIds, null)
                                    showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                }
                                .testTag("vault_move_out_videos_root")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.VideoLibrary, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Text(
                                    if (hasLibraryDocs) {
                                        s.t("Biblioteca normal (Vídeos Raíz + Lecturas)", "Standard library (Videos Root + Reads)")
                                    } else {
                                        s.t("Vídeos normal (Sin carpeta)", "Standard Videos (No folder)")
                                    },
                                    color = kuro.textPrimary
                                )
                            }
                        }
                        videoFolders.forEach { vf ->
                            Surface(
                                color = kuro.bgElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveVaultItemsToNormal(selectedIds, vf.id)
                                        showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.VideoLibrary, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Text("${s.tabVideos} · ${vf.name}", color = kuro.textPrimary)
                                }
                            }
                        }
                    } else if (hasLibraryDocs) {
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onMoveVaultItemsToNormal(selectedIds, null)
                                    showMoveDialog = false; selectionMode = false; selectedIds = emptySet()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Text(s.t("Mover a Biblioteca normal", "Move to standard Library"), color = kuro.textPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text(s.t("Cerrar", "Close"), color = kuro.textSecondary) } }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Eliminar ${selectedIds.size} elemento(s)", "Delete ${selectedIds.size} item(s)"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Se destruirán los archivos cifrados seleccionados del baúl privado.",
                        "Selected encrypted files in the private vault will be permanently deleted."
                    ),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItems(selectedIds)
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Eliminar", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { showBatchDeleteConfirm = false }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) } }
        )
    }

    if (showAddSourceDialog) {
        AlertDialog(
            onDismissRequest = { showAddSourceDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Añadir al Baúl Privado", "Add to Private Vault"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        s.t(
                            "Elige si quieres cifrar obras que ya están en Kuro Library o importar archivos nuevos.",
                            "Choose whether to encrypt works already in your Kuro Library or import new files."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                    Surface(
                        color = kuro.accentSubtle.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .border(1.dp, kuro.accent.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showAddSourceDialog = false
                                showLibraryPickerDialog = true
                            }
                            .testTag("vault_add_library_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.CollectionsBookmark, null, tint = kuro.accent)
                            Column {
                                Text(s.t("Desde biblioteca Kuro", "From Kuro library"), fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text(
                                    s.t("Mangas, libros EPUB/PDF y vídeos existentes", "Existing manga, EPUB/PDF books, and videos"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showAddSourceDialog = false
                                anyFilePicker.launch(vaultDocMimeTypes)
                            }
                            .testTag("vault_add_device_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, null, tint = kuro.accent)
                            Column {
                                Text(s.t("Archivos del dispositivo", "Device files"), fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text(
                                    s.t("Importar EPUB, PDF, CBZ o imágenes nuevas", "Import EPUB, PDF, CBZ, or new images"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddSourceDialog = false }) { Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary) }
            }
        )
    }

    if (showLibraryPickerDialog) {
        AddFromLibraryToVaultDialog(
            libraryMangas = libraryMangas,
            libraryVideos = libraryVideos,
            folders = folders,
            initialFolderId = selectedFolderId,
            onDismiss = { showLibraryPickerDialog = false },
            onConfirmMove = { mangaIds, videoIds, targetFolderId ->
                if (mangaIds.isNotEmpty()) onMoveMangasToVault(mangaIds, targetFolderId)
                if (videoIds.isNotEmpty()) onMoveVideosToVault(videoIds, targetFolderId)
                showLibraryPickerDialog = false
            }
        )
    }
}

@Composable
private fun AddFromLibraryToVaultDialog(
    libraryMangas: List<MangaItem>,
    libraryVideos: List<VideoItem>,
    folders: List<PrivateVaultFolder>,
    initialFolderId: String?,
    onDismiss: () -> Unit,
    onConfirmMove: (mangaIds: Set<String>, videoIds: Set<String>, targetFolderId: String?) -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf("all") } // all, manga, books, videos
    var selectedMangaIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedVideoIds by remember { mutableStateOf(emptySet<String>()) }
    var targetFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }

    val filteredMangas = remember(libraryMangas, search, filterTab) {
        if (filterTab == "videos") emptyList()
        else libraryMangas.filter { m ->
            val isBook = m.format.isTextOrPdfBook
            val matchesTab = when (filterTab) {
                "manga" -> !isBook
                "books" -> isBook
                else -> true
            }
            val matchesQuery = search.isBlank() ||
                m.title.contains(search, ignoreCase = true) ||
                m.author.contains(search, ignoreCase = true)
            matchesTab && matchesQuery
        }
    }

    val filteredVideos = remember(libraryVideos, search, filterTab) {
        if (filterTab != "all" && filterTab != "videos") emptyList()
        else libraryVideos.filter { v ->
            search.isBlank() || v.title.contains(search, ignoreCase = true)
        }
    }

    val totalSelected = selectedMangaIds.size + selectedVideoIds.size

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Mover desde biblioteca al Baúl", "Move from library to Vault"), color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(s.t("Buscar título o autor...", "Search title or author...")) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_library_search_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tabs = listOf(
                        "all" to s.allLabel,
                        "manga" to "Mangas",
                        "books" to s.t("Libros", "Books"),
                        "videos" to s.tabVideos
                    )
                    items(tabs, key = { it.first }) { (key, label) ->
                        KuroHairlineChip(
                            label = label,
                            selected = filterTab == key,
                            onClick = { filterTab = key }
                        )
                    }
                }

                if (folders.isNotEmpty()) {
                    Text(s.t("Carpeta de destino:", "Destination folder:"), style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            KuroHairlineChip(
                                label = s.t("Raíz", "Root"),
                                selected = targetFolderId == null,
                                onClick = { targetFolderId = null }
                            )
                        }
                        items(folders, key = { it.id }) { folder ->
                            KuroHairlineChip(
                                label = folder.name,
                                selected = targetFolderId == folder.id,
                                onClick = { targetFolderId = folder.id }
                            )
                        }
                    }
                }

                if (filteredMangas.isEmpty() && filteredVideos.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().height(120.dp)
                    ) {
                        Text(
                            s.t("No hay elementos disponibles en la biblioteca con este filtro.", "No library items available for this filter."),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                    ) {
                        items(filteredMangas, key = { "m_${it.id}" }) { manga ->
                            val checked = manga.id in selectedMangaIds
                            val typeTag = if (manga.format.isTextOrPdfBook) s.t("Libro", "Book") else "Manga"
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (checked) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgElevated)
                                    .clickable {
                                        selectedMangaIds = if (checked) selectedMangaIds - manga.id else selectedMangaIds + manga.id
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedMangaIds = if (checked) selectedMangaIds - manga.id else selectedMangaIds + manga.id
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = manga.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$typeTag · ${manga.format.ext.uppercase()} · ${manga.pageCount} ${s.t("pág.", "p.")}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                        items(filteredVideos, key = { "v_${it.id}" }) { video ->
                            val checked = video.id in selectedVideoIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (checked) kuro.accentSubtle.copy(alpha = 0.35f) else kuro.bgElevated)
                                    .clickable {
                                        selectedVideoIds = if (checked) selectedVideoIds - video.id else selectedVideoIds + video.id
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedVideoIds = if (checked) selectedVideoIds - video.id else selectedVideoIds + video.id
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${s.t("Vídeo", "Video")} · ${Formatter.formatShortFileSize(context, video.fileSize)}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = totalSelected > 0,
                onClick = { onConfirmMove(selectedMangaIds, selectedVideoIds, targetFolderId) },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                modifier = Modifier.testTag("vault_library_confirm_move_btn")
            ) {
                Text(s.t("Cifrar y mover ($totalSelected)", "Encrypt & move ($totalSelected)"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
            }
        }
    )
}

@Composable
private fun VaultSetupGate(
    onInitializePassword: suspend (CharArray, CharArray) -> Result<Unit>,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showChars by remember { mutableStateOf(false) }
    var acknowledgedLoss by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(0.85.dp, kuro.accent.copy(alpha = 0.30f), RoundedCornerShape(24.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(kuro.accent.copy(alpha = 0.11f), Color.Transparent)
                        )
                    )
                    .padding(22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(kuro.accent.copy(alpha = 0.24f), kuro.accentSecondary.copy(alpha = 0.14f))
                                )
                            )
                            .border(0.85.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(15.dp))
                    ) {
                        Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(24.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.t("Configurar Baúl Privado", "Set up Private Vault"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text(
                            s.t("CIFRADO LOCAL AES-256-GCM", "LOCAL AES-256-GCM ENCRYPTION"),
                            fontFamily = KuroMonoFont,
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.accent
                        )
                    }
                }

                Surface(
                    color = kuro.warning.copy(alpha = 0.09f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(0.75.dp, kuro.warning.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Default.Warning, null, tint = kuro.warning, modifier = Modifier.size(18.dp))
                        Text(
                            s.t(
                                "Aviso de seguridad: Kuro no guarda copias de tu contraseña ni existen claves por defecto. Si la olvidas, el contenido cifrado NO podrá recuperarse salvo borrando los datos de la app.",
                                "Security notice: Kuro does not store copies of your password and there are no default keys. If you forget it, encrypted content CANNOT be recovered except by clearing app data."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.warning
                        )
                    }
                }

                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; errorMsg = null },
                    label = { Text(s.t("Contraseña o PIN (mín. 4 caracteres)", "Password or PIN (min. 4 characters)")) },
                    singleLine = true,
                    visualTransformation = if (showChars) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showChars = !showChars }, modifier = Modifier.size(48.dp)) {
                            Icon(if (showChars) Icons.Default.VisibilityOff else Icons.Default.Visibility, s.t("Mostrar/ocultar", "Show/hide"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_password_input")
                )

                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; errorMsg = null },
                    label = { Text(s.t("Confirmar contraseña", "Confirm password")) },
                    singleLine = true,
                    visualTransformation = if (showChars) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_confirm_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { acknowledgedLoss = !acknowledgedLoss }
                ) {
                    Checkbox(checked = acknowledgedLoss, onCheckedChange = { acknowledgedLoss = it })
                    Text(
                        s.t(
                            "Entiendo que no existe recuperación si olvido la contraseña.",
                            "I understand there is no recovery if I forget the password."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }

                errorMsg?.let { Text(it, color = kuro.danger, style = MaterialTheme.typography.bodySmall) }

                Button(
                    onClick = {
                        if (!acknowledgedLoss) {
                            errorMsg = s.t("Confirma que comprendes la política de contraseña irreversible.", "Confirm that you understand the irreversible password policy.")
                            return@Button
                        }
                        scope.launch {
                            val res = onInitializePassword(pass.toCharArray(), confirm.toCharArray())
                            res.onFailure { errorMsg = it.message ?: s.t("Error al configurar contraseña", "Error setting up password") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("vault_setup_submit_btn")
                ) {
                    Text(s.t("Crear contraseña y activar baúl", "Create password & activate vault"), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun VaultUnlockGate(
    onUnlock: suspend (CharArray) -> Boolean,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var showChars by remember { mutableStateOf(false) }
    var wrongPass by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .border(0.85.dp, kuro.accent.copy(alpha = 0.30f), RoundedCornerShape(24.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(kuro.accent.copy(alpha = 0.12f), Color.Transparent)
                        )
                    )
                    .padding(24.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(kuro.accent.copy(alpha = 0.24f), kuro.accentSecondary.copy(alpha = 0.14f))
                            )
                        )
                        .border(0.85.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                ) {
                    Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(30.dp))
                }
                Text(s.t("Biblioteca Privada Bloqueada", "Private Library Locked"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text(
                    s.t(
                        "Las portadas y títulos están cifrados y ocultos. Introduce tu clave personal para desbloquear.",
                        "Covers and titles are encrypted and hidden. Enter your personal password to unlock."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; wrongPass = false },
                    label = { Text(s.t("Contraseña privada", "Private password")) },
                    singleLine = true,
                    visualTransformation = if (showChars) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showChars = !showChars }, modifier = Modifier.size(48.dp)) {
                            Icon(if (showChars) Icons.Default.VisibilityOff else Icons.Default.Visibility, s.t("Mostrar/ocultar", "Show/hide"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_unlock_password_input")
                )
                if (wrongPass) {
                    Text(s.t("Contraseña incorrecta.", "Incorrect password."), color = kuro.danger, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        scope.launch {
                            val ok = onUnlock(pass.toCharArray())
                            if (!ok) wrongPass = true else pass = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("vault_unlock_submit_btn")
                ) {
                    Text(s.t("Desbloquear", "Unlock"), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
