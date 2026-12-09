package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
    var showSortMenu by remember { mutableStateOf(false) }
    val hasActiveFilter = formatFilter != "all" || statusFilter != "all" || storageFilter != "all"

    Surface(
        color = kuro.bgSurface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(width = 0.5.dp, color = kuro.border)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Top Header Row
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
                            .background(kuro.accent)
                    ) {
                        Text(
                            text = "玄",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    Column {
                        Text(
                            text = if (currentTab == NavTab.HOME) "Kuro Library" else currentTab.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$totalCount títulos offline",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textMuted
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (currentTab == NavTab.LIBRARY) {
                        // Cycle or toggle ViewMode
                        IconButton(
                            onClick = {
                                val next = when (viewMode) {
                                    ViewMode.GRID_LARGE -> ViewMode.GRID_COMPACT
                                    ViewMode.GRID_COMPACT -> ViewMode.LIST
                                    ViewMode.LIST -> ViewMode.GRID_LARGE
                                }
                                onViewModeChange(next)
                            },
                            modifier = Modifier.testTag("view_mode_button")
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
                                modifier = Modifier.testTag("sort_button")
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
                                                text = opt.label,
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
                                modifier = Modifier.testTag("toggle_filters_button")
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
                                        .padding(8.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(kuro.accent)
                                )
                            }
                        }
                    }

                    FilledIconButton(
                        onClick = onOpenImport,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("header_import_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Importar archivos"
                        )
                    }
                }
            }

            // Search bar shown on Library & Home when desired (specifically Library always, or Home if searching)
            if (currentTab == NavTab.LIBRARY) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(kuro.bgInput)
                        .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Buscar",
                        tint = kuro.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Buscar título, autor, género o etiqueta...",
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
                            modifier = Modifier.size(32.dp)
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

                AnimatedVisibility(visible = showFilters) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        FilterChipStrip(
                            label = "Formato",
                            options = listOf(
                                "all" to "Todos",
                                "cbz" to "CBZ",
                                "zip" to "ZIP",
                                "pdf" to "PDF",
                                "epub" to "EPUB",
                                "folder" to "Carpeta",
                                "image" to "Imagen"
                            ),
                            selected = formatFilter,
                            onSelect = onFormatFilterChange
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FilterChipStrip(
                            label = "Estado",
                            options = listOf(
                                "all" to "Todos",
                                "reading" to "Leyendo",
                                "completed" to "Completado",
                                "plan_to_read" to "Por leer",
                                "favorites" to "Favoritos"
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
                                label = "Archivo",
                                options = listOf(
                                    "all" to "Todos",
                                    "internal" to "Copia interna",
                                    "reference" to "Original",
                                    "unavailable" to "Sin acceso"
                                ),
                                selected = storageFilter,
                                onSelect = onStorageFilterChange,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasActiveFilter) {
                                Text(
                                    text = "Limpiar",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent,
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
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSel) kuro.accent else kuro.textSecondary
                )
            }
        }
    }
}
