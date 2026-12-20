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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.example.ui.theme.t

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
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var showSortMenu by remember { mutableStateOf(false) }
    val hasActiveFilter = formatFilter != "all" || statusFilter != "all" || storageFilter != "all"
    val searchBorder by animateColorAsState(
        targetValue = if (searchQuery.isNotEmpty()) kuro.accent else kuro.border,
        animationSpec = tween(200),
        label = "search_border"
    )

    val isLibraryGroup = currentTab in setOf(NavTab.LIBRARY, NavTab.SERIES, NavTab.COLLECTIONS, NavTab.HISTORY)
    val isUtilityScreen = currentTab == NavTab.DOWNLOADS || currentTab == NavTab.SETTINGS

    val displayTitle = when {
        currentTab == NavTab.HOME -> "Kuro"
        currentTab == NavTab.LIBRARY && libraryShelf == "books" -> if (s.isEnglish) "Books" else "Libros"
        currentTab == NavTab.LIBRARY && libraryShelf == "manga" -> "Manga"
        currentTab == NavTab.LIBRARY -> s.tabLibrary
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "Downloads" else "Descargas"
        else -> currentTab.localizedLabel(s)
    }

    val subtitleText = when {
        currentTab == NavTab.HOME -> if (s.isEnglish) "Reading Studio · $totalCount titles" else "Centro de lectura · $totalCount títulos"
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "Active queue & conversions" else "Cola, procesos y enlaces"
        currentTab == NavTab.SETTINGS -> if (s.isEnglish) "10 configuration areas" else "Preferencias, baúl y sistema"
        currentTab == NavTab.SERIES -> if (s.isEnglish) "Volumes & reading order" else "Sagas y orden de lectura"
        currentTab == NavTab.COLLECTIONS -> if (s.isEnglish) "Curated shelves" else "Estanterías personalizadas"
        currentTab == NavTab.HISTORY -> if (s.isEnglish) "Recent reading log" else "Actividad de lectura"
        else -> "$totalCount ${if (totalCount == 1) s.titleSingular else s.titlePlural}"
    }

    Surface(
        color = kuro.bgBase,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        when {
                            isUtilityScreen && onBack != null -> {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(kuro.bgSurface)
                                        .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                                        .testTag("header_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = s.back,
                                        tint = kuro.textPrimary
                                    )
                                }
                            }
                            currentTab == NavTab.HOME -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary)))
                                ) {
                                    Text(
                                        text = "讀",
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnimatedContent(
                                    targetState = displayTitle,
                                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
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
                                if (currentTab == NavTab.LIBRARY) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(kuro.accentSubtle)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "$totalCount",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.accent
                                        )
                                    }
                                }
                            }
                            if (currentTab != NavTab.LIBRARY) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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
                                    contentDescription = s.t("Cambiar vista", "Change view"),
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
                                        contentDescription = s.t("Ordenar", "Sort"),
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
                                        contentDescription = s.t("Filtros", "Filters"),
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

                        if (currentTab != NavTab.DOWNLOADS && (currentTab == NavTab.HOME || isLibraryGroup)) {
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
                                        contentDescription = s.tabDownloads,
                                        tint = if (activeDownloadsCount > 0) kuro.accent else kuro.textSecondary
                                    )
                                }
                            }
                        }

                        if (currentTab == NavTab.HOME || isLibraryGroup) {
                            IconButton(
                                onClick = { onNavigateTab(NavTab.SETTINGS) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("header_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = s.tabSettings,
                                    tint = kuro.textSecondary
                                )
                            }
                        }

                        if (!isUtilityScreen) {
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
                                    contentDescription = s.t("Importar", "Import")
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = currentTab == NavTab.LIBRARY,
                    enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(kuro.bgInput)
                                .border(1.dp, searchBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = s.t("Buscar", "Search"),
                                tint = if (searchQuery.isNotEmpty()) kuro.accent else kuro.textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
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
                                        contentDescription = s.t("Limpiar búsqueda", "Clear search"),
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showFilters,
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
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
                                    modifier = Modifier.padding(14.dp)
                                ) {
                                    FilterChipGroup(
                                        label = s.formatLabel,
                                        options = listOf(
                                            "all" to s.allLabel,
                                            "cbz" to "CBZ",
                                            "cbr" to "CBR",
                                            "cb7" to "CB7",
                                            "zip" to "ZIP",
                                            "7z" to "7Z",
                                            "pdf" to "PDF",
                                            "epub" to "EPUB",
                                            "docx" to "DOCX",
                                            "odt" to "ODT",
                                            "fb2" to "FB2",
                                            "html" to "HTML",
                                            "txt" to "TXT",
                                            "md" to "MD",
                                            "rtf" to "RTF",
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
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(onClick = onClearFilters)
                                                    .padding(horizontal = 10.dp, vertical = 12.dp)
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
                    .background(kuro.border.copy(alpha = 0.65f))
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
                        .padding(horizontal = 11.dp, vertical = 7.dp)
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
