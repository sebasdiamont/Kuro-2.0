package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.model.Collection
import com.example.data.model.KuroFeatureFlags
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.VideoItem
import com.example.ui.NavTab
import com.example.ui.components.KuroActionTile
import com.example.ui.components.KuroSectionHeader
import com.example.ui.components.KuroStatMetricTile
import com.example.ui.components.KuroSurfaceCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedName
import com.example.ui.theme.parseHexColor
import com.example.ui.theme.t
import java.io.File

data class HomeRecentPhoto(
    val id: String,
    val title: String,
    val filePath: String,
    val timestamp: Long
)

private sealed class HomeRecentEntry(val key: String, val timestamp: Long) {
    class MangaEntry(val manga: MangaItem) : HomeRecentEntry("m_${manga.id}", maxOf(manga.addedDate, manga.lastReadDate))
    class VideoEntry(val video: VideoItem) : HomeRecentEntry("v_${video.id}", maxOf(video.addedAt, video.lastPlayedAt))
    class PhotoEntry(val photo: HomeRecentPhoto) : HomeRecentEntry("p_${photo.id}", photo.timestamp)
}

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
    onOpenMediaDownloader: () -> Unit = {},
    recentVideos: List<VideoItem> = emptyList(),
    recentPhotos: List<HomeRecentPhoto> = emptyList(),
    onOpenVideo: (VideoItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var showMoreHome by remember { mutableStateOf(false) }
    var previewPhoto by remember { mutableStateOf<HomeRecentPhoto?>(null) }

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
        val recentlyAdded = mangas.sortedByDescending { it.addedDate }.take(12)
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
    val mixedRecents = remember(recentlyAdded, recentVideos, recentPhotos) {
        buildList<HomeRecentEntry> {
            recentlyAdded.forEach { add(HomeRecentEntry.MangaEntry(it)) }
            recentVideos.sortedByDescending { maxOf(it.addedAt, it.lastPlayedAt) }.take(8).forEach {
                add(HomeRecentEntry.VideoEntry(it))
            }
            recentPhotos.sortedByDescending { it.timestamp }.take(8).forEach {
                add(HomeRecentEntry.PhotoEntry(it))
            }
        }.sortedByDescending { it.timestamp }.take(18)
    }
    val favorites = summary.favorites
    val completedCount = summary.completedCount
    val booksCount = summary.booksCount
    val comicsCount = summary.comicsCount
    val collectionCounts = summary.collectionCounts

    if (mangas.isEmpty()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            item {
                KuroSurfaceCard(
                    highlighted = true,
                    cornerRadius = 24.dp,
                    contentPadding = 24.dp,
                    modifier = Modifier.widthIn(max = 560.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(88.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(kuro.accentSubtle, kuro.bgElevated)))
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = kuro.accent, modifier = Modifier.size(42.dp))
                        }
                        Text(
                            text = if (s.isEnglish) "Welcome to Kuro" else "Bienvenido a Kuro Library",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (s.isEnglish) {
                                "Import EPUB, PDF, CBZ or CBR files, grab web novels & manga, or explore online."
                            } else {
                                "Tu espacio personal para leer mangas, novelas y libros, reproducir música y gestionar tu biblioteca con total comodidad."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = kuro.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onOpenImport,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = kuro.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("home_empty_import")
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.t("Importar tu primer libro o manga", "Import your first book or manga"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                ) {
                    Text(
                        text = s.t("Explora y Descarga", "Explore & Download"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                            KuroActionTile(
                                icon = Icons.Default.CloudDownload,
                                title = s.t("Manga por URL", "Manga by URL"),
                                subtitle = s.t("Capítulos web a CBZ", "Web chapters to CBZ"),
                                accent = kuro.accent,
                                onClick = onOpenAutoManga,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_empty_manga_url")
                            )
                        }
                        KuroActionTile(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            title = s.t("Novela por URL", "Novel by URL"),
                            subtitle = s.t("Extraer a EPUB", "Extract to EPUB"),
                            accent = kuro.infoAccent,
                            onClick = onOpenAutoNovel,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_empty_novel_url")
                        )
                        KuroActionTile(
                            icon = Icons.Default.Translate,
                            title = s.t("Traducir archivo", "Translate file"),
                            subtitle = "EPUB, PDF, DOCX",
                            accent = kuro.success,
                            onClick = onTranslateExternalBook,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_empty_translate")
                        )
                        KuroActionTile(
                            icon = Icons.Default.CloudDownload,
                            title = s.t("Multimedia", "Media"),
                            subtitle = s.t("Vídeos y música online", "Online videos & music"),
                            accent = kuro.accent,
                            onClick = onOpenMediaDownloader,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_empty_media_downloader")
                        )
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 32.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        if (activeDownloadsCount > 0 || pausedDownloadsCount > 0) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onNavigateTab(NavTab.DOWNLOADS) }
                        .testTag("home_downloads_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeDownloadsCount > 0) {
                                    s.t("$activeDownloadsCount descarga(s) en curso", "$activeDownloadsCount active download(s)")
                                } else {
                                    s.t("$pausedDownloadsCount descarga(s) en pausa", "$pausedDownloadsCount paused download(s)")
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = s.t("Toca para ver el gestor y la cola de tareas", "Tap to view download manager & task queue"),
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 1. Hero Continue Reading Card (Clean, spacious, stunning)
        if (heroManga != null) {
            item {
                val progressPct = heroManga.progressPercent
                val animatedProgress by animateFloatAsState(
                    targetValue = (progressPct / 100f).coerceIn(0f, 1f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "home_spotlight_progress"
                )
                val unitLabel = if (heroManga.format.isBookFormat) s.t("Cap.", "Ch.") else s.t("Pág.", "Pg.")
                val accentColor = if (heroManga.format.isTextOrPdfBook) kuro.infoAccent else kuro.accent

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 18.dp)
                ) {
                    KuroSectionHeader(
                        title = if (continueReading.isNotEmpty()) {
                            if (s.isEnglish) "Continue reading" else "Continuar lectura"
                        } else {
                            if (s.isEnglish) "Ready to start" else "Destacado reciente"
                        },
                        actionLabel = if (s.isEnglish) "History" else "Historial",
                        onAction = { onNavigateTab(NavTab.HISTORY) }
                    )

                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onRead(heroManga) }
                            .testTag("home_hero_card")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accentColor.copy(alpha = 0.14f), Color.Transparent)
                                    )
                                )
                                .padding(16.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(82.dp)
                                    .height(118.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(kuro.bgElevated)
                            ) {
                                MangaCoverImage(heroManga.coverPath, heroManga.title, Modifier.fillMaxSize())
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.78f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = heroManga.format.ext.uppercase(),
                                        fontFamily = KuroMonoFont,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = heroManga.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        if (heroManga.author.isNotBlank()) {
                                            append(heroManga.author)
                                            append(" · ")
                                        }
                                        append("$unitLabel ${heroManga.currentPage}/${heroManga.pageCount.coerceAtLeast(1)}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    color = accentColor,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = s.t("$progressPct% completado", "$progressPct% completed"),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onOpenDetails(heroManga) }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    text = s.t("Detalles", "Details"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Surface(
                                            color = accentColor,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .heightIn(min = 40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onRead(heroManga) }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = if (heroManga.currentPage > 1) s.t("Reanudar", "Resume") else s.t("Leer", "Read"),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (continueReading.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(continueReading.drop(1), key = { it.id }) { item ->
                                HomeCompactProgressCard(
                                    manga = item,
                                    isIncomplete = item.id in incompleteMangaIds,
                                    onClick = { onRead(item) },
                                    onLongPressDetails = { onOpenDetails(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Recientes (directly below the hero card: mangas, books, videos & photos!)
        if (mixedRecents.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    KuroSectionHeader(
                        title = if (s.isEnglish) "Recent" else "Recientes",
                        actionLabel = if (s.isEnglish) "Library" else "Ver biblioteca",
                        onAction = { onSelectShelfAndOpenLibrary("all") },
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(mixedRecents, key = { it.key }) { entry ->
                            when (entry) {
                                is HomeRecentEntry.MangaEntry -> HomeShelfCoverTile(
                                    manga = entry.manga,
                                    isIncomplete = entry.manga.id in incompleteMangaIds,
                                    onOpenDetails = { onOpenDetails(entry.manga) },
                                    onRead = { onRead(entry.manga) }
                                )
                                is HomeRecentEntry.VideoEntry -> HomeShelfVideoTile(
                                    video = entry.video,
                                    onClick = { onOpenVideo(entry.video) }
                                )
                                is HomeRecentEntry.PhotoEntry -> HomeShelfPhotoTile(
                                    photo = entry.photo,
                                    onClick = { previewPhoto = entry.photo }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Clean 3-action primary bar (calm, spacious, never truncates on small phones)
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            ) {
                HomePrimaryActionTile(
                    icon = Icons.Default.Add,
                    label = if (s.isEnglish) "Import" else "Importar",
                    accent = kuro.accent,
                    onClick = onOpenImport,
                    testTag = "home_quick_import",
                    modifier = Modifier.weight(1f)
                )
                HomePrimaryActionTile(
                    icon = Icons.Default.CloudDownload,
                    label = if (s.isEnglish) "Download" else "Descargar",
                    accent = kuro.infoAccent,
                    onClick = onOpenMediaDownloader,
                    testTag = "home_quick_media_downloader",
                    modifier = Modifier.weight(1f)
                )
                HomePrimaryActionTile(
                    icon = Icons.Default.Public,
                    label = if (s.isEnglish) "Browser" else "Web",
                    accent = kuro.accentSecondary,
                    onClick = { onNavigateTab(NavTab.WEB) },
                    testTag = "home_quick_web",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Collapsible "Más herramientas y resumen" (keeps 100% of features 1 tap away)
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(horizontal = 18.dp)
            ) {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showMoreHome = !showMoreHome }
                        .testTag("home_toggle_more")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (s.isEnglish) "More tools & overview" else "Más herramientas y resumen",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = if (s.isEnglish) {
                                    "${mangas.size} items · $completedCount done · ${collections.size} shelves"
                                } else {
                                    "${mangas.size} títulos · $completedCount leídos · ${collections.size} estanterías"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                        Icon(
                            imageVector = if (showMoreHome) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showMoreHome,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        // All extra shortcuts preserved
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            KuroSectionHeader(
                                title = if (s.isEnglish) "Tools & sections" else "Herramientas y accesos"
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                                    HomeQuickActionChip(
                                        icon = Icons.Default.Link,
                                        label = s.t("Manga por URL", "Manga by URL"),
                                        accent = kuro.accent,
                                        onClick = onOpenAutoManga,
                                        testTag = "home_quick_manga_url"
                                    )
                                }
                                HomeQuickActionChip(
                                    icon = Icons.AutoMirrored.Filled.MenuBook,
                                    label = s.t("Novela por URL", "Novel by URL"),
                                    accent = kuro.infoAccent,
                                    onClick = onOpenAutoNovel,
                                    testTag = "home_quick_novel_url"
                                )
                                HomeQuickActionChip(
                                    icon = Icons.Default.Translate,
                                    label = if (s.isEnglish) "Translate" else "Traducir libro",
                                    accent = kuro.success,
                                    onClick = onTranslateExternalBook,
                                    testTag = "home_quick_translate"
                                )
                                HomeQuickActionChip(
                                    icon = Icons.Default.Lock,
                                    label = if (s.isEnglish) "Private Vault" else "Caja fuerte",
                                    accent = kuro.warning,
                                    onClick = { onNavigateTab(NavTab.PRIVATE) },
                                    testTag = "home_quick_private"
                                )
                                HomeQuickActionChip(
                                    icon = Icons.Default.VideoLibrary,
                                    label = "Kuro Music",
                                    accent = kuro.accentSecondary,
                                    onClick = { onNavigateTab(NavTab.MULTIMEDIA) },
                                    testTag = "home_quick_videos"
                                )
                                HomeQuickActionChip(
                                    icon = Icons.Default.AutoAwesome,
                                    label = s.tabAiGenerator,
                                    accent = kuro.accentSecondary,
                                    onClick = { onNavigateTab(NavTab.AI_GENERATOR) },
                                    testTag = "home_quick_ai_generator"
                                )
                            }
                        }

                        // Secondary in-progress readings
                        if (continueReading.size > 1) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                KuroSectionHeader(
                                    title = if (s.isEnglish) "Also reading" else "Otras lecturas en curso",
                                    actionLabel = if (s.isEnglish) "History" else "Historial",
                                    onAction = { onNavigateTab(NavTab.HISTORY) }
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(continueReading.drop(1), key = { it.id }) { item ->
                                        HomeCompactProgressCard(
                                            manga = item,
                                            isIncomplete = item.id in incompleteMangaIds,
                                            onClick = { onRead(item) },
                                            onLongPressDetails = { onOpenDetails(item) }
                                        )
                                    }
                                }
                            }
                        }

                        // Library Overview & Statistics
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            KuroSectionHeader(
                                title = if (s.isEnglish) "Library overview" else "Resumen de biblioteca",
                                actionLabel = if (s.isEnglish) "Open all" else "Ver todo",
                                onAction = { onSelectShelfAndOpenLibrary("all") }
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                KuroStatMetricTile(
                                    label = "Total",
                                    value = mangas.size.toString(),
                                    accent = kuro.accent,
                                    onClick = { onSelectShelfAndOpenLibrary("all") },
                                    modifier = Modifier.weight(1f)
                                )
                                KuroStatMetricTile(
                                    label = if (s.isEnglish) "Books" else "Libros",
                                    value = booksCount.toString(),
                                    accent = kuro.infoAccent,
                                    onClick = { onSelectShelfAndOpenLibrary("books") },
                                    modifier = Modifier.weight(1f)
                                )
                                KuroStatMetricTile(
                                    label = "Manga",
                                    value = comicsCount.toString(),
                                    accent = kuro.accentSecondary,
                                    onClick = { onSelectShelfAndOpenLibrary("manga") },
                                    modifier = Modifier.weight(1f)
                                )
                                KuroStatMetricTile(
                                    label = if (s.isEnglish) "Done" else "Leídos",
                                    value = completedCount.toString(),
                                    accent = kuro.success,
                                    onClick = { onNavigateTab(NavTab.HISTORY) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                KuroActionTile(
                                    icon = Icons.Default.CollectionsBookmark,
                                    title = s.tabSeries,
                                    subtitle = if (s.isEnglish) "Volumes" else "Sagas y tomos",
                                    accent = kuro.accent,
                                    onClick = { onNavigateTab(NavTab.SERIES) },
                                    modifier = Modifier.weight(1f).testTag("home_nav_series")
                                )
                                KuroActionTile(
                                    icon = Icons.Default.FolderSpecial,
                                    title = s.tabCollections,
                                    subtitle = s.t("${collections.size} estanterías", "${collections.size} shelves"),
                                    accent = kuro.accentSecondary,
                                    onClick = { onNavigateTab(NavTab.COLLECTIONS) },
                                    modifier = Modifier.weight(1f).testTag("home_nav_collections")
                                )
                            }
                        }

                        // Favorites Shelf
                        if (favorites.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                KuroSectionHeader(
                                    title = if (s.isEnglish) "Favorites" else "Favoritos",
                                    actionLabel = if (s.isEnglish) "Collection" else "Colección",
                                    onAction = {
                                        onOpenCollection("favorites")
                                        onNavigateTab(NavTab.COLLECTIONS)
                                    }
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(favorites, key = { "fav_${it.id}" }) { manga ->
                                        HomeShelfCoverTile(
                                            manga = manga,
                                            isIncomplete = manga.id in incompleteMangaIds,
                                            onOpenDetails = { onOpenDetails(manga) },
                                            onRead = { onRead(manga) }
                                        )
                                    }
                                }
                            }
                        }

                        // Collections / Estanterías
                        if (collections.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                KuroSectionHeader(
                                    title = if (s.isEnglish) "Collections" else "Estanterías personalizadas",
                                    actionLabel = if (s.isEnglish) "Manage" else "Gestionar",
                                    onAction = { onNavigateTab(NavTab.COLLECTIONS) }
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(collections, key = { it.id }) { col ->
                                        val tint = parseHexColor(col.color, kuro.accent)
                                        val count = collectionCounts[col.id] ?: 0
                                        Surface(
                                            color = kuro.bgCard,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .heightIn(min = 50.dp)
                                                .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable {
                                                    onOpenCollection(col.id)
                                                    onNavigateTab(NavTab.COLLECTIONS)
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(tint)
                                                )
                                                Text(
                                                    text = col.localizedName(s),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                Text(
                                                    text = "$count",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = tint,
                                                    fontWeight = FontWeight.Bold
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
        }
    }

    previewPhoto?.let { photo ->
        AlertDialog(
            onDismissRequest = { previewPhoto = null },
            containerColor = kuro.bgCard,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = photo.title.ifBlank { s.t("Foto reciente", "Recent photo") },
                        style = MaterialTheme.typography.titleSmall,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { previewPhoto = null }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = s.close, tint = kuro.textSecondary)
                    }
                }
            },
            text = {
                AsyncImage(
                    model = File(photo.filePath),
                    contentDescription = photo.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 420.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgBase)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        previewPhoto = null
                        onNavigateTab(NavTab.AI_GENERATOR)
                    }
                ) {
                    Text(s.t("Abrir Estudio", "Open Studio"), color = kuro.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { previewPhoto = null }) {
                    Text(s.close, color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun HomeCompactProgressCard(
    manga: MangaItem,
    isIncomplete: Boolean,
    onClick: () -> Unit,
    onLongPressDetails: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val accent = if (manga.format.isTextOrPdfBook) kuro.infoAccent else kuro.accent
    val pct = manga.progressPercent
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(224.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(kuro.bgElevated)
            ) {
                MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = manga.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${manga.format.ext.uppercase()} · $pct%" + if (isIncomplete) " · Inc." else "",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    color = accent,
                    trackColor = kuro.bgElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun HomePrimaryActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .heightIn(min = 78.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun HomeQuickActionChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .heightIn(min = 50.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = kuro.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeShelfCoverTile(
    manga: MangaItem,
    isIncomplete: Boolean,
    onOpenDetails: () -> Unit,
    onRead: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val isBook = manga.format.isTextOrPdfBook
    val accent = if (isBook) kuro.infoAccent else kuro.accent
    val pct = manga.progressPercent

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(130.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("home_shelf_card_${manga.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .background(kuro.bgElevated)
            ) {
                MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = manga.format.ext.uppercase(),
                            fontFamily = KuroMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (manga.isFavorite) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = s.t("Favorito", "Favorite"),
                            tint = kuro.warning,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onRead)
                ) {
                    Icon(Icons.Default.PlayArrow, s.t("Leer", "Read"), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = manga.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isIncomplete) s.t("Incompleto", "Incomplete") else if (pct > 0) "$pct%" else "${manga.pageCount} ${if (manga.format.isBookFormat) s.t("caps", "ch") else s.t("págs", "pp")}",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = if (isIncomplete) kuro.warning else kuro.textMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun HomeShelfVideoTile(
    video: VideoItem,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val thumbPath = video.thumbnailPath
    var thumbFailed by remember(thumbPath) { mutableStateOf(false) }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(130.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("home_shelf_video_${video.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .background(kuro.bgElevated)
            ) {
                if (!thumbPath.isNullOrBlank() && !thumbFailed) {
                    val req = remember(thumbPath) {
                        ImageRequest.Builder(context)
                            .data(File(thumbPath))
                            .size(360, 520)
                            .precision(Precision.INEXACT)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        onError = { thumbFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        tint = kuro.textMuted,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.2f), Color.Transparent, Color.Black.copy(alpha = 0.68f))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(kuro.infoAccent.copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = s.t("VIDEO", "VIDEO"),
                        fontFamily = KuroMonoFont,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(kuro.infoAccent)
                ) {
                    Icon(Icons.Default.PlayArrow, s.t("Reproducir", "Play"), tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (video.durationMs > 0L) formatVideoDuration(video.durationMs) else s.t("Video", "Video"),
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = kuro.textMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun HomeShelfPhotoTile(
    photo: HomeRecentPhoto,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    var loadFailed by remember(photo.filePath) { mutableStateOf(false) }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(130.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("home_shelf_photo_${photo.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(178.dp)
                    .background(kuro.bgElevated)
            ) {
                if (!loadFailed) {
                    val req = remember(photo.filePath) {
                        ImageRequest.Builder(context)
                            .data(File(photo.filePath))
                            .size(360, 520)
                            .precision(Precision.INEXACT)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = photo.title,
                        contentScale = ContentScale.Crop,
                        onError = { loadFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = kuro.textMuted,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(kuro.accentSecondary.copy(alpha = 0.9f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = s.t("FOTO", "PHOTO"),
                        fontFamily = KuroMonoFont,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = photo.title.ifBlank { s.t("Imagen", "Image") },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = s.t("Foto", "Photo"),
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = kuro.textMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
