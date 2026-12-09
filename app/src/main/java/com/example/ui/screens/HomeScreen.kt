package com.example.ui.screens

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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Collection
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.ViewMode
import com.example.ui.NavTab
import com.example.ui.components.MangaCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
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
    onLoadSamplePack: () -> Unit,
    onNavigateTab: (NavTab) -> Unit,
    onOpenCollection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current

    val continueReading = remember(mangas) {
        mangas.filter { it.lastReadDate > 0L || (it.currentPage > 1 && it.status != ReadingStatus.COMPLETED) }
            .sortedByDescending { it.lastReadDate }
            .take(8)
    }
    val heroManga = continueReading.firstOrNull() ?: mangas.firstOrNull()
    val recentlyAdded = remember(mangas) { mangas.sortedByDescending { it.addedDate }.take(10) }
    val favorites = remember(mangas) { mangas.filter { it.isFavorite }.take(10) }

    if (mangas.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_library_empty_1796813518999),
                    contentDescription = "Biblioteca vacía",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(180.dp)
                        .clip(RoundedCornerShape(24.dp))
                )
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "Tu estantería digital está vacía",
                    style = MaterialTheme.typography.headlineMedium,
                    color = kuro.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Importa cómics CBZ, ZIP, PDF, EPUB o carpetas de imágenes directamente desde tu teléfono. Todo funciona 100% offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onOpenImport,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("empty_home_import_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importar archivos locales")
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onLoadSamplePack,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("empty_home_demo_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = kuro.accent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cargar pack de demostración", color = kuro.textPrimary)
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Spotlight Continue Reading Card
        if (heroManga != null) {
            item {
                SectionHeader(
                    title = if (continueReading.isNotEmpty()) "Continuar leyendo" else "Lectura destacada",
                    icon = Icons.Default.Schedule,
                    actionText = "Ver biblioteca",
                    onAction = { onNavigateTab(NavTab.LIBRARY) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onOpenDetails(heroManga) }
                        .testTag("hero_continue_card")
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(kuro.accentSubtle, Color.Transparent)
                                    )
                                )
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            MangaCoverImage(
                                coverPath = heroManga.coverPath,
                                title = heroManga.title,
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(126.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${heroManga.format.ext.uppercase()} · ${heroManga.genre}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.accent
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = heroManga.title,
                                    style = MaterialTheme.typography.titleMedium,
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
                                    progress = { heroManga.progressPercent / 100f },
                                    color = if (heroManga.isFinished) kuro.success else kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Pág. ${heroManga.currentPage}/${heroManga.pageCount} (${heroManga.progressPercent}%)",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    Button(
                                        onClick = { onRead(heroManga) },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("hero_read_button")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Leer", style = MaterialTheme.typography.labelMedium)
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
                    title = "Añadidos recientemente",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    actionText = "Todos (${mangas.size})",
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
                            modifier = Modifier.width(142.dp)
                        )
                    }
                }
            }
        }

        // Favorites Horizontal Strip
        if (favorites.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Tus favoritos",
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
                            modifier = Modifier.width(142.dp)
                        )
                    }
                }
            }
        }

        // Quick Collections Strip
        if (collections.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Colecciones rápidas",
                    icon = Icons.Default.FolderSpecial,
                    actionText = "Ver todas",
                    onAction = { onNavigateTab(NavTab.COLLECTIONS) }
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(collections, key = { it.id }) { col ->
                        val colColor = parseHexColor(col.color, kuro.accent)
                        val count = mangas.count { it.collections.contains(col.id) || (col.id == "favorites" && it.isFavorite) }
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .width(168.dp)
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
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
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(colColor)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = col.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count título(s)",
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
private fun SectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
