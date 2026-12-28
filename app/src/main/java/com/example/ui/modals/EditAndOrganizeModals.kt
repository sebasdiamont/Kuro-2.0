package com.example.ui.modals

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Collection
import com.example.data.model.MangaItem
import com.example.data.model.ReadingDirection
import com.example.data.model.ReadingStatus
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@Composable
private fun OrganizeSelectorOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgSurface)
            .border(0.75.dp, if (selected) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) kuro.accent else kuro.textSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMetadataModal(
    manga: MangaItem,
    seriesList: List<Series>,
    onDismiss: () -> Unit,
    onSave: (MangaItem) -> Unit,
    onAssignSeries: (String?, Int?, String?) -> Unit
) {
    val kuro = LocalKuroColors.current
    var title by remember(manga.id) { mutableStateOf(manga.title) }
    var author by remember(manga.id) { mutableStateOf(manga.author) }
    var genre by remember(manga.id) { mutableStateOf(manga.genre) }
    var description by remember(manga.id) { mutableStateOf(manga.description) }
    var tagsText by remember(manga.id) { mutableStateOf(manga.tags.joinToString(", ")) }
    var status by remember(manga.id) { mutableStateOf(manga.status) }
    var direction by remember(manga.id) { mutableStateOf(manga.readingDirection) }
    var selectedSeriesId by remember(manga.id) { mutableStateOf(manga.seriesId) }
    var volumeNumberText by remember(manga.id) { mutableStateOf(manga.volumeNumber?.toString() ?: "") }
    var volumeLabel by remember(manga.id) { mutableStateOf(manga.volumeLabel ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Editar metadatos",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Autor / Mangaka") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Género") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tagsText, onValueChange = { tagsText = it }, label = { Text("Etiquetas (separadas por coma)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Sinopsis") }, maxLines = 3, modifier = Modifier.fillMaxWidth())

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Text("Estado de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ReadingStatus.entries.forEach { st ->
                        OrganizeSelectorOption(
                            label = st.label,
                            selected = status == st,
                            onClick = { status = st }
                        )
                    }
                }

                Text("Dirección de lectura", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ReadingDirection.entries.forEach { dir ->
                        OrganizeSelectorOption(
                            label = dir.label,
                            selected = direction == dir,
                            onClick = { direction = dir }
                        )
                    }
                }

                if (seriesList.isNotEmpty()) {
                    Text("Vincular a Serie", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OrganizeSelectorOption(
                            label = "Ninguna",
                            selected = selectedSeriesId == null,
                            onClick = { selectedSeriesId = null }
                        )
                        seriesList.forEach { ser ->
                            OrganizeSelectorOption(
                                label = ser.title,
                                selected = selectedSeriesId == ser.id,
                                onClick = { selectedSeriesId = ser.id }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = volumeNumberText,
                        onValueChange = { volumeNumberText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nº Tomo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = volumeLabel,
                        onValueChange = { volumeLabel = it },
                        label = { Text("Etiqueta") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val tags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val vNum = volumeNumberText.toIntOrNull()
                    val vLabel = volumeLabel.trim().takeIf { it.isNotEmpty() }
                    onSave(
                        manga.copy(
                            title = title.trim(),
                            author = author.trim().ifEmpty { "Autor desconocido" },
                            genre = genre.trim().ifEmpty { "General" },
                            description = description.trim(),
                            tags = tags,
                            status = status,
                            readingDirection = direction,
                            volumeNumber = vNum,
                            volumeLabel = vLabel
                        )
                    )
                    if (selectedSeriesId != manga.seriesId) {
                        onAssignSeries(selectedSeriesId, vNum, vLabel)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("edit_meta_save_button")
            ) { Text("Guardar", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun AddToCollectionModal(
    manga: MangaItem,
    collections: List<Collection>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    val kuro = LocalKuroColors.current
    val selectedIds = remember(manga.id) { mutableStateListOf<String>().apply { addAll(manga.collections) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Colecciones de \"${manga.title}\"",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(kuro.bgSurface)
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
            ) {
                items(collections, key = { it.id }) { col ->
                    val checked = selectedIds.contains(col.id)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (checked) kuro.accentSubtle.copy(alpha = 0.25f) else kuro.bgSurface)
                            .clickable {
                                if (checked) selectedIds.remove(col.id) else selectedIds.add(col.id)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                if (checked) selectedIds.remove(col.id) else selectedIds.add(col.id)
                            },
                            colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(col.name, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
                            if (col.description.isNotBlank()) {
                                Text(col.description, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(selectedIds.toList())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = kuro.textSecondary)
            }
        }
    )
}

@Composable
fun ChapterManagerModal(
    manga: MangaItem,
    onDismiss: () -> Unit,
    onReadChapter: (Int) -> Unit,
    onUpdateManga: (MangaItem) -> Unit
) {
    val kuro = LocalKuroColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Capítulos (${manga.chapters.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
        },
        text = {
            if (manga.chapters.isEmpty()) {
                Text("Este título se lee como un tomo continuo de ${manga.pageCount} páginas.", color = kuro.textSecondary)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(kuro.bgSurface)
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                ) {
                    items(manga.chapters, key = { it.id }) { ch ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val updated = manga.chapters.map {
                                        if (it.id == ch.id) it.copy(isRead = !it.isRead) else it
                                    }
                                    onUpdateManga(manga.copy(chapters = updated))
                                },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (ch.isRead) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = "Marcar leído",
                                    tint = if (ch.isRead) kuro.success else kuro.textMuted
                                )
                            }
                            val rangeInfo = if (ch.endPage >= ch.startPage && ch.endPage > 0) {
                                "Págs. ${ch.startPage}–${ch.endPage} (${ch.pageCount})"
                            } else {
                                "${ch.pageCount} pág."
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ch.title, style = MaterialTheme.typography.titleSmall, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Cap. ${ch.chapterNumber} · $rangeInfo", fontFamily = KuroMonoFont, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                                val chFolder = ch.folderPath
                                if (!chFolder.isNullOrBlank()) {
                                    Text(
                                        text = chFolder.substringAfterLast("Manga/", chFolder),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val jumpPage = if (ch.startPage > 0) ch.startPage else ch.currentPage.coerceAtLeast(1)
                                    onReadChapter(jumpPage)
                                    onDismiss()
                                },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, "Leer capítulo", tint = kuro.accent)
                            }
                        }
                        HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cerrar", color = kuro.accent, maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun DeleteMangaModal(
    manga: MangaItem,
    onDismiss: () -> Unit,
    onDeleteInternalOnly: () -> Unit,
    onDeleteComplete: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val isInternal = manga.storageType == StorageType.INTERNAL

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Eliminar \"${manga.title}\"",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isInternal) {
                        "Este título tiene una copia interna almacenada en Kuro Library (${String.format("%.1f MB", manga.fileSize / (1024f * 1024f))}). ¿Qué deseas hacer?"
                    } else {
                        "Se eliminará el acceso y el progreso de lectura en Kuro Library. El archivo original en tu dispositivo no se borrará."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary
                )
                if (isInternal) {
                    OutlinedButton(
                        onClick = onDeleteInternalOnly,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("delete_internal_only_button")
                    ) {
                        Text("Borrar solo copia interna (mantener ficha)", color = kuro.textPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDeleteComplete,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("delete_complete_button")
            ) { Text("Eliminar completamente", maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
        }
    )
}
