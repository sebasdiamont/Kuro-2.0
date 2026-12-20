package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.IconButton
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.data.model.BackupCustomOptions
import com.example.data.model.DuplicateConflictResolution
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.repository.BackupInspection
import com.example.data.repository.FileDiagnosticsReport
import com.example.data.repository.RestoreSummary
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t

@Composable
fun DiagnosticsModal(
    report: FileDiagnosticsReport,
    onRelinkFile: (MangaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Diagnóstico de archivos", "File diagnostics"), color = kuro.textPrimary) },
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
                            Text(s.t("Accesibles", "Accessible"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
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
                            Text(s.t("Sin acceso", "Unavailable"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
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
                                    text = item.reason ?: if (item.storageType == StorageType.INTERNAL) {
                                        s.t("Copia interna verificada", "Verified internal copy")
                                    } else {
                                        s.t("Referencia activa", "Active reference")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isAvailable) kuro.textMuted else kuro.danger
                                )
                            }
                            if (!item.isAvailable && item.storageType == StorageType.REFERENCE) {
                                IconButton(
                                    onClick = { onRelinkFile(item.manga) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                                ) {
                                    Icon(Icons.Default.FolderOpen, s.t("Relocalizar archivo", "Relocate file"), tint = kuro.accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(s.t("Cerrar", "Close"), maxLines = 1, softWrap = false)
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
    val s = LocalKuroStrings.current
    val selectedIds = remember(internalMangas) { mutableStateListOf<String>() }
    val selectedBytes = internalMangas.filter { selectedIds.contains(it.id) }.sumOf { it.fileSize }
    var showConfirmStep by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Liberar copias internas", "Free internal copies"), color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = s.t(
                        "Selecciona títulos para borrar su copia interna y liberar espacio (${String.format("%.1f MB", selectedBytes / (1024f * 1024f))} seleccionados).",
                        "Select titles to delete their internal copy and free up space (${String.format("%.1f MB", selectedBytes / (1024f * 1024f))} selected)."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                if (internalMangas.isEmpty()) {
                    Text(
                        s.t("No tienes copias internas almacenadas.", "You have no stored internal copies."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = kuro.textMuted
                    )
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
                onClick = { showConfirmStep = true },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(s.t("Liberar (${selectedIds.size})", "Free (${selectedIds.size})"), maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
        }
    )

    if (showConfirmStep) {
        AlertDialog(
            onDismissRequest = { showConfirmStep = false },
            containerColor = kuro.bgCard,
            title = { Text(s.t("¿Confirmar eliminación de copias?", "Confirm deleting copies?"), color = kuro.textPrimary) },
            text = {
                Text(
                    s.t(
                        "Se eliminarán ${selectedIds.size} copia(s) interna(s) (${String.format("%.1f MB", selectedBytes / (1024f * 1024f))}). Se conservarán solo las fichas si tienen referencia externa.",
                        "${selectedIds.size} internal cop(ies) (${String.format("%.1f MB", selectedBytes / (1024f * 1024f))}) will be deleted. Library entries are kept only if they have an external reference."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirmFree(selectedIds.toSet())
                        showConfirmStep = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger)
                ) { Text(s.t("Sí, liberar", "Yes, free")) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmStep = false }) {
                    Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
fun CustomBackupModal(
    onConfirm: (BackupCustomOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var opts by remember { mutableStateOf(BackupCustomOptions()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Respaldo personalizado (JSON)", "Custom backup (JSON)"), color = kuro.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CheckOption(s.t("Ajustes y tema visual", "Settings & visual theme"), opts.includeSettings) { opts = opts.copy(includeSettings = it) }
                CheckOption(s.t("Progreso de lectura", "Reading progress"), opts.includeProgress) { opts = opts.copy(includeProgress = it) }
                CheckOption(s.t("Marcadores", "Bookmarks"), opts.includeBookmarks) { opts = opts.copy(includeBookmarks = it) }
                CheckOption(s.t("Colecciones", "Collections"), opts.includeCollections) { opts = opts.copy(includeCollections = it) }
                CheckOption(s.t("Series y orden de tomos", "Series & volume order"), opts.includeSeries) { opts = opts.copy(includeSeries = it) }
                CheckOption(s.t("Fichas de títulos", "Title metadata"), opts.includeMangaMetadata) { opts = opts.copy(includeMangaMetadata = it) }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(opts); onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(s.t("Exportar JSON", "Export JSON"), maxLines = 1, softWrap = false) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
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
            .heightIn(min = 48.dp)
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
    onResolve: (DuplicateConflictResolution, clearLibraryFirst: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val counts = inspection.manifest.counts
    var confirmFullWipe by remember(inspection) { mutableStateOf(false) }

    val formatLabel = when {
        inspection.isKuroBackup -> s.t("Respaldo completo Kuro (.kurobackup)", "Full Kuro backup (.kurobackup)")
        inspection.isPortableZip -> s.t("Archivo ZIP portátil de capítulos (.zip)", "Portable chapters ZIP (.zip)")
        inspection.isZip -> s.t("Paquete completo (.zip)", "Full package (.zip)")
        else -> s.t("Archivo de datos (.json)", "Data file (.json)")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        title = { Text(s.t("Vista previa del respaldo", "Backup preview"), color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = s.t("Formato: $formatLabel", "Format: $formatLabel"),
                    style = MaterialTheme.typography.labelMedium,
                    color = kuro.accent
                )
                if (inspection.manifest.exportedAt.isNotBlank()) {
                    Text(
                        text = s.t("Fecha: ${inspection.manifest.exportedAt}", "Date: ${inspection.manifest.exportedAt}"),
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(s.t("Contenido detectado:", "Detected contents:"), style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                        Text(s.t("· Títulos: ${counts.mangas}", "· Titles: ${counts.mangas}"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        if (!inspection.isPortableZip) {
                            Text(s.t("· Series: ${counts.series}", "· Series: ${counts.series}"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                            Text(s.t("· Colecciones: ${counts.collections}", "· Collections: ${counts.collections}"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                            Text(s.t("· Marcadores: ${counts.bookmarks}", "· Bookmarks: ${counts.bookmarks}"), style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                        }
                        if (counts.filesIncluded > 0) {
                            Text(
                                s.t("· Archivos físicos: ${counts.filesIncluded}", "· Physical files: ${counts.filesIncluded}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.success,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (inspection.duplicateTitles.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.danger.copy(alpha = 0.12f))
                            .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Warning, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                Text(
                                    text = s.t("Duplicados detectados (${inspection.duplicateTitles.size})", "Duplicates detected (${inspection.duplicateTitles.size})"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.danger
                                )
                            }
                            val sampleNames = inspection.duplicateTitles.take(4).joinToString(", ") +
                                if (inspection.duplicateTitles.size > 4) "..." else ""
                            Text(
                                text = s.t(
                                    "Ya existen en tu biblioteca: $sampleNames. No se sobrescribirán salvo que lo confirmes.",
                                    "Already in your library: $sampleNames. They will not be overwritten unless you confirm."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textPrimary
                            )
                        }
                    }
                }

                Text(s.t("Elige cómo importar:", "Choose how to import:"), style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)

                Button(
                    onClick = { onResolve(DuplicateConflictResolution.SKIP_DUPLICATES, false) },
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_skip_duplicates_button")
                ) {
                    Text(
                        if (inspection.duplicateTitles.isNotEmpty()) {
                            s.t("Añadir nuevos y omitir duplicados", "Add new & skip duplicates")
                        } else {
                            s.t("Importar y combinar", "Import & merge")
                        }
                    )
                }

                if (inspection.duplicateTitles.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onResolve(DuplicateConflictResolution.KEEP_AS_COPY, false) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_keep_copy_button")
                    ) {
                        Text(s.t("Importar todo (conservar duplicados como copia)", "Import all (keep duplicates as copies)"), color = kuro.textPrimary)
                    }
                    OutlinedButton(
                        onClick = { onResolve(DuplicateConflictResolution.OVERWRITE_EXISTING, false) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_overwrite_duplicates_button")
                    ) {
                        Text(s.t("Actualizar / sobrescribir repetidos", "Update / overwrite duplicates"), color = kuro.danger)
                    }
                }

                if (!inspection.isPortableZip) {
                    if (!confirmFullWipe) {
                        TextButton(
                            onClick = { confirmFullWipe = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_overwrite_button")
                        ) {
                            Text(s.t("Reemplazar toda la biblioteca actual...", "Replace entire current library..."), color = kuro.danger)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.danger.copy(alpha = 0.14f))
                                .border(1.dp, kuro.danger, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = s.t(
                                        "Advertencia: se borrarán todos los títulos actuales antes de restaurar este respaldo.",
                                        "Warning: all current titles will be deleted before restoring this backup."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.danger,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Button(
                                    onClick = { onResolve(DuplicateConflictResolution.OVERWRITE_EXISTING, true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.danger),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_confirm_wipe_button")
                                ) {
                                    Text(s.t("Confirmar sobrescritura total", "Confirm full overwrite"))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(s.t("Cancelar", "Cancel"), color = kuro.textSecondary, maxLines = 1, softWrap = false)
            }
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
    val s = LocalKuroStrings.current
    if (progressText != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = kuro.bgCard,
            title = { Text(s.t("Procesando respaldo", "Processing backup"), color = kuro.textPrimary) },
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
            title = { Text(s.t("Restauración completada", "Restore completed"), color = kuro.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s.t("· Títulos restaurados: ${summary.mangasRestored}", "· Titles restored: ${summary.mangasRestored}"), color = kuro.textSecondary)
                    if (summary.duplicatesSkipped > 0) {
                        Text(s.t("· Duplicados omitidos: ${summary.duplicatesSkipped}", "· Duplicates skipped: ${summary.duplicatesSkipped}"), color = kuro.accent)
                    }
                    Text(s.t("· Series restauradas: ${summary.seriesRestored}", "· Series restored: ${summary.seriesRestored}"), color = kuro.textSecondary)
                    Text(s.t("· Colecciones: ${summary.collectionsRestored}", "· Collections: ${summary.collectionsRestored}"), color = kuro.textSecondary)
                    Text(s.t("· Marcadores: ${summary.bookmarksRestored}", "· Bookmarks: ${summary.bookmarksRestored}"), color = kuro.textSecondary)
                    Text(s.t("· Archivos físicos extraídos: ${summary.filesRestored}", "· Physical files extracted: ${summary.filesRestored}"), color = kuro.success)
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismissSummary,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(s.t("Aceptar", "OK"), maxLines = 1, softWrap = false)
                }
            }
        )
    }
}
