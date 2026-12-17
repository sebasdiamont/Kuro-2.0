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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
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
import com.example.ui.NavTab
import com.example.ui.components.KuroActionTile
import com.example.ui.components.KuroSectionHeader
import com.example.ui.components.KuroStatMetricTile
import com.example.ui.components.KuroSurfaceCard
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
    onOpenVideoDownloader: () -> Unit = {},
    onOpenMusicDownloads: () -> Unit = {},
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
    val favorites = summary.favorites
    val completedCount = summary.completedCount
    val booksCount = summary.booksCount
    val comicsCount = summary.comicsCount
    val collectionCounts = summary.collectionCounts

    if (mangas.isEmpty()) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            item {
                KuroSurfaceCard(
                    highlighted = true,
                    cornerRadius = 22.dp,
                    contentPadding = 20.dp,
                    modifier = Modifier.widthIn(max = 560.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(kuro.accentSubtle, kuro.bgElevated)))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_library_empty_1796813518999),
                                contentDescription = "Biblioteca vacía",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Text(
                            text = if (s.isEnglish) "Welcome to Kuro Library" else "Tu espacio de lectura Kuro",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = kuro.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (s.isEnglish) {
                                "Import EPUB, PDF, CBZ or CBR files, grab web novels & manga, or browse privately."
                            } else {
                                "Importa EPUB, PDF, CBZ o CBR desde tu dispositivo, descarga novelas o manga por enlace o explora en la Web."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onOpenImport,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("home_empty_import")
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.importFilesBtn,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    maxItemsInEachRow = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                ) {
                    if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                        KuroActionTile(
                            icon = Icons.Default.CloudDownload,
                            title = "Manga por URL",
                            subtitle = "Capítulos web a CBZ",
                            accent = kuro.accent,
                            onClick = onOpenAutoManga,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_empty_manga_url")
                        )
                    }
                    KuroActionTile(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = "Novela por URL",
                        subtitle = "Extraer a EPUB",
                        accent = kuro.infoAccent,
                        onClick = onOpenAutoNovel,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_novel_url")
                    )
                    KuroActionTile(
                        icon = Icons.Default.VideoLibrary,
                        title = if (s.isEnglish) "Download video" else "Descargar video",
                        subtitle = if (s.isEnglish) "YouTube and other sites" else "YouTube y otros sitios",
                        accent = kuro.accentSecondary,
                        onClick = onOpenVideoDownloader,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_video_download")
                    )
                    KuroActionTile(
                        icon = Icons.Default.MusicNote,
                        title = if (s.isEnglish) "Download music" else "Descargar música",
                        subtitle = if (s.isEnglish) "Find and save songs" else "Buscar y guardar canciones",
                        accent = kuro.accent,
                        onClick = onOpenMusicDownloads,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_music_download")
                    )
                    KuroActionTile(
                        icon = Icons.Default.Translate,
                        title = "Traducir archivo",
                        subtitle = "EPUB, PDF, DOCX",
                        accent = kuro.success,
                        onClick = onTranslateExternalBook,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_translate")
                    )
                    KuroActionTile(
                        icon = Icons.Default.Public,
                        title = "Navegador Web",
                        subtitle = "Lectura y descargas",
                        accent = kuro.accentSecondary,
                        onClick = { onNavigateTab(NavTab.WEB) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_web")
                    )
                    KuroActionTile(
                        icon = Icons.Default.AutoAwesome,
                        title = s.tabAiGenerator,
                        subtitle = if (s.isEnglish) "Offline local AI" else "Imágenes IA local",
                        accent = kuro.accent,
                        onClick = { onNavigateTab(NavTab.AI_GENERATOR) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_empty_ai_generator")
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp, top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .fillMaxSize()
            .background(kuro.bgBase)
    ) {
        if (activeDownloadsCount > 0 || pausedDownloadsCount > 0) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onNavigateTab(NavTab.DOWNLOADS) }
                        .testTag("home_downloads_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.accentSubtle)
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeDownloadsCount > 0) {
                                    "$activeDownloadsCount proceso(s) activo(s)"
                                } else {
                                    "$pausedDownloadsCount proceso(s) en pausa"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Toca para gestionar cola y progreso",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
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

        if (heroManga != null) {
            item {
                val progressPct = heroManga.progressPercent
                val animatedProgress by animateFloatAsState(
                    targetValue = (progressPct / 100f).coerceIn(0f, 1f),
                    animationSpec = spring(stiffness = Spring.StiffnessLow),
                    label = "home_spotlight_progress"
                )
                val unitLabel = if (heroManga.format.isBookFormat) "Cap." else "Pág."
                val accentColor = if (heroManga.format.isTextOrPdfBook) kuro.infoAccent else kuro.accent

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    KuroSectionHeader(
                        title = if (continueReading.isNotEmpty()) {
                            if (s.isEnglish) "Continue reading" else "Continuar leyendo"
                        } else {
                            if (s.isEnglish) "Ready to start" else "Destacado reciente"
                        },
                        actionLabel = if (s.isEnglish) "History" else "Historial",
                        onAction = { onNavigateTab(NavTab.HISTORY) }
                    )

                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onRead(heroManga) }
                            .testTag("home_hero_card")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accentColor.copy(alpha = 0.12f), Color.Transparent)
                                    )
                                )
                                .padding(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(74.dp)
                                    .height(106.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgElevated)
                            ) {
                                MangaCoverImage(heroManga.coverPath, heroManga.title, Modifier.fillMaxSize())
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(5.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.78f))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = heroManga.format.ext.uppercase(),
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
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = heroManga.title,
                                    style = MaterialTheme.typography.titleSmall,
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
                                        .height(5.dp)
                                        .clip(CircleShape)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "$progressPct% completado",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Surface(
                                            color = kuro.bgElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onOpenDetails(heroManga) }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = "Info",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = kuro.textPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Surface(
                                            color = accentColor,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 38.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onRead(heroManga) }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = if (heroManga.currentPage > 1) "Reanudar" else "Abrir",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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

        // Compact quick actions strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KuroSectionHeader(
                    title = if (s.isEnglish) "Quick actions" else "Accesos rápidos",
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.Add,
                            label = if (s.isEnglish) "Import" else "Importar",
                            accent = kuro.accent,
                            onClick = onOpenImport,
                            testTag = "home_quick_import"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.VideoLibrary,
                            label = if (s.isEnglish) "Download video" else "Descargar video",
                            accent = kuro.accentSecondary,
                            onClick = onOpenVideoDownloader,
                            testTag = "home_quick_video_download"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.MusicNote,
                            label = if (s.isEnglish) "Download music" else "Descargar música",
                            accent = kuro.accent,
                            onClick = onOpenMusicDownloads,
                            testTag = "home_quick_music_download"
                        )
                    }
                    if (KuroFeatureFlags.ENABLE_AUTO_MANGA_URL) {
                        item {
                            HomeQuickActionChip(
                                icon = Icons.Default.Link,
                                label = "Manga URL",
                                accent = kuro.accent,
                                onClick = onOpenAutoManga,
                                testTag = "home_quick_manga_url"
                            )
                        }
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            label = "Novela URL",
                            accent = kuro.infoAccent,
                            onClick = onOpenAutoNovel,
                            testTag = "home_quick_novel_url"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.Translate,
                            label = if (s.isEnglish) "Translate" else "Traducir",
                            accent = kuro.success,
                            onClick = onTranslateExternalBook,
                            testTag = "home_quick_translate"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.Lock,
                            label = if (s.isEnglish) "Private Vault" else "Privado",
                            accent = kuro.warning,
                            onClick = { onNavigateTab(NavTab.PRIVATE) },
                            testTag = "home_quick_private"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.Public,
                            label = "Web",
                            accent = kuro.accentSecondary,
                            onClick = { onNavigateTab(NavTab.WEB) },
                            testTag = "home_quick_web"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.VideoLibrary,
                            label = "Kuro Music",
                            accent = kuro.accent,
                            onClick = { onNavigateTab(NavTab.MULTIMEDIA) },
                            testTag = "home_quick_videos"
                        )
                    }
                    item {
                        HomeQuickActionChip(
                            icon = Icons.Default.AutoAwesome,
                            label = s.tabAiGenerator,
                            accent = kuro.accentSecondary,
                            onClick = { onNavigateTab(NavTab.AI_GENERATOR) },
                            testTag = "home_quick_ai_generator"
                        )
                    }
                }
            }
        }

        // Library metrics + direct section jump
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                KuroSectionHeader(
                    title = if (s.isEnglish) "Library overview" else "Tu biblioteca",
                    actionLabel = if (s.isEnglish) "Open all" else "Ver todo",
                    onAction = { onSelectShelfAndOpenLibrary("all") }
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    KuroStatMetricTile(
                        label = if (s.isEnglish) "Total" else "Total",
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        subtitle = "${collections.size} estanterías",
                        accent = kuro.accentSecondary,
                        onClick = { onNavigateTab(NavTab.COLLECTIONS) },
                        modifier = Modifier.weight(1f).testTag("home_nav_collections")
                    )
                }
            }
        }

        if (recentlyAdded.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    KuroSectionHeader(
                        title = if (s.isEnglish) "Recently added" else "Añadidos recientemente",
                        actionLabel = if (s.isEnglish) "Library" else "Biblioteca",
                        onAction = { onSelectShelfAndOpenLibrary("all") },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(recentlyAdded, key = { it.id }) { manga ->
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
        }

        if (favorites.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    KuroSectionHeader(
                        title = if (s.isEnglish) "Favorites" else "Favoritos",
                        actionLabel = if (s.isEnglish) "Collection" else "Colección",
                        onAction = {
                            onOpenCollection("favorites")
                            onNavigateTab(NavTab.COLLECTIONS)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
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
        }

        if (collections.isNotEmpty()) {
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    KuroSectionHeader(
                        title = if (s.isEnglish) "Collections" else "Estanterías",
                        actionLabel = if (s.isEnglish) "Manage" else "Gestionar",
                        onAction = { onNavigateTab(NavTab.COLLECTIONS) }
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(collections, key = { it.id }) { col ->
                            val tint = parseHexColor(col.color, kuro.accent)
                            val count = collectionCounts[col.id] ?: 0
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onOpenCollection(col.id)
                                        onNavigateTab(NavTab.COLLECTIONS)
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(tint)
                                    )
                                    Text(
                                        text = col.name,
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
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .width(210.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(kuro.bgElevated)
            ) {
                MangaCoverImage(manga.coverPath, manga.title, Modifier.fillMaxSize())
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = manga.title,
                    style = MaterialTheme.typography.labelLarge,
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
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun HomeQuickActionChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(13.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(13.dp))
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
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
                softWrap = false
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
    val isBook = manga.format.isTextOrPdfBook
    val accent = if (isBook) kuro.infoAccent else kuro.accent
    val pct = manga.progressPercent

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .width(122.dp)
            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenDetails)
            .testTag("home_shelf_card_${manga.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(166.dp)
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
                        .padding(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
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
                            contentDescription = "Favorito",
                            tint = kuro.warning,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .clickable(onClick = onRead)
                ) {
                    Icon(Icons.Default.PlayArrow, "Leer", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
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
                    text = if (isIncomplete) "Incompleto" else if (pct > 0) "$pct%" else "${manga.pageCount} ${if (manga.format.isBookFormat) "caps" else "págs"}",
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
