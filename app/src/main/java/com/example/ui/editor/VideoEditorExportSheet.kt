package com.example.ui.editor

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.editor.EditorExportConfig
import com.example.data.editor.EditorExportFormat
import com.example.data.editor.EditorExportQuality
import com.example.data.editor.EditorExportResolution
import com.example.data.editor.VideoEditorExportState
import com.example.data.editor.VideoEditorProject
import com.example.data.editor.formatEditorTimecode
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoEditorExportDialog(
    project: VideoEditorProject,
    exportState: VideoEditorExportState,
    onStartExport: (EditorExportConfig) -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current

    var title by remember(project.name) { mutableStateOf(project.name.ifBlank { "Kuro_Edit" }) }
    var resolution by remember { mutableStateOf(EditorExportResolution.FHD_1080) }
    var fps by remember { mutableIntStateOf(30) }
    var format by remember { mutableStateOf(EditorExportFormat.MP4_H264) }
    var quality by remember { mutableStateOf(EditorExportQuality.HIGH) }
    var saveToKuroVideos by remember { mutableStateOf(true) }
    var exportToDevice by remember { mutableStateOf(false) }

    val isVideoContainer = format != EditorExportFormat.AUDIO_M4A && format != EditorExportFormat.GIF_ANIMATED
    val (outW, outH) = remember(project.aspectRatio, resolution) {
        project.outputDimensions(resolution)
    }

    Dialog(
        onDismissRequest = { if (!exportState.isExporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .border(0.75.dp, kuro.border, RoundedCornerShape(16.dp))
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Movie, null, tint = kuro.accent)
                        Column {
                            Text(
                                text = "Exportar proyecto (sin marca de agua)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "${outW}×${outH} · ${formatEditorTimecode(project.totalDurationMs)} · ${format.label}",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }
                    IconButton(
                        enabled = !exportState.isExporting,
                        onClick = onDismiss
                    ) {
                        Icon(Icons.Default.Close, "Cerrar", tint = kuro.textMuted)
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Nombre del archivo") },
                    singleLine = true,
                    enabled = !exportState.isExporting,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Formato de salida", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorExportFormat.entries.forEach { fmt ->
                        ExportOptionChip(
                            label = fmt.label,
                            active = format == fmt,
                            enabled = !exportState.isExporting,
                            onClick = {
                                format = fmt
                                if (fmt == EditorExportFormat.AUDIO_M4A || fmt == EditorExportFormat.GIF_ANIMATED) {
                                    exportToDevice = true
                                }
                            }
                        )
                    }
                }

                if (format != EditorExportFormat.AUDIO_M4A) {
                    Text("Resolución", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EditorExportResolution.entries.forEach { resOpt ->
                            ExportOptionChip(
                                label = resOpt.label,
                                active = resolution == resOpt,
                                enabled = !exportState.isExporting,
                                onClick = { resolution = resOpt }
                            )
                        }
                    }

                    Text("Fotogramas (FPS)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fpsList = if (format == EditorExportFormat.GIF_ANIMATED) listOf(10, 12, 15) else listOf(24, 30, 60)
                        fpsList.forEach { f ->
                            ExportOptionChip(
                                label = "$f fps",
                                active = fps == f,
                                enabled = !exportState.isExporting,
                                onClick = { fps = f }
                            )
                        }
                    }
                }

                Text("Calidad / Bitrate", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorExportQuality.entries.forEach { q ->
                        ExportOptionChip(
                            label = q.label,
                            active = quality == q,
                            enabled = !exportState.isExporting,
                            onClick = { quality = q }
                        )
                    }
                }

                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border, RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isVideoContainer) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Guardar en Kuro Vídeos", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                                Switch(
                                    checked = saveToKuroVideos,
                                    enabled = !exportState.isExporting,
                                    onCheckedChange = { saveToKuroVideos = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Exportar a Descargas/Kuro", style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                            Switch(
                                checked = exportToDevice || !isVideoContainer,
                                enabled = !exportState.isExporting && isVideoContainer,
                                onCheckedChange = { exportToDevice = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                            )
                        }
                    }
                }

                if (exportState.isExporting) {
                    val progressFrac = (exportState.progressPercent.coerceIn(0, 100) / 100f)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { progressFrac },
                            color = kuro.accent,
                            trackColor = kuro.bgElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(exportState.statusText.ifBlank { "Renderizando..." }, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            Text("${exportState.progressPercent}%", fontFamily = KuroMonoFont, style = MaterialTheme.typography.labelSmall, color = kuro.accent)
                        }
                    }
                }

                exportState.errorMessage?.let { err ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                        Text(err, style = MaterialTheme.typography.labelSmall, color = kuro.danger)
                    }
                }

                if (exportState.outputFilePath != null && !exportState.isExporting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(18.dp))
                        Text(exportState.statusText, style = MaterialTheme.typography.labelSmall, color = kuro.success)
                    }
                }

                if (exportState.isExporting) {
                    OutlinedButton(
                        onClick = onCancelExport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Cancelar exportación", color = kuro.danger, maxLines = 1, softWrap = false)
                    }
                } else {
                    Button(
                        enabled = (saveToKuroVideos || exportToDevice || !isVideoContainer) && project.totalDurationMs > 0L,
                        onClick = {
                            onStartExport(
                                EditorExportConfig(
                                    title = title.ifBlank { "Kuro_Edit" },
                                    resolution = resolution,
                                    fps = fps,
                                    format = format,
                                    quality = quality,
                                    saveToKuroVideos = saveToKuroVideos && isVideoContainer,
                                    exportToDevice = exportToDevice || !isVideoContainer
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("editor_start_export_btn")
                    ) {
                        Icon(Icons.Default.Publish, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Renderizar y exportar", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportOptionChip(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) kuro.accent else kuro.bgCard)
            .border(0.75.dp, if (active) kuro.accent else kuro.border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) MaterialTheme.colorScheme.onPrimary else kuro.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}
