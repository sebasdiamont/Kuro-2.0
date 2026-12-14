package com.example.ui.modals

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.AiModelCatalog
import com.example.data.ai.AiOutputScale
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelInstallStatus
import com.example.data.ai.LocalAiModelSpec
import com.example.data.ai.LocalAiModelState
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.web.EnhancedMangaResult
import com.example.data.web.EnhancementPreset
import com.example.data.web.EnhancementPreviewResult
import com.example.data.web.FileQualityScanReport
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale
import kotlin.math.roundToInt

data class LibraryEnhancerUiState(
    val isOpen: Boolean = false,
    val selectedMangaId: String? = null,
    val deviceSourceManga: MangaItem? = null,
    val isDeviceSource: Boolean = false,
    val selectedModelId: String = AiModelCatalog.DEFAULT_MODEL.id,
    val modelStates: List<LocalAiModelState> = emptyList(),
    val downloadingModelId: String? = null,
    val isScanning: Boolean = false,
    val scanReport: FileQualityScanReport? = null,
    val scanError: String? = null,
    val isPreviewLoading: Boolean = false,
    val previewProgressText: String = "",
    val previewResult: EnhancementPreviewResult? = null,
    val previewError: String? = null,
    val isProcessing: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val progressText: String = "",
    val processError: String? = null,
    val completedResult: EnhancedMangaResult? = null,
    val isExportingToDevice: Boolean = false,
    val exportedToDeviceLocation: String? = null
)

private enum class PreviewCompareMode(val label: String) {
    SPLIT("Dividido"),
    BEFORE("Antes"),
    AFTER("Después IA")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryEnhancerModal(
    state: LibraryEnhancerUiState,
    visualLibraryItems: List<MangaItem>,
    onSelectManga: (String) -> Unit,
    onPickDeviceImages: (List<Uri>) -> Unit = {},
    onSelectAiModel: (String) -> Unit = {},
    onDownloadAiModel: (LocalAiModelSpec) -> Unit = {},
    onCancelAiModelDownload: () -> Unit = {},
    onDeleteAiModel: (LocalAiModelSpec) -> Unit = {},
    onRequestPreview: (
        manga: MangaItem,
        pageNumber: Int,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode
    ) -> Unit,
    onStartEnhance: (
        manga: MangaItem,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        onlyLowQualityPages: Boolean,
        replaceExisting: Boolean
    ) -> Unit,
    onCancelEnhance: () -> Unit,
    onOpenEnhancedManga: (MangaItem) -> Unit,
    onExportEnhancedToDevice: (MangaItem) -> Unit = {},
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val devicePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPickDeviceImages(uris)
        }
    }

    val selectedManga = remember(visualLibraryItems, state.deviceSourceManga, state.selectedMangaId) {
        val dev = state.deviceSourceManga
        if (dev != null && dev.id == state.selectedMangaId) {
            dev
        } else {
            visualLibraryItems.firstOrNull { it.id == state.selectedMangaId }
                ?: dev
                ?: visualLibraryItems.firstOrNull()
        }
    }

    val effectiveModelStates = remember(state.modelStates) {
        state.modelStates.ifEmpty {
            AiModelCatalog.MODELS.map {
                LocalAiModelState(spec = it, status = LocalAiModelInstallStatus.NOT_DOWNLOADED)
            }
        }
    }
    val selectedModelState = remember(effectiveModelStates, state.selectedModelId) {
        effectiveModelStates.firstOrNull { it.spec.id == state.selectedModelId } ?: effectiveModelStates.first()
    }
    val selectedModelSpec = selectedModelState.spec
    val isSelectedModelReady = selectedModelState.status == LocalAiModelInstallStatus.READY

    var outputScale by remember(selectedManga?.id) { mutableStateOf(AiOutputScale.X2_FROM_4X) }
    var tileMode by remember(selectedManga?.id) { mutableStateOf(AiTileQualityMode.BALANCED) }
    var onlyLowQuality by remember(selectedManga?.id) { mutableStateOf(!state.isDeviceSource) }
    var replaceExisting by remember(selectedManga?.id) { mutableStateOf(false) }
    var previewPage by remember(selectedManga?.id) { mutableIntStateOf(1) }
    var compareMode by remember { mutableStateOf(PreviewCompareMode.SPLIT) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var showFilePickerDialog by remember { mutableStateOf(false) }
    var initializedFromScanId by remember { mutableStateOf<String?>(null) }

    // Apply smart defaults when scan completes for the current manga
    LaunchedEffect(state.scanReport) {
        val report = state.scanReport ?: return@LaunchedEffect
        val key = "${report.mangaId}:${report.totalPages}:${report.lowQualityPages}"
        if (initializedFromScanId != key) {
            initializedFromScanId = key
            previewPage = report.sampleLowResPage.coerceIn(1, report.totalPages.coerceAtLeast(1))
            onlyLowQuality = !state.isDeviceSource && (report.lowQualityPages in 1 until report.totalPages)
            outputScale = if (report.minWidth in 1..480) {
                AiOutputScale.X4_NATIVE
            } else {
                AiOutputScale.X2_FROM_4X
            }
            val readyModel = effectiveModelStates.firstOrNull { it.status == LocalAiModelInstallStatus.READY }
            if (readyModel == null) {
                val recommendedId = when (report.recommendedPreset) {
                    EnhancementPreset.PHOTO_DETAIL,
                    EnhancementPreset.WEBTOON_COLOR -> "upscayl_lite_4x"
                    EnhancementPreset.MANGA_LINEART -> "realesr_animevideo_v3_x4"
                }
                if (state.selectedModelId != recommendedId) {
                    onSelectAiModel(recommendedId)
                }
            }
        }
    }

    // Re-render live preview with genuine local ONNX neural network whenever target/model/scale/tile changes
    LaunchedEffect(
        selectedManga?.id,
        state.scanReport?.mangaId,
        previewPage,
        selectedModelSpec.id,
        isSelectedModelReady,
        outputScale,
        tileMode
    ) {
        val target = selectedManga ?: return@LaunchedEffect
        if (state.scanReport?.mangaId == target.id && !state.isProcessing && isSelectedModelReady) {
            onRequestPreview(target, previewPage, selectedModelSpec, outputScale, tileMode)
        }
    }

    Dialog(
        onDismissRequest = {
            if (!state.isProcessing) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(10.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                .testTag("library_enhancer_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (state.isProcessing) onCancelEnhance() else onDismiss()
                        },
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("enhancer_close_btn")
                    ) {
                        Icon(Icons.Default.Close, "Cerrar Mejorar con IA", tint = kuro.textPrimary)
                    }
                    Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mejorar con IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Superresolución neural local (ONNX Runtime · En dispositivo)",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                if (selectedManga == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.HighQuality, null, tint = kuro.textMuted, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Mejora imágenes de tu galería o biblioteca con IA local",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = kuro.textPrimary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Selecciona fotos del dispositivo o un archivo CBZ/ZIP/PDF/Imagen para reconstruir detalles con modelos neuronales locales sin enviar archivos a servidores externos.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    devicePhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("enhancer_empty_pick_device_btn")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Elegir imágenes del dispositivo", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    return@Column
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    // Selected File Card + Switch File / Pick Device Images
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                MangaCoverImage(
                                    coverPath = selectedManga.coverPath,
                                    title = selectedManga.title,
                                    modifier = Modifier
                                        .width(52.dp)
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedManga.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    val sizeMb = if (selectedManga.fileSize > 0L) {
                                        String.format(Locale.US, "%.1f MB", selectedManga.fileSize / (1024f * 1024f))
                                    } else "Local"
                                    val originTag = if (state.isDeviceSource) "Galería · " else ""
                                    Text(
                                        text = "$originTag${selectedManga.format.displayLabel} · ${selectedManga.pageCount} pág. · $sizeMb",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                            }
                            if (!state.isProcessing) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            devicePhotoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("enhancer_pick_device_btn")
                                    ) {
                                        Icon(Icons.Default.PhotoLibrary, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Imágenes del dispositivo", color = kuro.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (visualLibraryItems.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { showFilePickerDialog = true },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("enhancer_change_file_btn")
                                        ) {
                                            Icon(Icons.Default.SwapHoriz, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Biblioteca", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quality Diagnostic Card
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            when {
                                state.isScanning -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Analizando resolución real de la imagen o archivo…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                                state.scanError != null -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(18.dp))
                                        Text(state.scanError, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                                    }
                                }
                                state.scanReport != null -> {
                                    val rep = state.scanReport
                                    val hasLow = rep.lowQualityPages > 0
                                    val badgeColor = if (hasLow) kuro.warning else kuro.success
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (hasLow) Icons.Default.HighQuality else Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = badgeColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (hasLow) {
                                                "${rep.lowQualityPages} de ${rep.totalPages} página(s) con baja resolución"
                                            } else {
                                                "${rep.totalPages} página(s) analizada(s) · Listas para superresolución"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor
                                        )
                                    }
                                    Text(
                                        text = "Media: ${rep.avgWidth}×${rep.avgHeight} px · Mínima: ${rep.minWidth}×${rep.minHeight} px",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Local Neural Model Selector & Downloader Card
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Memory, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Modelos neuronales locales (ONNX)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                    Text(
                                        text = "Descarga bajo demanda para mantener ligera la app. Todo se ejecuta 100% en tu teléfono.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }

                            effectiveModelStates.forEach { mState ->
                                val spec = mState.spec
                                val isSelected = spec.id == selectedModelSpec.id
                                val isReady = mState.status == LocalAiModelInstallStatus.READY
                                val isDownloading = mState.status == LocalAiModelInstallStatus.DOWNLOADING
                                val borderColor = when {
                                    isSelected -> kuro.accent
                                    isReady -> kuro.success.copy(alpha = 0.45f)
                                    else -> kuro.border
                                }
                                Surface(
                                    color = if (isSelected) kuro.accentSubtle.copy(alpha = 0.28f) else kuro.bgElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = !state.isProcessing) { onSelectAiModel(spec.id) }
                                        .testTag("enhancer_model_card_${spec.id}")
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
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = spec.displayName,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) kuro.accent else kuro.textPrimary
                                                )
                                                Text(
                                                    text = "${spec.shortBadge} · ${spec.approximateSizeMb} · ${spec.recommendedFor}",
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.textMuted
                                                )
                                            }
                                            if (isReady) {
                                                Icon(
                                                    Icons.Default.Verified,
                                                    contentDescription = "Modelo listo localmente",
                                                    tint = kuro.success,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = spec.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )

                                        if (mState.errorMessage != null) {
                                            Text(
                                                text = mState.errorMessage,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.danger
                                            )
                                        }

                                        if (isDownloading) {
                                            val dlPct = if (mState.totalBytes > 0L) {
                                                (mState.downloadedBytes.toFloat() / mState.totalBytes.toFloat()).coerceIn(0f, 1f)
                                            } else 0f
                                            val doneMb = mState.downloadedBytes / (1024f * 1024f)
                                            val totMb = mState.totalBytes.coerceAtLeast(1L) / (1024f * 1024f)
                                            LinearProgressIndicator(
                                                progress = { dlPct },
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
                                                    text = String.format(Locale.US, "Descargando %.1f / %.1f MB…", doneMb, totMb),
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.accent
                                                )
                                                TextButton(
                                                    onClick = onCancelAiModelDownload,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("enhancer_cancel_model_dl_${spec.id}")
                                                ) {
                                                    Text("Cancelar", color = kuro.danger)
                                                }
                                            }
                                        } else if (isReady) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                val statusLine = buildString {
                                                    append("Verificado en dispositivo")
                                                    if (mState.activeProvider.isNotBlank()) {
                                                        append(" · ")
                                                        append(mState.activeProvider)
                                                    }
                                                }
                                                Text(
                                                    text = statusLine,
                                                    fontFamily = KuroMonoFont,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = kuro.success,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (!state.isProcessing) {
                                                    TextButton(
                                                        onClick = { onDeleteAiModel(spec) },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("enhancer_delete_model_${spec.id}")
                                                    ) {
                                                        Icon(Icons.Default.Delete, null, tint = kuro.danger, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Eliminar", color = kuro.danger)
                                                    }
                                                }
                                            }
                                        } else if (!state.isProcessing) {
                                            OutlinedButton(
                                                enabled = state.downloadingModelId == null,
                                                onClick = {
                                                    onSelectAiModel(spec.id)
                                                    onDownloadAiModel(spec)
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("enhancer_download_model_${spec.id}")
                                            ) {
                                                Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Descargar modelo (${spec.approximateSizeMb})",
                                                    color = kuro.accent,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Before / After Live AI Preview Card
                    val totalPages = (state.scanReport?.totalPages ?: selectedManga.pageCount).coerceAtLeast(1)
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Compare, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Comparativa real IA (Antes / Después)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        enabled = previewPage > 1 && !state.isProcessing,
                                        onClick = { previewPage = (previewPage - 1).coerceAtLeast(1) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Página anterior",
                                            tint = if (previewPage > 1) kuro.textPrimary else kuro.textMuted
                                        )
                                    }
                                    Text(
                                        text = "$previewPage/$totalPages",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.textPrimary
                                    )
                                    IconButton(
                                        enabled = previewPage < totalPages && !state.isProcessing,
                                        onClick = { previewPage = (previewPage + 1).coerceAtMost(totalPages) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Página siguiente",
                                            tint = if (previewPage < totalPages) kuro.textPrimary else kuro.textMuted
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PreviewCompareMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = compareMode == mode,
                                        onClick = { compareMode = mode },
                                        label = { Text(mode.label, maxLines = 1, softWrap = false) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = kuro.accentSubtle,
                                            selectedLabelColor = kuro.accent
                                        ),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }

                            val preview = state.previewResult
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(270.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgBase)
                                    .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                            ) {
                                when {
                                    !isSelectedModelReady -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.padding(18.dp)
                                        ) {
                                            Icon(Icons.Default.Memory, null, tint = kuro.accent, modifier = Modifier.size(32.dp))
                                            Text(
                                                text = "Descarga \"${selectedModelSpec.displayName}\" (${selectedModelSpec.approximateSizeMb}) para generar la vista previa con IA local real.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                            if (selectedModelState.status != LocalAiModelInstallStatus.DOWNLOADING) {
                                                Button(
                                                    enabled = state.downloadingModelId == null,
                                                    onClick = { onDownloadAiModel(selectedModelSpec) },
                                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Descargar modelo ahora")
                                                }
                                            }
                                        }
                                    }
                                    preview != null -> {
                                        BeforeAfterCompareCanvas(
                                            preview = preview,
                                            mode = compareMode,
                                            splitFraction = splitFraction,
                                            onSplitChange = { splitFraction = it.coerceIn(0.05f, 0.95f) },
                                            accentColor = kuro.accent
                                        )
                                        if (state.isPreviewLoading) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp)
                                                    .clip(RoundedCornerShape(99.dp))
                                                    .background(Color.Black.copy(alpha = 0.78f))
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                                    if (state.previewProgressText.isNotBlank()) {
                                                        Text(
                                                            text = state.previewProgressText,
                                                            fontFamily = KuroMonoFont,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    state.isPreviewLoading || state.isScanning -> {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = state.previewProgressText.ifBlank { "Ejecutando red neuronal por bloques…" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                    }
                                    state.previewError != null -> {
                                        Text(state.previewError, style = MaterialTheme.typography.bodySmall, color = kuro.danger, modifier = Modifier.padding(12.dp))
                                    }
                                }
                            }

                            if (compareMode == PreviewCompareMode.SPLIT && preview != null && isSelectedModelReady) {
                                Slider(
                                    value = splitFraction,
                                    onValueChange = { splitFraction = it },
                                    valueRange = 0.05f..0.95f,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            if (preview != null && isSelectedModelReady) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${preview.beforeWidth}×${preview.beforeHeight} px → ${preview.afterWidth}×${preview.afterHeight} px",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${preview.tilesProcessed} bloques · ${preview.durationMs} ms",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textMuted
                                        )
                                    }
                                    Text(
                                        text = "${preview.modelDisplayName} · ${preview.activeProvider}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Scale Factor
                    Text("Ampliación de resolución", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiOutputScale.entries.forEach { sc ->
                            FilterChip(
                                selected = outputScale == sc,
                                enabled = !state.isProcessing,
                                onClick = { outputScale = sc },
                                label = { Text(sc.labelEs, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("enhancer_scale_${sc.factor}x")
                            )
                        }
                    }
                    Text(outputScale.detailEs, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)

                    // Tiling Block Size Mode
                    val activeAiProfile = remember(tileMode, state.isOpen) {
                        AiRamBudgetManager.resolveProfile(context, tileMode)
                    }
                    Text("Procesamiento por bloques (gestión de RAM)", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    Text(
                        text = "RAM asignada: ${if (activeAiProfile.configuredRamMb <= 0) "Auto (${activeAiProfile.effectiveBudgetMb} MB)" else "${activeAiProfile.effectiveBudgetMb} MB"} · Bloques reales: ${activeAiProfile.tileSize} px · ${activeAiProfile.parallelSessionWorkers}× sesión",
                        fontFamily = KuroMonoFont,
                        style = MaterialTheme.typography.labelSmall,
                        color = kuro.accent
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiTileQualityMode.entries.forEach { tm ->
                            FilterChip(
                                selected = tileMode == tm,
                                enabled = !state.isProcessing,
                                onClick = { tileMode = tm },
                                label = { Text(tm.labelEs, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("enhancer_tile_${tm.tileSize}")
                            )
                        }
                    }
                    Text(tileMode.detailEs, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)

                    // Scope & Preservation Options
                    Surface(
                        color = kuro.bgCard,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.border, RoundedCornerShape(14.dp))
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
                                    Text("Solo páginas de baja resolución", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        text = if (onlyLowQuality) {
                                            "Conserva intactas las páginas que ya tienen buena resolución."
                                        } else {
                                            "Ejecuta superresolución IA sobre todas las páginas del archivo."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Switch(
                                    checked = onlyLowQuality,
                                    enabled = !state.isProcessing,
                                    onCheckedChange = { onlyLowQuality = it },
                                    modifier = Modifier.testTag("enhancer_only_low_switch")
                                )
                            }

                            if (selectedManga.storageType == StorageType.INTERNAL && !state.isDeviceSource) {
                                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Reemplazar archivo original", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                        Text(
                                            text = if (replaceExisting) {
                                                "Sobrescribe esta entrada en tu biblioteca."
                                            } else {
                                                "Conserva el original intacto y crea «${selectedManga.title} (${outputScale.labelEs})»."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    Switch(
                                        checked = replaceExisting,
                                        enabled = !state.isProcessing,
                                        onCheckedChange = { replaceExisting = it },
                                        modifier = Modifier.testTag("enhancer_replace_switch")
                                    )
                                }
                            } else {
                                Text(
                                    text = if (state.isDeviceSource) {
                                        "Tu foto original de la galería queda intacta; el resultado se guarda aparte para abrirlo o exportarlo."
                                    } else {
                                        "El archivo externo original queda intacto; se crea una copia mejorada interna en Kuro."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textMuted
                                )
                            }
                        }
                    }

                    // Active Progress / Error / Completion Card
                    if (state.isProcessing) {
                        Surface(
                            color = kuro.accentSubtle.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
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
                                    Text(
                                        text = state.progressText.ifBlank { "Procesando con IA local…" },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val pct = if (state.progressTotal > 0) {
                                        ((state.progressDone.toFloat() / state.progressTotal) * 100f).roundToInt().coerceIn(0, 100)
                                    } else 0
                                    Text("$pct%", fontFamily = KuroMonoFont, color = kuro.accent, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(
                                    progress = {
                                        if (state.progressTotal > 0) (state.progressDone.toFloat() / state.progressTotal).coerceIn(0f, 1f) else 0f
                                    },
                                    color = kuro.accent,
                                    trackColor = kuro.bgElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                )
                            }
                        }
                    }

                    if (state.processError != null) {
                        Surface(
                            color = kuro.danger.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.danger.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger)
                                Text(state.processError, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                            }
                        }
                    }

                    val completed = state.completedResult
                    if (completed != null) {
                        val outMb = String.format(Locale.US, "%.1f MB", completed.outputFileSize / (1024f * 1024f))
                        Surface(
                            color = kuro.success.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.success.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, null, tint = kuro.success)
                                    Text(
                                        text = "¡Superresolución IA completada!",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.success
                                    )
                                }
                                Text(
                                    text = "${completed.enhancedPagesCount} pág. mejoradas (${completed.modelDisplayName}) · ${completed.preservedPagesCount} pág. conservadas · $outMb",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textPrimary
                                )
                                if (completed.activeProvider.isNotBlank()) {
                                    Text(
                                        text = "Motor ejecutado: ${completed.activeProvider}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Button(
                                    onClick = { onOpenEnhancedManga(completed.updatedOrCreatedManga) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("enhancer_open_result_btn")
                                ) {
                                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir en lector", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    enabled = !state.isExportingToDevice,
                                    onClick = { onExportEnhancedToDevice(completed.updatedOrCreatedManga) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("enhancer_export_device_btn")
                                ) {
                                    if (state.isExportingToDevice) {
                                        CircularProgressIndicator(
                                            color = kuro.accent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Guardando en Descargas…", color = kuro.textPrimary)
                                    } else {
                                        Icon(Icons.Default.Download, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (state.isDeviceSource || completed.totalPages == 1) {
                                                "Guardar imagen(es) mejoradas en Descargas"
                                            } else {
                                                "Guardar copia mejorada en Descargas"
                                            },
                                            color = kuro.accent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (!state.exportedToDeviceLocation.isNullOrBlank()) {
                                    Text(
                                        text = "Guardado en ${state.exportedToDeviceLocation}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.success
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Action Bar
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    if (state.isProcessing) {
                        OutlinedButton(
                            onClick = onCancelEnhance,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("enhancer_cancel_btn")
                        ) {
                            Text("Cancelar procesamiento", color = kuro.danger, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            enabled = !state.isScanning && state.scanError == null && isSelectedModelReady,
                            onClick = {
                                onStartEnhance(
                                    selectedManga,
                                    selectedModelSpec,
                                    outputScale,
                                    tileMode,
                                    onlyLowQuality,
                                    replaceExisting
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("enhancer_start_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isSelectedModelReady) {
                                    "Mejorar con IA (${outputScale.labelEs})"
                                } else {
                                    "Descarga un modelo local para iniciar"
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFilePickerDialog) {
        AlertDialog(
            onDismissRequest = { showFilePickerDialog = false },
            containerColor = kuro.bgCard,
            title = { Text("Elegir archivo de la biblioteca", color = kuro.textPrimary) },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(visualLibraryItems, key = { it.id }) { item ->
                        val isCur = item.id == selectedManga?.id
                        Surface(
                            color = if (isCur) kuro.accentSubtle.copy(alpha = 0.45f) else kuro.bgElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .border(
                                    1.dp,
                                    if (isCur) kuro.accent else kuro.border,
                                    RoundedCornerShape(12.dp)
                                )
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectManga(item.id)
                                    showFilePickerDialog = false
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                MangaCoverImage(
                                    coverPath = item.coverPath,
                                    title = item.title,
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.format.displayLabel} · ${item.pageCount} pág.",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showFilePickerDialog = false }) {
                    Text("Cerrar", color = kuro.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun BeforeAfterCompareCanvas(
    preview: EnhancementPreviewResult,
    mode: PreviewCompareMode,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    accentColor: Color
) {
    val beforeImg = remember(preview.beforeBitmap) { preview.beforeBitmap.asImageBitmap() }
    val afterImg = remember(preview.afterBitmap) { preview.afterBitmap.asImageBitmap() }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(mode) {
                if (mode == PreviewCompareMode.SPLIT) {
                    detectTapGestures { offset ->
                        if (size.width > 0) onSplitChange(offset.x / size.width.toFloat())
                    }
                }
            }
            .pointerInput(mode) {
                if (mode == PreviewCompareMode.SPLIT) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        if (size.width > 0) onSplitChange(change.position.x / size.width.toFloat())
                    }
                }
            }
    ) {
        when (mode) {
            PreviewCompareMode.BEFORE -> {
                Image(
                    bitmap = beforeImg,
                    contentDescription = "Vista previa original",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
                PreviewCornerTag("ORIGINAL", Alignment.TopStart, Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            PreviewCompareMode.AFTER -> {
                Image(
                    bitmap = afterImg,
                    contentDescription = "Vista previa mejorada con IA",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize()
                )
                PreviewCornerTag("IA LOCAL", Alignment.TopEnd, Modifier.align(Alignment.TopEnd).padding(8.dp), accentColor)
            }
            PreviewCompareMode.SPLIT -> {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                ) {
                    val imgW = beforeImg.width.toFloat().coerceAtLeast(1f)
                    val imgH = beforeImg.height.toFloat().coerceAtLeast(1f)
                    val scale = minOf(size.width / imgW, size.height / imgH)
                    val drawW = imgW * scale
                    val drawH = imgH * scale
                    val left = (size.width - drawW) / 2f
                    val top = (size.height - drawH) / 2f
                    val splitX = (size.width * splitFraction).coerceIn(0f, size.width)

                    // Draw full AFTER AI image first
                    drawImage(
                        image = afterImg,
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.High
                    )

                    // Clip and draw BEFORE original on left of splitX
                    val visibleLeftFrac = ((splitX - left) / drawW).coerceIn(0f, 1f)
                    if (visibleLeftFrac > 0f) {
                        val srcCropW = (beforeImg.width * visibleLeftFrac).roundToInt().coerceIn(1, beforeImg.width)
                        val dstCropW = (drawW * visibleLeftFrac).roundToInt().coerceAtLeast(1)
                        drawImage(
                            image = beforeImg,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(srcCropW, beforeImg.height),
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(dstCropW, drawH.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.High
                        )
                    }

                    // Split divider line + handle
                    drawLine(
                        color = accentColor,
                        start = Offset(splitX, 0f),
                        end = Offset(splitX, size.height),
                        strokeWidth = 3.dp.toPx()
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 10.dp.toPx(),
                        center = Offset(splitX, size.height / 2f)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 5.dp.toPx(),
                        center = Offset(splitX, size.height / 2f)
                    )
                }
                PreviewCornerTag("ORIGINAL", Alignment.TopStart, Modifier.align(Alignment.TopStart).padding(8.dp))
                PreviewCornerTag("IA LOCAL", Alignment.TopEnd, Modifier.align(Alignment.TopEnd).padding(8.dp), accentColor)
            }
        }
    }
}

@Composable
private fun PreviewCornerTag(
    text: String,
    @Suppress("UNUSED_PARAMETER") align: Alignment,
    modifier: Modifier = Modifier,
    bgColor: Color = Color.Black.copy(alpha = 0.72f)
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor.copy(alpha = 0.85f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontFamily = KuroMonoFont,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}
