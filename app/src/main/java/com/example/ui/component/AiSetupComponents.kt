package com.example.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiModelCatalog
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelInstallStatus
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.LocalAiModelState
import com.example.data.system.AdaptiveResourceManager
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiRamBudgetSelector(
    configuredRamMb: Int,
    onSelectRamMb: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val context = LocalContext.current

    val sysProfile = remember(context) {
        AdaptiveResourceManager.recommendProfile(context, activeHeavyOperations = 1)
    }
    val presets = remember(sysProfile.totalRamMb) {
        AiRamBudgetManager.availableRamPresets(sysProfile.totalRamMb)
    }
    val resolvedProfile = remember(configuredRamMb, sysProfile.totalRamMb, sysProfile.availableRamMb) {
        AiRamBudgetManager.resolveProfile(
            configuredRamMb = configuredRamMb,
            deviceTotalRamMb = sysProfile.totalRamMb,
            deviceAvailableRamMb = sysProfile.availableRamMb,
            cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2),
            isLowRamDevice = sysProfile.isLowRamDevice,
            tileMode = AiTileQualityMode.BALANCED
        )
    }

    val totalGb = sysProfile.totalRamMb / 1024f
    val freeGb = sysProfile.availableRamMb / 1024f

    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (s.isEnglish) {
                    "Device RAM: ${String.format(Locale.US, "%.1f GB", totalGb)} (${String.format(Locale.US, "%.1f GB", freeGb)} free)"
                } else {
                    "RAM del teléfono: ${String.format(Locale.US, "%.1f GB", totalGb)} (${String.format(Locale.US, "%.1f GB", freeGb)} libre)"
                },
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelSmall,
                color = kuro.textMuted
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(kuro.accentSubtle)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (s.isEnglish) resolvedProfile.tierLabelEn else resolvedProfile.tierLabelEs,
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = kuro.accent
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            presets.forEach { preset ->
                val isSelected = if (preset.mb == 0) {
                    configuredRamMb <= 0
                } else {
                    configuredRamMb == preset.mb
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) kuro.accentSubtle else kuro.bgElevated)
                        .border(
                            width = if (isSelected) 1.4.dp else 1.dp,
                            color = if (isSelected) kuro.accent else kuro.border,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectRamMb(preset.mb) }
                        .padding(horizontal = if (compact) 11.dp else 13.dp, vertical = 7.dp)
                        .testTag("ai_ram_preset_${preset.mb}")
                ) {
                    Text(
                        text = if (s.isEnglish) preset.labelEn else preset.labelEs,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isSelected) kuro.accent else kuro.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = if (s.isEnglish) preset.badgeEn else preset.badgeEs,
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) kuro.accent else kuro.textMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Surface(
            color = kuro.bgElevated,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (s.isEnglish) {
                        "Limit: ${resolvedProfile.effectiveBudgetMb} MB · ${resolvedProfile.tileSize}px blocks · ${resolvedProfile.parallelSessionWorkers}× workers · ${resolvedProfile.threadsPerSession} threads · ${resolvedProfile.pagePreloadAhead}-page preload"
                    } else {
                        "Límite activo: ${resolvedProfile.effectiveBudgetMb} MB · Bloques ${resolvedProfile.tileSize}px · ${resolvedProfile.parallelSessionWorkers}× sesión · ${resolvedProfile.threadsPerSession} hilos · Pre-carga ${resolvedProfile.pagePreloadAhead} pág."
                    },
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }
        }
    }
}

@Composable
fun AiModelDownloadList(
    modelStates: List<LocalAiModelState>,
    downloadingModelId: String?,
    onDownloadModel: (LocalAiModelSpec) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModel: (LocalAiModelSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    var showAllCatalog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    val compatibleStates = remember(modelStates) {
        val base = if (modelStates.isNotEmpty()) {
            modelStates
        } else {
            AiModelCatalog.MODELS.map { spec ->
                LocalAiModelState(
                    spec = spec,
                    status = LocalAiModelInstallStatus.NOT_DOWNLOADED
                )
            }
        }
        base.filter { it.spec.isCompatible }
    }

    val visibleStates = remember(compatibleStates, showAllCatalog, downloadingModelId) {
        if (showAllCatalog) {
            compatibleStates
        } else {
            val coreIds = setOf(
                "realesr_animevideo_v3_x4",
                "upscayl_lite_4x",
                "realesrgan_anime_4b",
                "realesrgan_anime_6b",
                "span_clearreality_4x",
                "span_superscale_1x"
            )
            compatibleStates.filter { st ->
                st.spec.id in coreIds ||
                    st.status == LocalAiModelInstallStatus.READY ||
                    st.status == LocalAiModelInstallStatus.DOWNLOADING ||
                    st.spec.id == downloadingModelId
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        visibleStates.forEach { state ->
            val spec = state.spec
            val isReady = state.status == LocalAiModelInstallStatus.READY
            val isDownloading = state.status == LocalAiModelInstallStatus.DOWNLOADING
            val borderColor = if (isReady) kuro.success.copy(alpha = 0.5f) else kuro.border

            Surface(
                color = kuro.bgElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                    .testTag("onboarding_ai_model_card_${spec.id}")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isReady) Icons.Default.Verified else Icons.Default.Memory,
                                contentDescription = null,
                                tint = if (isReady) kuro.success else kuro.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${spec.family} · ${spec.nativeScaleFactor}× · ${spec.approximateSizeMb} · ${spec.speedTier.labelEs}",
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (isReady) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(kuro.success.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (s.isEnglish) "Ready" else "Listo",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.success
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteModel(spec) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("onboarding_ai_delete_${spec.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = if (s.isEnglish) "Delete model" else "Eliminar modelo",
                                        tint = kuro.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else if (!isDownloading) {
                            Button(
                                enabled = downloadingModelId == null,
                                onClick = { onDownloadModel(spec) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("onboarding_ai_download_${spec.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (s.isEnglish) "Download" else "Descargar",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (state.errorMessage != null) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.danger
                        )
                    }

                    if (isDownloading) {
                        val pct = if (state.totalBytes > 0L) {
                            (state.downloadedBytes.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val doneMb = state.downloadedBytes / (1024f * 1024f)
                        val totMb = state.totalBytes.coerceAtLeast(1L) / (1024f * 1024f)
                        LinearProgressIndicator(
                            progress = { pct },
                            color = kuro.accent,
                            trackColor = kuro.bgBase,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = String.format(Locale.US, "%.1f / %.1f MB", doneMb, totMb),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                            OutlinedButton(
                                onClick = onCancelDownload,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Close, null, tint = kuro.textSecondary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (s.isEnglish) "Cancel" else "Cancelar",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (compatibleStates.size > visibleStates.size || showAllCatalog) {
            OutlinedButton(
                onClick = { showAllCatalog = !showAllCatalog },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    text = if (showAllCatalog) {
                        if (s.isEnglish) "Show core models only" else "Mostrar solo esenciales"
                    } else {
                        if (s.isEnglish) "View all ${compatibleStates.size} compatible models"
                        else "Ver los ${compatibleStates.size} modelos compatibles"
                    },
                    color = kuro.accent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
