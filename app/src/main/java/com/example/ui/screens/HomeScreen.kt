package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.Collection
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.SupportedFormat
import com.example.data.model.ViewMode
import com.example.ui.NavTab
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.parseHexColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    mangas: List<MangaItem>,
    collections: List<Collection>,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    onOpenImport: () -> Unit,
    onNavigateTab: (NavTab) -> Unit,
    onOpenCollection: (String) -> Unit,
    incompleteMangaIds: Set<String> = emptySet(),
    activeDownloadsCount: Int = 0,
    pausedDownloadsCount: Int = 0,
    onTranslate: ((MangaItem) -> Unit)? = null,
    onTranslateExternalBook: () -> Unit = {},
    onSelectShelfAndOpenLibrary: (String) -> Unit = { onNavigateTab(NavTab.LIBRARY) },
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    val continueReading = remember(mangas) {
        mangas.filter { it.lastReadDate > 0L || (it.currentPage > 1 && it.status != ReadingStatus.COMPLETED) }
            .sortedByDescending { it.lastReadDate }
            .take(8)
    }
    val heroManga = continueReading.firstOrNull() ?: mangas.firstOrNull()
    val recentlyAdded = remember(mangas) { mangas.sortedByDescending { it.addedDate }.take(10) }
    val favorites = remember(mangas) { mangas.filter { it.isFavorite }.take(10) }

    val readingCount = remember(mangas) { mangas.count { it.status == ReadingStatus.READING && !it.isFinished } }
    val completedCount = remember(mangas) { mangas.count { it.isFinished } }
    val booksCount = remember(mangas) { mangas.count { it.format.isTextOrPdfBook } }
    val comicsCount = remember(mangas) { mangas.count { !it.format.isTextOrPdfBook } }
    val collectionCounts = remember(mangas, collections) {
        collections.associate { col ->
            col.id to mangas.count { it.collections.contains(col.id) || (col.id == "favorites" && it.isFavorite) }
        }
    }

    if (mangas.isEmpty()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(144.dp)
                            .clip(RoundedCornerShape(28.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_library_empty_1796813518999),
                            contentDescription = "Biblioteca vacía",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = s.emptyHomeTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = s.emptyHomeDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onOpenImport,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("empty_home_import_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(s.importLocalFiles, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onTranslateExternalBook,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.heightIn(min = 50.dp)
                        ) {
                            Icon(Icons.Default.Translate, null, tint = kuro.infoAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Traducir", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
            item {
                HomeQuickAccessDock(
                    comicsCount = 0,
                    booksCount = 0,
                    activeDownloadsCount = activeDownloadsCount,
                    pausedDownloadsCount = pausedDownloadsCount,
                    seriesLabel = s.seriesTitle,
                    collectionsLabel = s.collectionsTitle,
                    historyLabel = s.historyTitle,
                    onSelectShelfAndOpenLibrary = onSelectShelfAndOpenLibrary,
                    onNavigateTab = onNavigateTab,
                    onTranslateExternalBook = onTranslateExternalBook
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier.fillMaxSize()
    ) {
        if (activeDownloadsCount > 0 || pausedDownloadsCount > 0) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onNavigateTab(NavTab.DOWNLOADS) }
                        .testTag("home_downloads_pulse")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Descargas en curso",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (activeDownloadsCount > 0) append("$activeDownloadsCount activa(s)")
                                    if (activeDownloadsCount > 0 && pausedDownloadsCount > 0) append(" · ")
                                    if (pausedDownloadsCount > 0) append("$pausedDownloadsCount en pausa")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (heroManga != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = if (continueReading.isNotEmpty()) s.continueReading else s.featuredReading,
                        icon = Icons.Default.Schedule,
                        actionText = s.viewLibrary,
                        onAction = { onNavigateTab(NavTab.LIBRARY) }
                    )
                    HeroReadingSpotlightCard(
                        heroManga = heroManga,
                        readLabel = s.readBtn,
                        onOpenDetails = { onOpenDetails(heroManga) },
                        onRead = { onRead(heroManga) }
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        InlineStatText(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            text = "$readingCount ${s.inReading.lowercase()}",
                            tint = kuro.accent
                        )
                        InlineStatText(
                            icon = Icons.Default.CheckCircle,
                            text = "$completedCount ${s.completed.lowercase()}",
                            tint = kuro.success
                        )
                        InlineStatText(
                            icon = Icons.Default.FolderSpecial,
                            text = "${mangas.size} total",
                            tint = kuro.textSecondary
                        )
                    }
                }
            }
        }

        // Single calm Quick-Access Dock keeping all sections & tools 1 tap away
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "Accesos rápidos",
                    icon = Icons.Default.CollectionsBookmark
                )
                HomeQuickAccessDock(
                    comicsCount = comicsCount,
                    booksCount = booksCount,
                    activeDownloadsCount = activeDownloadsCount,
                    pausedDownloadsCount = pausedDownloadsCount,
                    seriesLabel = s.seriesTitle,
                    collectionsLabel = s.collectionsTitle,
                    historyLabel = s.historyTitle,
                    onSelectShelfAndOpenLibrary = onSelectShelfAndOpenLibrary,
                    onNavigateTab = onNavigateTab,
                    onTranslateExternalBook = onTranslateExternalBook
                )
            }
        }

        if (recentlyAdded.isNotEmpty()) {
            item {
                SectionHeader(
                    title = s.recentlyAdded,
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    actionText = "${s.allCount} (${mangas.size})",
                    onAction = { onNavigateTab(NavTab.LIBRARY) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(recentlyAdded, key = { it.id }) { manga ->
                        MangaCard(
                            manga = manga,
                            viewMode = ViewMode.GRID_COMPACT,
                            onOpen = onOpenDetails,
                            onRead = onRead,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            onAddToCollection = onAddToCollection,
                            isOfflineIncomplete = manga.id in incompleteMangaIds,
                            onTranslate = onTranslate,
                            modifier = Modifier
                                .width(148.dp)
                                .animateItem()
                        )
                    }
                }
            }
        }

        if (favorites.isNotEmpty()) {
            item {
                SectionHeader(
                    title = s.yourFavorites,
                    icon = Icons.Default.Favorite
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(favorites, key = { "fav_${it.id}" }) { manga ->
                        MangaCard(
                            manga = manga,
                            viewMode = ViewMode.GRID_COMPACT,
                            onOpen = onOpenDetails,
                            onRead = onRead,
                            onToggleFavorite = onToggleFavorite,
                            onToggleRead = onToggleRead,
                            onEdit = onEdit,
                            onDelete = onDelete,
                            onAddToCollection = onAddToCollection,
                            isOfflineIncomplete = manga.id in incompleteMangaIds,
                            onTranslate = onTranslate,
                            modifier = Modifier
                                .width(148.dp)
                                .animateItem()
                        )
                    }
                }
            }
        }

        if (collections.isNotEmpty()) {
            item {
                SectionHeader(
                    title = s.quickCollections,
                    icon = Icons.Default.FolderSpecial,
                    actionText = s.viewAll,
                    onAction = { onNavigateTab(NavTab.COLLECTIONS) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(collections, key = { it.id }) { col ->
                        val colColor = parseHexColor(col.color, kuro.accent)
                        val count = collectionCounts[col.id] ?: 0
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .width(168.dp)
                                .animateItem()
                                .border(1.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onOpenCollection(col.id)
                                    onNavigateTab(NavTab.COLLECTIONS)
                                }
                                .testTag("home_collection_${col.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(colColor)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = col.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count ${if (count == 1) s.titleSingular else s.titlePlural}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HeroReadingSpotlightCard(
    heroManga: MangaItem,
    readLabel: String,
    onOpenDetails: () -> Unit,
    onRead: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val heroProgress by animateFloatAsState(
        targetValue = heroManga.progressPercent / 100f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hero_progress"
    )
    val heroIsBook = heroManga.format.isTextOrPdfBook
    val heroAccent = if (heroIsBook) kuro.infoAccent else kuro.accent

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, kuro.borderSubtle, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("hero_continue_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            MangaCoverImage(
                coverPath = heroManga.coverPath,
                title = heroManga.title,
                modifier = Modifier
                    .width(92.dp)
                    .height(134.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${heroManga.format.ext.uppercase()} · ${heroManga.genre}",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = heroAccent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = heroManga.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = heroManga.author.ifBlank { "Autor desconocido" },
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { heroProgress },
                    color = if (heroManga.isFinished) kuro.success else heroAccent,
                    trackColor = kuro.bgElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${if (heroManga.format.isBookFormat) "Cap." else "Pág."} ${heroManga.currentPage}/${heroManga.pageCount} (${heroManga.progressPercent}%)",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onRead,
                        colors = ButtonDefaults.buttonColors(containerColor = heroAccent),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("hero_read_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(readLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineStatText(
    icon: ImageVector,
    text: String,
    tint: Color
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = kuro.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun HomeQuickAccessDock(
    comicsCount: Int,
    booksCount: Int,
    activeDownloadsCount: Int,
    pausedDownloadsCount: Int,
    seriesLabel: String,
    collectionsLabel: String,
    historyLabel: String,
    onSelectShelfAndOpenLibrary: (String) -> Unit,
    onNavigateTab: (NavTab) -> Unit,
    onTranslateExternalBook: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val dlSub = when {
        activeDownloadsCount > 0 -> "$activeDownloadsCount activas"
        pausedDownloadsCount > 0 -> "$pausedDownloadsCount en pausa"
        else -> "Gestor"
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            QuickDockTile(
                title = "Manga",
                subtitle = "$comicsCount obras",
                icon = Icons.Default.Collections,
                accent = kuro.accent,
                onClick = { onSelectShelfAndOpenLibrary("manga") },
                modifier = Modifier.testTag("home_quick_manga")
            )
        }
        item {
            QuickDockTile(
                title = "Libros",
                subtitle = "$booksCount títulos",
                icon = Icons.AutoMirrored.Filled.MenuBook,
                accent = kuro.infoAccent,
                onClick = { onSelectShelfAndOpenLibrary("books") },
                modifier = Modifier.testTag("home_quick_books")
            )
        }
        item {
            QuickDockTile(
                title = "Traducir",
                subtitle = "Docs / Web",
                icon = Icons.Default.Translate,
                accent = kuro.infoAccent,
                onClick = onTranslateExternalBook,
                modifier = Modifier.testTag("home_quick_translate")
            )
        }
        item {
            QuickDockTile(
                title = "Vídeos",
                subtitle = "Local",
                icon = Icons.Default.VideoLibrary,
                accent = kuro.accentSecondary,
                onClick = { onNavigateTab(NavTab.VIDEOS) },
                modifier = Modifier.testTag("home_quick_videos")
            )
        }
        item {
            QuickDockTile(
                title = "Privado",
                subtitle = "Bóveda",
                icon = Icons.Default.Lock,
                accent = kuro.warning,
                onClick = { onNavigateTab(NavTab.PRIVATE) },
                modifier = Modifier.testTag("home_quick_private")
            )
        }
        item {
            QuickDockTile(
                title = "Zona Web",
                subtitle = "Navegador",
                icon = Icons.Default.Public,
                accent = kuro.accent,
                onClick = { onNavigateTab(NavTab.WEB) },
                modifier = Modifier.testTag("home_quick_web")
            )
        }
        item {
            QuickDockTile(
                title = "Descargas",
                subtitle = dlSub,
                icon = Icons.Default.CloudDownload,
                accent = kuro.success,
                onClick = { onNavigateTab(NavTab.DOWNLOADS) },
                modifier = Modifier.testTag("home_quick_downloads")
            )
        }
        item {
            QuickDockTile(
                title = seriesLabel,
                subtitle = "Sagas",
                icon = Icons.Default.CollectionsBookmark,
                accent = kuro.accent,
                onClick = { onNavigateTab(NavTab.SERIES) },
                modifier = Modifier.testTag("home_quick_series")
            )
        }
        item {
            QuickDockTile(
                title = collectionsLabel,
                subtitle = "Listas",
                icon = Icons.Default.FolderSpecial,
                accent = kuro.accentSecondary,
                onClick = { onNavigateTab(NavTab.COLLECTIONS) },
                modifier = Modifier.testTag("home_quick_collections")
            )
        }
        item {
            QuickDockTile(
                title = historyLabel,
                subtitle = "Reciente",
                icon = Icons.Default.History,
                accent = kuro.textSecondary,
                onClick = { onNavigateTab(NavTab.HISTORY) },
                modifier = Modifier.testTag("home_quick_history")
            )
        }
    }
}

@Composable
private fun QuickDockTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .width(114.dp)
            .heightIn(min = 84.dp)
            .border(1.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f))
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    icon: ImageVector,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(icon, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionText != null && onAction != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(3.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
