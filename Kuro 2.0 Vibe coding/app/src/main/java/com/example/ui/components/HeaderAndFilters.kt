package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    val liquidGlassActive = LocalLiquidGlassActive.current
    var showSortMenu by remember { mutableStateOf(false) }
    val hasActiveFilter = formatFilter != "all" || statusFilter != "all" || storageFilter != "all"
    val searchBorder by animateColorAsState(
        targetValue = if (searchQuery.isNotEmpty()) kuro.accent.copy(alpha = 0.85f) else kuro.border.copy(alpha = 0.72f),
        animationSpec = tween(180),
        label = "search_border"
    )

    val isLibraryGroup = currentTab in setOf(NavTab.LIBRARY, NavTab.SERIES, NavTab.COLLECTIONS, NavTab.HISTORY)
    val isUtilityScreen = currentTab == NavTab.DOWNLOADS || currentTab == NavTab.SETTINGS

    val displayTitle = when {
        currentTab == NavTab.HOME -> "Kuro Vibe"
        currentTab == NavTab.LIBRARY && libraryShelf == "books" -> if (s.isEnglish) "Books" else "Libros"
        currentTab == NavTab.LIBRARY && libraryShelf == "manga" -> "Manga"
        currentTab == NavTab.LIBRARY -> s.tabLibrary
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "Downloads" else "Descargas"
        else -> currentTab.localizedLabel(s)
    }

    val subtitleText = when {
        currentTab == NavTab.HOME -> if (s.isEnglish) "$totalCount ITEMS · AI V4.1.1" else "$totalCount TÍTULOS · IA V4.1.1"
        currentTab == NavTab.LIBRARY -> "$totalCount ${if (totalCount == 1) s.titleSingular.uppercase() else s.titlePlural.uppercase()}"
        currentTab == NavTab.DOWNLOADS -> if (s.isEnglish) "QUEUE & EXTRACTORS" else "COLA Y EXTRACTORES"
        currentTab == NavTab.SETTINGS -> if (s.isEnglish) "PREFERENCES & VAULT" else "SISTEMA Y PRIVACIDAD"
        currentTab == NavTab.SERIES -> if (s.isEnglish) "VOLUMES & SERIES" else "SAGAS Y TOMOS"
        currentTab == NavTab.COLLECTIONS -> if (s.isEnglish) "CURATED SHELVES" else "ESTANTERÍAS"
        currentTab == NavTab.HISTORY -> if (s.isEnglish) "READING TIMELINE" else "ACTIVIDAD RECIENTE"
        else -> "$totalCount ${if (totalCount == 1) s.titleSingular.uppercase() else s.titlePlural.uppercase()}"
    }

    Surface(
        color = if (liquidGlassActive) Color.Transparent else kuro.bgBase,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        if (liquidGlassActive) {
                            listOf(
                                kuro.bgSurface.copy(alpha = if (kuro.isDark) 0.56f else 0.72f),
                                kuro.accent.copy(alpha = 0.14f),
                                Color.Transparent
                            )
                        } else {
                            listOf(
                                kuro.accent.copy(alpha = 0.24f),
                                kuro.infoAccent.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        }
                    )
                )
        ) {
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
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        when {
                            isUtilityScreen && onBack != null -> {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .then(
                                            if (liquidGlassActive) {
                                                Modifier.liquidGlassSurface(
                                                    active = true,
                                                    shape = CircleShape,
                                                    tintColor = kuro.bgSurface,
                                                    borderHighlight = Color.White,
                                                    borderLowlight = kuro.border,
                                                    cornerRadius = 20.dp,
                                                    accentGlow = kuro.infoAccent,
                                                    isDark = kuro.isDark
                                                )
                                            } else {
                                                Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(kuro.bgSurface.copy(alpha = 0.85f))
                                                    .border(
                                                        1.dp,
                                                        Brush.linearGradient(listOf(kuro.accent.copy(alpha = 0.55f), kuro.infoAccent.copy(alpha = 0.35f))),
                                                        RoundedCornerShape(14.dp)
                                                    )
                                            }
                                        )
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
                                        .size(42.dp)
                                        .then(
                                            if (liquidGlassActive) {
                                                Modifier.liquidGlassSurface(
                                                    active = true,
                                                    shape = RoundedCornerShape(14.dp),
                                                    tintColor = kuro.accentSubtle,
                                                    borderHighlight = Color.White,
                                                    borderLowlight = kuro.accent.copy(alpha = 0.45f),
                                                    cornerRadius = 14.dp,
                                                    accentGlow = kuro.infoAccent,
                                                    isDark = kuro.isDark,
                                                    elevated = true
                                                )
                                            } else {
                                                Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        Brush.linearGradient(
                                                            listOf(kuro.accent.copy(alpha = 0.44f), kuro.infoAccent.copy(alpha = 0.28f))
                                                        )
                                                    )
                                                    .border(
                                                        1.2.dp,
                                                        Brush.linearGradient(listOf(kuro.accent, kuro.infoAccent)),
                                                        RoundedCornerShape(14.dp)
                                                    )
                                            }
                                        )
                                ) {
                                    Text(
                                        text = "讀",
                                        color = if (kuro.isDark) Color.White else kuro.accent,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 19.sp
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AnimatedContent(
                                targetState = displayTitle,
                                transitionSpec = {
                                    (slideInVertically { it / 2 } + fadeIn(tween(240))) togetherWith
                                        (slideOutVertically { -it / 2 } + fadeOut(tween(160)))
                                },
                                label = "header_title"
                            ) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = subtitleText,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                letterSpacing = 0.6.sp,
                                color = kuro.accent.copy(alpha = 0.85f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (currentTab == NavTab.LIBRARY) {
                            HeaderIconCapsule(
                                onClick = {
                                    val next = when (viewMode) {
                                        ViewMode.GRID_LARGE -> ViewMode.GRID_COMPACT
                                        ViewMode.GRID_COMPACT -> ViewMode.LIST
                                        ViewMode.LIST -> ViewMode.GRID_LARGE
                                    }
                                    onViewModeChange(next)
                                },
                                testTag = "view_mode_button"
                            ) {
                                Icon(
                                    imageVector = when (viewMode) {
                                        ViewMode.GRID_LARGE -> Icons.Default.GridView
                                        ViewMode.GRID_COMPACT -> Icons.Default.ViewComfy
                                        ViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                    },
                                    contentDescription = s.t("Cambiar vista", "Change view"),
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box {
                                HeaderIconCapsule(
                                    onClick = { showSortMenu = true },
                                    testTag = "sort_button"
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sort,
                                        contentDescription = s.t("Ordenar", "Sort"),
                                        tint = kuro.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    containerColor = if (liquidGlassActive) kuro.bgSurface.copy(alpha = 0.90f) else kuro.bgSurface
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
                                HeaderIconCapsule(
                                    onClick = onToggleFilters,
                                    active = showFilters || hasActiveFilter,
                                    testTag = "toggle_filters_button"
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FilterList,
                                        contentDescription = s.t("Filtros", "Filters"),
                                        tint = if (showFilters || hasActiveFilter) kuro.accent else kuro.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (hasActiveFilter) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(kuro.accent)
                                    )
                                }
                            }
                        }

                        if (currentTab != NavTab.DOWNLOADS && (currentTab == NavTab.HOME || isLibraryGroup)) {
                            HeaderIconCapsule(
                                onClick = { onNavigateTab(NavTab.DOWNLOADS) },
                                active = activeDownloadsCount > 0,
                                testTag = "header_downloads_button"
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
                                        tint = if (activeDownloadsCount > 0) kuro.accent else kuro.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (currentTab == NavTab.HOME || isLibraryGroup) {
                            HeaderIconCapsule(
                                onClick = { onNavigateTab(NavTab.SETTINGS) },
                                testTag = "header_settings_button"
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = s.tabSettings,
                                    tint = kuro.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (!isUtilityScreen) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .then(
                                        if (liquidGlassActive) {
                                            Modifier.liquidGlassSurface(
                                                active = true,
                                                shape = CircleShape,
                                                tintColor = kuro.accent,
                                                borderHighlight = Color.White,
                                                borderLowlight = kuro.accentSecondary.copy(alpha = 0.55f),
                                                cornerRadius = 20.dp,
                                                accentGlow = kuro.accentSecondary,
                                                isDark = kuro.isDark,
                                                elevated = true
                                            )
                                        } else {
                                            Modifier
                                                .clip(RoundedCornerShape(13.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(kuro.accent, kuro.accentSecondary)
                                                    )
                                                )
                                        }
                                    )
                                    .clickable(onClick = onOpenImport)
                                    .testTag("header_import_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = s.t("Importar", "Import"),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = currentTab == NavTab.LIBRARY,
                    enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(140)) + fadeOut(tween(120))
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp)
                                .then(
                                    if (liquidGlassActive) {
                                        Modifier.liquidGlassSurface(
                                            active = true,
                                            shape = RoundedCornerShape(999.dp),
                                            tintColor = kuro.bgInput,
                                            borderHighlight = Color.White,
                                            borderLowlight = searchBorder,
                                            cornerRadius = 999.dp,
                                            accentGlow = if (searchQuery.isNotEmpty()) kuro.accent else kuro.infoAccent,
                                            isDark = kuro.isDark
                                        )
                                    } else {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(kuro.bgInput)
                                            .border(0.85.dp, searchBorder, RoundedCornerShape(14.dp))
                                    }
                                )
                                .padding(horizontal = 13.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = s.t("Buscar", "Search"),
                                tint = if (searchQuery.isNotEmpty()) kuro.accent else kuro.textMuted,
                                modifier = Modifier.size(18.dp)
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
                                    modifier = Modifier.size(36.dp)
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
                            enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                            exit = shrinkVertically(tween(140)) + fadeOut(tween(120))
                        ) {
                            Surface(
                                color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface,
                                shape = RoundedCornerShape(if (liquidGlassActive) 20.dp else 16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .then(
                                        if (liquidGlassActive) {
                                            Modifier.liquidGlassSurface(
                                                active = true,
                                                shape = RoundedCornerShape(20.dp),
                                                tintColor = kuro.bgSurface,
                                                borderHighlight = Color.White,
                                                borderLowlight = kuro.border,
                                                cornerRadius = 20.dp,
                                                accentGlow = kuro.infoAccent,
                                                isDark = kuro.isDark,
                                                elevated = true
                                            )
                                        } else {
                                            Modifier.border(0.75.dp, kuro.border.copy(alpha = 0.78f), RoundedCornerShape(16.dp))
                                        }
                                    )
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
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
                                                    .heightIn(min = 40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(kuro.accentSubtle)
                                                    .clickable(onClick = onClearFilters)
                                                    .padding(horizontal = 12.dp, vertical = 9.dp)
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
            VibeNeonDivider()
        }
    }
}

@Composable
private fun HeaderIconCapsule(
    onClick: () -> Unit,
    active: Boolean = false,
    testTag: String,
    content: @Composable () -> Unit
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .then(
                if (liquidGlassActive) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = CircleShape,
                        tintColor = if (active) kuro.accentSubtle else kuro.bgSurface,
                        borderHighlight = Color.White,
                        borderLowlight = if (active) kuro.accent.copy(alpha = 0.55f) else kuro.border,
                        cornerRadius = 20.dp,
                        accentGlow = if (active) kuro.accent else kuro.infoAccent,
                        isDark = kuro.isDark,
                        elevated = active
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) kuro.accentSubtle else kuro.bgSurface)
                        .border(
                            0.75.dp,
                            if (active) kuro.accent.copy(alpha = 0.55f) else kuro.glassHighlight,
                            RoundedCornerShape(14.dp)
                        )
                }
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        content()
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
    val liquidGlassActive = LocalLiquidGlassActive.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        Text(
            text = label,
            fontFamily = KuroMonoFont,
            style = MaterialTheme.typography.labelSmall,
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
                val chipShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .then(
                            if (liquidGlassActive) {
                                Modifier.liquidGlassSurface(
                                    active = true,
                                    shape = chipShape,
                                    tintColor = if (isSel) kuro.accentSubtle else kuro.bgElevated,
                                    borderHighlight = Color.White,
                                    borderLowlight = if (isSel) kuro.accent.copy(alpha = 0.8f) else kuro.border,
                                    cornerRadius = 999.dp,
                                    accentGlow = if (isSel) kuro.accent else null,
                                    isDark = kuro.isDark,
                                    elevated = isSel
                                )
                            } else {
                                Modifier
                                    .clip(chipShape)
                                    .background(if (isSel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(
                                        0.75.dp,
                                        if (isSel) kuro.accent.copy(alpha = 0.8f) else kuro.border.copy(alpha = 0.68f),
                                        chipShape
                                    )
                            }
                        )
                        .clickable { onSelect(key) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) (if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent) else kuro.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
