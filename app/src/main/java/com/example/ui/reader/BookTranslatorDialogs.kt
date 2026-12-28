package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.MLKIT_OFFLINE_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.BookChapterTranslationRun
import com.example.data.reader.BookTranslationCoordinator
import com.example.data.reader.BookTranslationJobState
import com.example.data.reader.ChapterTranslationProgressInfo
import com.example.data.reader.LanguageModelStatus
import com.example.data.reader.LocalProseCompatibilityTier
import com.example.data.reader.LocalProseDeviceSnapshot
import com.example.data.reader.LocalProseDownloadState
import com.example.data.reader.LocalProseDownloadStatus
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseModelSpec
import com.example.data.reader.LocalProseTranslationManager
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.MangaTranslationLanguageOption
import com.example.data.reader.MlKitLocalTranslationManager
import com.example.data.reader.ProviderAvailabilityState
import com.example.data.reader.SecureTranslationCredentialStore
import com.example.data.reader.UnifiedTranslationClient
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors

private enum class BookTranslationRangeMode(val label: String) {
    CURRENT("Solo este"),
    NEXT_5("+5 caps."),
    NEXT_10("+10 caps."),
    TO_END("Hasta el final"),
    CUSTOM("Personalizado")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalProseModelsSection(
    downloadStates: Map<String, LocalProseDownloadState>,
    activeModelId: String,
    autoFallbackEnabled: Boolean,
    preferGpuBackend: Boolean,
    deviceSnapshot: LocalProseDeviceSnapshot? = null,
    selectedSourceLang: String = "auto",
    selectedTargetLang: String = "es",
    enabled: Boolean = true,
    onSelectModel: (String) -> Unit,
    onDownloadModel: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onTogglePreferGpu: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val snapshot = remember(context, deviceSnapshot) {
        deviceSnapshot ?: LocalProseTranslationManager.inspectDeviceSnapshot(context.applicationContext)
    }
    val readyCount = remember(downloadStates) {
        downloadStates.values.count { it.status == LocalProseDownloadStatus.READY }
    }
    val needsCjk = remember(selectedSourceLang, selectedTargetLang) {
        LocalProseModelCatalog.isCjkLanguageCode(selectedSourceLang) ||
            LocalProseModelCatalog.isCjkLanguageCode(selectedTargetLang)
    }
    var pendingDeleteSpec by remember { mutableStateOf<LocalProseModelSpec?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(kuro.bgCard)
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("local_prose_models_section")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Memory, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Modelos de prosa descargables (sin internet)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Text(
                    text = "Equipo: ${LocalProseModelCatalog.formatRamGb(snapshot.totalRamMb)} RAM · " +
                        "${LocalProseModelCatalog.formatSizeEs(snapshot.freeDiskBytes)} libres · " +
                        "$readyCount instalado(s)",
                    fontFamily = KuroMonoFont,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            }
        }

        Text(
            text = "Modelos abiertos (Apache 2.0, sin Gemini ni claves API) que se instalan dentro de la app. " +
                "Logran prosa y diálogos mucho más naturales que ML Kit usando bloques compactos y cuantización INT4/INT8; " +
                "a mayor tamaño, mejor estilo pero más RAM y algo menos de velocidad.",
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textSecondary
        )

        // Built-in lightweight native ML Kit choice
        val isMlKitSelected = activeModelId.isBlank()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (isMlKitSelected) kuro.accentSubtle else kuro.bgElevated)
                .border(
                    1.dp,
                    if (isMlKitSelected) kuro.accent else kuro.border,
                    RoundedCornerShape(10.dp)
                )
                .clickable(enabled = enabled && !isMlKitSelected) {
                    onSelectModel(LocalProseModelCatalog.NATIVE_MLKIT_ENGINE_ID)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("local_prose_select_mlkit")
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "ML Kit nativo (ligero e instantáneo)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMlKitSelected) kuro.accent else kuro.textPrimary
                )
                Text(
                    text = "~30 MB por idioma · Máxima velocidad · Prosa básica/literal",
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textMuted
                )
            }
            if (isMlKitSelected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(15.dp))
                    Text(
                        text = "Activo",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF10B981),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Text(
                    text = "Usar",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = kuro.accent,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Downloadable open-weights prose models
        LocalProseModelCatalog.models.forEach { spec ->
            val state = downloadStates[spec.id] ?: LocalProseDownloadState(
                modelId = spec.id,
                totalBytes = spec.sizeBytes
            )
            val isReady = state.status == LocalProseDownloadStatus.READY
            val isActive = isReady && activeModelId == spec.id
            val rating = remember(spec.id, snapshot, isReady) {
                LocalProseModelCatalog.evaluateForDevice(spec, snapshot, alreadyInstalled = isReady)
            }
            val tierColor = when (rating.tier) {
                LocalProseCompatibilityTier.OPTIMO -> Color(0xFF10B981)
                LocalProseCompatibilityTier.BUENO -> kuro.accent
                LocalProseCompatibilityTier.AJUSTADO -> kuro.warning
                LocalProseCompatibilityTier.NO_RECOMENDADO -> kuro.danger
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActive) kuro.accentSubtle else kuro.bgElevated)
                    .border(
                        1.dp,
                        if (isActive) kuro.accent else kuro.border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(10.dp)
                    .testTag("local_prose_model_card_${spec.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            text = spec.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) kuro.accent else kuro.textPrimary
                        )
                        Text(
                            text = "${spec.author} · ${spec.license} · ${spec.languagesLabelEs}",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tierColor.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = rating.tier.labelEs,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = tierColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (spec.isRecommendedDefault) {
                        LocalProseMetaChip("Recomendado", Color(0xFF10B981))
                    }
                    LocalProseMetaChip(spec.quantizationLabel, kuro.textSecondary)
                    LocalProseMetaChip(spec.speedTier.labelEs, kuro.accent)
                    LocalProseMetaChip(spec.qualityTier.labelEs, kuro.textPrimary)
                    LocalProseMetaChip("RAM ≥ ${LocalProseModelCatalog.formatRamGb(spec.minRamMb)}", kuro.textMuted)
                }

                Text(
                    text = spec.summaryEs,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )

                if (needsCjk && !spec.supportsCjk) {
                    Text(
                        text = "Aviso: este modelo está optimizado para idiomas europeos; para japonés, chino o coreano elige Qwen.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.warning
                    )
                }

                if (!isReady && (rating.tier == LocalProseCompatibilityTier.AJUSTADO ||
                        rating.tier == LocalProseCompatibilityTier.NO_RECOMENDADO ||
                        !rating.hasEnoughDisk)
                ) {
                    Text(
                        text = rating.reasonEs,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!rating.hasEnoughDisk || rating.tier == LocalProseCompatibilityTier.NO_RECOMENDADO) {
                            kuro.danger
                        } else {
                            kuro.warning
                        }
                    )
                }

                when (state.status) {
                    LocalProseDownloadStatus.DOWNLOADING -> {
                        val pct = (state.progressFraction * 100f).toInt().coerceIn(0, 100)
                        val speedTxt = LocalProseModelCatalog.formatSpeedEs(state.bytesPerSecond)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction },
                                color = kuro.accent,
                                trackColor = kuro.borderSubtle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = buildString {
                                        append(LocalProseModelCatalog.formatSizeEs(state.downloadedBytes))
                                        append(" / ")
                                        append(LocalProseModelCatalog.formatSizeEs(state.totalBytes))
                                        append(" · ")
                                        append(pct)
                                        append('%')
                                        if (speedTxt.isNotEmpty()) append(" · ").append(speedTxt)
                                    },
                                    fontFamily = KuroMonoFont,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                                TextButton(
                                    onClick = { onCancelDownload(spec.id) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.testTag("local_prose_cancel_${spec.id}")
                                ) {
                                    Icon(Icons.Default.Close, null, tint = kuro.danger, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Pausar", color = kuro.danger, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    LocalProseDownloadStatus.VERIFYING -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                color = kuro.accent,
                                trackColor = kuro.borderSubtle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = "Verificando integridad SHA-256...",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }
                    }

                    LocalProseDownloadStatus.READY -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isActive) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Instalado y activo",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981)
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { onSelectModel(spec.id) },
                                    enabled = enabled,
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 34.dp)
                                        .testTag("local_prose_use_${spec.id}")
                                ) {
                                    Text("Usar este modelo", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                }
                            }
                            IconButton(
                                onClick = { pendingDeleteSpec = spec },
                                enabled = enabled,
                                modifier = Modifier.size(34.dp).testTag("local_prose_delete_${spec.id}")
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Eliminar ${spec.shortName}",
                                    tint = kuro.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    LocalProseDownloadStatus.NOT_INSTALLED,
                    LocalProseDownloadStatus.ERROR -> {
                        if (state.status == LocalProseDownloadStatus.ERROR && !state.errorMessage.isNullOrBlank()) {
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger
                            )
                        }
                        val label = if (state.hasPartialBytes && state.downloadedBytes > 0L) {
                            "Reanudar (${LocalProseModelCatalog.formatSizeEs(state.downloadedBytes)} / ${LocalProseModelCatalog.formatSizeEs(spec.sizeBytes)})"
                        } else {
                            "Descargar (${LocalProseModelCatalog.formatSizeEs(spec.sizeBytes)})"
                        }
                        OutlinedButton(
                            onClick = { onDownloadModel(spec.id) },
                            enabled = rating.hasEnoughDisk,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .testTag("local_prose_download_${spec.id}")
                        ) {
                            Icon(Icons.Default.CloudDownload, null, tint = if (rating.hasEnoughDisk) kuro.accent else kuro.textMuted, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rating.hasEnoughDisk) kuro.accent else kuro.textMuted,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Automatic fallback & GPU acceleration toggles
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(kuro.bgElevated)
                .border(1.dp, kuro.border, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { onToggleAutoFallback(!autoFallbackEnabled) }
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Respaldo automático sin conexión",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Si ML Kit falla o falta un idioma, cambia al modelo neuronal instalado (y viceversa si falta RAM).",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                Switch(
                    checked = autoFallbackEnabled,
                    enabled = enabled,
                    onCheckedChange = onToggleAutoFallback,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled) { onTogglePreferGpu(!preferGpuBackend) }
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Aceleración GPU (OpenCL)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Acelera la traducción en móviles compatibles. Si la GPU no responde, usa CPU automáticamente.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )
                }
                Switch(
                    checked = preferGpuBackend,
                    enabled = enabled,
                    onCheckedChange = onTogglePreferGpu,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                )
            }
        }
    }

    pendingDeleteSpec?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSpec = null },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Eliminar ${target.shortName}", color = kuro.textPrimary) },
            text = {
                Text(
                    "Se liberarán ${LocalProseModelCatalog.formatSizeEs(target.sizeBytes)} de almacenamiento interno. " +
                        "Si estaba activo, Kuro volverá al traductor nativo ML Kit.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteSpec = null
                        onDeleteModel(target.id)
                    }
                ) {
                    Text("Eliminar", color = kuro.danger, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSpec = null }) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun LocalProseMetaChip(label: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.10f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun OfflineLanguageModelsSection(
    modelStatuses: Map<String, LanguageModelStatus>,
    isRefreshing: Boolean,
    requiredCodes: List<String> = emptyList(),
    onRefresh: () -> Unit,
    onDownload: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val allLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages() }
    val popularCodes = remember { MlKitLocalTranslationManager.getPopularBookLanguageCodes().toSet() }
    val requiredSet = remember(requiredCodes) { requiredCodes.toSet() }
    var showAllLanguages by remember { mutableStateOf(false) }

    val downloadedCount = remember(modelStatuses) { modelStatuses.values.count { it.isDownloaded } }
    val missingRequired = remember(requiredCodes, modelStatuses) {
        requiredCodes.filter { code -> modelStatuses[code]?.isDownloaded != true }
    }
    val orderedLanguages = remember(allLanguages, requiredSet, popularCodes, modelStatuses) {
        allLanguages.sortedWith(
            compareBy<MangaTranslationLanguageOption>(
                { lang ->
                    when {
                        lang.code in requiredSet -> 0
                        modelStatuses[lang.code]?.isDownloaded == true -> 1
                        lang.code in popularCodes -> 2
                        else -> 3
                    }
                },
                { it.labelEs }
            )
        )
    }
    val visibleLanguages = remember(orderedLanguages, showAllLanguages, requiredSet, popularCodes, modelStatuses) {
        if (showAllLanguages) {
            orderedLanguages
        } else {
            orderedLanguages.filter { lang ->
                lang.code in requiredSet ||
                    lang.code in popularCodes ||
                    modelStatuses[lang.code]?.isDownloaded == true ||
                    modelStatuses[lang.code]?.isDownloading == true
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(kuro.bgCard)
            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag("offline_language_models_section")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Modelos sin conexión (ML Kit)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = kuro.textPrimary
                )
                Text(
                    text = if (isRefreshing) {
                        "Comprobando modelos instalados..."
                    } else {
                        "$downloadedCount descargado(s) · Solo se descargan los que elijas."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing,
                modifier = Modifier.size(32.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        color = kuro.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Actualizar lista de modelos",
                        tint = kuro.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = "Traducción local con ML Kit: rápida, sin internet y sin clave API. Su calidad literaria es inferior a Gemini.",
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textMuted
        )

        if (missingRequired.isNotEmpty() && !isRefreshing) {
            val missingNames = missingRequired.joinToString(", ") { MangaTranslationCatalog.labelForCode(it) }
            val anyDownloading = missingRequired.any { modelStatuses[it]?.isDownloading == true }
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(kuro.warning.copy(alpha = 0.12f))
                    .border(1.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, null, tint = kuro.warning, modifier = Modifier.size(15.dp))
                    Text(
                        text = "Faltan modelos para este par: $missingNames",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.warning
                    )
                }
                Button(
                    onClick = { missingRequired.forEach { onDownload(it) } },
                    enabled = !anyDownloading,
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)
                ) {
                    if (anyDownloading) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Descargando...", style = MaterialTheme.typography.labelSmall)
                    } else {
                        Icon(Icons.Default.CloudDownload, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Descargar faltantes (${missingRequired.size})", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            visibleLanguages.forEach { lang ->
                val status = modelStatuses[lang.code] ?: LanguageModelStatus(
                    code = lang.code,
                    labelEs = lang.labelEs,
                    isDownloaded = false,
                    isDownloading = false,
                    error = null
                )
                val isRequired = lang.code in requiredSet
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(kuro.bgElevated)
                        .border(
                            width = 1.dp,
                            color = when {
                                status.isDownloaded -> Color(0xFF10B981).copy(alpha = 0.35f)
                                isRequired -> kuro.warning.copy(alpha = 0.45f)
                                else -> kuro.border
                            },
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (status.isDownloaded) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Descargado",
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = lang.labelEs,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isRequired || status.isDownloaded) FontWeight.SemiBold else FontWeight.Normal,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = lang.code.uppercase(),
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        if (!status.error.isNullOrBlank()) {
                            Text(
                                text = status.error,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (status.isDownloading) {
                            Text(
                                text = "Descargando modelo...",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        } else if (status.isDownloaded) {
                            Text(
                                text = "Descargado · listo sin internet",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF10B981)
                            )
                        } else if (isRequired) {
                            Text(
                                text = "Necesario para la traducción actual",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.warning
                            )
                        }
                    }

                    when {
                        status.isDownloading -> {
                            CircularProgressIndicator(
                                color = kuro.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        status.isDownloaded -> {
                            IconButton(
                                onClick = { onDelete(lang.code) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Eliminar modelo ${lang.labelEs}",
                                    tint = kuro.danger,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        else -> {
                            OutlinedButton(
                                onClick = { onDownload(lang.code) },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.heightIn(min = 32.dp)
                            ) {
                                Icon(Icons.Default.CloudDownload, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Descargar", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        if (orderedLanguages.size > visibleLanguages.size || showAllLanguages) {
            TextButton(
                onClick = { showAllLanguages = !showAllLanguages },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Icon(
                    if (showAllLanguages) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = kuro.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (showAllLanguages) {
                        "Mostrar menos idiomas"
                    } else {
                        "Ver todos los idiomas (${orderedLanguages.size})"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.accent
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookChapterTranslationDialog(
    chapterTitle: String,
    chapterNumber: Int,
    totalChapters: Int,
    sourceLang: String,
    targetLang: String,
    providers: List<TranslationProviderProfile>,
    selectedProviderId: String,
    modelOverride: String,
    advancedUi: Boolean,
    credentialStore: SecureTranslationCredentialStore,
    availability: ProviderAvailabilityState,
    isTranslating: Boolean,
    progressInfo: ChapterTranslationProgressInfo?,
    errorMessage: String?,
    partialFailure: BookChapterTranslationRun.PartialFailure?,
    hasSavedReplacement: Boolean,
    isViewingOriginalOfReplaced: Boolean,
    hasTemporarySessionTranslation: Boolean,
    onSourceLangChange: (String) -> Unit,
    onTargetLangChange: (String) -> Unit,
    onSelectProvider: (String) -> Unit,
    onModelOverrideChange: (String) -> Unit,
    onToggleAdvancedUi: (Boolean) -> Unit,
    onSaveProvider: (TranslationProviderProfile, String?) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onStartTranslation: () -> Unit,
    onRetryFailedChunks: () -> Unit,
    onAcceptPartialTranslation: () -> Unit,
    onCancelTranslation: () -> Unit,
    onToggleViewOriginalReplaced: () -> Unit,
    onRestoreOriginalChapter: () -> Unit,
    onDiscardTemporaryTranslation: () -> Unit,
    onDismiss: () -> Unit,
    isPaused: Boolean = false,
    resumableJob: BookTranslationJobState? = null,
    completedSummary: String? = null,
    mlKitModelStatuses: Map<String, LanguageModelStatus> = emptyMap(),
    isRefreshingMlKit: Boolean = false,
    onRefreshMlKitModels: () -> Unit = {},
    onDownloadMlKitModel: (String) -> Unit = {},
    onDeleteMlKitModel: (String) -> Unit = {},
    onStartRangeTranslation: ((startIndexInclusive: Int, endIndexInclusive: Int) -> Unit)? = null,
    onPauseTranslation: () -> Unit = {},
    onResumeTranslation: () -> Unit = {},
    onResumeSavedJob: (BookTranslationJobState) -> Unit = {},
    onDiscardSavedJob: () -> Unit = {},
    onDismissCompletedSummary: () -> Unit = {},
    localProseStates: Map<String, LocalProseDownloadState> = emptyMap(),
    activeLocalProseModelId: String = "",
    localProseAutoFallback: Boolean = true,
    localProsePreferGpu: Boolean = true,
    onSelectLocalProseModel: (String) -> Unit = {},
    onDownloadLocalProseModel: (String) -> Unit = {},
    onCancelLocalProseDownload: (String) -> Unit = {},
    onDeleteLocalProseModel: (String) -> Unit = {},
    onToggleLocalProseAutoFallback: (Boolean) -> Unit = {},
    onToggleLocalProsePreferGpu: (Boolean) -> Unit = {}
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val isBusy = isTranslating || isPaused
    val safeTotalChapters = totalChapters.coerceAtLeast(1)
    val currentIdx = (chapterNumber - 1).coerceIn(0, safeTotalChapters - 1)

    val targetLanguages = remember { MangaTranslationCatalog.getAllAvailableLanguages().take(12) }
    val mergedProviders = remember(providers) {
        SecureTranslationCredentialStore.ensureBuiltInProviders(providers)
    }
    var localCredRevision by remember { mutableIntStateOf(0) }
    val activeProvider = remember(mergedProviders, selectedProviderId) {
        SecureTranslationCredentialStore.resolveProvider(mergedProviders, selectedProviderId)
    }
    val preferredGemini = remember(mergedProviders, localCredRevision) {
        SecureTranslationCredentialStore.resolvePreferredGeminiProvider(mergedProviders) {
            credentialStore.hasApiKey(it)
        }
    }
    val activeHasKey = remember(activeProvider.id, localCredRevision, providers) {
        credentialStore.hasApiKey(activeProvider.id)
    }

    var showProviderManager by remember { mutableStateOf(false) }
    var editingDirectProfile by remember { mutableStateOf<TranslationProviderProfile?>(null) }
    var showApiExplainer by remember { mutableStateOf(false) }
    var modelOverrideDraft by remember(modelOverride) { mutableStateOf(modelOverride) }

    var rangeMode by remember(currentIdx, safeTotalChapters) { mutableStateOf(BookTranslationRangeMode.CURRENT) }
    var customStartChapter by remember(currentIdx, safeTotalChapters) { mutableIntStateOf(currentIdx + 1) }
    var customEndChapter by remember(currentIdx, safeTotalChapters) {
        mutableIntStateOf((currentIdx + 5).coerceAtMost(safeTotalChapters))
    }

    val (rangeStartIdx, rangeEndIdx) = when (rangeMode) {
        BookTranslationRangeMode.CURRENT -> currentIdx to currentIdx
        BookTranslationRangeMode.NEXT_5 -> currentIdx to (currentIdx + 4).coerceAtMost(safeTotalChapters - 1)
        BookTranslationRangeMode.NEXT_10 -> currentIdx to (currentIdx + 9).coerceAtMost(safeTotalChapters - 1)
        BookTranslationRangeMode.TO_END -> currentIdx to (safeTotalChapters - 1)
        BookTranslationRangeMode.CUSTOM -> {
            val s = (customStartChapter - 1).coerceIn(0, safeTotalChapters - 1)
            val e = (customEndChapter - 1).coerceIn(s, safeTotalChapters - 1)
            s to e
        }
    }
    val selectedChapterCount = (rangeEndIdx - rangeStartIdx + 1).coerceAtLeast(1)

    val isMlKit = activeProvider.format == TranslationApiFormat.MLKIT_OFFLINE
    val isGemini = activeProvider.format == TranslationApiFormat.GEMINI_API
    val activeLocalProseSpec = remember(activeLocalProseModelId, localProseStates) {
        if (activeLocalProseModelId.isBlank()) null
        else if (localProseStates[activeLocalProseModelId]?.status == LocalProseDownloadStatus.READY) {
            LocalProseModelCatalog.findById(activeLocalProseModelId)
        } else null
    }
    val readyLocalProseCount = remember(localProseStates) {
        localProseStates.values.count { it.status == LocalProseDownloadStatus.READY }
    }
    val requiredMlKitCodes = remember(sourceLang, targetLang, isMlKit, activeLocalProseSpec) {
        if (!isMlKit || activeLocalProseSpec != null) emptyList()
        else MlKitLocalTranslationManager.requiredModelCodesForPair(
            sourceCode = if (sourceLang == "auto") null else MlKitLocalTranslationManager.normalizeCode(sourceLang),
            targetCode = MlKitLocalTranslationManager.normalizeCode(targetLang)
        )
    }
    val missingMlKitCodes = remember(requiredMlKitCodes, mlKitModelStatuses, isMlKit, activeLocalProseSpec) {
        if (!isMlKit || activeLocalProseSpec != null) emptyList()
        else requiredMlKitCodes.filter { code -> mlKitModelStatuses[code]?.isDownloaded != true }
    }
    val mlKitMissingWithFallback = isMlKit && activeLocalProseSpec == null &&
        missingMlKitCodes.isNotEmpty() && localProseAutoFallback && readyLocalProseCount > 0
    val mlKitHasMissing = isMlKit && activeLocalProseSpec == null &&
        !mlKitMissingWithFallback &&
        !isRefreshingMlKit && mlKitModelStatuses.isNotEmpty() && missingMlKitCodes.isNotEmpty()
    val isSameLang = sourceLang != "auto" && sourceLang.equals(targetLang, ignoreCase = true)
    var showLocalProseTab by remember { mutableStateOf(true) }

    // Dismissing while translating/paused keeps the job running safely in BookTranslationCoordinator
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(16.dp))
                .testTag("book_translation_dialog")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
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
                        Icon(Icons.Default.Translate, null, tint = kuro.accent)
                        Column {
                            Text(
                                text = "Traductor de libros",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Text(
                                text = "Cap. $chapterNumber/$safeTotalChapters · $chapterTitle",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val statusColor = when {
                        mlKitHasMissing -> kuro.warning
                        availability == ProviderAvailabilityState.READY_FREE ||
                            availability == ProviderAvailabilityState.READY_EXTERNAL ||
                            availability == ProviderAvailabilityState.READY_OFFLINE -> Color(0xFF10B981)
                        availability == ProviderAvailabilityState.MISSING_KEY ||
                            availability == ProviderAvailabilityState.MISSING_MODEL ||
                            availability == ProviderAvailabilityState.BAD_URL -> kuro.warning
                        else -> kuro.danger
                    }
                    val statusIcon = when {
                        availability == ProviderAvailabilityState.READY_OFFLINE || isMlKit -> Icons.Default.PhoneAndroid
                        availability == ProviderAvailabilityState.NO_INTERNET -> Icons.Default.WifiOff
                        else -> Icons.Default.Wifi
                    }
                    val statusLabel = when {
                        mlKitHasMissing -> "Faltan modelos"
                        isMlKit && activeLocalProseSpec != null -> "Local IA"
                        availability == ProviderAvailabilityState.READY_FREE -> "Gratis listo"
                        availability == ProviderAvailabilityState.READY_EXTERNAL -> "Listo"
                        availability == ProviderAvailabilityState.READY_OFFLINE -> "Local"
                        availability == ProviderAvailabilityState.MISSING_KEY -> "Sin clave"
                        availability == ProviderAvailabilityState.MISSING_MODEL -> "Falta modelo"
                        availability == ProviderAvailabilityState.BAD_URL -> "URL inválida"
                        else -> "Sin red"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(13.dp))
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Completed multi-chapter summary banner
                if (!isBusy && !completedSummary.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF10B981).copy(alpha = 0.12f))
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                        Text(
                            text = completedSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissCompletedSummary,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("Aceptar", color = Color(0xFF10B981), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Resumable job recovery banner
                if (!isBusy && resumableJob != null) {
                    val pct = (resumableJob.progressFraction * 100f).toInt().coerceIn(0, 100)
                    val detail = buildString {
                        append("${resumableJob.engineLabel} · $pct%")
                        if (resumableJob.chapterIndices.size > 1) {
                            append(" · ${resumableJob.completedChapterIndices.size}/${resumableJob.chapterIndices.size} caps.")
                        } else if (resumableJob.totalBlocks > 0) {
                            append(" · ${resumableJob.completedBlocks}/${resumableJob.totalBlocks} bloques")
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.warning.copy(alpha = 0.11f))
                            .border(1.dp, kuro.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .testTag("book_resumable_job_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.History, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Traducción pendiente recuperable",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.warning
                                )
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textPrimary
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onResumeSavedJob(resumableJob) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 36.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reanudar", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onDiscardSavedJob,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text("Descartar", color = kuro.textSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                if (hasSavedReplacement) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.accentSubtle)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Este capítulo tiene una traducción guardada.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onToggleViewOriginalReplaced,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.SwapHoriz, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isViewingOriginalOfReplaced) "Ver traducción" else "Ver original",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            OutlinedButton(
                                onClick = onRestoreOriginalChapter,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Restore, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restaurar", color = kuro.danger, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                } else if (hasTemporarySessionTranslation) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Leyendo traducción temporal",
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDiscardTemporaryTranslation) {
                            Text("Volver al original", color = kuro.textSecondary)
                        }
                    }
                }

                // Quick 3-Engine Selector (Gratuito, Local ML Kit, Gemini) + custom provider compatibility
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(kuro.bgElevated)
                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Motor de traducción",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        EngineQuickChip(
                            title = "Gratuito",
                            subtitle = "Sin clave",
                            selected = activeProvider.id == FREE_BUILTIN_PROVIDER_ID,
                            enabled = !isBusy,
                            onClick = { onSelectProvider(FREE_BUILTIN_PROVIDER_ID) }
                        )
                        EngineQuickChip(
                            title = "Local",
                            subtitle = activeLocalProseSpec?.shortName ?: "Sin internet",
                            selected = isMlKit,
                            enabled = !isBusy,
                            onClick = {
                                onSelectProvider(MLKIT_OFFLINE_PROVIDER_ID)
                                onRefreshMlKitModels()
                            }
                        )
                        EngineQuickChip(
                            title = "Gemini",
                            subtitle = "Mayor calidad",
                            selected = isGemini,
                            enabled = !isBusy,
                            onClick = { onSelectProvider(preferredGemini.id) }
                        )
                    }

                    val isCustomExternal = activeProvider.id != FREE_BUILTIN_PROVIDER_ID && !isMlKit && !isGemini
                    if (isCustomExternal) {
                        Text(
                            text = "Proveedor personalizado activo: ${activeProvider.name}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.accent
                        )
                    }

                    Text(
                        text = when {
                            activeProvider.id == FREE_BUILTIN_PROVIDER_ID ->
                                "Funciona sin API Key ni cuentas. Requiere internet y agrupa bloques con caché."
                            isMlKit && activeLocalProseSpec != null ->
                                "Modelo local activo: ${activeLocalProseSpec.displayName} (100% sin internet ni API, con contexto narrativo compacto)."
                            isMlKit ->
                                "Traduce en tu dispositivo sin internet ni API. Usa ML Kit (instantáneo) o descarga abajo un modelo abierto de prosa para mejorar el estilo y tener respaldo."
                            isGemini ->
                                if (activeHasKey) {
                                    "Mayor calidad literaria y coherencia de personajes mediante bloques y contexto."
                                } else {
                                    "Mayor calidad literaria (requiere internet y tu clave API de Gemini)."
                                }
                            else -> "Usa el proveedor externo configurado en Proveedores y APIs."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textMuted
                    )

                    if (isGemini && (!activeHasKey || availability == ProviderAvailabilityState.MISSING_KEY || availability == ProviderAvailabilityState.MISSING_MODEL)) {
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = { editingDirectProfile = activeProvider },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("book_configure_gemini_key_button")
                        ) {
                            Icon(Icons.Default.Key, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Configurar clave API de Gemini", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (isMlKit) {
                        if (mlKitMissingWithFallback) {
                            Text(
                                text = "Faltan paquetes ML Kit para este par; el respaldo automático usará tu modelo de prosa instalado.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        } else if (activeLocalProseSpec == null && sourceLang == "auto") {
                            Text(
                                text = "Con ML Kit en «Auto», también deberá estar descargado el idioma original del libro (los modelos de prosa detectan el idioma directamente).",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.warning
                            )
                        }

                        val downloadedMlKitCount = mlKitModelStatuses.values.count { it.isDownloaded }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (showLocalProseTab) kuro.accentSubtle else kuro.bgCard)
                                    .border(1.dp, if (showLocalProseTab) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                    .clickable { showLocalProseTab = true }
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                                    .testTag("book_local_tab_prose")
                            ) {
                                Text(
                                    text = "Modelos de prosa ($readyLocalProseCount)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (showLocalProseTab) FontWeight.Bold else FontWeight.Medium,
                                    color = if (showLocalProseTab) kuro.accent else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (!showLocalProseTab) kuro.accentSubtle else kuro.bgCard)
                                    .border(1.dp, if (!showLocalProseTab) kuro.accent else kuro.border, RoundedCornerShape(9.dp))
                                    .clickable { showLocalProseTab = false }
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                                    .testTag("book_local_tab_mlkit")
                            ) {
                                Text(
                                    text = "Idiomas ML Kit ($downloadedMlKitCount)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (!showLocalProseTab) FontWeight.Bold else FontWeight.Medium,
                                    color = if (!showLocalProseTab) kuro.accent else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (showLocalProseTab) {
                            LocalProseModelsSection(
                                downloadStates = localProseStates,
                                activeModelId = activeLocalProseModelId,
                                autoFallbackEnabled = localProseAutoFallback,
                                preferGpuBackend = localProsePreferGpu,
                                selectedSourceLang = sourceLang,
                                selectedTargetLang = targetLang,
                                enabled = !isBusy,
                                onSelectModel = onSelectLocalProseModel,
                                onDownloadModel = onDownloadLocalProseModel,
                                onCancelDownload = onCancelLocalProseDownload,
                                onDeleteModel = onDeleteLocalProseModel,
                                onToggleAutoFallback = onToggleLocalProseAutoFallback,
                                onTogglePreferGpu = onToggleLocalProsePreferGpu
                            )
                        } else {
                            OfflineLanguageModelsSection(
                                modelStatuses = mlKitModelStatuses,
                                isRefreshing = isRefreshingMlKit,
                                requiredCodes = requiredMlKitCodes,
                                onRefresh = onRefreshMlKitModels,
                                onDownload = onDownloadMlKitModel,
                                onDelete = onDeleteMlKitModel
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) { onToggleAdvancedUi(!advancedUi) }
                            .padding(top = 2.dp)
                    ) {
                        Text(
                            text = "Modo avanzado (APIs externas y modelos)",
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.textSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = advancedUi,
                            enabled = !isBusy,
                            onCheckedChange = onToggleAdvancedUi,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = kuro.accent)
                        )
                    }
                }

                AnimatedVisibility(visible = advancedUi) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Opciones avanzadas (opcional)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            TextButton(onClick = { showApiExplainer = !showApiExplainer }) {
                                Icon(Icons.Default.HelpOutline, null, tint = kuro.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("¿Qué es?", color = kuro.accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        AnimatedVisibility(visible = showApiExplainer) {
                            Text(
                                text = "Conecta Kuro con Gemini, OpenAI o cualquier servidor compatible usando tu propia clave cifrada. También puedes ajustar la concurrencia máxima desde el editor de cada proveedor.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }

                        if (activeProvider.format != TranslationApiFormat.FREE_BUILTIN &&
                            activeProvider.format != TranslationApiFormat.MLKIT_OFFLINE
                        ) {
                            OutlinedTextField(
                                value = modelOverrideDraft,
                                onValueChange = { raw ->
                                    modelOverrideDraft = raw
                                    onModelOverrideChange(raw.trim())
                                },
                                enabled = !isBusy,
                                label = { Text("Nombre o ID del modelo (opcional)") },
                                placeholder = { Text(activeProvider.modelId.ifBlank { "Ej. modelo configurado" }) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("book_manual_model_input")
                            )
                        }

                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = { showProviderManager = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("book_open_provider_manager_button")
                        ) {
                            Icon(Icons.Default.Tune, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Gestionar proveedores y APIs (${mergedProviders.size})", color = kuro.accent)
                        }
                    }
                }

                // Chapter range selector (multi-chapter)
                if (onStartRangeTranslation != null && safeTotalChapters > 1 && !isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Alcance", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BookTranslationRangeMode.entries.forEach { mode ->
                                val sel = rangeMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                        .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                        .clickable { rangeMode = mode }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sel) kuro.accent else kuro.textPrimary
                                    )
                                }
                            }
                        }

                        if (rangeMode == BookTranslationRangeMode.CUSTOM) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ChapterStepper(
                                    label = "Desde",
                                    value = customStartChapter,
                                    onDecrement = {
                                        val next = (customStartChapter - 1).coerceAtLeast(1)
                                        customStartChapter = next
                                    },
                                    onIncrement = {
                                        val next = (customStartChapter + 1).coerceAtMost(safeTotalChapters)
                                        customStartChapter = next
                                        if (customEndChapter < next) customEndChapter = next
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                ChapterStepper(
                                    label = "Hasta",
                                    value = customEndChapter,
                                    onDecrement = {
                                        val next = (customEndChapter - 1).coerceAtLeast(customStartChapter)
                                        customEndChapter = next
                                    },
                                    onIncrement = {
                                        val next = (customEndChapter + 1).coerceAtMost(safeTotalChapters)
                                        customEndChapter = next
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (selectedChapterCount > 1) {
                            Text(
                                text = "Cap. ${rangeStartIdx + 1} a ${rangeEndIdx + 1} ($selectedChapterCount capítulos). Los completados se guardan automáticamente con respaldo recuperable del original.",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                    }
                }

                Text("Idioma de origen", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        "auto" to "Auto",
                        "en" to "Inglés",
                        "ja" to "Japonés",
                        "ko" to "Coreano",
                        "zh" to "Chino",
                        "es" to "Español",
                        "fr" to "Francés",
                        "de" to "Alemán",
                        "pt" to "Portugués",
                        "it" to "Italiano"
                    ).forEach { (code, lbl) ->
                        val sel = sourceLang == code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isBusy) { onSourceLangChange(code) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = lbl,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) kuro.accent else kuro.textPrimary
                            )
                        }
                    }
                }

                Text("Idioma de destino", style = MaterialTheme.typography.labelMedium, color = kuro.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    targetLanguages.forEach { lang ->
                        val sel = targetLang == lang.code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) kuro.accentSubtle else kuro.bgElevated)
                                .border(1.dp, if (sel) kuro.accent else kuro.border, RoundedCornerShape(10.dp))
                                .clickable(enabled = !isBusy) { onTargetLangChange(lang.code) }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = lang.labelEs,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) kuro.accent else kuro.textPrimary
                            )
                        }
                    }
                }

                if (isSameLang) {
                    Text(
                        text = "El idioma de origen y destino son iguales.",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.warning
                    )
                }

                // Live progress card (visible while translating or paused)
                if (isBusy && progressInfo != null) {
                    val frac = progressInfo.progressFraction.coerceIn(0f, 1f)
                    val barColor = if (isPaused || progressInfo.cooldownRemainingMs > 0L) kuro.warning else kuro.accent
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgElevated)
                            .border(1.dp, barColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                            .testTag("book_translation_progress_card")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = progressInfo.stageLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            Text(
                                text = "${(frac * 100f).toInt()}%",
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = barColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { frac.coerceAtLeast(0.02f) },
                            color = barColor,
                            trackColor = kuro.borderSubtle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        if (progressInfo.engineLabel.isNotBlank()) {
                            val engineLine = buildString {
                                append("Motor: ${progressInfo.engineLabel}")
                                if (progressInfo.activeConcurrency > 1 && !isPaused) {
                                    append(" · ${progressInfo.activeConcurrency} en paralelo")
                                }
                            }
                            Text(
                                text = engineLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (progressInfo.totalChapters > 1) {
                            val pendingCh = (progressInfo.totalChapters - progressInfo.completedChapters).coerceAtLeast(0)
                            Text(
                                text = "Capítulos: ${progressInfo.completedChapters}/${progressInfo.totalChapters} ($pendingCh pendientes)",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textPrimary
                            )
                        }

                        val blocksLine = buildString {
                            if (progressInfo.totalBlocks > 0) {
                                append("Bloques: ${progressInfo.completedBlocks}/${progressInfo.totalBlocks}")
                                if (progressInfo.pendingBlocks > 0) append(" (${progressInfo.pendingBlocks} pendientes)")
                            } else if (progressInfo.totalSegments > 0) {
                                append("Segmentos: ${progressInfo.completedSegments}/${progressInfo.totalSegments}")
                            }
                            if (progressInfo.cachedBlocks > 0) {
                                if (isNotEmpty()) append(" · ")
                                append("${progressInfo.cachedBlocks} en caché")
                            }
                        }
                        if (blocksLine.isNotEmpty()) {
                            Text(
                                text = blocksLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }

                        val speedPart = progressInfo.blocksPerMinute?.let {
                            "${(it + 0.5).toInt().coerceAtLeast(1)} párr/min"
                        }
                        val etaPart = progressInfo.etaMs?.takeIf { it > 0L }?.let {
                            "Restante: ~${BookTranslationCoordinator.formatDurationEs(it)}"
                        }
                        if (speedPart != null || etaPart != null) {
                            val metrics = listOfNotNull(speedPart, etaPart).joinToString(" · ")
                            Text(
                                text = metrics,
                                fontFamily = KuroMonoFont,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.accent
                            )
                        }

                        if (progressInfo.errorCount > 0 || progressInfo.retryCount > 0) {
                            Text(
                                text = "Errores: ${progressInfo.errorCount} · Reintentos: ${progressInfo.retryCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.warning
                            )
                        }

                        if (progressInfo.cooldownRemainingMs > 0L && !isPaused) {
                            val waitSec = (progressInfo.cooldownRemainingMs + 999L) / 1000L
                            Text(
                                text = "Esperando límite del proveedor: $waitSec s...",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.warning
                            )
                        }
                    }
                }

                if (partialFailure != null && !isBusy) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.danger.copy(alpha = 0.10f))
                            .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Traducción parcial: ${partialFailure.completedChunks}/${partialFailure.totalChunks} bloques completados",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.danger
                        )
                        Text(
                            text = partialFailure.summaryError,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onRetryFailedChunks,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("book_retry_failed_chunks_button")
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reintentar (${partialFailure.failedChunks})", maxLines = 1, softWrap = false)
                            }
                            if (partialFailure.completedChunks > 0) {
                                OutlinedButton(
                                    onClick = onAcceptPartialTranslation,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Aplicar parcial", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else if (!errorMessage.isNullOrBlank() && !isBusy) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.danger
                    )
                }

                val isReadyToTranslate = !isSameLang && !mlKitHasMissing && (
                    availability == ProviderAvailabilityState.READY_FREE ||
                        availability == ProviderAvailabilityState.READY_EXTERNAL ||
                        availability == ProviderAvailabilityState.READY_OFFLINE
                    )

                if (isBusy) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = if (isPaused) onResumeTranslation else onPauseTranslation,
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp).testTag("book_pause_resume_button")
                            ) {
                                Icon(
                                    if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPaused) "Reanudar" else "Pausar", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) {
                                Text("Segundo plano", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = onCancelTranslation,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("book_cancel_translation_button")
                        ) {
                            Text("Cancelar (conserva caché)", color = kuro.danger, maxLines = 1, softWrap = false)
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cerrar", color = kuro.textSecondary)
                        }
                        Button(
                            onClick = {
                                if (onStartRangeTranslation != null && selectedChapterCount > 1) {
                                    onStartRangeTranslation(rangeStartIdx, rangeEndIdx)
                                } else {
                                    onStartTranslation()
                                }
                            },
                            enabled = isReadyToTranslate,
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("book_translate_start_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    mlKitHasMissing -> "Descarga modelos primero"
                                    selectedChapterCount > 1 -> "Traducir $selectedChapterCount caps."
                                    else -> "Traducir capítulo"
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    if (showProviderManager) {
        TranslationProviderManagerSheet(
            providers = providers,
            mangaProviderId = activeProvider.id,
            bookProviderId = activeProvider.id,
            moduleScope = ProviderModuleTarget.BOOKS,
            credentialStore = credentialStore,
            onSelectMangaProvider = {},
            onSelectBookProvider = onSelectProvider,
            onSaveProvider = { prof, keyOrNull ->
                onSaveProvider(prof, keyOrNull)
                localCredRevision++
            },
            onDeleteProvider = { id ->
                onDeleteProvider(id)
                localCredRevision++
            },
            onDismiss = {
                showProviderManager = false
                localCredRevision++
            }
        )
    }

    editingDirectProfile?.let { draftInit ->
        TranslationProviderEditorDialog(
            initialProfile = draftInit,
            isNew = false,
            hasStoredKey = credentialStore.hasApiKey(draftInit.id),
            maskedStoredKey = credentialStore.getMaskedHint(draftInit.id),
            onTestConnection = { prof, typedKey ->
                val effectiveKey = typedKey.trim().ifBlank { credentialStore.getApiKey(prof.id) }
                UnifiedTranslationClient.testProviderConnection(context, prof, effectiveKey)
            },
            onDeleteStoredKey = {
                credentialStore.deleteApiKey(draftInit.id)
                localCredRevision++
            },
            onSave = { savedProfile, typedKey ->
                onSaveProvider(savedProfile, typedKey.trim().takeIf { it.isNotEmpty() })
                onSelectProvider(savedProfile.id)
                localCredRevision++
                editingDirectProfile = null
            },
            onDismiss = { editingDirectProfile = null }
        )
    }
}

@Composable
private fun EngineQuickChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) kuro.accentSubtle else kuro.bgCard)
            .border(if (selected) 1.25.dp else 0.75.dp, if (selected) kuro.accent else kuro.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) kuro.accent else kuro.textPrimary,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textMuted,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ChapterStepper(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(kuro.bgElevated)
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrement, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Remove, "Reducir $label", tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
            }
            Text(
                text = value.toString(),
                fontFamily = KuroMonoFont,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = kuro.textPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            IconButton(onClick = onIncrement, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Add, "Aumentar $label", tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun BookPostTranslationDecisionDialog(
    chapterTitle: String,
    translatedSegments: Int,
    totalSegments: Int,
    onChooseReplaceOriginal: () -> Unit,
    onChooseReadOnceOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var pendingConfirmReplace by remember { mutableStateOf(false) }

    if (pendingConfirmReplace) {
        AlertDialog(
            onDismissRequest = { pendingConfirmReplace = false },
            containerColor = kuro.bgCard,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    "Confirmar reemplazo de capítulo",
                    color = kuro.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "Se guardará una copia de seguridad recuperable del capítulo original y se aplicará la traducción sobre «$chapterTitle» sin cambiar el formato del libro ni modificar otros capítulos.",
                    color = kuro.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmReplace = false
                        onChooseReplaceOriginal()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                    modifier = Modifier.testTag("book_confirm_replace_button")
                ) {
                    Text("Confirmar reemplazo", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmReplace = false }) {
                    Text("Volver", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = kuro.bgCard,
        shape = RoundedCornerShape(16.dp),
        icon = { Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF10B981)) },
        title = {
            Text(
                "Traducción completada",
                color = kuro.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Se tradujeron $translatedSegments de $totalSegments bloques en «$chapterTitle». Elige cómo aplicar esta traducción:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = kuro.textSecondary
                )

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .clickable { pendingConfirmReplace = true }
                        .padding(12.dp)
                        .testTag("book_choice_replace_original")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Reemplazar texto original",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        Text(
                            text = "Conserva respaldo recuperable del capítulo original y permite alternar o restaurar después.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }

                Surface(
                    color = kuro.bgElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable(onClick = onChooseReadOnceOnly)
                        .padding(12.dp)
                        .testTag("book_choice_read_once")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Leer solo esta vez",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "Traducción temporal en memoria para esta sesión. Se descarta al cambiar de capítulo o cerrar el libro.",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Descartar", color = kuro.textMuted, maxLines = 1, softWrap = false)
            }
        }
    )
}
