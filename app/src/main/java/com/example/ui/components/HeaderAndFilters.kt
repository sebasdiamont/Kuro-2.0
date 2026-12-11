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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewComfy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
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

    val subtitleText = when (currentTab) {
        NavTab.HOME -> "KURO 2.0 · $totalCount ${if (totalCount == 1) s.titleSingular else s.titlePlural}"
        NavTab.DOWNLOADS -> "HUB LOCAL Y EN SEGUNDO PLANO"
        NavTab.SETTINGS -> "AJUSTES Y COPIAS DE SEGURIDAD"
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
                        Brush.horizontalGradient(
                            listOf(kuro.accent.copy(alpha = 0.08f), Color.Transparent)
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary))
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(11.dp))
                        ) {
                            Text(
                                text = "讀",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            AnimatedContent(
                                targetState = if (currentTab == NavTab.HOME) "Kuro Library" else currentTab.localizedLabel(s),
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "header_title"
                            ) { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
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
                                color = kuro.textMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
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

                        if (currentTab != NavTab.SETTINGS && currentTab != NavTab.DOWNLOADS) {
                            FilledIconButton(
                                onClick = onOpenImport,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = kuro.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .size(44.dp)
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
                                .height(46.dp)
                                .clip(RoundedCornerShape(23.dp))
                                .background(kuro.bgInput)
                                .border(1.dp, searchBorder, RoundedCornerShape(23.dp))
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
                                    modifier = Modifier.size(36.dp)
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
                            Column(modifier = Modifier.padding(top = 10.dp)) {
                                FilterChipStrip(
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
                                Spacer(modifier = Modifier.height(6.dp))
                                FilterChipStrip(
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
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    FilterChipStrip(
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
                                            color = kuro.accent,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .clickable(onClick = onClearFilters)
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                                .testTag("clear_filters_button")
                                        )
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
                    .background(kuro.border)
            )
        }
    }
}

@Composable
private fun FilterChipStrip(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState())
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textMuted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(end = 6.dp)
        )
        options.forEach { (key, title) ->
            val isSel = selected == key
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSel) kuro.accentSubtle else kuro.bgElevated)
                    .border(
                        1.dp,
                        if (isSel) kuro.accent else kuro.border,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelect(key) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSel) kuro.accent else kuro.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
