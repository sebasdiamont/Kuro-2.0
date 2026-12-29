package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.InteractiveVideoSelectionState
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import com.example.ui.theme.t

@Composable
fun BoxScope.WebVideoSelectionHud(
    state: InteractiveVideoSelectionState,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onSelectDestination: (ExternalDownloadDestination) -> Unit,
    onSaveSelected: () -> Unit,
    onCancelDownload: () -> Unit,
    onClose: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current
    val busy = state.isDownloading

    // Top compact HUD matching WebImageSelectionHud
    Surface(
        color = kuro.bgSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 6.dp,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
            .testTag("web_vsel_hud")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.VideoLibrary,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = s.t("Seleccionar vídeos", "Select videos"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = if (state.selectedCount > 0) {
                        "${state.selectedCount} sel."
                    } else {
                        "${state.detectedOnPageCount} det."
                    },
                    fontFamily = KuroMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )

                TextButton(
                    onClick = {
                        if (busy) onCancelDownload()
                        onClose()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("web_vsel_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = kuro.danger,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = s.t("Cerrar", "Close"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.danger,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Destination picker row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                listOf(
                    ExternalDownloadDestination.APP_ONLY to s.t("Solo en Kuro", "Kuro only"),
                    ExternalDownloadDestination.DEVICE_ONLY to s.t("Dispositivo", "Device"),
                    ExternalDownloadDestination.APP_AND_DEVICE to s.t("Ambos", "Both")
                ).forEach { (dest, label) ->
                    val selected = state.destination == dest
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) kuro.accent.copy(alpha = 0.14f) else kuro.bgElevated)
                            .border(
                                width = if (selected) 1.dp else 0.75.dp,
                                color = if (selected) kuro.accent.copy(alpha = 0.85f) else kuro.border,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = !busy) { onSelectDestination(dest) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("web_vsel_dest_${dest.id}")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) kuro.accent else kuro.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    // Bottom discrete action strip
    Surface(
        color = kuro.bgSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 8.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .border(0.75.dp, kuro.border, RoundedCornerShape(14.dp))
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            if (busy) {
                val total = state.totalBytes
                val done = state.downloadedBytes
                val progress = if (total > 0L) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                val metrics = buildString {
                    if (done > 0L) {
                        append(Formatter.formatShortFileSize(context, done))
                        if (total > 0L) {
                            append(" / ")
                            append(Formatter.formatShortFileSize(context, total))
                        }
                    }
                    if (state.speedBytesPerSec > 0L) {
                        if (isNotEmpty()) append(" · ")
                        append("${Formatter.formatShortFileSize(context, state.speedBytesPerSec)}/s")
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                if (state.downloadTotalCount > 1) {
                                    append("${state.downloadCurrentIndex}/${state.downloadTotalCount} · ")
                                }
                                append(state.downloadStatusText.ifBlank { s.t("Descargando vídeo…", "Downloading video…") })
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.downloadCurrentTitle.isNotBlank() || metrics.isNotBlank()) {
                            Text(
                                text = listOf(state.downloadCurrentTitle, metrics).filter { it.isNotBlank() }.joinToString(" · "),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.bgElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onCancelDownload,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("web_vsel_cancel")
                ) {
                    Icon(Icons.Default.Close, null, tint = kuro.danger, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = s.t("Cancelar descarga", "Cancel download"),
                        color = kuro.danger,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                val hasPartialBatch = state.batchSucceededCount > 0 || state.batchFailedCount > 0 || !state.lastBatchError.isNullOrBlank()
                if (hasPartialBatch) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(kuro.bgElevated)
                            .border(
                                0.75.dp,
                                if (state.batchFailedCount > 0) kuro.danger.copy(alpha = 0.45f) else kuro.accent.copy(alpha = 0.45f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        val summaryLine = buildString {
                            if (state.batchTotalCount > 0) {
                                append(
                                    s.t(
                                        "${state.batchSucceededCount} de ${state.batchTotalCount} descargados · Faltan ${state.selectedCount}",
                                        "${state.batchSucceededCount} of ${state.batchTotalCount} downloaded · ${state.selectedCount} left"
                                    )
                                )
                            } else {
                                append(
                                    s.t(
                                        "${state.batchSucceededCount} guardados · Faltan ${state.selectedCount}",
                                        "${state.batchSucceededCount} saved · ${state.selectedCount} left"
                                    )
                                )
                            }
                            if (state.batchFailedCount > 0) {
                                append(s.t(" (${state.batchFailedCount} con fallo)", " (${state.batchFailedCount} failed)"))
                            }
                        }
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (state.batchFailedCount > 0) kuro.danger else kuro.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val errText = state.lastBatchError?.trim().orEmpty()
                        if (errText.isNotBlank()) {
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onSelectAll,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .testTag("web_vsel_select_all")
                    ) {
                        Icon(Icons.Default.SelectAll, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = s.t("Todo", "All"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    OutlinedButton(
                        onClick = onDeselectAll,
                        enabled = state.selectedCount > 0,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .testTag("web_vsel_deselect_all")
                    ) {
                        Icon(Icons.Default.RemoveDone, null, tint = kuro.textSecondary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = s.t("Limpiar", "Clear"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.selectedCount > 0) kuro.textPrimary else kuro.textMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    val onAccent = MaterialTheme.colorScheme.onPrimary
                    val canResume = state.selectedCount > 0 && (state.batchSucceededCount > 0 || state.batchFailedCount > 0)
                    Button(
                        onClick = onSaveSelected,
                        enabled = state.selectedCount > 0,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = kuro.accent,
                            contentColor = onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("web_vsel_save")
                    ) {
                        Icon(Icons.Default.CloudDownload, null, tint = onAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = when {
                                canResume -> s.t("Continuar (${state.selectedCount})", "Continue (${state.selectedCount})")
                                state.selectedCount > 0 -> s.t("Guardar (${state.selectedCount})", "Save (${state.selectedCount})")
                                else -> s.t("Guardar", "Save")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
