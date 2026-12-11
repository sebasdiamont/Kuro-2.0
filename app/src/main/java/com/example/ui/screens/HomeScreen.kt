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
    val booksCount = remember(mangas) { mangas.count { it.format == SupportedFormat.EPUB || it.format == SupportedFormat.PDF } }
    val comicsCount = remember(mangas) { mangas.count { it.format != SupportedFormat.EPUB && it.format != SupportedFormat.PDF } }
    val collectionCounts = remember(mangas, collections) {
        collections.associate { col ->
            col.id to mangas.count { it.collections.contains(col.id) || (col.id == "favorites" && it.isFavorite) }
        }
    }

    if (mangas.isEmpty()) {
        LazyColumn(
            contentPadding = PaddingValues(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent),
                        radius = 700f
                    )
                )
        ) {
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(172.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_library_empty_1796813518999),
                            contentDescription = "Biblioteca vacía",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(kuro.accentSubtle)
                            .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "讀 · KURO LIBRARY 2.0",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = s.emptyHomeTitle,
                        style = MaterialTheme.typography.headlineMedium,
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
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onOpenImport,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("empty_home_import_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(s.importLocalFiles, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
                    }
                }
            }
            item {
                HomeLaunchpadGrid(
                    comicsCount = 0,
                    booksCount = 0,
                    activeDownloadsCount = activeDownloadsCount,
                    pausedDownloadsCount = pausedDownloadsCount,
                    onSelectShelfAndOpenLibrary = onSelectShelfAndOpenLibrary,
                    onNavigateTab = onNavigateTab
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Live Downloads Hub Banner if active or paused tasks exist
        if (activeDownloadsCount > 0 || pausedDownloadsCount > 0) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onNavigateTab(NavTab.DOWNLOADS) }
                        .testTag("home_downloads_pulse")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .background(Brush.horizontalGradient(listOf(kuro.accent.copy(alpha = 0.16f), Color.Transparent)))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Descargas y traducción en 2do plano",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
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
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Spotlight Continue Reading Hero Card (Editorial Kuro 2.0)
        if (heroManga != null) {
            item {
                val heroProgress by animateFloatAsState(
                    targetValue = heroManga.progressPercent / 100f,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "hero_progress"
                )
                SectionHeader(
                    title = if (continueReading.isNotEmpty()) s.continueReading else s.featuredReading,
                    icon = Icons.Default.Schedule,
                    actionText = s.viewLibrary,
                    onAction = { onNavigateTab(NavTab.LIBRARY) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(22.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.30f), RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenDetails(heroManga) }
                        .testTag("hero_continue_card")
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            kuro.accent.copy(alpha = 0.20f),
                                            kuro.accentSecondary.copy(alpha = 0.08f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            MangaCoverImage(
                                coverPath = heroManga.coverPath,
                                title = heroManga.title,
                                modifier = Modifier
                                    .width(94.dp)
                                    .height(136.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            val heroIsBook = heroManga.format == SupportedFormat.EPUB || heroManga.format == SupportedFormat.PDF
                            val heroAccent = if (heroIsBook) kuro.infoAccent else kuro.accent
                            Column(modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(heroAccent.copy(alpha = 0.2f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "${heroManga.format.ext.uppercase()} · ${heroManga.genre}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = heroAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = heroManga.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = heroManga.author,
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
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "${if (heroManga.format == SupportedFormat.EPUB) "Cap." else "Pág."} ${heroManga.currentPage}/${heroManga.pageCount} (${heroManga.progressPercent}%)",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Button(
                                        onClick = { onRead(heroManga) },
                                        colors = ButtonDefaults.buttonColors(containerColor = heroAccent),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 40.dp).testTag("hero_read_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(s.readBtn, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Architectural Telemetry Strip + 3x2 Quick Launchpad Grid
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OverviewPill(
                    label = s.inReading,
                    value = "$readingCount",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    tint = kuro.accent,
                    modifier = Modifier.weight(1f)
                )
                OverviewPill(
                    label = s.completed,
                    value = "$completedCount",
                    icon = Icons.Default.CheckCircle,
                    tint = kuro.success,
                    modifier = Modifier.weight(1f)
                )
                OverviewPill(
                    label = "Total",
                    value = "${mangas.size}",
                    icon = Icons.Default.FolderSpecial,
                    tint = kuro.infoAccent,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            HomeLaunchpadGrid(
                comicsCount = comicsCount,
                booksCount = booksCount,
                activeDownloadsCount = activeDownloadsCount,
                pausedDownloadsCount = pausedDownloadsCount,
                onSelectShelfAndOpenLibrary = onSelectShelfAndOpenLibrary,
                onNavigateTab = onNavigateTab
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            ) {
                CompactShortcutChip(Icons.Default.CollectionsBookmark, s.seriesTitle) { onNavigateTab(NavTab.SERIES) }
                CompactShortcutChip(Icons.Default.FolderSpecial, s.collectionsTitle) { onNavigateTab(NavTab.COLLECTIONS) }
                CompactShortcutChip(Icons.Default.History, s.historyTitle) { onNavigateTab(NavTab.HISTORY) }
            }
        }

        // Recently Added Horizontal Strip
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
                                .width(146.dp)
                                .animateItem()
                        )
                    }
                }
            }
        }

        // Favorites Horizontal Strip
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
                                .width(146.dp)
                                .animateItem()
                        )
                    }
                }
            }
        }

        // Quick Collections Strip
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
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .width(172.dp)
                                .animateItem()
                                .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    onOpenCollection(col.id)
                                    onNavigateTab(NavTab.COLLECTIONS)
                                }
                                .testTag("home_collection_${col.id}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .background(
                                        Brush.linearGradient(
                                            listOf(colColor.copy(alpha = 0.14f), Color.Transparent)
                                        )
                                    )
                                    .padding(14.dp)
                            ) {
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
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count ${if (count == 1) s.titleSingular else s.titlePlural}",
                                    fontFamily = KuroMonoFont,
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
private fun HomeLaunchpadGrid(
    comicsCount: Int,
    booksCount: Int,
    activeDownloadsCount: Int,
    pausedDownloadsCount: Int,
    onSelectShelfAndOpenLibrary: (String) -> Unit,
    onNavigateTab: (NavTab) -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            LaunchpadTile(
                title = "Manga",
                subtitle = "$comicsCount obras",
                icon = Icons.Default.Collections,
                accent = kuro.accent,
                onClick = { onSelectShelfAndOpenLibrary("manga") },
                modifier = Modifier.weight(1f).testTag("home_quick_manga")
            )
            LaunchpadTile(
                title = "Libros",
                subtitle = "$booksCount EPUB/PDF",
                icon = Icons.AutoMirrored.Filled.MenuBook,
                accent = kuro.infoAccent,
                onClick = { onSelectShelfAndOpenLibrary("books") },
                modifier = Modifier.weight(1f).testTag("home_quick_books")
            )
            LaunchpadTile(
                title = "Vídeos",
                subtitle = "Reproductor",
                icon = Icons.Default.VideoLibrary,
                accent = kuro.accentSecondary,
                onClick = { onNavigateTab(NavTab.VIDEOS) },
                modifier = Modifier.weight(1f).testTag("home_quick_videos")
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            LaunchpadTile(
                title = "Privado",
                subtitle = "Baúl cifrado",
                icon = Icons.Default.Lock,
                accent = kuro.warning,
                onClick = { onNavigateTab(NavTab.PRIVATE) },
                modifier = Modifier.weight(1f).testTag("home_quick_private")
            )
            LaunchpadTile(
                title = "Zona Web",
                subtitle = "Navegador",
                icon = Icons.Default.Public,
                accent = kuro.accent,
                onClick = { onNavigateTab(NavTab.WEB) },
                modifier = Modifier.weight(1f).testTag("home_quick_web")
            )
            val dlSub = when {
                activeDownloadsCount > 0 -> "$activeDownloadsCount activas"
                pausedDownloadsCount > 0 -> "$pausedDownloadsCount en pausa"
                else -> "Gestor 2do pl."
            }
            LaunchpadTile(
                title = "Descargas",
                subtitle = dlSub,
                icon = Icons.Default.CloudDownload,
                accent = kuro.success,
                onClick = { onNavigateTab(NavTab.DOWNLOADS) },
                modifier = Modifier.weight(1f).testTag("home_quick_downloads")
            )
        }
    }
}

@Composable
private fun LaunchpadTile(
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
            .heightIn(min = 76.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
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
private fun CompactShortcutChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .heightIn(min = 42.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(icon, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun OverviewPill(
    label: String,
    value: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(tint.copy(alpha = 0.16f))
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value,
                    fontFamily = KuroMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(2.dp))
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
