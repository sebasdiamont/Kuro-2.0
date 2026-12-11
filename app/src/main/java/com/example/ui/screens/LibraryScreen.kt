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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Collection
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
import com.example.ui.components.MangaCard
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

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
    onBatchFavorite: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onBatchAssignCollections: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onBatchDelete: (Set<String>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    val normalizedShelf = when (activeShelf) {
        "manga", "books" -> activeShelf
        else -> "all"
    }

    val displayList = remember(mangas, normalizedShelf) {
        when (normalizedShelf) {
            "manga" -> mangas.filter {
                it.format == SupportedFormat.CBZ ||
                    it.format == SupportedFormat.ZIP ||
                    it.format == SupportedFormat.FOLDER ||
                    it.format == SupportedFormat.IMAGE
            }
            "books" -> mangas.filter {
                it.format == SupportedFormat.EPUB || it.format == SupportedFormat.PDF
            }
            else -> mangas
        }
    }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    var showBatchCollectionDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    fun toggleSelect(manga: MangaItem) {
        selectedIds = if (manga.id in selectedIds) selectedIds - manga.id else selectedIds + manga.id
        if (selectedIds.isEmpty()) selectionMode = false
    }

    Column(modifier = modifier.fillMaxSize()) {
        LibrarySectionSwitcherStrip(
            activeSection = normalizedShelf,
            onSelectSection = onShelfChange
        )

        // Shelf status & quick actions bar (count, Select mode, External EPUB/PDF Translate on Books/All)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = when (normalizedShelf) {
                    "books" -> "${displayList.size} libro(s) EPUB / PDF"
                    "manga" -> "${displayList.size} manga / cómic(s)"
                    else -> "${displayList.size} obra(s) visibles"
                },
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (normalizedShelf == "books" || normalizedShelf == "all") {
                    OutlinedButton(
                        onClick = onTranslateExternalBook,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("library_translate_external_btn")
                    ) {
                        Icon(Icons.Default.Translate, null, tint = kuro.infoAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Traducir EPUB/PDF",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (displayList.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            selectionMode = !selectionMode
                            if (!selectionMode) selectedIds = emptySet()
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("library_multiselect_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checklist,
                            contentDescription = "Selección múltiple",
                            tint = if (selectionMode) kuro.accent else kuro.textSecondary
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = selectionMode) {
            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${selectedIds.size} seleccionado(s)",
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
                            Icon(Icons.Default.SelectAll, "Seleccionar todo", tint = kuro.textPrimary)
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
                            Icon(Icons.Default.Favorite, "Favoritos", tint = if (selectedIds.isNotEmpty()) kuro.warning else kuro.textMuted)
                        }
                        if (collections.isNotEmpty()) {
                            IconButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchCollectionDialog = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, "Mover a colección", tint = if (selectedIds.isNotEmpty()) kuro.accent else kuro.textMuted)
                            }
                        }
                        IconButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { showBatchDeleteConfirm = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Delete, "Eliminar selección", tint = if (selectedIds.isNotEmpty()) kuro.danger else kuro.textMuted)
                        }
                        IconButton(
                            onClick = { selectionMode = false; selectedIds = emptySet() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Close, "Cancelar selección", tint = kuro.textMuted)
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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.SearchOff,
                        contentDescription = s.noMatchesTitle,
                        tint = kuro.textMuted,
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (hasActiveQueryOrFilter) s.noMatchesTitle else s.emptyLibraryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = kuro.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (hasActiveQueryOrFilter) s.noMatchesDesc else s.emptyLibraryDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = if (hasActiveQueryOrFilter) onClearFilters else onOpenImport,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_empty_action")
                    ) {
                        Text(if (hasActiveQueryOrFilter) s.resetFilters else s.importFilesBtn, maxLines = 1, softWrap = false)
                    }
                }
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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (normalizedShelf == "books") Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                        contentDescription = null,
                        tint = kuro.textMuted,
                        modifier = Modifier.size(46.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (normalizedShelf == "books") "Sin libros EPUB o PDF en esta vista" else "Sin mangas ni cómics en esta vista",
                        style = MaterialTheme.typography.titleSmall,
                        color = kuro.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onShelfChange("all") },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Ver toda la biblioteca", maxLines = 1, softWrap = false)
                        }
                        if (normalizedShelf == "books") {
                            OutlinedButton(
                                onClick = onTranslateExternalBook,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Traducir externo", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
            return@Column
        }

        AnimatedContent(
            targetState = viewMode,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "library_view_mode",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { mode ->
            if (mode == ViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayList, key = { it.id }) { manga ->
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
                            selectionMode = selectionMode,
                            isSelected = manga.id in selectedIds,
                            onLongSelect = { item ->
                                selectionMode = true
                                selectedIds = selectedIds + item.id
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val minCardWidth = if (mode == ViewMode.GRID_COMPACT) 132.dp else 168.dp
                    val columns = (maxWidth / minCardWidth).toInt().coerceIn(2, 6)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayList, key = { it.id }) { manga ->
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
                                selectionMode = selectionMode,
                                isSelected = manga.id in selectedIds,
                                onLongSelect = { item ->
                                    selectionMode = true
                                    selectedIds = selectedIds + item.id
                                },
                                modifier = Modifier.animateItem()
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
            title = { Text("Añadir ${selectedIds.size} obra(s) a colecciones", color = kuro.textPrimary) },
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
                            Text(col.name, color = kuro.textPrimary, style = MaterialTheme.typography.bodyMedium)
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
                ) { Text("Aplicar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchCollectionDialog = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            containerColor = kuro.bgCard,
            title = { Text("Eliminar ${selectedIds.size} elemento(s)", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se eliminarán las obras seleccionadas de la biblioteca (y sus copias internas locales).",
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
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text("Cancelar", color = kuro.textSecondary)
                }
            }
        )
    }
}
