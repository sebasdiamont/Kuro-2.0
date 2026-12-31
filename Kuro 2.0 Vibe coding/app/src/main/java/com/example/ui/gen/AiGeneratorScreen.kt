package com.example.ui.gen

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.gen.GenCompatibilityTier
import com.example.data.gen.GenCustomInspectionResult
import com.example.data.gen.GenCustomSourceKind
import com.example.data.gen.GenDeviceCapabilities
import com.example.data.gen.GenDownloadState
import com.example.data.gen.GenDownloadStatus
import com.example.data.gen.GenModelCatalog
import com.example.data.gen.GenModelDeviceRating
import com.example.data.gen.GenModelSpec
import com.example.data.gen.GenSchedulerType
import com.example.data.gen.GenSpecialty
import com.example.data.gen.GeneratedImageRecord
import com.example.data.gen.GeneratedImageStore
import com.example.data.gen.ImageAspectOption
import com.example.data.gen.ImageProviderKind
import com.example.data.gen.ImageProviderProfile
import com.example.ui.components.KuroHairlineChip
import com.example.ui.components.LocalFloatingGlassDockBottomPadding
import com.example.ui.components.LocalLiquidGlassActive
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AiGeneratorScreen(
    genViewModel: GenViewModel,
    onOpenEnhancer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by genViewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates by genViewModel.downloadStates.collectAsStateWithLifecycle()
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

    var detailModel by remember { mutableStateOf<GenModelSpec?>(null) }
    var fullScreenRecord by remember { mutableStateOf<GeneratedImageRecord?>(null) }
    var showModelPickerDialog by remember { mutableStateOf(false) }
    var showProviderPickerDialog by remember { mutableStateOf(false) }

    val refImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) genViewModel.setReferenceImageUri(uri)
    }

    val localFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) genViewModel.inspectLocalFile(uri)
    }

    val localFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) genViewModel.importLocalOnnxFolder(uri)
    }

    val activeProvider = state.providerConfig.resolveActiveProvider()
    val selectedModel = state.models.firstOrNull { it.id == state.selectedModelId }
        ?: state.models.firstOrNull { it.isCompatible }
    val selectedModelDl = selectedModel?.let { downloadStates[it.id] }
    val readyModelsCount = downloadStates.values.count { it.status == GenDownloadStatus.READY }

    val liquidGlassActive = LocalLiquidGlassActive.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (liquidGlassActive) Modifier else Modifier.background(kuro.bgBase))
            .testTag("ai_generator_screen")
    ) {
        // Header + Sub-tabs
        Surface(color = if (liquidGlassActive) Color.Transparent else kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = kuro.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Generador IA",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            val subtitleText = when (activeProvider.kind) {
                                ImageProviderKind.LOCAL_ONNX -> if (readyModelsCount > 0) {
                                    "Local (ONNX) · $readyModelsCount modelo(s) listo(s)"
                                } else {
                                    "Local (ONNX) · Sin modelos descargados"
                                }
                                else -> {
                                    val m = state.providerConfig.resolveModelFor(activeProvider)
                                    if (m.isNotBlank()) "${activeProvider.name} · $m"
                                    else "${activeProvider.name} · ${activeProvider.kind.shortLabelEs}"
                                }
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = KuroMonoFont,
                                color = if (activeProvider.kind != ImageProviderKind.LOCAL_ONNX || readyModelsCount > 0) kuro.success else kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (onOpenEnhancer != null) {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenEnhancer() }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoFixHigh,
                                        contentDescription = "Mejorar y ampliar imágenes",
                                        tint = kuro.accentSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Mejorar",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { genViewModel.refreshEverything() },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Actualizar estado", tint = kuro.textSecondary)
                        }
                    }
                }

                // 3-section switcher
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp)
                ) {
                    GenSectionTab.entries.forEach { tab ->
                        val active = state.activeSection == tab
                        val label = when (tab) {
                            GenSectionTab.HISTORY -> "${tab.labelEs} (${state.history.size})"
                            else -> tab.labelEs
                        }
                        Surface(
                            color = if (active) kuro.accentSubtle else kuro.bgCard,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .border(
                                    if (active) 1.25.dp else 0.75.dp,
                                    if (active) kuro.accent else kuro.borderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { genViewModel.selectSection(tab) }
                                .testTag("gen_subtab_${tab.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) kuro.accent else kuro.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
            }
        }

        // Status banner
        AnimatedVisibility(visible = !state.statusBannerMessage.isNullOrBlank()) {
            Surface(
                color = kuro.accentSubtle,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .border(0.75.dp, kuro.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = state.statusBannerMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = genViewModel::clearBanner, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar aviso", tint = kuro.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        when (state.activeSection) {
            GenSectionTab.CREATE -> {
                CreateSection(
                    state = state,
                    activeProvider = activeProvider,
                    selectedModel = selectedModel,
                    selectedModelDl = selectedModelDl,
                    downloadStates = downloadStates,
                    onOpenProviderPicker = { showProviderPickerDialog = true },
                    onOpenModelPicker = { showModelPickerDialog = true },
                    onSelectProviderModel = genViewModel::selectProviderModel,
                    onGoToModels = {
                        genViewModel.selectModelsSubTab(
                            if (activeProvider.kind == ImageProviderKind.LOCAL_ONNX) GenModelsSubTab.LOCAL_ONNX
                            else GenModelsSubTab.PROVIDERS
                        )
                        genViewModel.selectSection(GenSectionTab.MODELS)
                    },
                    onUpdatePrompt = genViewModel::updatePrompt,
                    onUpdateNegative = genViewModel::updateNegativePrompt,
                    onSelectStyle = genViewModel::selectStyle,
                    onSelectResolution = genViewModel::selectResolution,
                    onSelectAspect = genViewModel::selectAspectOption,
                    onUpdateBatchCount = genViewModel::updateBatchCount,
                    onToggleNsfw = genViewModel::toggleNsfwFictional,
                    onUpdateSteps = genViewModel::updateSteps,
                    onUpdateGuidance = genViewModel::updateGuidance,
                    onUpdateScheduler = genViewModel::updateScheduler,
                    onUpdateSeed = genViewModel::updateSeedText,
                    onToggleRandomSeed = genViewModel::toggleRandomSeed,
                    onPickReferenceImage = {
                        refImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClearReferenceImage = { genViewModel.setReferenceImageUri(null) },
                    onUpdateRefStrength = genViewModel::updateReferenceStrength,
                    onGenerate = genViewModel::generateImage,
                    onCancelGeneration = genViewModel::cancelGeneration,
                    onOpenFullScreen = { fullScreenRecord = it },
                    onExportRecord = genViewModel::exportRecordToGallery,
                    onShareRecord = genViewModel::shareRecord,
                    onReuseRecord = { genViewModel.reuseParameters(it, useAsReference = false) }
                )
            }

            GenSectionTab.MODELS -> {
                ModelsAndDeviceSection(
                    state = state,
                    downloadStates = downloadStates,
                    onSelectSubTab = genViewModel::selectModelsSubTab,
                    onSelectProvider = genViewModel::selectProvider,
                    onToggleProviderEnabled = genViewModel::toggleProviderEnabled,
                    onSaveProvider = genViewModel::saveCustomProvider,
                    onDeleteProvider = genViewModel::deleteProvider,
                    onRestoreBuiltIns = genViewModel::restoreBuiltInProviders,
                    onTestProvider = { p, k -> genViewModel.testProviderConnection(p, k) },
                    onFetchProviderModels = { p, k -> genViewModel.refreshProviderModels(p, k) },
                    onCheckProviderCredits = genViewModel::refreshProviderCredits,
                    onToggleAutoInterpret = genViewModel::setAutoInterpretChatContext,
                    onSearchChange = genViewModel::updateSearchQuery,
                    onSelectSpecialty = genViewModel::selectSpecialtyFilter,
                    onToggleDownloadedOnly = genViewModel::toggleOnlyDownloadedFilter,
                    onToggleShowIncompatible = genViewModel::toggleShowIncompatible,
                    onSelectModel = genViewModel::selectModel,
                    onDownloadModel = genViewModel::startDownload,
                    onCancelDownload = genViewModel::cancelDownload,
                    onDeleteModel = genViewModel::deleteModel,
                    onOpenDetail = { detailModel = it },
                    onCustomInputChange = genViewModel::updateCustomSourceInput,
                    onInspectRemote = genViewModel::inspectRemoteCustomSource,
                    onPickLocalFile = { localFileLauncher.launch(arrayOf("*/*")) },
                    onPickLocalFolder = { localFolderLauncher.launch(null) },
                    onInstallInspected = genViewModel::installInspectedRemoteModel,
                    onClearInspection = genViewModel::clearCustomInspection
                )
            }

            GenSectionTab.HISTORY -> {
                HistoryGallerySection(
                    history = state.history,
                    onOpenFullScreen = { fullScreenRecord = it },
                    onReuse = { genViewModel.reuseParameters(it, useAsReference = false) },
                    onUseAsRef = { genViewModel.reuseParameters(it, useAsReference = true) },
                    onExport = genViewModel::exportRecordToGallery,
                    onShare = genViewModel::shareRecord,
                    onDelete = genViewModel::deleteRecord
                )
            }
        }
    }

    if (showProviderPickerDialog) {
        QuickImageProviderPickerDialog(
            state = state,
            onSelectProvider = genViewModel::selectProvider,
            onSelectProviderModel = genViewModel::selectProviderModel,
            onManageProviders = {
                showProviderPickerDialog = false
                genViewModel.selectModelsSubTab(GenModelsSubTab.PROVIDERS)
                genViewModel.selectSection(GenSectionTab.MODELS)
            },
            onDismiss = { showProviderPickerDialog = false }
        )
    }

    val pendingWebProvider = state.pendingWebBridgeProvider
    val pendingWebRequest = state.pendingWebBridgeRequest
    if (pendingWebProvider != null && pendingWebRequest != null) {
        ControlledImageWebBridgeDialog(
            provider = pendingWebProvider,
            request = pendingWebRequest,
            onDismiss = genViewModel::dismissWebBridge,
            onImportBitmaps = genViewModel::completeWebBridgeCapture
        )
    }

    if (showModelPickerDialog) {
        ModelQuickPickerDialog(
            models = state.models.filter { it.isCompatible },
            selectedModelId = state.selectedModelId,
            downloadStates = downloadStates,
            ratings = state.ratingsByModelId,
            onSelect = {
                genViewModel.selectModel(it)
                showModelPickerDialog = false
            },
            onGoToDownload = {
                showModelPickerDialog = false
                genViewModel.selectModelsSubTab(GenModelsSubTab.LOCAL_ONNX)
                genViewModel.selectSection(GenSectionTab.MODELS)
            },
            onDismiss = { showModelPickerDialog = false }
        )
    }

    detailModel?.let { m ->
        ModelTechnicalDetailDialog(
            model = m,
            rating = state.ratingsByModelId[m.id],
            dlState = downloadStates[m.id],
            onSelect = {
                genViewModel.selectModel(m)
                detailModel = null
            },
            onDownload = { genViewModel.startDownload(m) },
            onDelete = {
                genViewModel.deleteModel(m)
                detailModel = null
            },
            onDismiss = { detailModel = null }
        )
    }

    fullScreenRecord?.let { rec ->
        GeneratedImageFullScreenDialog(
            record = rec,
            onDismiss = { fullScreenRecord = null },
            onExport = { genViewModel.exportRecordToGallery(rec) },
            onShare = { genViewModel.shareRecord(rec) },
            onRegenerate = {
                genViewModel.reuseParameters(rec, useAsReference = false)
                fullScreenRecord = null
            },
            onUseAsReference = {
                genViewModel.reuseParameters(rec, useAsReference = true)
                fullScreenRecord = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateSection(
    state: GenUiState,
    activeProvider: ImageProviderProfile,
    selectedModel: GenModelSpec?,
    selectedModelDl: GenDownloadState?,
    downloadStates: Map<String, GenDownloadState>,
    onOpenProviderPicker: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onSelectProviderModel: (String, String) -> Unit,
    onGoToModels: () -> Unit,
    onUpdatePrompt: (String) -> Unit,
    onUpdateNegative: (String) -> Unit,
    onSelectStyle: (String) -> Unit,
    onSelectResolution: (String) -> Unit,
    onSelectAspect: (ImageAspectOption) -> Unit,
    onUpdateBatchCount: (Int) -> Unit,
    onToggleNsfw: (Boolean) -> Unit,
    onUpdateSteps: (Int) -> Unit,
    onUpdateGuidance: (Float) -> Unit,
    onUpdateScheduler: (GenSchedulerType) -> Unit,
    onUpdateSeed: (String) -> Unit,
    onToggleRandomSeed: (Boolean) -> Unit,
    onPickReferenceImage: () -> Unit,
    onClearReferenceImage: () -> Unit,
    onUpdateRefStrength: (Float) -> Unit,
    onGenerate: () -> Unit,
    onCancelGeneration: () -> Unit,
    onOpenFullScreen: (GeneratedImageRecord) -> Unit,
    onExportRecord: (GeneratedImageRecord) -> Unit,
    onShareRecord: (GeneratedImageRecord) -> Unit,
    onReuseRecord: (GeneratedImageRecord) -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    var showAdvanced by remember { mutableStateOf(false) }

    val isLocalOnnx = activeProvider.kind == ImageProviderKind.LOCAL_ONNX
    val isWebProvider = activeProvider.kind == ImageProviderKind.PERCHANCE_WEB ||
        activeProvider.kind == ImageProviderKind.CUSTOM_WEB_URL
    val rating = selectedModel?.let { state.ratingsByModelId[it.id] }
    val isModelReady = !isLocalOnnx || (selectedModelDl?.status == GenDownloadStatus.READY)
    val resOptions = remember(selectedModel, state.device) {
        GenModelCatalog.compatibleResolutionsFor(selectedModel, state.device?.totalRamMb ?: 4096L)
    }
    val keyHint = state.keyHintsByProviderId[activeProvider.id].orEmpty()
    val missingRequiredKey = activeProvider.requiresApiKey && keyHint.isBlank()

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Unified Provider & Model selector card
        item {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        when {
                            missingRequiredKey -> kuro.warning.copy(alpha = 0.55f)
                            isModelReady -> kuro.success.copy(alpha = 0.45f)
                            else -> kuro.warning.copy(alpha = 0.45f)
                        },
                        RoundedCornerShape(14.dp)
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenProviderPicker)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isModelReady && !missingRequiredKey) Icons.Default.OfflinePin else Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = if (isModelReady && !missingRequiredKey) kuro.success else kuro.warning,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeProvider.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subLine = when {
                                isLocalOnnx -> buildString {
                                    append(selectedModel?.name ?: "Selecciona un modelo local")
                                    if (selectedModel != null) {
                                        append(" · ")
                                        append(formatSizeGb(selectedModel.totalSizeBytes))
                                    }
                                    if (!isModelReady) append(" · Falta descargar")
                                }
                                missingRequiredKey -> "Falta API Key — pulsa Configurar para introducirla"
                                else -> {
                                    val m = state.providerConfig.resolveModelFor(activeProvider)
                                    listOfNotNull(
                                        activeProvider.kind.shortLabelEs,
                                        m.takeIf { it.isNotBlank() }?.let { "Modelo: $it" }
                                    ).joinToString(" · ")
                                }
                            }
                            Text(
                                text = subLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (missingRequiredKey) kuro.warning else kuro.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isLocalOnnx && rating != null) {
                                Text(
                                    text = "En este teléfono: ${rating.tier.labelEs} · Est. ${rating.estimate.estimatedGenerationSecondsMin}-${rating.estimate.estimatedGenerationSecondsMax}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tierColor(rating.tier, kuro)
                                )
                            } else if (activeProvider.pricingNote.isNotBlank()) {
                                Text(
                                    text = activeProvider.pricingNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(
                                onClick = onOpenProviderPicker,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Proveedor", maxLines = 1, softWrap = false)
                            }
                            if (isLocalOnnx) {
                                TextButton(
                                    onClick = if (isModelReady) onOpenModelPicker else onGoToModels,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(if (isModelReady) "Modelo" else "Descargar", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    if (!isLocalOnnx && activeProvider.availableModels.isNotEmpty()) {
                        val currentRemoteModel = state.providerConfig.resolveModelFor(activeProvider)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            activeProvider.availableModels.take(12).forEach { m ->
                                KuroHairlineChip(
                                    label = m,
                                    selected = currentRemoteModel == m,
                                    onClick = { onSelectProviderModel(activeProvider.id, m) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Prompt inputs
        item {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    OutlinedTextField(
                        value = state.positivePrompt,
                        onValueChange = onUpdatePrompt,
                        label = { Text("Descripción (Prompt positivo)") },
                        placeholder = { Text("Ej.: cyberpunk samurai standing in rain, neon reflections, sharp focus") },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(10.dp),
                        colors = kuroFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gen_prompt_input")
                    )
                    OutlinedTextField(
                        value = state.negativePrompt,
                        onValueChange = onUpdateNegative,
                        label = { Text("Qué evitar (Prompt negativo)") },
                        minLines = 1,
                        maxLines = 3,
                        shape = RoundedCornerShape(10.dp),
                        colors = kuroFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Estilo artístico",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = kuro.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(GenModelCatalog.stylePresets, key = { it.id }) { style ->
                            val selected = style.id == state.selectedStyleId
                            KuroHairlineChip(
                                label = style.labelEs,
                                selected = selected,
                                onClick = { onSelectStyle(style.id) }
                            )
                        }
                    }
                }
            }
        }

        // Reference image (img2img) when supported
        if (selectedModel?.supportsImg2Img == true) {
            item {
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Imagen de referencia (Img2Img)",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = if (state.referenceImageUri != null) {
                                        "Imagen cargada · Fuerza ${(state.referenceStrength * 100).roundToInt()}%"
                                    } else {
                                        "Opcional: parte de una foto o boceto del dispositivo"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                            }
                            if (state.referenceImageUri == null) {
                                OutlinedButton(
                                    onClick = onPickReferenceImage,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Elegir", maxLines = 1, softWrap = false)
                                }
                            } else {
                                IconButton(onClick = onClearReferenceImage) {
                                    Icon(Icons.Default.Close, "Quitar imagen de referencia", tint = kuro.danger)
                                }
                            }
                        }

                        if (state.referenceImageUri != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = state.referenceImageUri,
                                    contentDescription = "Referencia",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Intensidad de cambio: ${String.format(Locale.US, "%.2f", state.referenceStrength)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                    Slider(
                                        value = state.referenceStrength,
                                        onValueChange = onUpdateRefStrength,
                                        valueRange = 0.2f..0.92f,
                                        colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Resolution & Advanced parameters
        item {
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Resolución y parámetros",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = kuro.textPrimary
                        )
                        TextButton(
                            onClick = { showAdvanced = !showAdvanced },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Tune, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showAdvanced) "Menos ajustes" else "Avanzado", maxLines = 1, softWrap = false)
                        }
                    }

                    Text(
                        text = if (isLocalOnnx) "Resolución" else "Proporción",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isLocalOnnx) {
                            resOptions.forEach { preset ->
                                val selected = preset.id == state.selectedResolutionId
                                KuroHairlineChip(
                                    label = preset.label,
                                    selected = selected,
                                    onClick = { onSelectResolution(preset.id) }
                                )
                            }
                        } else {
                            activeProvider.resolvedAspectOptions().forEach { aspect ->
                                val selected = aspect == state.selectedAspectOption
                                KuroHairlineChip(
                                    label = aspect.label,
                                    selected = selected,
                                    onClick = { onSelectAspect(aspect) }
                                )
                            }
                        }
                    }

                    if (!isLocalOnnx && !isWebProvider) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cantidad de imágenes", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..activeProvider.maxBatchCount.coerceIn(1, 4)).forEach { n ->
                                    KuroHairlineChip(
                                        label = "$n",
                                        selected = state.batchCount == n,
                                        onClick = { onUpdateBatchCount(n) }
                                    )
                                }
                            }
                        }
                    }

                    if (activeProvider.supportsNsfwToggle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Contenido adulto ficticio (NSFW)", style = MaterialTheme.typography.labelSmall, color = kuro.textPrimary)
                                if (activeProvider.nsfwParameterNote.isNotBlank()) {
                                    Text(activeProvider.nsfwParameterNote, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                }
                            }
                            Switch(checked = state.allowNsfwFictional, onCheckedChange = onToggleNsfw)
                        }
                    }

                    // Steps slider
                    val minSteps = selectedModel?.minSteps ?: 4
                    val maxSteps = selectedModel?.maxSteps ?: 30
                    Column {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Pasos de inferencia", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            Text("${state.steps} pasos", style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textPrimary)
                        }
                        Slider(
                            value = state.steps.toFloat().coerceIn(minSteps.toFloat(), maxSteps.toFloat()),
                            onValueChange = { onUpdateSteps(it.roundToInt()) },
                            valueRange = minSteps.toFloat()..maxSteps.toFloat(),
                            colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val minCfg = selectedModel?.minCfg ?: 1f
                            val maxCfg = selectedModel?.maxCfg ?: 12f
                            Column {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Fidelidad al prompt (CFG)", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                    Text(String.format(Locale.US, "%.1f", state.guidanceScale), style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.textPrimary)
                                }
                                Slider(
                                    value = state.guidanceScale.coerceIn(minCfg, maxCfg),
                                    onValueChange = onUpdateGuidance,
                                    valueRange = minCfg..maxCfg,
                                    colors = SliderDefaults.colors(thumbColor = kuro.accent, activeTrackColor = kuro.accent)
                                )
                            }

                            Text("Planificador (Scheduler)", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GenSchedulerType.entries.forEach { sched ->
                                    KuroHairlineChip(
                                        label = sched.name,
                                        selected = state.scheduler == sched,
                                        onClick = { onUpdateScheduler(sched) }
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = state.seedText,
                                    onValueChange = onUpdateSeed,
                                    label = { Text("Semilla") },
                                    placeholder = { Text("Aleatoria") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(10.dp),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = kuroFieldColors(),
                                    modifier = Modifier.weight(1f)
                                )
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Aleatoria", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                                    Switch(
                                        checked = state.useRandomSeed,
                                        onCheckedChange = onToggleRandomSeed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Error or progress or Generate CTA
        if (!state.generationError.isNullOrBlank()) {
            item {
                Surface(
                    color = kuro.danger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, null, tint = kuro.danger)
                        Text(
                            text = state.generationError,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary
                        )
                    }
                }
            }
        }

        item {
            if (state.isGenerating) {
                val prog = state.generationProgress
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = prog?.stageLabel ?: "Procesando localmente...",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = kuro.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${((prog?.fraction ?: 0f) * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = KuroMonoFont,
                                color = kuro.accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { prog?.fraction ?: 0f },
                            color = kuro.accent,
                            trackColor = kuro.bgElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        val timing = buildString {
                            val elapsed = ((prog?.elapsedMs ?: 0L) / 1000.0)
                            append("Transcurrido: ${String.format(Locale.US, "%.0f s", elapsed)}")
                            prog?.estimatedRemainingMs?.let { rem ->
                                append(" · Restante est.: ~${(rem / 1000.0).roundToInt()} s")
                            }
                        }
                        Text(
                            text = timing,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textSecondary
                        )
                        prog?.thermalNote?.let { note ->
                            Text(note, style = MaterialTheme.typography.labelSmall, color = kuro.warning)
                        }
                        OutlinedButton(
                            onClick = onCancelGeneration,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancelar generación", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                val ctaAction = when {
                    missingRequiredKey || (!isLocalOnnx && false) -> onGoToModels
                    isLocalOnnx && !isModelReady -> onGoToModels
                    else -> onGenerate
                }
                val ctaLabel = when {
                    missingRequiredKey -> "Configurar API Key de ${activeProvider.name}"
                    isWebProvider -> "Abrir ${activeProvider.name} en Kuro"
                    !isLocalOnnx -> "Generar con ${activeProvider.name}"
                    isModelReady -> "Generar imagen en el dispositivo"
                    else -> "Descargar un modelo para generar"
                }
                Button(
                    onClick = ctaAction,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isModelReady && !missingRequiredKey) kuro.accent else kuro.bgElevated,
                        contentColor = if (isModelReady && !missingRequiredKey) Color.White else kuro.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("gen_primary_cta")
                ) {
                    Icon(
                        imageVector = if (isModelReady && !missingRequiredKey) Icons.Default.AutoAwesome else Icons.Default.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text = ctaLabel, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // Latest generated result card
        state.lastGeneratedRecord?.let { rec ->
            item {
                val file = GeneratedImageStore.imageFileFor(context, rec)
                Surface(
                    color = kuro.bgCard,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "Último resultado local",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        AsyncImage(
                            model = file,
                            contentDescription = rec.positivePrompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(kuro.bgBase)
                                .clickable { onOpenFullScreen(rec) }
                        )
                        Text(
                            text = "${rec.modelName} · ${rec.width}×${rec.height} · ${rec.steps} pasos · Seed ${rec.seed} · ${String.format(Locale.US, "%.1f s", rec.durationMs / 1000.0)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { onExportRecord(rec) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Guardar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onShareRecord(rec) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Compartir", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { onReuseRecord(rec) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reusar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelsAndDeviceSection(
    state: GenUiState,
    downloadStates: Map<String, GenDownloadState>,
    onSelectSubTab: (GenModelsSubTab) -> Unit,
    onSelectProvider: (String) -> Unit,
    onToggleProviderEnabled: (String, Boolean) -> Unit,
    onSaveProvider: (ImageProviderProfile, String?, Boolean) -> String?,
    onDeleteProvider: (String) -> Unit,
    onRestoreBuiltIns: () -> Unit,
    onTestProvider: (ImageProviderProfile, String?) -> Unit,
    onFetchProviderModels: (ImageProviderProfile, String?) -> Unit,
    onCheckProviderCredits: (ImageProviderProfile, String?) -> Unit,
    onToggleAutoInterpret: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectSpecialty: (GenSpecialty?) -> Unit,
    onToggleDownloadedOnly: () -> Unit,
    onToggleShowIncompatible: () -> Unit,
    onSelectModel: (GenModelSpec) -> Unit,
    onDownloadModel: (GenModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (GenModelSpec) -> Unit,
    onOpenDetail: (GenModelSpec) -> Unit,
    onCustomInputChange: (String) -> Unit,
    onInspectRemote: () -> Unit,
    onPickLocalFile: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onInstallInspected: () -> Unit,
    onClearInspection: () -> Unit
) {
    val kuro = LocalKuroColors.current
    var deviceExpanded by remember { mutableStateOf(true) }
    var customExpanded by remember { mutableStateOf(false) }

    val filteredModels = remember(
        state.models,
        state.searchQuery,
        state.selectedSpecialty,
        state.onlyDownloadedFilter,
        state.showIncompatibleCatalog,
        downloadStates
    ) {
        val q = state.searchQuery.trim().lowercase()
        state.models.filter { m ->
            val dl = downloadStates[m.id]
            val matchesQuery = q.isBlank() ||
                m.name.lowercase().contains(q) ||
                m.author.lowercase().contains(q) ||
                m.familyLabel.lowercase().contains(q) ||
                m.description.lowercase().contains(q)
            val matchesSpec = state.selectedSpecialty == null ||
                state.selectedSpecialty in m.specialties ||
                m.primarySpecialty == state.selectedSpecialty
            val matchesDl = !state.onlyDownloadedFilter || dl?.status == GenDownloadStatus.READY
            val matchesCompat = state.showIncompatibleCatalog || m.isCompatible
            matchesQuery && matchesSpec && matchesDl && matchesCompat
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Sub-tab switcher: Cloud/URL Providers vs Local ONNX Models
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GenModelsSubTab.entries.forEach { subTab ->
                    val active = state.activeModelsSubTab == subTab
                    Surface(
                        color = if (active) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(if (active) 1.25.dp else 0.75.dp, if (active) kuro.accent else kuro.borderSubtle, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectSubTab(subTab) }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                            Text(
                                text = subTab.labelEs,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) kuro.accent else kuro.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (state.activeModelsSubTab == GenModelsSubTab.PROVIDERS) {
            item {
                ProvidersManagementContent(
                    state = state,
                    onSelectProvider = onSelectProvider,
                    onToggleEnabled = onToggleProviderEnabled,
                    onSaveProvider = onSaveProvider,
                    onDeleteProvider = onDeleteProvider,
                    onRestoreBuiltIns = onRestoreBuiltIns,
                    onTestConnection = onTestProvider,
                    onFetchModels = onFetchProviderModels,
                    onCheckCredits = onCheckProviderCredits,
                    onToggleAutoInterpret = onToggleAutoInterpret
                )
            }
        } else {
            // 1. Device profiler summary card
            state.device?.let { dev ->
                item {
                    DeviceCapabilitiesCard(
                        device = dev,
                        managedStorageBytes = state.managedStorageBytes,
                        benchmarks = state.benchmarks,
                        expanded = deviceExpanded,
                        onToggleExpand = { deviceExpanded = !deviceExpanded }
                    )
                }
            }

            // 2. Custom Model Importer (Hugging Face, Civitai, Direct URL, Local files)
            item {
                CustomModelImportCard(
                    expanded = customExpanded,
                    onToggleExpand = { customExpanded = !customExpanded },
                    inputText = state.customSourceInput,
                    isInspecting = state.isInspectingCustom,
                    inspection = state.customInspection,
                    error = state.customError,
                    onInputChange = onCustomInputChange,
                    onInspectRemote = onInspectRemote,
                    onPickLocalFile = onPickLocalFile,
                    onPickLocalFolder = onPickLocalFolder,
                    onInstallInspected = onInstallInspected,
                    onClearInspection = onClearInspection
                )
            }

            // 3. Search + Specialty filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        placeholder = { Text("Buscar por nombre, familia (Tiny-SD, SD 1.5, DreamShaper)...") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = kuroFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        KuroHairlineChip(
                            label = "Solo descargados",
                            selected = state.onlyDownloadedFilter,
                            onClick = onToggleDownloadedOnly
                        )
                        KuroHairlineChip(
                            label = "Mostrar incompatibles",
                            selected = state.showIncompatibleCatalog,
                            onClick = onToggleShowIncompatible
                        )
                        KuroHairlineChip(
                            label = "Todas las especialidades",
                            selected = state.selectedSpecialty == null,
                            onClick = { onSelectSpecialty(null) }
                        )
                        GenSpecialty.entries.forEach { spec ->
                            KuroHairlineChip(
                                label = spec.labelEs,
                                selected = state.selectedSpecialty == spec,
                                onClick = { onSelectSpecialty(if (state.selectedSpecialty == spec) null else spec) }
                            )
                        }
                    }
                }
            }

            // 4. Model cards
            items(filteredModels, key = { it.id }) { model ->
                val rating = state.ratingsByModelId[model.id]
                val dlState = downloadStates[model.id]
                ModelCatalogCard(
                    model = model,
                    rating = rating,
                    dlState = dlState,
                    isSelected = state.selectedModelId == model.id,
                    onSelect = { onSelectModel(model) },
                    onDownload = { onDownloadModel(model) },
                    onCancelDownload = { onCancelDownload(model.id) },
                    onDelete = { onDeleteModel(model) },
                    onOpenDetail = { onOpenDetail(model) }
                )
            }
        }
    }
}

@Composable
private fun DeviceCapabilitiesCard(
    device: GenDeviceCapabilities,
    managedStorageBytes: Long,
    benchmarks: List<com.example.data.gen.GenMeasuredBenchmark>,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
            ) {
                Icon(Icons.Default.Memory, null, tint = kuro.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${device.manufacturer} ${device.modelName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "RAM ${device.availableRamMb}/${device.totalRamMb} MB · Disco libre ${formatSizeGb(device.freeDiskBytes)} · ${device.primaryAbi}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = KuroMonoFont,
                        color = kuro.textSecondary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = kuro.textSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Spacer(Modifier.height(4.dp))
                    DeviceSpecRow("Procesador / SoC", "${device.socOrHardware} (${device.cpuCores} núcleos)")
                    DeviceSpecRow("GPU / OpenGL ES", device.gpuRenderer)
                    DeviceSpecRow("Arquitecturas ABI", device.supportedAbis.joinToString(", "))
                    DeviceSpecRow(
                        "Estado térmico",
                        buildString {
                            append(device.thermalStatusLabel)
                            device.batteryTempCelsius?.let { append(" (${String.format(Locale.US, "%.1f", it)} °C)") }
                        }
                    )
                    DeviceSpecRow("Espacio modelos IA", formatSizeGb(managedStorageBytes))
                    Spacer(Modifier.height(4.dp))
                    Text("Motores activos en este APK:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.success)
                    device.activeEngines.forEach { e ->
                        Text("• $e", style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                    }
                    Text("No disponibles:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.warning)
                    device.unavailableEngines.forEach { e ->
                        Text("• $e", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                    }

                    if (benchmarks.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Mediciones reales registradas en este teléfono:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.accent
                        )
                        benchmarks.take(3).forEach { b ->
                            Text(
                                text = "• ${b.modelName} (${b.width}×${b.height}, ${b.steps} pasos): ${String.format(Locale.US, "%.1f s", b.durationMs / 1000.0)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = KuroMonoFont,
                                color = kuro.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceSpecRow(label: String, value: String) {
    val kuro = LocalKuroColors.current
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = kuro.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CustomModelImportCard(
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    inputText: String,
    isInspecting: Boolean,
    inspection: GenCustomInspectionResult?,
    error: String?,
    onInputChange: (String) -> Unit,
    onInspectRemote: () -> Unit,
    onPickLocalFile: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onInstallInspected: () -> Unit,
    onClearInspection: () -> Unit
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
            ) {
                Icon(Icons.Default.Link, null, tint = kuro.accentSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Importar modelo personalizado",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "Hugging Face, Civitai, URL directa o archivos / carpetas del teléfono",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.textSecondary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = kuro.textSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        label = { Text("URL o repo (ej. RanaLLC/DreamShaper8 o Civitai)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = kuroFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onInspectRemote,
                            enabled = !isInspecting,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isInspecting) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            } else {
                                Text("Analizar enlace", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = onPickLocalFile,
                            enabled = !isInspecting,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Archivo", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onPickLocalFolder,
                            enabled = !isInspecting,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Carpeta", maxLines = 1, softWrap = false)
                        }
                    }

                    if (!error.isNullOrBlank()) {
                        Text(error, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                    }

                    inspection?.let { res ->
                        Surface(
                            color = kuro.bgElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    0.75.dp,
                                    if (res.isCompatible) kuro.success.copy(alpha = 0.5f) else kuro.warning.copy(alpha = 0.5f),
                                    RoundedCornerShape(10.dp)
                                )
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Text(
                                    text = "${res.detectedName} · ${res.sourceKind.labelEs}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = "Arquitectura: ${res.architecture.label} | Formato: ${res.formatLabel} | Precisión: ${res.precision.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = KuroMonoFont,
                                    color = kuro.textSecondary
                                )
                                Text(
                                    text = "Autor: ${res.author} | Licencia: ${res.licenseName} | Tamaño: ${formatSizeGb(res.totalSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary
                                )
                                Text(
                                    text = "Motor requerido: ${res.requiredEngine} | RAM est.: ${res.estimatedRamMb} MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = KuroMonoFont,
                                    color = kuro.textSecondary
                                )
                                Text(
                                    text = res.compatibilitySummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (res.isCompatible) kuro.success else kuro.warning
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val importableSpec = res.importableModelSpec
                                    if (res.isCompatible && importableSpec != null) {
                                        val isLocalNoDownload =
                                            res.sourceKind == GenCustomSourceKind.LOCAL_FILE_OR_DIR &&
                                                importableSpec.files.isEmpty()
                                        Button(
                                            onClick = onInstallInspected,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.success)
                                        ) {
                                            Text(
                                                text = if (isLocalNoDownload) "Añadir modelo" else "Añadir y descargar",
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = onClearInspection,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Cerrar", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelCatalogCard(
    model: GenModelSpec,
    rating: GenModelDeviceRating?,
    dlState: GenDownloadState?,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDelete: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val status = dlState?.status ?: GenDownloadStatus.NOT_DOWNLOADED
    val badgeColor = if (!model.isCompatible) {
        kuro.danger
    } else if (rating != null) {
        tierColor(rating.tier, kuro)
    } else {
        kuro.accent
    }
    val badgeText = if (!model.isCompatible) {
        "Incompatible"
    } else {
        rating?.tier?.labelEs ?: "Compatible"
    }

    Surface(
        color = kuro.bgCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (isSelected) 1.25.dp else 0.75.dp,
                when {
                    isSelected -> kuro.accent
                    status == GenDownloadStatus.READY -> kuro.success.copy(alpha = 0.45f)
                    else -> kuro.borderSubtle
                },
                RoundedCornerShape(14.dp)
            )
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = model.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary
                    )
                    Text(
                        text = "${model.primarySpecialty.labelEs} · ${model.familyLabel} · ${model.precision.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accentSecondary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = KuroMonoFont,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Text(
                text = if (!model.isCompatible) model.incompatibilityReason else model.description,
                style = MaterialTheme.typography.bodySmall,
                color = if (model.isCompatible) kuro.textSecondary else kuro.warning,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (model.isCompatible && rating != null) {
                val sizeLabel = if (model.isCustom && model.files.isEmpty()) "Archivo" else "Descarga"
                Text(
                    text = "$sizeLabel: ${formatSizeGb(model.totalSizeBytes)} · RAM est.: ~${rating.estimate.estimatedPeakRamMb} MB · Est.: ${rating.estimate.estimatedGenerationSecondsMin}-${rating.estimate.estimatedGenerationSecondsMax}s (${rating.estimate.recommendedResolutionLabel})",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = KuroMonoFont,
                    color = kuro.textMuted
                )
            }

            if (status == GenDownloadStatus.DOWNLOADING || status == GenDownloadStatus.VERIFYING) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { dlState?.progressFraction ?: 0f },
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "${dlState?.currentFileIndex ?: 0}/${dlState?.totalFiles ?: 0} · ${dlState?.currentFileName.orEmpty()} (${formatSizeGb(dlState?.downloadedBytes ?: 0L)} / ${formatSizeGb(dlState?.totalBytes ?: 0L)})",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = KuroMonoFont,
                        color = kuro.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (status == GenDownloadStatus.ERROR && !dlState?.errorMessage.isNullOrBlank()) {
                Text(
                    text = dlState?.errorMessage.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.danger
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                when {
                    !model.isCompatible -> {
                        OutlinedButton(
                            onClick = onOpenDetail,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Info, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Por qué no es compatible", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    status == GenDownloadStatus.DOWNLOADING || status == GenDownloadStatus.VERIFYING -> {
                        OutlinedButton(
                            onClick = onCancelDownload,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = kuro.danger),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancelar descarga", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    status == GenDownloadStatus.READY -> {
                        Button(
                            onClick = onSelect,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) kuro.success else kuro.accent
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isSelected) "Activo (ir a Crear)" else "Usar modelo",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onOpenDetail) {
                            Icon(Icons.Default.Info, "Detalles técnicos", tint = kuro.textSecondary)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.DeleteOutline, "Eliminar para liberar espacio", tint = kuro.danger)
                        }
                    }

                    else -> {
                        Button(
                            onClick = onDownload,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (model.isCustom && model.files.isEmpty()) Icons.Default.UploadFile else Icons.Default.CloudDownload,
                                null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            val btnAction = if (model.isCustom && model.files.isEmpty()) "Importar" else "Descargar"
                            Text("$btnAction (${formatSizeGb(model.totalSizeBytes)})", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = onOpenDetail) {
                            Icon(Icons.Default.Info, "Detalles técnicos", tint = kuro.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryGallerySection(
    history: List<GeneratedImageRecord>,
    onOpenFullScreen: (GeneratedImageRecord) -> Unit,
    onReuse: (GeneratedImageRecord) -> Unit,
    onUseAsRef: (GeneratedImageRecord) -> Unit,
    onExport: (GeneratedImageRecord) -> Unit,
    onShare: (GeneratedImageRecord) -> Unit,
    onDelete: (GeneratedImageRecord) -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current

    if (history.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.History, null, tint = kuro.textMuted, modifier = Modifier.size(44.dp))
                Text("Sin imágenes generadas todavía", style = MaterialTheme.typography.titleSmall, color = kuro.textPrimary)
                Text(
                    "Las imágenes creadas sin conexión aparecerán aquí con su prompt, semilla, modelo y parámetros.",
                    style = MaterialTheme.typography.bodySmall,
                    color = kuro.textSecondary
                )
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 165.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + LocalFloatingGlassDockBottomPadding.current),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(history, key = { it.id }) { rec ->
            val imgFile = GeneratedImageStore.imageFileFor(context, rec)
            Surface(
                color = kuro.bgCard,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenFullScreen(rec) }
            ) {
                Column {
                    AsyncImage(
                        model = imgFile,
                        contentDescription = rec.positivePrompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .background(kuro.bgBase)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Text(
                            text = rec.positivePrompt,
                            style = MaterialTheme.typography.labelMedium,
                            color = kuro.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${rec.providerName} · ${rec.modelName} · ${rec.width}×${rec.height}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            IconButton(onClick = { onReuse(rec) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Refresh, "Regenerar", tint = kuro.accent, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onExport(rec) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.SaveAlt, "Guardar en dispositivo", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onShare(rec) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Share, "Compartir", tint = kuro.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDelete(rec) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.DeleteOutline, "Eliminar", tint = kuro.danger, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelQuickPickerDialog(
    models: List<GenModelSpec>,
    selectedModelId: String,
    downloadStates: Map<String, GenDownloadState>,
    ratings: Map<String, GenModelDeviceRating>,
    onSelect: (GenModelSpec) -> Unit,
    onGoToDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = kuro.bgElevated,
        title = { Text("Elegir modelo local", color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                models.forEach { m ->
                    val ready = downloadStates[m.id]?.status == GenDownloadStatus.READY
                    val rating = ratings[m.id]
                    val active = m.id == selectedModelId
                    Surface(
                        color = if (active) kuro.accentSubtle else kuro.bgCard,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                if (active) 1.25.dp else 0.75.dp,
                                if (active) kuro.accent else kuro.borderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(m) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(m.name, fontWeight = FontWeight.Bold, color = kuro.textPrimary, modifier = Modifier.weight(1f))
                                Text(
                                    text = if (ready) "Offline listo" else formatSizeGb(m.totalSizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = KuroMonoFont,
                                    color = if (ready) kuro.success else kuro.textMuted
                                )
                            }
                            Text(
                                text = "${m.primarySpecialty.labelEs} · ${rating?.tier?.labelEs ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onGoToDownload, shape = RoundedCornerShape(10.dp)) {
                Text("Ir al catálogo", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                Text("Cerrar", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun ModelTechnicalDetailDialog(
    model: GenModelSpec,
    rating: GenModelDeviceRating?,
    dlState: GenDownloadState?,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val ready = dlState?.status == GenDownloadStatus.READY
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = kuro.bgElevated,
        title = { Text(model.name, color = kuro.textPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(model.description, style = MaterialTheme.typography.bodySmall, color = kuro.textPrimary)
                if (!model.isCompatible) {
                    Surface(
                        color = kuro.danger.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.border(0.75.dp, kuro.danger.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = model.incompatibilityReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.danger,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                DeviceSpecRow("Autor", model.author)
                DeviceSpecRow("Familia", model.familyLabel)
                DeviceSpecRow("Motor", model.engineType.labelEs)
                DeviceSpecRow("Licencia", model.licenseName)
                DeviceSpecRow("Actualización", model.updatedAt)
                DeviceSpecRow("Img2Img", if (model.supportsImg2Img) "Sí (vae_encoder incluido)" else "No")
                DeviceSpecRow("Tamaño paquete", formatSizeGb(model.totalSizeBytes))
                if (rating != null && model.isCompatible) {
                    DeviceSpecRow("Clasificación", rating.tier.labelEs)
                    DeviceSpecRow("RAM pico est.", "~${rating.estimate.estimatedPeakRamMb} MB")
                    DeviceSpecRow("Espacio temporal extra", "+${formatSizeGb(rating.estimate.tempWorkspaceExtraBytes)}")
                    DeviceSpecRow("Tiempo est. orientativo", "${rating.estimate.estimatedGenerationSecondsMin}-${rating.estimate.estimatedGenerationSecondsMax} s")
                }
                Text("Seguridad / Filtro:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                Text(model.safetyNote, style = MaterialTheme.typography.labelSmall, color = kuro.textSecondary)
                Text("Origen:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = kuro.textSecondary)
                Text(model.sourceUrl, style = MaterialTheme.typography.labelSmall, fontFamily = KuroMonoFont, color = kuro.accentSecondary)
            }
        },
        confirmButton = {
            when {
                !model.isCompatible -> TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                    Text("Entendido", maxLines = 1, softWrap = false)
                }
                ready -> Button(onClick = onSelect, shape = RoundedCornerShape(10.dp)) {
                    Text("Usar modelo", maxLines = 1, softWrap = false)
                }
                else -> Button(onClick = onDownload, shape = RoundedCornerShape(10.dp)) {
                    Text("Descargar", maxLines = 1, softWrap = false)
                }
            }
        },
        dismissButton = {
            Row {
                if (ready) {
                    TextButton(onClick = onDelete, shape = RoundedCornerShape(10.dp)) {
                        Text("Eliminar", color = kuro.danger, maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp)) {
                    Text("Cerrar", maxLines = 1, softWrap = false)
                }
            }
        }
    )
}

@Composable
private fun GeneratedImageFullScreenDialog(
    record: GeneratedImageRecord,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onRegenerate: () -> Unit,
    onUseAsReference: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val file = GeneratedImageStore.imageFileFor(context, record)
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val dateLabel = remember(record.createdAtMs) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(record.createdAtMs))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(color = kuro.bgBase, modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(record.modelName, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                        Text(
                            "$dateLabel · ${record.width}×${record.height} · Seed ${record.seed}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = KuroMonoFont,
                            color = kuro.textSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        }
                ) {
                    AsyncImage(
                        model = file,
                        contentDescription = record.positivePrompt,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                Surface(color = kuro.bgSurface, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "Prompt: ${record.positivePrompt}",
                            style = MaterialTheme.typography.bodySmall,
                            color = kuro.textPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (record.negativePrompt.isNotBlank()) {
                            Text(
                                text = "Negativo: ${record.negativePrompt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = onExport,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Guardar", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onShare,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Compartir", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onUseAsReference,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Img2Img", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = onRegenerate,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reusar", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun kuroFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalKuroColors.current.accent,
    unfocusedBorderColor = LocalKuroColors.current.border,
    focusedTextColor = LocalKuroColors.current.textPrimary,
    unfocusedTextColor = LocalKuroColors.current.textPrimary,
    focusedLabelColor = LocalKuroColors.current.accent,
    unfocusedLabelColor = LocalKuroColors.current.textSecondary
)

private fun tierColor(tier: GenCompatibilityTier, kuro: com.example.ui.theme.KuroColors): Color = when (tier) {
    GenCompatibilityTier.EXCELENTE -> kuro.success
    GenCompatibilityTier.BUENO -> kuro.infoAccent
    GenCompatibilityTier.LIMITADO -> kuro.warning
    GenCompatibilityTier.NO_RECOMENDADO -> kuro.danger
}

private fun formatSizeGb(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.2f GB", gb)
    } else {
        val mb = bytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%.0f MB", mb)
    }
}
