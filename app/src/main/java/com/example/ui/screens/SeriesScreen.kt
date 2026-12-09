package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MangaItem
import com.example.data.model.Series
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import java.util.UUID

@Composable
fun SeriesScreen(
    seriesList: List<Series>,
    mangas: List<MangaItem>,
    selectedSeriesId: String?,
    onSelectSeries: (String?) -> Unit,
    onSaveSeries: (Series) -> Unit,
    onDeleteSeries: (String) -> Unit,
    onAddTomeToSeries: (String, String, Int?, String?) -> Unit,
    onRemoveTomeFromSeries: (String) -> Unit,
    onReorderTomes: (String, List<String>) -> Unit,
    onUpdateTomeMeta: (MangaItem, Int?, String?, String) -> Unit,
    onOpenImportForSeries: (String) -> Unit,
    onOpenDetails: (MangaItem) -> Unit,
    onRead: (MangaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var showCreateEditDialog by remember { mutableStateOf<Series?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf<Series?>(null) }
    var showAssignDialogForSeries by remember { mutableStateOf<Series?>(null) }
    var editingTome by remember { mutableStateOf<MangaItem?>(null) }

    val selectedSeries = remember(seriesList, selectedSeriesId) {
        seriesList.firstOrNull { it.id == selectedSeriesId }
    }

    if (selectedSeries != null) {
        val seriesTomes = remember(mangas, selectedSeries) {
            val raw = mangas.filter { it.seriesId == selectedSeries.id }
            when (selectedSeries.sortBy) {
                "number" -> raw.sortedWith(compareBy({ it.volumeNumber ?: Int.MAX_VALUE }, { it.title }))
                "title" -> raw.sortedBy { it.title.lowercase() }
                else -> {
                    val idxMap = selectedSeries.tomeIds.withIndex().associate { it.value to it.index }
                    raw.sortedWith(compareBy({ idxMap[it.id] ?: it.orderIndex ?: Int.MAX_VALUE }, { it.volumeNumber ?: Int.MAX_VALUE }))
                }
            }
        }
        val totalPages = seriesTomes.sumOf { it.pageCount }.coerceAtLeast(1)
        val readPages = seriesTomes.sumOf { it.currentPage.coerceAtMost(it.pageCount) }
        val overallPercent = ((readPages.toFloat() / totalPages) * 100).toInt().coerceIn(0, 100)

        Column(modifier = modifier.fillMaxSize()) {
            // Series Detail Top Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(kuro.bgSurface)
                    .border(0.5.dp, kuro.border)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = { onSelectSeries(null) },
                        modifier = Modifier.testTag("series_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a series", tint = kuro.textPrimary)
                    }
                    Column {
                        Text(
                            text = selectedSeries.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${seriesTomes.size} tomo(s) · $overallPercent% completado",
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textMuted
                        )
                    }
                }
                Row {
                    IconButton(onClick = {
                        isCreatingNew = false
                        showCreateEditDialog = selectedSeries
                    }) {
                        Icon(Icons.Default.Edit, contentDescription = "Editar serie", tint = kuro.textSecondary)
                    }
                    IconButton(onClick = { showDeleteConfirm = selectedSeries }) {
                        Icon(Icons.Default.Delete, contentDescription = "Eliminar serie", tint = kuro.danger)
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            if (selectedSeries.author.isNotBlank() || selectedSeries.genre.isNotBlank()) {
                                Text(
                                    text = listOf(selectedSeries.author, selectedSeries.genre).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = kuro.accent
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            if (selectedSeries.description.isNotBlank()) {
                                Text(
                                    text = selectedSeries.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            LinearProgressIndicator(
                                progress = { overallPercent / 100f },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onOpenImportForSeries(selectedSeries.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("series_import_tome_button")
                                ) {
                                    Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Importar tomo", style = MaterialTheme.typography.labelMedium)
                                }
                                OutlinedButton(
                                    onClick = { showAssignDialogForSeries = selectedSeries },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("series_assign_existing_button")
                                ) {
                                    Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Vincular", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                }
                            }
                        }
                    }
                }

                // Sort options row
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Orden:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                        listOf("manual" to "Manual", "number" to "Por Nº", "title" to "Título").forEach { (key, label) ->
                            val sel = selectedSeries.sortBy == key
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onSaveSeries(selectedSeries.copy(sortBy = key)) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) kuro.accent else kuro.textSecondary)
                            }
                        }
                    }
                }

                if (seriesTomes.isEmpty()) {
                    item {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp)
                        ) {
                            Text(
                                text = "Esta serie aún no tiene tomos vinculados.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = kuro.textMuted
                            )
                        }
                    }
                } else {
                    itemsIndexed(seriesTomes, key = { _, t -> t.id }) { index, tome ->
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenDetails(tome) }
                                .testTag("series_tome_${tome.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                MangaCoverImage(
                                    coverPath = tome.coverPath,
                                    title = tome.title,
                                    modifier = Modifier
                                        .width(52.dp)
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tome.volumeLabel ?: "Tomo ${tome.volumeNumber ?: (index + 1)}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                    Text(
                                        text = tome.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Pág. ${tome.currentPage}/${tome.pageCount} · ${tome.progressPercent}%",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textMuted
                                    )
                                }
                                if (selectedSeries.sortBy == "manual" && seriesTomes.size > 1) {
                                    Column {
                                        IconButton(
                                            enabled = index > 0,
                                            onClick = {
                                                val ids = seriesTomes.map { it.id }.toMutableList()
                                                val tmp = ids[index - 1]
                                                ids[index - 1] = ids[index]
                                                ids[index] = tmp
                                                onReorderTomes(selectedSeries.id, ids)
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, "Subir tomo", tint = if (index > 0) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.3f), modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            enabled = index < seriesTomes.lastIndex,
                                            onClick = {
                                                val ids = seriesTomes.map { it.id }.toMutableList()
                                                val tmp = ids[index + 1]
                                                ids[index + 1] = ids[index]
                                                ids[index] = tmp
                                                onReorderTomes(selectedSeries.id, ids)
                                            },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, "Bajar tomo", tint = if (index < seriesTomes.lastIndex) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.3f), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                IconButton(onClick = { editingTome = tome }) {
                                    Icon(Icons.Default.Edit, "Editar tomo", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRemoveTomeFromSeries(tome.id) }) {
                                    Icon(Icons.Default.LinkOff, "Quitar de serie", tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRead(tome) }) {
                                    Icon(Icons.Default.PlayArrow, "Leer tomo", tint = kuro.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column {
                    Text(s.seriesTitle, style = MaterialTheme.typography.titleLarge, color = kuro.textPrimary)
                    Text("${seriesList.size}", style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                }
                Button(
                    onClick = {
                        isCreatingNew = true
                        showCreateEditDialog = Series(
                            id = "series_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                            title = ""
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("create_series_button")
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.newSeries)
                }
            }

            if (seriesList.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CollectionsBookmark, null, tint = kuro.textMuted, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Aún no tienes series agrupadas", style = MaterialTheme.typography.titleMedium, color = kuro.textPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Agrupa varios volúmenes o capítulos de una misma obra en una serie.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = (maxWidth / 172.dp).toInt().coerceIn(2, 5)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(seriesList, key = { it.id }) { series ->
                            val tomes = mangas.filter { it.seriesId == series.id }
                            val cover = series.coverPath ?: tomes.firstOrNull()?.coverPath.orEmpty()
                            val avgProgress = if (tomes.isEmpty()) 0 else tomes.sumOf { it.progressPercent } / tomes.size
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .border(1.dp, kuro.border, RoundedCornerShape(18.dp))
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onSelectSeries(series.id) }
                                    .testTag("series_card_${series.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(3f / 4f)
                                            .background(kuro.bgBase)
                                    ) {
                                        MangaCoverImage(cover, series.title, Modifier.fillMaxSize())
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.Black.copy(alpha = 0.8f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "${tomes.size} tomos",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = series.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = kuro.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = series.author.ifBlank { "Varios autores" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = { avgProgress / 100f },
                                            color = kuro.accent,
                                            trackColor = kuro.bgElevated,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(99.dp))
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

    // Create / Edit Series Dialog
    showCreateEditDialog?.let { editing ->
        var title by remember(editing.id) { mutableStateOf(editing.title) }
        var author by remember(editing.id) { mutableStateOf(editing.author) }
        var genre by remember(editing.id) { mutableStateOf(editing.genre) }
        var desc by remember(editing.id) { mutableStateOf(editing.description) }

        AlertDialog(
            onDismissRequest = { showCreateEditDialog = null },
            containerColor = kuro.bgCard,
            title = { Text(if (isCreatingNew) "Nueva Serie" else "Editar Serie", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre de la serie") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Autor / Mangaka") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Género") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Sinopsis") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    onClick = {
                        onSaveSeries(editing.copy(title = title.trim(), author = author.trim(), genre = genre.trim(), description = desc.trim()))
                        showCreateEditDialog = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateEditDialog = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    // Delete Series Dialog
    showDeleteConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            containerColor = kuro.bgCard,
            title = { Text("¿Eliminar serie \"${target.title}\"?", color = kuro.textPrimary) },
            text = { Text("La agrupación se eliminará, pero los tomos y archivos permanecerán intactos en tu Biblioteca.", color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSeries(target.id)
                        showDeleteConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text("Eliminar serie") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }

    // Assign Existing Manga Dialog
    showAssignDialogForSeries?.let { series ->
        val candidates = remember(mangas, series.id) { mangas.filter { it.seriesId != series.id } }
        AlertDialog(
            onDismissRequest = { showAssignDialogForSeries = null },
            containerColor = kuro.bgCard,
            title = { Text("Vincular tomo a \"${series.title}\"", color = kuro.textPrimary) },
            text = {
                if (candidates.isEmpty()) {
                    Text("Todos tus títulos ya están vinculados a esta serie.", color = kuro.textSecondary)
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(candidates, key = { it.id }) { cand ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgElevated)
                                    .clickable {
                                        onAddTomeToSeries(series.id, cand.id, null, null)
                                        showAssignDialogForSeries = null
                                    }
                                    .padding(10.dp)
                            ) {
                                Text(cand.title, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.Add, null, tint = kuro.accent)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAssignDialogForSeries = null }) { Text("Cerrar", color = kuro.textSecondary) }
            }
        )
    }

    // Edit Tome Number / Label Dialog
    editingTome?.let { tome ->
        var title by remember(tome.id) { mutableStateOf(tome.title) }
        var volNumText by remember(tome.id) { mutableStateOf(tome.volumeNumber?.toString() ?: "") }
        var volLabel by remember(tome.id) { mutableStateOf(tome.volumeLabel ?: "") }

        AlertDialog(
            onDismissRequest = { editingTome = null },
            containerColor = kuro.bgCard,
            title = { Text("Editar tomo", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = volNumText, onValueChange = { volNumText = it.filter { ch -> ch.isDigit() } }, label = { Text("Número de tomo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = volLabel, onValueChange = { volLabel = it }, label = { Text("Etiqueta (ej. Tomo 01, Especial)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateTomeMeta(tome, volNumText.toIntOrNull(), volLabel.trim(), title.trim())
                        editingTome = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editingTome = null }) { Text("Cancelar", color = kuro.textSecondary) }
            }
        )
    }
}
