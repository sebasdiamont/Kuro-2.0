package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MangaItem
import com.example.data.model.Series
import com.example.ui.components.KuroEmptyStateCard
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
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
    onSwitchShelf: (String) -> Unit = {},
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
        val heroCover = selectedSeries.coverPath ?: seriesTomes.firstOrNull()?.coverPath.orEmpty()

        Column(
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(kuro.bgSurface)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = { onSelectSeries(null) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("series_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.t("Volver a series", "Back to series"), tint = kuro.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedSeries.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = s.t("${seriesTomes.size} tomo(s) · $overallPercent% completado", "${seriesTomes.size} volume(s) · $overallPercent% completed"),
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.accent
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = {
                            isCreatingNew = false
                            showCreateEditDialog = selectedSeries
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = s.t("Editar serie", "Edit series"), tint = kuro.textSecondary)
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = selectedSeries },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = s.t("Eliminar serie", "Delete series"), tint = kuro.danger)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(kuro.border)
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.accent.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (heroCover.isNotBlank()) {
                                    MangaCoverImage(
                                        coverPath = heroCover,
                                        title = selectedSeries.title,
                                        modifier = Modifier
                                            .width(70.dp)
                                            .height(100.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (selectedSeries.author.isNotBlank() || selectedSeries.genre.isNotBlank()) {
                                        Text(
                                            text = listOf(selectedSeries.author, selectedSeries.genre).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = kuro.accent
                                        )
                                    }
                                    Text(
                                        text = selectedSeries.description.ifBlank { s.t("Progreso acumulado de la serie: $overallPercent%", "Cumulative series progress: $overallPercent%") },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            LinearProgressIndicator(
                                progress = { overallPercent / 100f },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = { onOpenImportForSeries(selectedSeries.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("series_import_tome_button")
                                ) {
                                    Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.t("Importar tomo", "Import volume"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { showAssignDialogForSeries = selectedSeries },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("series_assign_existing_button")
                                ) {
                                    Icon(Icons.Default.Add, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(s.t("Vincular", "Link"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.t("Orden:", "Order:"), style = MaterialTheme.typography.labelMedium, color = kuro.textMuted)
                        listOf("manual" to s.t("Manual", "Manual"), "number" to s.t("Por Nº", "By #"), "title" to s.t("Título", "Title")).forEach { (key, label) ->
                            val sel = selectedSeries.sortBy == key
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) kuro.accentSubtle else kuro.bgCard)
                                    .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                    .clickable { onSaveSeries(selectedSeries.copy(sortBy = key)) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) kuro.accent else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                if (seriesTomes.isEmpty()) {
                    item {
                        KuroEmptyStateCard(
                            icon = Icons.Default.CollectionsBookmark,
                            title = s.t("Sin tomos vinculados", "No linked volumes"),
                            subtitle = s.t("Importa un archivo o vincula una obra ya existente en tu biblioteca.", "Import a file or link an existing item from your library."),
                            primaryLabel = s.t("Vincular existente", "Link existing"),
                            onPrimary = { showAssignDialogForSeries = selectedSeries }
                        )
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
                                        .width(54.dp)
                                        .height(78.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = tome.volumeLabel ?: s.t("Tomo ${tome.volumeNumber ?: (index + 1)}", "Vol. ${tome.volumeNumber ?: (index + 1)}"),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = tome.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = s.t("Pág. ${tome.currentPage}/${tome.pageCount} · ${tome.progressPercent}%", "Pg. ${tome.currentPage}/${tome.pageCount} · ${tome.progressPercent}%"),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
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
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, s.t("Subir tomo", "Move up"), tint = if (index > 0) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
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
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, s.t("Bajar tomo", "Move down"), tint = if (index < seriesTomes.lastIndex) kuro.textSecondary else kuro.textMuted.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                IconButton(onClick = { editingTome = tome }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Default.Edit, s.t("Editar tomo", "Edit volume"), tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRemoveTomeFromSeries(tome.id) }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Default.LinkOff, s.t("Quitar de serie", "Remove from series"), tint = kuro.textMuted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRead(tome) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.PlayArrow, s.t("Leer tomo", "Read volume"), tint = kuro.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(kuro.bgBase)
        ) {
            LibrarySectionSwitcherStrip(
                activeSection = "series",
                onSelectSection = onSwitchShelf
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.seriesTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    Text(
                        text = s.t("${seriesList.size} serie(s) · ${mangas.count { it.seriesId != null }} tomos vinculados", "${seriesList.size} series · ${mangas.count { it.seriesId != null }} linked volumes"),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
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
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("create_series_button")
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(s.newSeries, maxLines = 1, softWrap = false)
                }
            }

            if (seriesList.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    KuroEmptyStateCard(
                        icon = Icons.Default.CollectionsBookmark,
                        title = s.t("Aún no tienes series agrupadas", "No grouped series yet"),
                        subtitle = s.t("Agrupa varios volúmenes o capítulos de una misma obra para leerlos en orden continuo.", "Group multiple volumes or chapters of a work to read them continuously."),
                        primaryLabel = s.newSeries,
                        onPrimary = {
                            isCreatingNew = true
                            showCreateEditDialog = Series(
                                id = "series_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                                title = ""
                            )
                        }
                    )
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = (maxWidth / 168.dp).toInt().coerceIn(2, 5)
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
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectSeries(series.id) }
                                    .testTag("series_card_${series.id}")
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.72f)
                                            .background(kuro.bgBase)
                                    ) {
                                        MangaCoverImage(cover, series.title, Modifier.fillMaxSize())
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(Color.Black.copy(alpha = 0.2f), Color.Transparent, Color.Black.copy(alpha = 0.72f))
                                                    )
                                                )
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color.Black.copy(alpha = 0.82f))
                                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = s.t("${tomes.size} tomos", "${tomes.size} vol."),
                                                fontFamily = KuroMonoFont,
                                                fontSize = 10.sp,
                                                color = Color.White,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(kuro.accent)
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "$avgProgress%",
                                                fontFamily = KuroMonoFont,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = series.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = kuro.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = series.author.ifBlank { s.t("Varios autores", "Various authors") },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        LinearProgressIndicator(
                                            progress = { avgProgress / 100f },
                                            color = kuro.accent,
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
                    }
                }
            }
        }
    }

    showCreateEditDialog?.let { editing ->
        var title by remember(editing.id) { mutableStateOf(editing.title) }
        var author by remember(editing.id) { mutableStateOf(editing.author) }
        var genre by remember(editing.id) { mutableStateOf(editing.genre) }
        var desc by remember(editing.id) { mutableStateOf(editing.description) }

        AlertDialog(
            onDismissRequest = { showCreateEditDialog = null },
            containerColor = kuro.bgCard,
            title = { Text(if (isCreatingNew) s.t("Nueva Serie", "New Series") else s.t("Editar Serie", "Edit Series"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(s.t("Nombre de la serie", "Series name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text(s.t("Autor / Mangaka", "Author / Creator")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text(s.t("Género", "Genre")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(s.t("Sinopsis", "Synopsis")) }, maxLines = 3, modifier = Modifier.fillMaxWidth())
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
                ) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateEditDialog = null }) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }

    showDeleteConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Eliminar serie \"${target.title}\"?", "Delete series \"${target.title}\"?"), color = kuro.textPrimary) },
            text = { Text(s.t("La agrupación se eliminará, pero los tomos y archivos permanecerán intactos en tu Biblioteca.", "The group will be removed, but volumes and files stay intact in your Library."), color = kuro.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSeries(target.id)
                        showDeleteConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Eliminar serie", "Delete series")) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = null }) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }

    showAssignDialogForSeries?.let { series ->
        val candidates = remember(mangas, series.id) { mangas.filter { it.seriesId != series.id } }
        AlertDialog(
            onDismissRequest = { showAssignDialogForSeries = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Vincular tomo a \"${series.title}\"", "Link volume to \"${series.title}\""), color = kuro.textPrimary) },
            text = {
                if (candidates.isEmpty()) {
                    Text(s.t("Todos tus títulos ya están vinculados a esta serie.", "All your titles are already linked to this series."), color = kuro.textSecondary)
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(candidates, key = { it.id }) { cand ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgElevated)
                                    .clickable {
                                        onAddTomeToSeries(series.id, cand.id, null, null)
                                        showAssignDialogForSeries = null
                                    }
                                    .padding(12.dp)
                            ) {
                                Text(cand.title, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(Icons.Default.Add, null, tint = kuro.accent)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAssignDialogForSeries = null }) { Text(s.close, color = kuro.textSecondary) }
            }
        )
    }

    editingTome?.let { tome ->
        var title by remember(tome.id) { mutableStateOf(tome.title) }
        var volNumText by remember(tome.id) { mutableStateOf(tome.volumeNumber?.toString() ?: "") }
        var volLabel by remember(tome.id) { mutableStateOf(tome.volumeLabel ?: "") }

        AlertDialog(
            onDismissRequest = { editingTome = null },
            containerColor = kuro.bgCard,
            title = { Text(s.t("Editar tomo", "Edit volume"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(s.t("Título", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = volNumText, onValueChange = { volNumText = it.filter { ch -> ch.isDigit() } }, label = { Text(s.t("Número de tomo", "Volume number")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = volLabel, onValueChange = { volLabel = it }, label = { Text(s.t("Etiqueta (ej. Tomo 01, Especial)", "Label (e.g. Vol. 01, Special)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateTomeMeta(tome, volNumText.toIntOrNull(), volLabel.trim(), title.trim())
                        editingTome = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                ) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingTome = null }) { Text(s.cancel, color = kuro.textSecondary) }
            }
        )
    }
}
