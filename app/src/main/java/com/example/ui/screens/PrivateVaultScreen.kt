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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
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
import com.example.data.model.PrivateContentType
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.PrivateVaultItemMeta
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
    onMoveItems: (Set<String>, String?) -> Unit = { _, _ -> }
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

    BackHandler(onBack = onBack)

    var selectedTypeFilter by remember { mutableStateOf<PrivateContentType?>(null) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<PrivateVaultItemMeta?>(null) }
    var renameText by remember { mutableStateOf("") }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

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
                if (selectedIds.isEmpty()) selectionMode = false
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectionMode) "${selectedIds.size} seleccionado(s)" else "Baúl Privado (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Cifrado local AES-256-GCM · Aislado de la biblioteca",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.CreateNewFolder, "Nueva carpeta", tint = kuro.accent)
                    }
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("vault_lock_now_btn")
                    ) {
                        Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bloquear", maxLines = 1, softWrap = false)
                    }
                }
            }

            AnimatedVisibility(visible = selectionMode && selectedIds.isNotEmpty()) {
                Surface(
                    color = kuro.accentSubtle.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, kuro.accent.copy(alpha = 0.45f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${selectedIds.size} elemento(s)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    selectedIds = if (selectedIds.size == filtered.size) {
                                        emptySet()
                                    } else {
                                        filtered.map { it.id }.toSet()
                                    }
                                    if (selectedIds.isEmpty()) selectionMode = false
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.Default.SelectAll, "Seleccionar todo", tint = kuro.textPrimary)
                            }
                            IconButton(
                                onClick = { showMoveDialog = true },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.Default.DriveFileMove, "Mover a carpeta", tint = kuro.accent)
                            }
                            IconButton(
                                onClick = { showBatchDeleteConfirm = true },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.Default.Delete, "Eliminar", tint = kuro.danger)
                            }
                            IconButton(
                                onClick = { selectionMode = false; selectedIds = emptySet() },
                                modifier = Modifier.size(44.dp)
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
                        label = { Text("Todo", maxLines = 1, softWrap = false) }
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
                        label = { Text(lbl, maxLines = 1, softWrap = false) }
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
                            label = { Text("Todas las carpetas", maxLines = 1, softWrap = false) }
                        )
                    }
                    items(folders, key = { it.id }) { f ->
                        FilterChip(
                            selected = selectedFolderId == f.id,
                            onClick = { selectedFolderId = if (selectedFolderId == f.id) null else f.id },
                            leadingIcon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(16.dp)) },
                            label = { Text(f.name, maxLines = 1, softWrap = false) },
                            trailingIcon = if (selectedFolderId == f.id) {
                                {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Eliminar carpeta",
                                        modifier = Modifier.size(16.dp).clickable {
                                            onDeleteFolder(f.id)
                                            selectedFolderId = null
                                        }
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (filtered.isEmpty()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.LockOpen, null, tint = kuro.accent, modifier = Modifier.size(52.dp))
                            Text("Baúl privado vacío", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(
                                "Añade vídeos, mangas, cómics, libros EPUB, PDF o imágenes para cifrarlos localmente y ocultarlos fuera de la biblioteca normal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Button(
                                onClick = { anyFilePicker.launch(arrayOf("*/*")) },
                                modifier = Modifier.testTag("vault_empty_import_btn")
                            ) {
                                Icon(Icons.Default.Add, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Añadir contenido privado")
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(160.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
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
                                color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.3f) else kuro.bgCard,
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
                                                modifier = Modifier.align(Alignment.Center).size(34.dp)
                                            )
                                        }
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                        ) {
                                            Text(
                                                item.formatExt.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (selectionMode) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                                contentDescription = if (isSelected) "Seleccionado" else "No seleccionado",
                                                tint = if (isSelected) kuro.accent else Color.White,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.65f))
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                item.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = kuro.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                Formatter.formatShortFileSize(context, item.originalSizeBytes),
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
                                                        text = { Text("Renombrar") },
                                                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                        onClick = {
                                                            menuOpen = false
                                                            renameTarget = item
                                                            renameText = item.title
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Mover a carpeta") },
                                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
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
                                                            onDeleteItems(setOf(item.id))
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
                    onClick = { anyFilePicker.launch(arrayOf("*/*")) },
                    containerColor = kuro.accent,
                    contentColor = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .testTag("vault_fab_import")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Añadir al baúl privado")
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
                OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it }, singleLine = true, label = { Text("Nombre") })
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.isNotBlank()) onCreateFolder(newFolderName)
                        newFolderName = ""
                        showNewFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancelar") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = kuro.bgCard,
            title = { Text("Renombrar elemento privado", color = kuro.textPrimary) },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true) },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameItem(target.id, renameText)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar") } }
        )
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Mover a carpeta privada", color = kuro.textPrimary) },
            text = {
                Column {
                    TextButton(onClick = {
                        onMoveItems(selectedIds, null)
                        showMoveDialog = false
                        selectionMode = false
                        selectedIds = emptySet()
                    }) { Text("Sin carpeta (Raíz)") }
                    folders.forEach { f ->
                        TextButton(onClick = {
                            onMoveItems(selectedIds, f.id)
                            showMoveDialog = false
                            selectionMode = false
                            selectedIds = emptySet()
                        }) { Text(f.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMoveDialog = false }) { Text("Cerrar") } }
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
            dismissButton = { TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("Cancelar") } }
        )
    }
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

    Box(contentAlignment = Alignment.Center, modifier = modifier.padding(20.dp)) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(18.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Lock, null, tint = kuro.accent)
                    Text("Configurar Baúl Privado", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                }

                Surface(
                    color = kuro.warning.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Default.Warning, null, tint = kuro.warning)
                        Text(
                            "Aviso de seguridad: Kuro no guarda copias de tu contraseña ni existen claves por defecto. Si la olvidas, el contenido cifrado NO podrá recuperarse salvo desinstalando o borrando los datos de la app.",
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
                        IconButton(onClick = { showChars = !showChars }) {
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
                    modifier = Modifier.clickable { acknowledgedLoss = !acknowledgedLoss }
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
                    modifier = Modifier.fillMaxWidth().testTag("vault_setup_submit_btn")
                ) {
                    Text("Crear contraseña y activar baúl")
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

    Box(contentAlignment = Alignment.Center, modifier = modifier.padding(20.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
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
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, kuro.border, RoundedCornerShape(18.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(44.dp))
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
                        IconButton(onClick = { showChars = !showChars }) {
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
                    modifier = Modifier.fillMaxWidth().testTag("vault_unlock_submit_btn")
                ) {
                    Text("Desbloquear")
                }
            }
        }
    }
}
