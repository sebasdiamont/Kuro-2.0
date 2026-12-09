package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.MangaItem
import com.example.data.model.ViewMode
import com.example.ui.components.MangaCard
import com.example.ui.theme.LocalKuroColors

@Composable
fun LibraryScreen(
    mangas: List<MangaItem>,
    viewMode: ViewMode,
    hasActiveQueryOrFilter: Boolean,
    onClearFilters: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    onToggleFavorite: (MangaItem) -> Unit,
    onToggleRead: (MangaItem) -> Unit,
    onEdit: (MangaItem) -> Unit,
    onDelete: (MangaItem) -> Unit,
    onAddToCollection: (MangaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current

    if (mangas.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.SearchOff,
                    contentDescription = "Sin resultados",
                    tint = kuro.textMuted,
                    modifier = Modifier.size(52.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (hasActiveQueryOrFilter) "Sin coincidencias en la biblioteca" else "No hay títulos en tu biblioteca",
                    style = MaterialTheme.typography.titleMedium,
                    color = kuro.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (hasActiveQueryOrFilter) "Prueba ajustando los filtros o la búsqueda." else "Importa archivos CBZ, ZIP, PDF, EPUB o carpetas de imágenes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = if (hasActiveQueryOrFilter) onClearFilters else onOpenImport,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("library_empty_action")
                ) {
                    Text(if (hasActiveQueryOrFilter) "Restablecer filtros" else "Importar archivos")
                }
            }
        }
        return
    }

    if (viewMode == ViewMode.LIST) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier.fillMaxSize()
        ) {
            items(mangas, key = { it.id }) { manga ->
                MangaCard(
                    manga = manga,
                    viewMode = ViewMode.LIST,
                    onOpen = onOpenDetails,
                    onRead = onRead,
                    onToggleFavorite = onToggleFavorite,
                    onToggleRead = onToggleRead,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onAddToCollection = onAddToCollection
                )
            }
        }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val minCardWidth = if (viewMode == ViewMode.GRID_COMPACT) 128.dp else 166.dp
            val columns = (maxWidth / minCardWidth).toInt().coerceIn(2, 6)
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(mangas, key = { it.id }) { manga ->
                    MangaCard(
                        manga = manga,
                        viewMode = viewMode,
                        onOpen = onOpenDetails,
                        onRead = onRead,
                        onToggleFavorite = onToggleFavorite,
                        onToggleRead = onToggleRead,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onAddToCollection = onAddToCollection
                    )
                }
            }
        }
    }
}
