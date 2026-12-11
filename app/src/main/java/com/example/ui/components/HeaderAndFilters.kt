package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewComfy
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SortOption
import com.example.data.model.ViewMode
import com.example.ui.NavTab
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.localizedLabel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeaderAndFilters(
    currentTab: NavTab,
    totalCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    showFilters: Boolean,
    onToggleFilters: () -> Unit,
    formatFilter: String,
    onFormatFilterChange: (String) -> Unit,
    statusFilter: String,
    onStatusFilterChange: (String) -> Unit,
    storageFilter: String,
    onStorageFilterChange: (String) -> Unit,
    sortBy: SortOption,
    onSortChange: (SortOption) -> Unit,
    viewMode: ViewMode,
    onViewModeChange: (ViewMode) -> Unit,
    onOpenImport: () -> Unit,
    onClearFilters: () -> Unit,
    libraryShelf: String = "all",
    activeDownloadsCount: Int = 0,
    onNavigateTab: (NavTab) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var showSortMenu by remember { mutableStateOf(false) }
    val hasActiveFilter = formatFilter != "all" || statusFilter != "all" || storageFilter != "all"
    val searchBorder by animateColorAsState(
        targetValue = if (searchQuery.isNotEmpty()) kuro.accent else kuro.border,
        animationSpec = tween(220),
        label = "search_border"
    )

    val displayTitle = when {
        currentTab == NavTab.HOME -> "Kuro Library"
        currentTab == NavTab.LIBRARY && libraryShelf == "books" -> if (s.isEnglish) "Books" else "Libros"
        currentTab == NavTab.LIBRARY && libraryShelf == "manga" -> "Manga"
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "Downloads & Tasks" else "Descargas y Tareas"
        else -> currentTab.localizedLabel(s)
    }

    val subtitleText = when {
        currentTab == NavTab.HOME -> "KURO 2.0 · $totalCount ${if (totalCount == 1) s.titleSingular else s.titlePlural}"
        currentTab == NavTab.LIBRARY && libraryShelf == "books" -> "EPUB · PDF · $totalCount"
        currentTab == NavTab.LIBRARY && libraryShelf == "manga" -> "CBZ · ZIP · IMAGEN · $totalCount"
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "BACKGROUND WORKER & CHECKPOINTS" else "WORKMANAGER Y CHECKPOINTS"
        currentTab == NavTab.SETTINGS -> if (s.isEnglish) "PREFERENCES · STORAGE · BACKUPS" else "PREFERENCIAS · ALMACENAMIENTO · COPIAS"
        else -> "${s.readerSubtitle.uppercase()} · $totalCount"
    }

    Surface(
        color = kuro.bgBase,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                kuro.accent.copy(alpha = 0.11f),
                                kuro.bgSurface.copy(alpha = 0.45f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                        ) {
                            Text(
                                text = "讀",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            AnimatedContent(
                                targetState = displayTitle,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "header_title"
                            ) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = KuroMonoFont,
                                fontSize = 10.sp,
                                letterSpacing = 0.5.sp,
                                color = kuro.accentSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (currentTab == NavTab.LIBRARY) {
                            IconButton(
                                onClick = {
                                    val next = when (viewMode) {
                                        ViewMode.GRID_LARGE -> ViewMode.GRID_COMPACT
                                        ViewMode.GRID_COMPACT -> ViewMode.LIST
                                        ViewMode.LIST -> ViewMode.GRID_LARGE
                                    }
                                    onViewModeChange(next)
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("view_mode_button")
                            ) {
                                Icon(
                                    imageVector = when (viewMode) {
                                        ViewMode.GRID_LARGE -> Icons.Default.GridView
                                        ViewMode.GRID_COMPACT -> Icons.Default.ViewComfy
                                        ViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                    },
                                    contentDescription = "Cambiar vista",
                                    tint = kuro.textSecondary
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("sort_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sort,
                                        contentDescription = "Ordenar",
                                        tint = kuro.textSecondary
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    containerColor = kuro.bgCard
                                ) {
                                    SortOption.entries.filter { it != SortOption.MANUAL }.forEach { opt ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = opt.localizedLabel(s),
                                                    color = if (opt == sortBy) kuro.accent else kuro.textPrimary,
                                                    fontWeight = if (opt == sortBy) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                onSortChange(opt)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = onToggleFilters,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("toggle_filters_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FilterList,
                                        contentDescription = "Filtros",
                                        tint = if (showFilters || hasActiveFilter) kuro.accent else kuro.textSecondary
                                    )
                                }
                                if (hasActiveFilter) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(kuro.accent)
                                    )
                                }
                            }
                        }

                        if (currentTab != NavTab.DOWNLOADS && currentTab != NavTab.LIBRARY) {
                            IconButton(
                                onClick = { onNavigateTab(NavTab.DOWNLOADS) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("header_downloads_button")
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (activeDownloadsCount > 0) {
                                            Badge(
                                                containerColor = kuro.accent,
                                                contentColor = Color.White
                                            ) {
                                                Text(activeDownloadsCount.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = "Descargas y tareas",
                                        tint = if (activeDownloadsCount > 0) kuro.accent else kuro.textSecondary
                                    )
                                }
                            }
                        }

                        if (currentTab == NavTab.HOME) {
                            IconButton(
                                onClick = { onNavigateTab(NavTab.SETTINGS) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("header_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Configuración",
                                    tint = kuro.textSecondary
                                )
                            }
                        }

                        if (currentTab != NavTab.SETTINGS && currentTab != NavTab.DOWNLOADS) {
                            FilledTonalIconButton(
                                onClick = onOpenImport,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("header_import_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Importar archivos"
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = currentTab == NavTab.LIBRARY,
                    enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(kuro.bgInput)
                                .border(1.dp, searchBorder, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Buscar",
                                tint = if (searchQuery.isNotEmpty()) kuro.accent else kuro.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = s.searchPlaceholder,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = kuro.textPrimary),
                                    cursorBrush = SolidColor(kuro.accent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("library_search_input")
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChange("") },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Limpiar búsqueda",
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showFilters,
                            enter = expandVertically(tween(220)) + fadeIn(tween(200)),
                            exit = shrinkVertically(tween(180)) + fadeOut(tween(150))
                        ) {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    FilterChipGroup(
                                        label = s.formatLabel,
                                        options = listOf(
                                            "all" to s.allLabel,
                                            "cbz" to "CBZ",
                                            "zip" to "ZIP",
                                            "pdf" to "PDF",
                                            "epub" to "EPUB",
                                            "folder" to if (s.isEnglish) "Folder" else "Carpeta",
                                            "image" to if (s.isEnglish) "Image" else "Imagen"
                                        ),
                                        selected = formatFilter,
                                        onSelect = onFormatFilterChange
                                    )
                                    FilterChipGroup(
                                        label = s.statusLabel,
                                        options = listOf(
                                            "all" to s.allLabel,
                                            "reading" to if (s.isEnglish) "Reading" else "Leyendo",
                                            "completed" to s.completed,
                                            "plan_to_read" to if (s.isEnglish) "Plan to read" else "Por leer",
                                            "favorites" to if (s.isEnglish) "Favorites" else "Favoritos"
                                        ),
                                        selected = statusFilter,
                                        onSelect = onStatusFilterChange
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        FilterChipGroup(
                                            label = s.fileLabel,
                                            options = listOf(
                                                "all" to s.allLabel,
                                                "internal" to s.internalCopyFull,
                                                "reference" to s.originalRefShort,
                                                "unavailable" to s.noAccessShort
                                            ),
                                            selected = storageFilter,
                                            onSelect = onStorageFilterChange,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (hasActiveFilter) {
                                            Text(
                                                text = s.clearLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = kuro.accent,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(onClick = onClearFilters)
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    .testTag("clear_filters_button")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(kuro.borderSubtle)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterChipGroup(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = KuroMonoFont,
            fontSize = 10.sp,
            color = kuro.textMuted,
            maxLines = 1,
            softWrap = false
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (key, title) ->
                val isSel = selected == key
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSel) kuro.accentSubtle else kuro.bgElevated)
                        .border(
                            1.dp,
                            if (isSel) kuro.accent else kuro.border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(key) }
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) kuro.accent else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
