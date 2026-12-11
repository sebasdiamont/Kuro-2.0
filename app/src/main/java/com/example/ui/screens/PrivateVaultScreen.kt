package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.launch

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
    onBack: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onBack)

    var selectedTypeFilter by remember { mutableStateOf<PrivateContentType?>(null) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<PrivateVaultItemMeta?>(null) }
    var renameText by remember { mutableStateOf("") }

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
            // First-time mandatory PIN/password creation with clear irreversible loss notice
            VaultSetupGate(
                onInitializePassword = onInitializePassword,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else if (!isUnlocked) {
            // Locked gate with blurred/obscured placeholder preview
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column {
                    Text(
                        "Baúl Privado (${filtered.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        "Cifrado local AES-256-GCM · Aislado de la biblioteca pública",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, "Nueva carpeta", tint = kuro.accent)
                    }
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("vault_lock_now_btn")
                    ) {
                        Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bloquear")
                    }
                }
            }

            // Type filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedTypeFilter == null,
                        onClick = { selectedTypeFilter = null },
                        label = { Text("Todo") }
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
                        label = { Text(lbl) }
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
                            label = { Text("Todas las carpetas") }
                        )
                    }
                    items(folders, key = { it.id }) { f ->
                        FilterChip(
                            selected = selectedFolderId == f.id,
                            onClick = { selectedFolderId = if (selectedFolderId == f.id) null else f.id },
                            leadingIcon = { Icon(Icons.Default.Folder, null, modifier = Modifier.size(16.dp)) },
                            label = { Text(f.name) }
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
                            var thumbBytes by remember(item.id) { mutableStateOf<ByteArray?>(null) }
                            var menuOpen by remember { mutableStateOf(false) }

                            LaunchedEffect(item.id, isUnlocked) {
                                if (isUnlocked && item.encryptedThumbName != null) {
                                    thumbBytes = loadThumbBytes(item)
                                }
                            }

                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenItem(item) }
                                    .testTag("vault_item_${item.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(4f / 3f)
                                            .background(kuro.bgElevated)
                                    ) {
                                        val bmp = remember(thumbBytes) {
                                            thumbBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                                        }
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
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
                                        Box {
                                            IconButton(onClick = { menuOpen = true }) {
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
            title = { Text("Nueva carpeta privada") },
            text = {
                OutlinedTextField(value = newFolderName, onValueChange = { newFolderName = it }, singleLine = true)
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
            title = { Text("Renombrar elemento privado") },
            text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    onRenameItem(target.id, renameText)
                    renameTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancelar") } }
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
        // Blurred obscured backdrop cards simulating locked vault covers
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
