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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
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
    val booksCount = remember(mangas) { mangas.count { it.format == SupportedFormat.EPUB } }
    val comicsCount = remember(mangas) { mangas.count { it.format != SupportedFormat.EPUB } }
    val collectionCounts = remember(mangas, collections) {
        collections.associate { col ->
            col.id to mangas.count { it.collections.contains(col.id) || (col.id == "favorites" && it.isFavorite) }
        }
    }

    if (mangas.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(kuro.accent.copy(alpha = 0.14f), Color.Transparent),
                        radius = 700f
                    )
                )
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(196.dp)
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
                Spacer(modifier = Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(kuro.accentSubtle)
                        .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "讀 · KURO LIBRARY",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = s.emptyHomeTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = s.emptyHomeDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(26.dp))
                Button(
                    onClick = onOpenImport,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("empty_home_import_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(s.importLocalFiles, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { onNavigateTab(NavTab.VIDEOS) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_quick_videos")
                    ) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = kuro.accent)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Vídeos", color = kuro.textPrimary)
                    }
                    OutlinedButton(
                        onClick = { onNavigateTab(NavTab.PRIVATE) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("home_quick_private")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = kuro.accentSecondary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Privado", color = kuro.textPrimary)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Quick Library Pulse Strip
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
                    label = "Manga / Libros",
                    value = "$comicsCount / $booksCount",
                    icon = Icons.Default.FolderSpecial,
                    tint = kuro.infoAccent,
                    modifier = Modifier.weight(1.15f)
                )
                OverviewPill(
                    label = s.completed,
                    value = "$completedCount",
                    icon = Icons.Default.CheckCircle,
                    tint = kuro.success,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onNavigateTab(NavTab.VIDEOS) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_quick_videos")
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Vídeos", color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { onNavigateTab(NavTab.PRIVATE) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_quick_private")
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = kuro.accentSecondary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Biblioteca privada", color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Spotlight Continue Reading Card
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
                        .border(1.dp, kuro.accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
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
                                            kuro.accent.copy(alpha = 0.22f),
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
                                    .width(96.dp)
                                    .height(138.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            val heroIsBook = heroManga.format == SupportedFormat.EPUB
                            val heroAccent = if (heroIsBook) kuro.infoAccent else kuro.accent
                            Column(modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(heroAccent.copy(alpha = 0.2f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = if (heroIsBook) "LIBRO EPUB · ${heroManga.genre}" else "${heroManga.format.ext.uppercase()} · ${heroManga.genre}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = heroAccent
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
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
                                Spacer(modifier = Modifier.height(12.dp))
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
                                        text = "${if (heroIsBook) "Cap." else "Pág."} ${heroManga.currentPage}/${heroManga.pageCount} (${heroManga.progressPercent}%)",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    Button(
                                        onClick = { onRead(heroManga) },
                                        colors = ButtonDefaults.buttonColors(containerColor = heroAccent),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                        modifier = Modifier.testTag("hero_read_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(s.readBtn, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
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
                                    color = kuro.textMuted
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
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.border(1.dp, kuro.border, RoundedCornerShape(16.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = 0.16f))
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Column {
                Text(
                    text = value,
                    fontFamily = KuroMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = kuro.textPrimary
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted,
                    maxLines = 1,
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
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = kuro.accent, modifier = Modifier.size(18.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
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
                    color = kuro.accent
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
