package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.Collection
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.MangaItem
import com.example.data.model.PrivateVaultFolder
import com.example.data.model.ViewMode
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.components.MangaCard
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedName
import com.example.ui.theme.t
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    mangas: List<MangaItem>,
    viewMode: ViewMode,
    hasActiveQueryOrFilter: Boolean,
    onClearFilters: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    incompleteMangaIds: Set<String> = emptySet(),
    activeShelf: String = "all",
    onShelfChange: (String) -> Unit = {},
    collections: List<Collection> = emptyList(),
    onTranslate: ((MangaItem) -> Unit)? = null,
    onTranslateExternalBook: () -> Unit = {},
    onOpenWordBridgeCloud: () -> Unit = {},
    onOpenAutoManga: () -> Unit = {},
    onOpenAutoNovel: () -> Unit = {},
    onOpenEnhancer: () -> Unit = {},
    onEnhanceItem: ((MangaItem) -> Unit)? = null,
    onBatchFavorite: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onBatchAssignCollections: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    vaultConfigured: Boolean = false,
    vaultUnlocked: Boolean = false,
    vaultFolders: List<PrivateVaultFolder> = emptyList(),
    onMoveToVault: (Set<String>, String?) -> Unit = { _, _ -> },
    onUnlockVault: suspend (CharArray) -> Boolean = { false },
    onGoToPrivateVault: () -> Unit = {},
    onSaveToDevice: ((MangaItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val scope = rememberCoroutineScope()

    val normalizedShelf = when (activeShelf) {
        "manga", "books" -> activeShelf
        else -> "all"
    }

    val displayList = remember(mangas, normalizedShelf) {
        when (normalizedShelf) {
            "manga" -> mangas.filter { !it.format.isTextOrPdfBook }
            "books" -> mangas.filter { it.format.isTextOrPdfBook }
            else -> mangas
        }
    }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showBatchCollectionDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var moveVaultIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var inlineVaultPass by remember { mutableStateOf("") }
    var inlineShowPass by remember { mutableStateOf(false) }
    var inlineVaultError by remember { mutableStateOf(false) }

    fun toggleSelect(manga: MangaItem) {
        selectedIds = if (manga.id in selectedIds) selectedIds - manga.id else selectedIds + manga.id
        if (selectedIds.isEmpty()) selectionMode = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (LocalLiquidGlassActive.current) Modifier else Modifier.background(kuro.bgBase))
    ) {
        LibrarySectionSwitcherStrip(
            activeSection = normalizedShelf,
            onSelectSection = onShelfChange
        )

        // Vibe-coded section header + accent capsule + select toggle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(30.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(kuro.accent, kuro.accentSecondary)
                            )
                        )
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = when (normalizedShelf) {
                            "books" -> s.t("Libros", "Books")
                            "manga" -> "Manga"
                            else -> s.t("Tu biblioteca", "Your library")
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = s.t(
                            "${displayList.size} ${if (displayList.size == 1) "TÍTULO" else "TÍTULOS"}",
                            "${displayList.size} ${if (displayList.size == 1) "TITLE" else "TITLES"}"
                        ),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent.copy(alpha = 0.85f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (displayList.isNotEmpty()) {
                Surface(
                    color = if (selectionMode) kuro.accent else kuro.bgSurface,
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .border(
                            0.75.dp,
                            if (selectionMode) kuro.accent else kuro.border.copy(alpha = 0.72f),
                            RoundedCornerShape(13.dp)
                        )
                        .clip(RoundedCornerShape(13.dp))
                        .clickable {
                            selectionMode = !selectionMode
                            if (!selectionMode) selectedIds = emptySet()
                        }
                        .testTag("library_multiselect_toggle")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checklist,
                            contentDescription = s.t("Selección múltiple", "Multi-select"),
                            tint = if (selectionMode) Color.White else kuro.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (selectionMode) s.t("Listo", "Done") else s.t("Seleccionar", "Select"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectionMode) Color.White else kuro.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Clean single-elevation horizontal action bar
        if (!selectionMode) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                if ((normalizedShelf == "manga" || normalizedShelf == "all") && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                    item {
                        LibraryToolPill(
                            icon = Icons.Default.CloudDownload,
                            label = "Manga URL",
                            accent = kuro.accent,
                            highlighted = true,
                            onClick = onOpenAutoManga,
                            testTag = "library_manga_url_download_btn"
                        )
                    }
                }
                if (normalizedShelf == "books" || normalizedShelf == "all") {
                    item {
                        LibraryToolPill(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            label = s.t("Novela URL", "Novel URL"),
                            accent = kuro.infoAccent,
                            highlighted = normalizedShelf == "books",
                            onClick = onOpenAutoNovel,
                            testTag = "library_novel_url_download_btn"
                        )
                    }
                }
                if (normalizedShelf == "manga" || normalizedShelf == "all") {
                    item {
                        LibraryToolPill(
                            icon = Icons.Default.AutoAwesome,
                            label = s.t("Mejorar HD", "HD Enhance"),
                            accent = kuro.accentSecondary,
                            onClick = onOpenEnhancer,
                            testTag = "library_enhancer_btn"
                        )
                    }
                }
                if (normalizedShelf == "books" || normalizedShelf == "all") {
                    item {
                        LibraryToolPill(
                            icon = Icons.Default.Translate,
                            label = s.t("Traducir archivo", "Translate file"),
                            accent = kuro.success,
                            onClick = onTranslateExternalBook,
                            testTag = "library_translate_external_btn"
                        )
                    }
                    item {
                        LibraryToolPill(
                            icon = Icons.Default.CloudQueue,
                            label = "WordBridge",
                            accent = kuro.accent,
                            onClick = onOpenWordBridgeCloud,
                            testTag = "library_wordbridge_cloud_btn"
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectionMode) {
            Surface(
                color = kuro.bgSurface,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(0.75.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                ) {
                    Text(
                        text = s.t("${selectedIds.size} selec.", "${selectedIds.size} sel."),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = kuro.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == displayList.size) {
                                    emptySet()
                                } else {
                                    displayList.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.SelectAll, s.t("Seleccionar todo", "Select all"), tint = kuro.textPrimary)
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = {
                                val allFav = displayList.filter { it.id in selectedIds }.all { it.isFavorite }
                                onBatchFavorite(selectedIds, !allFav)
                                selectionMode = false
                                selectedIds = emptySet()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Favorite, s.t("Favoritos", "Favorites"), tint = if (selectedIds.isNotEmpty()) kuro.warning else kuro.textMuted)
                        }
                        if (collections.isNotEmpty()) {
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchCollectionDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, s.t("Mover a colección", "Move to collection"), tint = if (selectedIds.isNotEmpty()) kuro.accent else kuro.textMuted)
                            }
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { moveVaultIds = selectedIds },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("library_batch_move_vault_btn")
                        ) {
                            Icon(Icons.Default.Lock, s.t("Mover a Baúl Privado", "Move to Private Vault"), tint = if (selectedIds.isNotEmpty()) kuro.accent else kuro.textMuted)
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { showBatchDeleteConfirm = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, s.t("Eliminar selección", "Delete selection"), tint = if (selectedIds.isNotEmpty()) kuro.danger else kuro.textMuted)
                        }
                        IconButton(
                            onClick = { selectionMode = false; selectedIds = emptySet() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Close, s.t("Cancelar selección", "Cancel selection"), tint = kuro.textMuted)
                        }
                    }
                }
            }
        }

        if (mangas.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                KuroEmptyStateCard(
                    icon = Icons.Default.SearchOff,
                    title = if (hasActiveQueryOrFilter) s.noMatchesTitle else s.emptyLibraryTitle,
                    subtitle = if (hasActiveQueryOrFilter) s.noMatchesDesc else s.emptyLibraryDesc,
                    primaryLabel = if (!hasActiveQueryOrFilter && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                        if (normalizedShelf == "books") s.t("Novela URL", "Novel URL") else "Manga URL"
                    } else null,
                    onPrimary = if (!hasActiveQueryOrFilter && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                        { if (normalizedShelf == "books") onOpenAutoNovel() else onOpenAutoManga() }
                    } else null,
                    secondaryLabel = if (hasActiveQueryOrFilter) s.resetFilters else s.importFilesBtn,
                    onSecondary = if (hasActiveQueryOrFilter) onClearFilters else onOpenImport
                )
            }
            return@Column
        }

        if (displayList.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                KuroEmptyStateCard(
                    icon = if (normalizedShelf == "books") Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                    title = if (normalizedShelf == "books") s.t("Sin libros EPUB o PDF en esta vista", "No EPUB or PDF books in this view") else s.t("Sin mangas ni cómics en esta vista", "No manga or comics in this view"),
                    subtitle = s.t("Prueba otro filtro o descarga directamente desde una URL.", "Try another filter or download directly from a URL."),
                    primaryLabel = when {
                        normalizedShelf == "manga" && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL -> s.t("Descargar manga URL", "Download manga URL")
                        normalizedShelf == "books" -> s.t("Novela URL", "Novel URL")
                        else -> null
                    },
                    onPrimary = when {
                        normalizedShelf == "manga" && KuroFeatureFlags.ENABLE_AUTO_MANGA_URL -> onOpenAutoManga
                        normalizedShelf == "books" -> onOpenAutoNovel
                        else -> null
                    },
                    secondaryLabel = s.t("Ver todo", "View all"),
                    onSecondary = { onShelfChange("all") },
                    accent = if (normalizedShelf == "books") kuro.infoAccent else kuro.accent
                )
            }
            return@Column
        }

        AnimatedContent(
            targetState = viewMode,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "library_view_mode",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { mode ->
            if (mode == ViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp + LocalFloatingGlassDockBottomPadding.current),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayList, key = { it.id }, contentType = { "manga_list_card" }) { manga ->
                        MangaCard(
                            manga = manga,
                            viewMode = ViewMode.LIST,
                            onOpen = { item -> if (selectionMode) toggleSelect(item) else onOpenDetails(item) },
                            onRead = onRead,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            onAddToCollection = onAddToCollection,
                            isOfflineIncomplete = manga.id in incompleteMangaIds,
                            onTranslate = onTranslate,
                            onEnhance = onEnhanceItem,
                            onMoveToVault = { item -> moveVaultIds = setOf(item.id) },
                            onSaveToDevice = onSaveToDevice,
                            selectionMode = selectionMode,
                            isSelected = manga.id in selectedIds,
                            onLongSelect = { item ->
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            }
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val minCardWidth = if (mode == ViewMode.GRID_COMPACT) 128.dp else 164.dp
                    val columns = (maxWidth / minCardWidth).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp + LocalFloatingGlassDockBottomPadding.current),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayList, key = { it.id }, contentType = { "manga_grid_card" }) { manga ->
                            MangaCard(
                                manga = manga,
                                viewMode = mode,
                                onOpen = { item -> if (selectionMode) toggleSelect(item) else onOpenDetails(item) },
                                onRead = onRead,
                                onToggleFavorite = onToggleFavorite,
                                onToggleRead = onToggleRead,
                                onEdit = onEdit,
                                onDelete = onDelete,
                                onAddToCollection = onAddToCollection,
                                isOfflineIncomplete = manga.id in incompleteMangaIds,
                                onTranslate = onTranslate,
                                onEnhance = onEnhanceItem,
                                onMoveToVault = { item -> moveVaultIds = setOf(item.id) },
                                onSaveToDevice = onSaveToDevice,
                                selectionMode = selectionMode,
                                isSelected = manga.id in selectedIds,
                                onLongSelect = { item ->
                                    selectionMode = true
                                    selectedIds = selectedIds + item.id
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBatchCollectionDialog) {
        var pickedCols by remember { mutableStateOf(emptySet<String>()) }
        AlertDialog(
            onDismissRequest = { showBatchCollectionDialog = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Añadir ${selectedIds.size} obra(s) a colecciones", "Add ${selectedIds.size} item(s) to collections"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    collections.forEach { col ->
                        val checked = col.id in pickedCols
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    pickedCols = if (checked) pickedCols - col.id else pickedCols + col.id
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    pickedCols = if (checked) pickedCols - col.id else pickedCols + col.id
                                }
                            )
                            Text(col.localizedName(s), color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pickedCols.isNotEmpty(),
                    onClick = {
                        onBatchAssignCollections(selectedIds, pickedCols)
                        showBatchCollectionDialog = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(s.t("Aplicar", "Apply")) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchCollectionDialog = false }) {
                    Text(s.cancel, color = kuro.textSecondary)
                }
            }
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
                        "Se eliminarán las obras seleccionadas de la biblioteca (y sus copias internas locales).",
                        "Selected items (and their local internal copies) will be deleted from your library."
                    ),
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onBatchDelete(selectedIds)
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text(s.cancel, color = kuro.textSecondary)
                }
            }
        )
    }

    if (moveVaultIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = {
                moveVaultIds = emptySet()
                inlineVaultPass = ""
                inlineVaultError = false
            },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Mover ${moveVaultIds.size} obra(s) al Baúl Privado", "Move ${moveVaultIds.size} item(s) to Private Vault"), color = kuro.textPrimary) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        !vaultConfigured -> {
                            Text(
                                s.t(
                                    "El Baúl Privado aún no tiene contraseña configurada. Configúralo en Privado para cifrar y proteger mangas y libros.",
                                    "The Private Vault does not have a password configured yet. Set it up in Private to encrypt and protect manga and books."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Button(
                                onClick = {
                                    moveVaultIds = emptySet()
                                    onGoToPrivateVault()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.t("Configurar Privado", "Configure Vault"))
                            }
                        }
                        !vaultUnlocked -> {
                            Text(
                                s.t(
                                    "Desbloquea el baúl privado para elegir la carpeta de destino:",
                                    "Unlock the Private Vault to choose the destination folder:"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            OutlinedTextField(
                                value = inlineVaultPass,
                                onValueChange = { inlineVaultPass = it; inlineVaultError = false },
                                label = { Text(s.t("Contraseña privada", "Vault password")) },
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
                                Text(s.t("Desbloquear baúl", "Unlock vault"))
                            }
                        }
                        else -> {
                            Text(
                                s.t(
                                    "Se cifrarán copias locales AES-256-GCM y se retirarán de la biblioteca normal.",
                                    "Local copies will be encrypted with AES-256-GCM and removed from the public library."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Surface(
                                color = kuro.accentSubtle.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onMoveToVault(moveVaultIds, null)
                                        moveVaultIds = emptySet()
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    }
                                    .testTag("library_move_vault_root")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Default.Shield, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Text(s.t("Baúl Privado (Raíz)", "Private Vault (Root)"), color = kuro.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            vaultFolders.forEach { vf ->
                                Surface(
                                    color = kuro.accentSubtle.copy(alpha = 0.30f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .border(1.dp, kuro.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onMoveToVault(moveVaultIds, vf.id)
                                            moveVaultIds = emptySet()
                                            selectionMode = false
                                            selectedIds = emptySet()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Default.Lock, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Text(s.t("Privado · ${vf.name}", "Private · ${vf.name}"), color = kuro.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { moveVaultIds = emptySet() }) {
                    Text(s.close, color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun LibraryToolPill(
    icon: ImageVector,
    label: String,
    accent: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (highlighted) accent.copy(alpha = 0.14f) else kuro.bgSurface,
        shape = RoundedCornerShape(13.dp),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .border(
                0.75.dp,
                if (highlighted) accent.copy(alpha = 0.52f) else kuro.border.copy(alpha = 0.72f),
                RoundedCornerShape(13.dp)
            )
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(accent.copy(alpha = if (highlighted) 0.10f else 0.04f), Color.Transparent)
                    )
                )
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
