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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VideoLibrary
import com.example.data.model.MangaItem
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
import com.example.data.model.SupportedFormat
import com.example.data.model.VideoFolder
import com.example.data.model.VideoItem
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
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
            .background(kuro.bgBase)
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

            // Shielded Vault Header
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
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
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (selectionMode) "${selectedIds.size} selec." else "Baúl Privado (${filtered.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "AES-256-GCM · Aislado de galería",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!selectionMode) {
                            IconButton(
                                onClick = { selectionMode = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.CheckBox, "Seleccionar múltiples", tint = kuro.textSecondary)
                            }
                        }
                        IconButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.CreateNewFolder, "Nueva carpeta", tint = kuro.accent)
                        }
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(11.dp))
                                .clip(RoundedCornerShape(11.dp))
                                .clickable(onClick = onLockVault)
                                .testTag("vault_lock_now_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(15.dp), tint = kuro.accent)
                                Text(
                                    text = "Bloquear",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = kuro.textPrimary
                                )
                            }
                        }
                    }
                }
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
                            text = "${selectedIds.size}/${filtered.size} elemento(s)",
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
                                Icon(Icons.Default.SelectAll, "Seleccionar todo", tint = kuro.textPrimary)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showMoveDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.DriveFileMove, "Mover a carpeta", tint = kuro.accent)
                            }
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchDeleteConfirm = true },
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

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedTypeFilter == null,
                        onClick = { selectedTypeFilter = null },
                        label = { Text("Todo", maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = kuro.accentSubtle,
                            selectedLabelColor = kuro.accent
                        )
                    )
                }
                val typeLabels = listOf(
                    PrivateContentType.VIDEO to "Vídeos",
                    PrivateContentType.MANGA to "Manga/CBZ",
                    PrivateContentType.BOOK to "Libros",
                    PrivateContentType.DOCUMENT to "PDF/Docs",
                    PrivateContentType.IMAGE to "Imágenes"
                )
                items(typeLabels, key = { it.first.name }) { (type, lbl) ->
                    FilterChip(
                        selected = selectedTypeFilter == type,
                        onClick = { selectedTypeFilter = if (selectedTypeFilter == type) null else type },
                        label = { Text(lbl, maxLines = 1, softWrap = false) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = kuro.accentSubtle,
                            selectedLabelColor = kuro.accent
                        )
                    )
                }
            }

            if (folders.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedFolderId == null,
                            onClick = { selectedFolderId = null },
                            label = { Text("Todas las carpetas", maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            )
                        )
                    }
                    items(folders, key = { it.id }) { f ->
                        val isSelected = selectedFolderId == f.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFolderId = if (isSelected) null else f.id },
                            leadingIcon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(16.dp)) },
                            label = { Text(f.name, maxLines = 1, softWrap = false) },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Eliminar carpeta",
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { deleteFolderTarget = f }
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
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (filtered.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().padding(32.dp)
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
                                        .size(60.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(kuro.accentSubtle)
                                ) {
                                    Icon(Icons.Default.LockOpen, null, tint = kuro.accent, modifier = Modifier.size(32.dp))
                                }
                                Text("Baúl privado vacío", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                                Text(
                                    "Mueve mangas, cómics, libros EPUB/PDF o vídeos ya guardados en tu biblioteca, o importa archivos nuevos desde tu dispositivo.",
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
                                    Text("Desde biblioteca Kuro", maxLines = 1, softWrap = false)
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
                                    Text("Archivos del dispositivo", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(164.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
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
                                                        colors = listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                                    )
                                                )
                                        )
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.78f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                        ) {
                                            Text(
                                                item.formatExt.uppercase(),
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                        if (selectionMode) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                contentDescription = if (isSelected) "Seleccionado" else "No seleccionado",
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
                                                Formatter.formatShortFileSize(context, item.originalSizeBytes),
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        if (!selectionMode) {
                                            Box {
                                                IconButton(
                                                    onClick = { menuOpen = true },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Default.MoreVert, "Opciones", tint = kuro.textMuted)
                                                }
                                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                                    DropdownMenuItem(
                                                        text = { Text("Abrir") },
                                                        leadingIcon = { Icon(Icons.Default.LockOpen, null, tint = kuro.accent) },
                                                        onClick = {
                                                            menuOpen = false
                                                            onOpenItem(item)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Renombrar") },
                                                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                        onClick = {
                                                            menuOpen = false
                                                            renameTarget = item
                                                            renameText = item.title
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Mover a") },
                                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null, tint = kuro.accent) },
                                                        onClick = {
                                                            menuOpen = false
                                                            selectedIds = setOf(item.id)
                                                            showMoveDialog = true
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Eliminar", color = kuro.danger) },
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
                        .padding(16.dp)
                        .defaultMinSize(minWidth = 56.dp, minHeight = 56.dp)
                        .testTag("vault_fab_import")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Añadir contenido al baúl privado")
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Nueva carpeta privada", color = kuro.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    singleLine = true,
                    label = { Text("Nombre") },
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
            text = { Text("Los archivos cifrados permanecerán seguros en la raíz del baúl privado.", color = kuro.textSecondary) },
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
            title = { Text("Renombrar elemento privado", color = kuro.textPrimary) },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        onRenameItem(target.id, renameText.trim())
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar", color = kuro.textSecondary) } }
        )
    }

    singleDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { singleDeleteTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar \"${target.title}\"?", color = kuro.textPrimary) },
            text = { Text("Se destruirá permanentemente el archivo cifrado del baúl privado.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItems(setOf(target.id))
                        selectedIds = selectedIds - target.id
                        singleDeleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { singleDeleteTarget = null }) { Text("Cancelar", color = kuro.textSecondary) }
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
            title = { Text("Mover ${selectedIds.size} elemento(s) a...", color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("Carpetas privadas", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.accent)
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
                            Text("Baúl Privado · Sin carpeta (Raíz)", color = kuro.textPrimary)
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
                    Text("Mover fuera del baúl (Biblioteca normal)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textSecondary)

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
                                    if (hasLibraryDocs) "Biblioteca normal (Vídeos Raíz + Lecturas)" else "Vídeos normal (Sin carpeta)",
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
                                    Text("Vídeos · ${vf.name}", color = kuro.textPrimary)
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
                                Text("Mover a Biblioteca normal", color = kuro.textPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Cerrar", color = kuro.textSecondary) } }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar ${selectedIds.size} elemento(s)", color = kuro.textPrimary) },
            text = { Text("Se destruirán los archivos cifrados seleccionados del baúl privado.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItems(selectedIds)
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("Cancelar", color = kuro.textSecondary) } }
        )
    }

    if (showAddSourceDialog) {
        AlertDialog(
            onDismissRequest = { showAddSourceDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Añadir al Baúl Privado", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Elige si quieres cifrar obras que ya están en Kuro Library o importar archivos nuevos.",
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
                                Text("Desde biblioteca Kuro", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text("Mangas, libros EPUB/PDF y vídeos existentes", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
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
                                Text("Archivos del dispositivo", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                Text("Importar EPUB, PDF, CBZ o imágenes nuevas", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddSourceDialog = false }) { Text("Cancelar", color = kuro.textSecondary) }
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
        title = { Text("Mover desde biblioteca al Baúl", color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Buscar título o autor...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_library_search_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tabs = listOf(
                        "all" to "Todo",
                        "manga" to "Mangas",
                        "books" to "Libros",
                        "videos" to "Vídeos"
                    )
                    items(tabs, key = { it.first }) { (key, label) ->
                        FilterChip(
                            selected = filterTab == key,
                            onClick = { filterTab = key },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            )
                        )
                    }
                }

                if (folders.isNotEmpty()) {
                    Text("Carpeta de destino:", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = targetFolderId == null,
                                onClick = { targetFolderId = null },
                                label = { Text("Raíz", maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
                            )
                        }
                        items(folders, key = { it.id }) { folder ->
                            FilterChip(
                                selected = targetFolderId == folder.id,
                                onClick = { targetFolderId = folder.id },
                                label = { Text(folder.name, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                )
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
                            "No hay elementos disponibles en la biblioteca con este filtro.",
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
                            val typeTag = if (manga.format.isTextOrPdfBook) "Libro" else "Manga"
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
                                        text = "$typeTag · ${manga.format.ext.uppercase()} · ${manga.pageCount} pág.",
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
                                        text = "Vídeo · ${Formatter.formatShortFileSize(context, video.fileSize)}",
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
                Text("Cifrar y mover ($totalSelected)")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = kuro.textSecondary)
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
            color = kuro.bgCard,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(22.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(kuro.accentSubtle)
                    ) {
                        Icon(Icons.Default.Lock, null, tint = kuro.accent)
                    }
                    Column {
                        Text("Configurar Baúl Privado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text("Cifrado local AES-256-GCM", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                    }
                }

                Surface(
                    color = kuro.warning.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.border(1.dp, kuro.warning.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Default.Warning, null, tint = kuro.warning)
                        Text(
                            "Aviso de seguridad: Kuro no guarda copias de tu contraseña ni existen claves por defecto. Si la olvidas, el contenido cifrado NO podrá recuperarse salvo borrando los datos de la app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.warning
                        )
                    }
                }

                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; errorMsg = null },
                    label = { Text("Contraseña o PIN (mín. 4 caracteres)") },
                    singleLine = true,
                    visualTransformation = if (showChars) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showChars = !showChars }, modifier = Modifier.size(48.dp)) {
                            Icon(if (showChars) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Mostrar/ocultar")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_password_input")
                )

                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; errorMsg = null },
                    label = { Text("Confirmar contraseña") },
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
                        "Entiendo que no existe recuperación si olvido la contraseña.",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textSecondary
                    )
                }

                errorMsg?.let { Text(it, color = kuro.danger, style = MaterialTheme.typography.bodySmall) }

                Button(
                    onClick = {
                        if (!acknowledgedLoss) {
                            errorMsg = "Confirma que comprendes la política de contraseña irreversible."
                            return@Button
                        }
                        scope.launch {
                            val res = onInitializePassword(pass.toCharArray(), confirm.toCharArray())
                            res.onFailure { errorMsg = it.message ?: "Error al configurar contraseña" }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("vault_setup_submit_btn")
                ) {
                    Text("Crear contraseña y activar baúl", maxLines = 1, softWrap = false)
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .blur(26.dp)
                .padding(16.dp)
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(140.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.accent.copy(alpha = 0.22f))
                )
            }
        }

        Surface(
            color = kuro.bgCard.copy(alpha = 0.96f),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(kuro.accentSubtle)
                ) {
                    Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(32.dp))
                }
                Text("Biblioteca Privada Bloqueada", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                Text(
                    "Las portadas y títulos están cifrados y ocultos. Introduce tu clave personal para desbloquear.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it; wrongPass = false },
                    label = { Text("Contraseña privada") },
                    singleLine = true,
                    visualTransformation = if (showChars) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showChars = !showChars }, modifier = Modifier.size(48.dp)) {
                            Icon(if (showChars) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Mostrar/ocultar")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_unlock_password_input")
                )
                if (wrongPass) {
                    Text("Contraseña incorrecta.", color = kuro.danger, style = MaterialTheme.typography.bodySmall)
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
                    Text("Desbloquear", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
