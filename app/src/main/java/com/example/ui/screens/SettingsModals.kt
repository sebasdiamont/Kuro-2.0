package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.data.model.BackupCustomOptions
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.repository.BackupInspection
import com.example.data.repository.FileDiagnosticsReport
import com.example.data.repository.RestoreSummary
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@Composable
fun DiagnosticsModal(
    report: FileDiagnosticsReport,
    onRelinkFile: (MangaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text("Diagnóstico de archivos", color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.success.copy(alpha = 0.14f))
                            .padding(10.dp)
                    ) {
                        Column {
                            Text("${report.availableCount}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.titleMedium, color = kuro.success)
                            Text("Accesibles", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.danger.copy(alpha = 0.14f))
                            .padding(10.dp)
                    ) {
                        Column {
                            Text("${report.unavailableCount}", fontFamily = KuroMonoFont, style = MaterialTheme.typography.titleMedium, color = kuro.danger)
                            Text("Sin acceso", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        }
                    }
                }

                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(report.items, key = { it.manga.id }) { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgElevated)
                                .padding(10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isAvailable) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (item.isAvailable) kuro.success else kuro.danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.manga.title, style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = item.reason ?: if (item.storageType == StorageType.INTERNAL) "Copia interna verificada" else "Referencia activa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isAvailable) kuro.textMuted else kuro.danger
                                )
                            }
                            if (!item.isAvailable && item.storageType == StorageType.REFERENCE) {
                                TextButton(onClick = { onRelinkFile(item.manga) }) {
                                    Icon(Icons.Default.FolderOpen, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)) {
                Text("Cerrar")
            }
        }
    )
}

@Composable
fun FreeInternalCopiesModal(
    internalMangas: List<MangaItem>,
    onConfirmFree: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val selectedIds = remember(internalMangas) { mutableStateListOf<String>() }
    val selectedBytes = internalMangas.filter { selectedIds.contains(it.id) }.sumOf { it.fileSize }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text("Liberar copias internas", color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Selecciona títulos para borrar su copia interna y liberar espacio (${String.format("%.1f MB", selectedBytes / (1024f * 1024f))} seleccionados).",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                if (internalMangas.isEmpty()) {
                    Text("No tienes copias internas almacenadas.", style = MaterialTheme.typography.bodyMedium, color = kuro.textMuted)
                } else {
                    LazyColumn(modifier = Modifier.height(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(internalMangas, key = { it.id }) { m ->
                            val checked = selectedIds.contains(m.id)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgElevated)
                                    .clickable {
                                        if (checked) selectedIds.remove(m.id) else selectedIds.add(m.id)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { if (checked) selectedIds.remove(m.id) else selectedIds.add(m.id) },
                                    colors = CheckboxDefaults.colors(checkedColor = kuro.accent)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.title, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(String.format("%.1f MB", m.fileSize / (1024f * 1024f)), fontFamily = KuroMonoFont, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedIds.isNotEmpty(),
                onClick = {
                    onConfirmFree(selectedIds.toSet())
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
            ) { Text("Liberar (${selectedIds.size})") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary) }
        }
    )
}

@Composable
fun CustomBackupModal(
    onConfirm: (BackupCustomOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var opts by remember { mutableStateOf(BackupCustomOptions()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text("Respaldo personalizado (JSON)", color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CheckOption("Ajustes y tema visual", opts.includeSettings) { opts = opts.copy(includeSettings = it) }
                CheckOption("Progreso de lectura", opts.includeProgress) { opts = opts.copy(includeProgress = it) }
                CheckOption("Marcadores", opts.includeBookmarks) { opts = opts.copy(includeBookmarks = it) }
                CheckOption("Colecciones", opts.includeCollections) { opts = opts.copy(includeCollections = it) }
                CheckOption("Series y orden de tomos", opts.includeSeries) { opts = opts.copy(includeSeries = it) }
                CheckOption("Fichas de títulos", opts.includeMangaMetadata) { opts = opts.copy(includeMangaMetadata = it) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(opts); onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
            ) { Text("Exportar JSON") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary) }
        }
    )
}

@Composable
private fun CheckOption(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onChange(!checked) }
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, colors = CheckboxDefaults.colors(checkedColor = kuro.accent))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = kuro.textPrimary)
    }
}

@Composable
fun RestorePreviewModal(
    inspection: BackupInspection,
    onMerge: () -> Unit,
    onOverwrite: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val counts = inspection.manifest.counts
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text("Vista previa del respaldo", color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Formato: ${if (inspection.isZip) "Paquete completo (.ZIP)" else "Archivo de datos (.JSON)"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.accent
                )
                Text(
                    text = "Fecha: ${inspection.manifest.exportedAt.ifBlank { "Desconocida" }}",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textMuted
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Contenido detectado:", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                        Text("· Títulos: ${counts.mangas}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        Text("· Series: ${counts.series}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        Text("· Colecciones: ${counts.collections}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        Text("· Marcadores: ${counts.bookmarks}", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        if (counts.filesIncluded > 0) {
                            Text("· Archivos físicos: ${counts.filesIncluded}", style = MaterialTheme.typography.bodySmall, color = kuro.success, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("¿Cómo deseas aplicar la restauración?", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                OutlinedButton(
                    onClick = onMerge,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("restore_merge_button")
                ) {
                    Text("Combinar con mi biblioteca actual", color = kuro.textPrimary)
                }
                Button(
                    onClick = onOverwrite,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("restore_overwrite_button")
                ) {
                    Text("Sobrescribir todo")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = kuro.textSecondary) }
        }
    )
}

@Composable
fun BackupProgressAndResultDialogs(
    progressText: String?,
    summary: RestoreSummary?,
    onDismissSummary: () -> Unit
) {
    val kuro = LocalKuroColors.current
    if (progressText != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = kuro.bgCard,
            title = { Text("Procesando respaldo", color = kuro.textPrimary) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(28.dp))
                    Text(progressText, style = MaterialTheme.typography.bodyMedium, color = kuro.textSecondary)
                }
            },
            confirmButton = {}
        )
    }
    if (summary != null) {
        AlertDialog(
            onDismissRequest = onDismissSummary,
            containerColor = kuro.bgCard,
            title = { Text("Restauración completada", color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("· Títulos restaurados: ${summary.mangasRestored}", color = kuro.textSecondary)
                    Text("· Series restauradas: ${summary.seriesRestored}", color = kuro.textSecondary)
                    Text("· Colecciones: ${summary.collectionsRestored}", color = kuro.textSecondary)
                    Text("· Marcadores: ${summary.bookmarksRestored}", color = kuro.textSecondary)
                    Text("· Archivos físicos extraídos: ${summary.filesRestored}", color = kuro.success)
                }
            },
            confirmButton = {
                Button(onClick = onDismissSummary, colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)) {
                    Text("Aceptar")
                }
            }
        )
    }
}
