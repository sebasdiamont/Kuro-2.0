package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import com.example.data.model.MangaItem
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.repository.OfflineCompletenessRecord
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaDetailsModal(
    manga: MangaItem,
    series: Series?,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRead: () -> Unit,
    onEdit: () -> Unit,
    onEditBookText: (() -> Unit)? = null,
    onManageCollections: () -> Unit,
    onManageChapters: () -> Unit,
    onChangeCover: () -> Unit,
    onConvertToInternal: () -> Unit,
    onRelinkFile: () -> Unit,
    onDelete: () -> Unit,
    offlineRecord: OfflineCompletenessRecord? = null,
    onRetryMissingItems: (() -> Unit)? = null,
    onTranslate: (() -> Unit)? = null
) {
    val kuro = LocalKuroColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fileSizeMb = if (manga.fileSize > 0) String.format("%.1f MB", manga.fileSize / (1024f * 1024f)) else "Demo"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${manga.format.ext.uppercase()} · $fileSizeMb",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent
                )
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("details_close_button")) {
                    Icon(Icons.Default.Close, "Cerrar detalles", tint = kuro.textMuted)
                }
            }

            // Cover + Meta
            Row(modifier = Modifier.fillMaxWidth()) {
                MangaCoverImage(
                    coverPath = manga.coverPath,
                    title = manga.title,
                    modifier = Modifier
                        .width(106.dp)
                        .height(152.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onChangeCover)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = manga.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = kuro.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = manga.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textSecondary
                    )
                    if (series != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.accentSubtle)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${series.title}${manga.volumeLabel?.let { " · $it" } ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Estado: ${manga.status.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )
                    Text(
                        text = if (manga.storageType == StorageType.INTERNAL) "Almacenamiento: Copia interna" else "Almacenamiento: Referencia al archivo",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (manga.storageType == StorageType.INTERNAL) kuro.accentSecondary else kuro.success
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { manga.progressPercent / 100f },
                        color = if (manga.isFinished) kuro.success else kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Página ${manga.currentPage} de ${manga.pageCount} (${manga.progressPercent}%)",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
            }

            if (!manga.isAvailable) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    color = kuro.danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, kuro.danger.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger)
                            Text("Archivo original no accesible", style = MaterialTheme.typography.titleSmall, color = kuro.danger)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "El archivo \"${manga.originalFilename}\" fue movido o perdió permisos de acceso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onRelinkFile,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Localizar archivo")
                        }
                    }
                }
            }

            if (offlineRecord != null) {
                Spacer(modifier = Modifier.height(12.dp))
                val complete = offlineRecord.isComplete && offlineRecord.failedItems.isEmpty()
                val tone = if (complete) kuro.success else kuro.warning
                Surface(
                    color = tone.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tone.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (complete) Icons.Default.CloudDone else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = tone,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (complete) "Completa offline" else "Incompleta / Pendiente de reintento",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tone
                            )
                        }
                        Text(
                            text = buildString {
                                append("Elementos locales: ${offlineRecord.downloadedCount}/${offlineRecord.expectedCount.coerceAtLeast(offlineRecord.downloadedCount)}")
                                if (offlineRecord.originalResCount > 0 || offlineRecord.smallOnlyCount > 0) {
                                    append(" · Alta res.: ${offlineRecord.originalResCount}")
                                    if (offlineRecord.smallOnlyCount > 0) {
                                        append(" · Baja res./miniatura: ${offlineRecord.smallOnlyCount}")
                                    }
                                }
                                if (offlineRecord.failedItems.isNotEmpty()) {
                                    append("\nPendientes por descargar: ${offlineRecord.failedItems.size}")
                                }
                                if (offlineRecord.lastError.isNotBlank() && !complete) {
                                    append("\n${offlineRecord.lastError}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                        if (!complete && offlineRecord.failedItems.isNotEmpty() && onRetryMissingItems != null) {
                            Button(
                                onClick = onRetryMissingItems,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("details_retry_missing_button")
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reintentar faltantes (${offlineRecord.failedItems.size})")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Read Button
            Button(
                onClick = onRead,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("details_read_button")
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (manga.currentPage > 1) "Continuar lectura (Pág. ${manga.currentPage})" else "Empezar a leer",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Actions Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                QuickActionChip(
                    icon = if (manga.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    label = if (manga.isFavorite) "Favorito" else "Favoritos",
                    active = manga.isFavorite,
                    onClick = onToggleFavorite
                )
                QuickActionChip(
                    icon = Icons.Default.CheckCircle,
                    label = if (manga.isFinished) "Completado" else "Completar",
                    active = manga.isFinished,
                    onClick = onToggleRead
                )
                QuickActionChip(
                    icon = Icons.Default.CreateNewFolder,
                    label = "Colecciones",
                    onClick = onManageCollections
                )
                QuickActionChip(
                    icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                    label = "Capítulos (${manga.chapters.size})",
                    onClick = onManageChapters
                )
                QuickActionChip(
                    icon = Icons.Default.Image,
                    label = "Portada",
                    onClick = onChangeCover
                )
                QuickActionChip(
                    icon = Icons.Default.Edit,
                    label = "Metadatos",
                    onClick = onEdit
                )
                if (manga.format == SupportedFormat.EPUB && onEditBookText != null) {
                    QuickActionChip(
                        icon = Icons.Default.EditNote,
                        label = "Editar texto",
                        active = true,
                        onClick = onEditBookText
                    )
                }
                if ((manga.format == SupportedFormat.EPUB || manga.format == SupportedFormat.PDF) && onTranslate != null) {
                    QuickActionChip(
                        icon = Icons.Default.Translate,
                        label = "Traducir ${manga.format.ext.uppercase()}",
                        active = true,
                        onClick = onTranslate
                    )
                }
            }

            if (manga.storageType == StorageType.REFERENCE) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onConvertToInternal,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Save, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Guardar copia interna en Kuro Library", color = kuro.textPrimary)
                }
            }

            if (manga.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text("Sinopsis / Notas", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = manga.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary
                )
            }

            if (manga.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    manga.tags.forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(kuro.bgElevated)
                                .border(1.dp, kuro.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(tag, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = onDelete,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("details_delete_button")
            ) {
                Icon(Icons.Default.Delete, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Eliminar de biblioteca", color = kuro.danger)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) kuro.accentSubtle else kuro.bgElevated)
            .border(1.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, null, tint = if (active) kuro.accent else kuro.textSecondary, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) kuro.accent else kuro.textPrimary)
    }
}
