package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Link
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
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.ViewMode
import com.example.ui.NavTab
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.parseHexColor

private data class HomeLibrarySummary(
    val continueReading: List<MangaItem>,
    val recentlyAdded: List<MangaItem>,
    val favorites: List<MangaItem>,
    val readingCount: Int,
    val completedCount: Int,
    val booksCount: Int,
    val comicsCount: Int,
    val collectionCounts: Map<String, Int>
)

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
    onOpenAutoManga: () -> Unit = {},
    onOpenAutoNovel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    val summary = remember(mangas, collections) {
        val continueList = ArrayList<MangaItem>(16)
        val favList = ArrayList<MangaItem>(10)
        var readingCount = 0
        var completedCount = 0
        var booksCount = 0
        var comicsCount = 0
        val colCounts = HashMap<String, Int>(collections.size)
        collections.forEach { colCounts[it.id] = 0 }

        for (m in mangas) {
            if (m.lastReadDate > 0L || (m.currentPage > 1 && m.status != ReadingStatus.COMPLETED)) {
                continueList.add(m)
            }
            if (m.isFavorite) {
                if (favList.size < 10) favList.add(m)
                if (colCounts.containsKey("favorites")) {
                    colCounts["favorites"] = (colCounts["favorites"] ?: 0) + 1
                }
            }
            val finished = m.isFinished
            if (m.status == ReadingStatus.READING && !finished) readingCount++
            if (finished) completedCount++
            if (m.format.isTextOrPdfBook) booksCount++ else comicsCount++
            for (cid in m.collections) {
                if (colCounts.containsKey(cid) && !(cid == "favorites" && m.isFavorite)) {
                    colCounts[cid] = (colCounts[cid] ?: 0) + 1
                }
            }
        }
        continueList.sortByDescending { it.lastReadDate }
        val continueReading = if (continueList.size > 8) continueList.subList(0, 8).toList() else continueList
        val recentlyAdded = mangas.sortedByDescending { it.addedDate }.take(10)
        HomeLibrarySummary(
            continueReading = continueReading,
            recentlyAdded = recentlyAdded,
            favorites = favList,
            readingCount = readingCount,
            completedCount = completedCount,
            booksCount = booksCount,
            comicsCount = comicsCount,
            collectionCounts = colCounts
        )
    }
    val continueReading = summary.continueReading
    val heroManga = continueReading.firstOrNull() ?: mangas.firstOrNull()
    val recentlyAdded = summary.recentlyAdded
    val favorites = summary.favorites
    val readingCount = summary.readingCount
    val completedCount = summary.completedCount
    val booksCount = summary.booksCount
    val comicsCount = summary.comicsCount
    val collectionCounts = summary.collectionCounts

    if (mangas.isEmpty()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .border(1.dp, kuro.border.copy(alpha = 0.8f), RoundedCornerShape(26.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .background(
                                Brush.verticalGradient(
                                    listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent)
                                )
                            )
                            .padding(22.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(26.dp))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_library_empty_1796813518999),
                                contentDescription = "Biblioteca vacía",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = s.emptyHomeTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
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
                    }
                }
            }

            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                ) {
                    SectionHeader(
                        title = if (s.isEnglish) "Start in 1 tap" else "Empieza en 1 toque",
                        icon = Icons.Default.Link
                    )
                    HomeStudioActionGrid(
                        onOpenAutoManga = onOpenAutoManga,
                        onOpenAutoNovel = onOpenAutoNovel,
                        onOpenImport = onOpenImport,
                        onTranslateExternalBook = onTranslateExternalBook,
                        onOpenWeb = { onNavigateTab(NavTab.WEB) }
                    )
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
                    onNavigateTab = onNavigateTab
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier.fillMaxSize()
    ) {
        if (activeDownloadsCount > 0 || pausedDownloadsCount > 0) {
            item {
                Surface(
                    color = kuro.accentSubtle.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onNavigateTab(NavTab.DOWNLOADS) }
                        .testTag("home_downloads_pulse")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(kuro.accent)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Descargas activas",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (activeDownloadsCount > 0) append("$activeDownloadsCount en progreso")
                                    if (activeDownloadsCount > 0 && pausedDownloadsCount > 0) append(" · ")
                                    if (pausedDownloadsCount > 0) append("$pausedDownloadsCount pausada(s)")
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
                    HeroReadingSpotlightCard(
                        heroManga = heroManga,
                        eyebrow = if (continueReading.isNotEmpty()) s.continueReading.uppercase() else s.featuredReading.uppercase(),
                        readLabel = s.readBtn,
                        onOpenDetails = { onOpenDetails(heroManga) },
                        onRead = { onRead(heroManga) }
                    )
                    Text(
                        text = "$readingCount leyendo · $completedCount leídas · ${mangas.size} total",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    HomeCompactActionPill(
                        label = "Importar",
                        icon = Icons.Default.Add,
                        accent = kuro.accent,
                        onClick = onOpenImport,
                        modifier = Modifier.testTag("empty_home_import_button")
                    )
                }
                if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                    item {
                        HomeCompactActionPill(
                            label = "Manga URL",
                            icon = Icons.Default.Collections,
                            accent = kuro.accent,
                            onClick = onOpenAutoManga,
                            modifier = Modifier.testTag("home_action_manga_url")
                        )
                    }
                }
                item {
                    HomeCompactActionPill(
                        label = "Novela URL",
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        accent = kuro.infoAccent,
                        onClick = onOpenAutoNovel,
                        modifier = Modifier.testTag("home_action_novel_url")
                    )
                }
                item {
                    HomeCompactActionPill(
                        label = "Traducir",
                        icon = Icons.Default.Translate,
                        accent = kuro.success,
                        onClick = onTranslateExternalBook,
                        modifier = Modifier.testTag("home_action_translate")
                    )
                }
                item {
                    HomeCompactActionPill(
                        label = "Zona Web",
                        icon = Icons.Default.Public,
                        accent = kuro.accentSecondary,
                        onClick = { onNavigateTab(NavTab.WEB) },
                        modifier = Modifier.testTag("home_action_web")
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = if (s.isEnglish) "Spaces" else "Espacios",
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
                    onNavigateTab = onNavigateTab
                )
            }
        }

        if (recentlyAdded.isNotEmpty()) {
            item {
                SectionHeader(
                    title = s.recentlyAdded,
                    icon = Icons.Default.Schedule,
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
                                .width(164.dp)
                                .animateItem()
                                .border(1.dp, colColor.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    onOpenCollection(col.id)
                                    onNavigateTab(NavTab.COLLECTIONS)
                                }
                                .testTag("home_collection_${col.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(26.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeStudioActionGrid(
    onOpenAutoManga: () -> Unit,
    onOpenAutoNovel: () -> Unit,
    onOpenImport: () -> Unit,
    onTranslateExternalBook: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val kuro = LocalKuroColors.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        maxItemsInEachRow = 2,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
            StudioActionCard(
                title = "Manga por URL",
                subtitle = "Elegir capítulos y bajar",
                icon = Icons.Default.Collections,
                accent = kuro.accent,
                highlighted = true,
                onClick = onOpenAutoManga,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_action_manga_url")
            )
        } else {
            StudioActionCard(
                title = "Navegador Web",
                subtitle = "Capturar capítulos",
                icon = Icons.Default.Public,
                accent = kuro.accent,
                highlighted = true,
                onClick = onOpenWeb,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_action_web")
            )
        }
        StudioActionCard(
            title = "Novela por URL",
            subtitle = "EPUB + traducción",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = kuro.infoAccent,
            highlighted = false,
            onClick = onOpenAutoNovel,
            modifier = Modifier
                .weight(1f)
                .testTag("home_action_novel_url")
        )
        StudioActionCard(
            title = "Importar archivos",
            subtitle = "CBZ, EPUB, PDF, carpetas",
            icon = Icons.Default.Add,
            accent = kuro.accentSecondary,
            highlighted = false,
            onClick = onOpenImport,
            modifier = Modifier
                .weight(1f)
                .testTag("empty_home_import_button")
        )
        StudioActionCard(
            title = "Traducir libro",
            subtitle = "EPUB o PDF local",
            icon = Icons.Default.Translate,
            accent = kuro.success,
            highlighted = false,
            onClick = onTranslateExternalBook,
            modifier = Modifier
                .weight(1f)
                .testTag("home_action_translate")
        )
    }
}

@Composable
private fun StudioActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (highlighted) kuro.accentSubtle.copy(alpha = 0.55f) else kuro.bgCard,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .heightIn(min = 82.dp)
            .border(
                width = if (highlighted) 1.4.dp else 1.dp,
                color = if (highlighted) kuro.accent.copy(alpha = 0.65f) else kuro.border.copy(alpha = 0.7f),
                shape = RoundedCornerShape(20.dp)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = if (highlighted) 0.24f else 0.14f))
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeCompactActionPill(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = CircleShape,
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(1.dp, kuro.border.copy(alpha = 0.75f), CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(17.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun HeroReadingSpotlightCard(
    heroManga: MangaItem,
    eyebrow: String,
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
        shape = RoundedCornerShape(26.dp),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, heroAccent.copy(alpha = 0.30f), RoundedCornerShape(26.dp))
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("hero_continue_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(heroAccent.copy(alpha = 0.14f), Color.Transparent)
                    )
                )
                .padding(16.dp)
        ) {
            MangaCoverImage(
                coverPath = heroManga.coverPath,
                title = heroManga.title,
                modifier = Modifier
                    .width(96.dp)
                    .height(142.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, kuro.border.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = eyebrow,
                    fontFamily = KuroMonoFont,
                    fontSize = 10.sp,
                    letterSpacing = 0.9.sp,
                    fontWeight = FontWeight.Bold,
                    color = heroAccent,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = heroManga.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = kuro.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(heroManga.author.ifBlank { "Autor desconocido" })
                        append(" · ")
                        append(heroManga.format.ext.uppercase())
                    },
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
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${if (heroManga.format.isBookFormat) "Cap." else "Pág."} ${heroManga.currentPage}/${heroManga.pageCount}",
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
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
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
private fun HomeQuickAccessDock(
    comicsCount: Int,
    booksCount: Int,
    activeDownloadsCount: Int,
    pausedDownloadsCount: Int,
    seriesLabel: String,
    collectionsLabel: String,
    historyLabel: String,
    onSelectShelfAndOpenLibrary: (String) -> Unit,
    onNavigateTab: (NavTab) -> Unit
) {
    val kuro = LocalKuroColors.current
    val dlSub = when {
        activeDownloadsCount > 0 -> "$activeDownloadsCount activas"
        pausedDownloadsCount > 0 -> "$pausedDownloadsCount pausa"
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
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .width(112.dp)
            .heightIn(min = 82.dp)
            .border(1.dp, kuro.border.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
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
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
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
