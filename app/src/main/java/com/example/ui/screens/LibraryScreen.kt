package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
import com.example.ui.components.MangaCard
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

private enum class LibraryMediaTab { ALL, MANGA, BOOKS }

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
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var mediaTab by remember { mutableStateOf(LibraryMediaTab.ALL) }

    val mangaCount = remember(mangas) { mangas.count { it.format != SupportedFormat.EPUB } }
    val booksCount = remember(mangas) { mangas.count { it.format == SupportedFormat.EPUB } }
    val displayList = remember(mangas, mediaTab) {
        when (mediaTab) {
            LibraryMediaTab.ALL -> mangas
            LibraryMediaTab.MANGA -> mangas.filter { it.format != SupportedFormat.EPUB }
            LibraryMediaTab.BOOKS -> mangas.filter { it.format == SupportedFormat.EPUB }
        }
    }

    if (mangas.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("library_empty_action")
                ) {
                    Text(if (hasActiveQueryOrFilter) s.resetFilters else s.importFilesBtn)
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Segmented Shelf Switcher: All | Manga & Comics | Books (EPUB)
        Surface(
            color = kuro.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(0.5.dp, kuro.border)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                listOf(
                    Triple(LibraryMediaTab.ALL, "Todo (${mangas.size})", Icons.Default.FolderSpecial),
                    Triple(LibraryMediaTab.MANGA, "Manga ($mangaCount)", Icons.Default.Collections),
                    Triple(LibraryMediaTab.BOOKS, "Libros ($booksCount)", Icons.AutoMirrored.Filled.MenuBook)
                ).forEach { (tab, label, icon) ->
                    val selected = mediaTab == tab
                    val accentColor = if (tab == LibraryMediaTab.BOOKS) kuro.infoAccent else kuro.accent
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) accentColor.copy(alpha = 0.16f) else kuro.bgElevated)
                            .border(
                                1.dp,
                                if (selected) accentColor else kuro.border,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { mediaTab = tab }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("library_segment_${tab.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) accentColor else kuro.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) accentColor else kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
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
                        imageVector = if (mediaTab == LibraryMediaTab.BOOKS) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Collections,
                        contentDescription = null,
                        tint = kuro.textMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (mediaTab == LibraryMediaTab.BOOKS) "Sin libros EPUB en esta vista" else "Sin mangas ni cómics en esta vista",
                        style = MaterialTheme.typography.titleSmall,
                        color = kuro.textPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { mediaTab = LibraryMediaTab.ALL },
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Ver toda la biblioteca")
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
                            onOpen = onOpenDetails,
                            onRead = onRead,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            onAddToCollection = onAddToCollection,
                            isOfflineIncomplete = manga.id in incompleteMangaIds,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val minCardWidth = if (mode == ViewMode.GRID_COMPACT) 128.dp else 166.dp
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
                                onOpen = onOpenDetails,
                                onRead = onRead,
                                onToggleFavorite = onToggleFavorite,
                                onToggleRead = onToggleRead,
                                onEdit = onEdit,
                                onDelete = onDelete,
                                onAddToCollection = onAddToCollection,
                                isOfflineIncomplete = manga.id in incompleteMangaIds,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }
}
