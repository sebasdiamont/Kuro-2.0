package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CapturedImageDiagnostic
import com.example.data.model.CrawlExtractionReport
import com.example.data.model.ExtractedWebImage
import com.example.data.model.MangaItem
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrawlExtractionReportDialog(
    report: CrawlExtractionReport,
    onRetryFailed: () -> Unit,
    onOpenPartial: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val hasFailed = report.failedChapters.isNotEmpty()
    val hasPartial = report.createdMangaId != null && report.succeededCount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hasPartial) Icons.Default.WarningAmber else Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = if (hasPartial) kuro.warning else kuro.danger
                )
                Text(
                    text = if (hasPartial) "Extracción parcial verificada" else "Extracción incompleta",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = report.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        ReportStatLine("Detectados en índice", "${report.totalDetected}", kuro.textSecondary)
                        ReportStatLine("Solicitados / en lote", "${report.totalSelected}", kuro.textPrimary)
                        ReportStatLine("Descargados con éxito", "${report.succeededCount}", kuro.success)
                        if (report.lockedSkipped.isNotEmpty()) {
                            ReportStatLine("Bloqueados / VIP omitidos", "${report.lockedSkipped.size}", kuro.warning)
                        }
                        if (report.failedChapters.isNotEmpty()) {
                            ReportStatLine("Fallidos / con error", "${report.failedChapters.size}", kuro.danger)
                        }
                    }
                }

                if (report.failedChapters.isNotEmpty() || report.lockedSkipped.isNotEmpty()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                        ) {
                            items(report.failedChapters, key = { "fail_${it.link.url}" }) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(kuro.danger.copy(alpha = 0.08f))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = item.link.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.danger
                                    )
                                }
                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                            }
                            items(report.lockedSkipped, key = { "lock_${it.link.url}" }) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = item.link.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.warning
                                    )
                                }
                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasPartial) {
                    OutlinedButton(
                        onClick = onOpenPartial,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("crawl_report_open_partial")
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Abrir parcial", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                    }
                }
                if (hasFailed) {
                    Button(
                        onClick = onRetryFailed,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("crawl_report_retry_failed")
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reintentar (${report.failedChapters.size})", maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("crawl_report_dismiss")
            ) {
                Text("Cerrar", color = kuro.textMuted, maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun ReportStatLine(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    val kuro = LocalKuroColors.current
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
        Text(value, fontFamily = KuroMonoFont, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebCaptureRetryDialog(
    manga: MangaItem,
    failedImages: List<ExtractedWebImage>,
    isRetrying: Boolean,
    progress: Pair<Int, Int>?,
    diagnostics: List<CapturedImageDiagnostic> = emptyList(),
    originalResCount: Int = 0,
    smallOnlyCount: Int = 0,
    onRetryFailed: () -> Unit,
    onOpenPartial: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val hasFailed = failedImages.isNotEmpty()
    AlertDialog(
        onDismissRequest = { if (!isRetrying) onDismiss() },
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = kuro.warning)
                Text(
                    text = if (hasFailed) {
                        "${failedImages.size} imagen(es) fallaron al descargar"
                    } else {
                        "Aviso de resolución en captura"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "\"${manga.title}\" se guardó con ${manga.pageCount} páginas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
                if (originalResCount > 0 || smallOnlyCount > 0) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            ReportStatLine("Alta / resolución original", "$originalResCount", kuro.success)
                            ReportStatLine("Solo miniatura / baja res.", "$smallOnlyCount", if (smallOnlyCount > 0) kuro.warning else kuro.textMuted)
                            if (hasFailed) {
                                ReportStatLine("Fallidas", "${failedImages.size}", kuro.danger)
                            }
                            if (smallOnlyCount > 0) {
                                Text(
                                    text = "La web solo entregó versiones pequeñas/miniatura para $smallOnlyCount página(s) verificadas.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.warning
                                )
                            }
                        }
                    }
                }
                if (isRetrying && progress != null) {
                    val frac = if (progress.second > 0) progress.first.toFloat() / progress.second else 0f
                    LinearProgressIndicator(
                        progress = { frac },
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "Reintentando ${progress.first}/${progress.second}...",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                }
                if (failedImages.isNotEmpty()) {
                    Surface(
                        color = kuro.bgElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.75.dp, kuro.border.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                        ) {
                            items(failedImages, key = { it.id }) { img ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = img.highResUrl ?: img.viewerPageUrl ?: img.url,
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = img.lastError ?: "No se pudo descargar",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.danger
                                    )
                                }
                                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    enabled = !isRetrying,
                    onClick = onOpenPartial,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("capture_retry_open_partial")
                ) {
                    Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Abrir manga", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                }
                if (hasFailed) {
                    Button(
                        enabled = !isRetrying,
                        onClick = onRetryFailed,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("capture_retry_failed_button")
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reintentar fallidas", maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isRetrying,
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("capture_retry_dismiss")
            ) {
                Text("Cerrar", color = kuro.textMuted, maxLines = 1, softWrap = false)
            }
        }
    )
}
