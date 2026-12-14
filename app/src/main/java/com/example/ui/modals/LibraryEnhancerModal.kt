package com.example.ui.modals

import android.content.Intent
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.model.MangaItem
import com.example.data.model.StorageType
import com.example.data.web.BiggerPicsConfig
import com.example.data.web.DenoiseStrength
import com.example.data.web.DeviceImagesEnhancementResult
import com.example.data.web.EnhancedMangaResult
import com.example.data.web.EnhancementPreset
import com.example.data.web.EnhancementPreviewResult
import com.example.data.web.EnhancementScale
import com.example.data.web.FileQualityScanReport
import com.example.data.web.MangaQualityEnhancerEngine
import com.example.ui.components.MangaCoverImage
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import java.util.Locale
import kotlin.math.roundToInt

enum class EnhancerSourceMode(val label: String) {
    LIBRARY_ARCHIVE("Archivo de biblioteca"),
    DEVICE_IMAGES("Imágenes del dispositivo")
}

data class LibraryEnhancerUiState(
    val isOpen: Boolean = false,
    val sourceMode: EnhancerSourceMode = EnhancerSourceMode.LIBRARY_ARCHIVE,
    val selectedMangaId: String? = null,
    val deviceImageUris: List<Uri> = emptyList(),
    val deviceImageNames: List<String> = emptyList(),
    val isScanning: Boolean = false,
    val scanReport: FileQualityScanReport? = null,
    val scanError: String? = null,
    val isPreviewLoading: Boolean = false,
    val previewResult: EnhancementPreviewResult? = null,
    val previewError: String? = null,
    val isProcessing: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val progressText: String = "",
    val processError: String? = null,
    val completedResult: EnhancedMangaResult? = null,
    val completedDeviceResult: DeviceImagesEnhancementResult? = null
)

private enum class PreviewCompareMode(val label: String) {
    SPLIT("Dividido"),
    BEFORE("Antes"),
    AFTER("Después")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryEnhancerModal(
    state: LibraryEnhancerUiState,
    visualLibraryItems: List<MangaItem>,
    onSelectSourceMode: (EnhancerSourceMode) -> Unit,
    onSelectManga: (String) -> Unit,
    onSelectDeviceImages: (List<Uri>) -> Unit,
    onRequestPreview: (manga: MangaItem, pageNumber: Int, config: BiggerPicsConfig) -> Unit,
    onRequestDevicePreview: (uris: List<Uri>, pageNumber: Int, config: BiggerPicsConfig) -> Unit,
    onStartEnhance: (
        manga: MangaItem,
        config: BiggerPicsConfig,
        onlyLowQualityPages: Boolean,
        replaceExisting: Boolean
    ) -> Unit,
    onStartDeviceEnhance: (
        uris: List<Uri>,
        title: String,
        config: BiggerPicsConfig,
        saveToGallery: Boolean,
        saveToLibrary: Boolean
    ) -> Unit,
    onCancelEnhance: () -> Unit,
    onOpenEnhancedManga: (MangaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val kuro = LocalKuroColors.current
    val selectedManga = remember(visualLibraryItems, state.selectedMangaId) {
        visualLibraryItems.firstOrNull { it.id == state.selectedMangaId }
            ?: visualLibraryItems.firstOrNull()
    }
    val deviceKey = remember(state.deviceImageUris) {
        state.deviceImageUris.joinToString("|") { it.toString() }
    }
    val activeStateKey = if (state.sourceMode == EnhancerSourceMode.DEVICE_IMAGES) {
        "device:$deviceKey"
    } else {
        "manga:${selectedManga?.id.orEmpty()}"
    }

    var preset by remember(activeStateKey) {
        mutableStateOf(
            state.scanReport?.recommendedPreset
                ?: if (state.sourceMode == EnhancerSourceMode.DEVICE_IMAGES) {
                    EnhancementPreset.PHOTO_DETAIL
                } else {
                    EnhancementPreset.MANGA_LINEART
                }
        )
    }
    var scale by remember(activeStateKey) { mutableStateOf(EnhancementScale.UPSCALE_2X) }
    var denoise by remember(activeStateKey) { mutableStateOf(DenoiseStrength.MEDIUM) }
    var onlyLowQuality by remember(activeStateKey) { mutableStateOf(true) }
    var replaceExisting by remember(activeStateKey) { mutableStateOf(false) }
    var saveToGallery by remember(activeStateKey) { mutableStateOf(true) }
    var saveToLibrary by remember(activeStateKey) { mutableStateOf(true) }
    var deviceBatchTitle by remember(deviceKey) {
        val defaultTitle = state.deviceImageNames.firstOrNull()
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?.let { if (state.deviceImageUris.size == 1) "$it HD" else "$it (${state.deviceImageUris.size} imgs HD)" }
            ?: "Imágenes IA HD"
        mutableStateOf(defaultTitle)
    }
    var previewPage by remember(activeStateKey) { mutableIntStateOf(1) }
    var compareMode by remember { mutableStateOf(PreviewCompareMode.SPLIT) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var showFilePickerDialog by remember { mutableStateOf(false) }
    var initializedFromScanId by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onSelectDeviceImages(uris)
        }
    }

    val filesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            onSelectDeviceImages(uris)
        }
    }

    // Apply smart defaults when scan completes for the current target
    LaunchedEffect(state.scanReport) {
        val report = state.scanReport ?: return@LaunchedEffect
        val key = "${report.mangaId}:${report.totalPages}:${report.lowQualityPages}:$deviceKey"
        if (initializedFromScanId != key) {
            initializedFromScanId = key
            preset = report.recommendedPreset
            previewPage = report.sampleLowResPage.coerceIn(1, report.totalPages.coerceAtLeast(1))
            onlyLowQuality = report.lowQualityPages in 1 until report.totalPages
            scale = if (report.minWidth in 1..600) {
                EnhancementScale.UPSCALE_4X
            } else {
                EnhancementScale.UPSCALE_2X
            }
        }
    }

    val currentConfig = remember(preset, scale, denoise) {
        BiggerPicsConfig(
            preset = preset,
            scale = scale,
            denoise = denoise
        )
    }

    // Re-render live preview whenever target, page, or neural parameters change
    LaunchedEffect(
        state.sourceMode,
        selectedManga?.id,
        deviceKey,
        state.scanReport?.mangaId,
        previewPage,
        currentConfig
    ) {
        if (state.isProcessing) return@LaunchedEffect
        when (state.sourceMode) {
            EnhancerSourceMode.DEVICE_IMAGES -> {
                if (state.deviceImageUris.isNotEmpty() &&
                    state.scanReport?.mangaId == MangaQualityEnhancerEngine.DEVICE_IMAGES_ID
                ) {
                    onRequestDevicePreview(state.deviceImageUris, previewPage, currentConfig)
                }
            }
            EnhancerSourceMode.LIBRARY_ARCHIVE -> {
                val target = selectedManga ?: return@LaunchedEffect
                if (state.scanReport?.mangaId == target.id) {
                    onRequestPreview(target, previewPage, currentConfig)
                }
            }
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
                        Icon(Icons.Default.Close, "Cerrar mejorador", tint = kuro.textPrimary)
                    }
                    Icon(Icons.Default.AutoAwesome, null, tint = kuro.accent)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mejorador IA Super-Resolución",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Real-ESRGAN Neural (ONNX) · Archivos y galería",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                // Source mode switcher: Library Archive vs Device Images
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface.copy(alpha = 0.7f))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    EnhancerSourceMode.entries.forEach { mode ->
                        val isSelected = state.sourceMode == mode
                        FilterChip(
                            selected = isSelected,
                            enabled = !state.isProcessing,
                            onClick = { onSelectSourceMode(mode) },
                            label = {
                                Text(
                                    text = mode.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = kuro.accentSubtle,
                                selectedLabelColor = kuro.accent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(
                                    if (mode == EnhancerSourceMode.LIBRARY_ARCHIVE) {
                                        "enhancer_mode_library"
                                    } else {
                                        "enhancer_mode_device"
                                    }
                                )
                        )
                    }
                }
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                val isDeviceMode = state.sourceMode == EnhancerSourceMode.DEVICE_IMAGES
                val hasActiveTarget = if (isDeviceMode) {
                    state.deviceImageUris.isNotEmpty()
                } else {
                    selectedManga != null
                }

                if (!isDeviceMode && selectedManga == null) {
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
                                text = "No hay archivos visuales en tu biblioteca",
                                style = MaterialTheme.typography.titleSmall,
                                color = kuro.textPrimary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Puedes elegir imágenes directamente desde la galería o archivos de tu dispositivo para mejorarlas con IA.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { onSelectSourceMode(EnhancerSourceMode.DEVICE_IMAGES) },
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("enhancer_empty_switch_device_btn")
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Elegir imágenes del dispositivo")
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
                    if (isDeviceMode) {
                        // Device Image Picker Card
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Text(
                                    text = "Imágenes del dispositivo",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = "Carga fotos, ilustraciones o capturas desde tu galería o gestor de archivos para reescalarlas con Real-ESRGAN.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        enabled = !state.isProcessing,
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("enhancer_pick_gallery_btn")
                                    ) {
                                        Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Galería", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        enabled = !state.isProcessing,
                                        onClick = { filesPickerLauncher.launch(arrayOf("image/*")) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("enhancer_pick_files_btn")
                                    ) {
                                        Icon(Icons.Default.FolderOpen, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Archivos", color = kuro.accent, maxLines = 1, softWrap = false)
                                    }
                                }

                                if (state.deviceImageUris.isNotEmpty()) {
                                    HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                                    val previewNames = state.deviceImageNames.take(3).joinToString(", ")
                                    val extra = (state.deviceImageUris.size - 3).coerceAtLeast(0)
                                    Text(
                                        text = "${state.deviceImageUris.size} imagen(es): $previewNames" +
                                            if (extra > 0) " +$extra más" else "",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.accent
                                    )
                                    if (saveToLibrary) {
                                        OutlinedTextField(
                                            value = deviceBatchTitle,
                                            onValueChange = { deviceBatchTitle = it },
                                            enabled = !state.isProcessing,
                                            singleLine = true,
                                            label = { Text("Título en biblioteca (si se importa)") },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("enhancer_device_title_input")
                                        )
                                    }
                                }
                            }
                        }
                    } else if (selectedManga != null) {
                        // Selected Library File Card + Switch File
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(12.dp)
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
                                    Text(
                                        text = "${selectedManga.format.displayLabel} · ${selectedManga.pageCount} pág. · $sizeMb",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }
                                if (visualLibraryItems.size > 1 && !state.isProcessing) {
                                    OutlinedButton(
                                        onClick = { showFilePickerDialog = true },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("enhancer_change_file_btn")
                                    ) {
                                        Icon(Icons.Default.SwapHoriz, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Cambiar", color = kuro.accent, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    if (hasActiveTarget) {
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
                                                text = "Analizando resolución real de las imágenes…",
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
                                                    "${rep.lowQualityPages} de ${rep.totalPages} imágenes tienen baja resolución"
                                                } else {
                                                    "Las ${rep.totalPages} imágenes tienen buena base (IA HD disponible)"
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeColor
                                            )
                                        }
                                        Text(
                                            text = "Resolución media: ${rep.avgWidth}×${rep.avgHeight} px · Mínima: ${rep.minWidth}×${rep.minHeight} px",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                            }
                        }

                        // Before / After Live Preview Card
                        val totalPages = (state.scanReport?.totalPages
                            ?: if (isDeviceMode) state.deviceImageUris.size else selectedManga?.pageCount ?: 1)
                            .coerceAtLeast(1)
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
                                            text = "Vista previa IA Antes / Después",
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
                                                contentDescription = "Imagen anterior",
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
                                                contentDescription = "Imagen siguiente",
                                                tint = if (previewPage < totalPages) kuro.textPrimary else kuro.textMuted
                                            )
                                        }
                                    }
                                }

                                // Mode pills (Split / Before / After)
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
                                        .height(260.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgBase)
                                        .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                                ) {
                                    when {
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
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.72f))
                                                        .padding(8.dp)
                                                ) {
                                                    CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                        state.isPreviewLoading || state.isScanning -> {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                                                Spacer(Modifier.height(8.dp))
                                                Text("Procesando muestra con red neural IA…", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                            }
                                        }
                                        state.previewError != null -> {
                                            Text(state.previewError, style = MaterialTheme.typography.bodySmall, color = kuro.danger, modifier = Modifier.padding(12.dp))
                                        }
                                    }
                                }

                                if (compareMode == PreviewCompareMode.SPLIT && preview != null) {
                                    Slider(
                                        value = splitFraction,
                                        onValueChange = { splitFraction = it },
                                        valueRange = 0.05f..0.95f,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (preview != null) {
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
                                            text = preview.engineLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.success
                                        )
                                    }
                                }
                            }
                        }

                        // Enhancement Preset
                        Text("Modelo Real-ESRGAN (IA Neural)", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EnhancementPreset.entries.forEach { item ->
                                FilterChip(
                                    selected = preset == item,
                                    enabled = !state.isProcessing,
                                    onClick = { preset = item },
                                    label = { Text(item.labelEs, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = kuro.accentSubtle,
                                        selectedLabelColor = kuro.accent
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("enhancer_preset_${item.id}")
                                )
                            }
                        }
                        Text(preset.shortDescEs, style = MaterialTheme.typography.bodySmall, color = kuro.textMuted)

                        // Scale Factor
                        Text("Ampliación de resolución", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EnhancementScale.entries.forEach { sc ->
                                FilterChip(
                                    selected = scale == sc,
                                    enabled = !state.isProcessing,
                                    onClick = { scale = sc },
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

                        // Denoise & Deblocking Strength
                        Text("Eliminación de ruido y compresión JPEG", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DenoiseStrength.entries.forEach { dn ->
                                FilterChip(
                                    selected = denoise == dn,
                                    enabled = !state.isProcessing,
                                    onClick = { denoise = dn },
                                    label = { Text(dn.labelEs, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = kuro.accentSubtle,
                                        selectedLabelColor = kuro.accent
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("enhancer_denoise_${dn.id}")
                                )
                            }
                        }

                        // Scope / Output Options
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
                                if (isDeviceMode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Guardar en galería (Pictures/KuroHD)", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text(
                                                text = "Exporta las imágenes mejoradas directamente al almacenamiento del teléfono.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        Switch(
                                            checked = saveToGallery,
                                            enabled = !state.isProcessing,
                                            onCheckedChange = { saveToGallery = it },
                                            modifier = Modifier.testTag("enhancer_save_gallery_switch")
                                        )
                                    }
                                    HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Añadir también a biblioteca", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text(
                                                text = if (state.deviceImageUris.size == 1) {
                                                    "Guarda la imagen HD en Kuro para abrirla en el lector."
                                                } else {
                                                    "Empaqueta las imágenes HD en un CBZ dentro de Kuro."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = kuro.textSecondary
                                            )
                                        }
                                        Switch(
                                            checked = saveToLibrary,
                                            enabled = !state.isProcessing,
                                            onCheckedChange = { saveToLibrary = it },
                                            modifier = Modifier.testTag("enhancer_save_library_switch")
                                        )
                                    }
                                } else if (selectedManga != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Solo páginas de baja calidad", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                            Text(
                                                text = if (onlyLowQuality) {
                                                    "Conserva intactas las páginas que ya están en HD."
                                                } else {
                                                    "Aplica super-resolución IA a todas las páginas."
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

                                    if (selectedManga.storageType == StorageType.INTERNAL) {
                                        HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Reemplazar archivo actual", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                                Text(
                                                    text = if (replaceExisting) {
                                                        "Actualiza esta entrada directamente en biblioteca."
                                                    } else {
                                                        "Crea una copia nueva «${selectedManga.title} (HD)»."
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
                                            text = "Se guardará una copia HD interna en Kuro Library sin alterar el archivo original externo.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textMuted
                                        )
                                    }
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
                                            text = state.progressText.ifBlank { "Procesando con IA…" },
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
                        if (!isDeviceMode && completed != null) {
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
                                            text = "¡Archivo mejorado con IA listo!",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.success
                                        )
                                    }
                                    Text(
                                        text = "${completed.enhancedPagesCount} pág. mejoradas (${completed.engineLabel}) · ${completed.preservedPagesCount} pág. intactas · $outMb",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textPrimary
                                    )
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
                                }
                            }
                        }

                        val completedDev = state.completedDeviceResult
                        if (isDeviceMode && completedDev != null) {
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
                                            text = "¡Imágenes mejoradas con IA listas!",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.success
                                        )
                                    }
                                    val summaryParts = buildList {
                                        add("${completedDev.enhancedCount}/${completedDev.totalCount} procesadas (${completedDev.engineLabel})")
                                        if (completedDev.savedGalleryCount > 0) {
                                            add("Guardadas en ${completedDev.galleryLocationLabel}")
                                        }
                                        if (completedDev.createdManga != null) {
                                            add("Añadido a biblioteca")
                                        }
                                    }.joinToString(" · ")
                                    Text(
                                        text = summaryParts,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textPrimary
                                    )
                                    if (completedDev.createdManga != null) {
                                        Button(
                                            onClick = { onOpenEnhancedManga(completedDev.createdManga) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("enhancer_open_device_result_btn")
                                        ) {
                                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Abrir en lector", fontWeight = FontWeight.Bold)
                                        }
                                    }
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
                            Text("Cancelar mejora IA", color = kuro.danger, fontWeight = FontWeight.Bold)
                        }
                    } else if (isDeviceMode) {
                        Button(
                            enabled = !state.isScanning &&
                                state.scanError == null &&
                                state.deviceImageUris.isNotEmpty() &&
                                (saveToGallery || saveToLibrary),
                            onClick = {
                                onStartDeviceEnhance(
                                    state.deviceImageUris,
                                    deviceBatchTitle,
                                    currentConfig,
                                    saveToGallery,
                                    saveToLibrary
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("enhancer_start_device_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Mejorar imágenes con IA (${scale.labelEs})",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (selectedManga != null) {
                        Button(
                            enabled = !state.isScanning && state.scanError == null,
                            onClick = {
                                onStartEnhance(
                                    selectedManga,
                                    currentConfig,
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
                                text = "Mejorar con IA (${scale.labelEs})",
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
                    modifier = Modifier.fillMaxSize()
                )
                PreviewCornerTag("ANTES", Alignment.TopStart, Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            PreviewCompareMode.AFTER -> {
                Image(
                    bitmap = afterImg,
                    contentDescription = "Vista previa mejorada IA",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                PreviewCornerTag("DESPUÉS IA", Alignment.TopEnd, Modifier.align(Alignment.TopEnd).padding(8.dp), accentColor)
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

                    // Draw full AFTER image first
                    drawImage(
                        image = afterImg,
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1))
                    )

                    // Clip and draw BEFORE portion on left of splitX
                    val visibleLeftFrac = ((splitX - left) / drawW).coerceIn(0f, 1f)
                    if (visibleLeftFrac > 0f) {
                        val srcCropW = (beforeImg.width * visibleLeftFrac).roundToInt().coerceIn(1, beforeImg.width)
                        val dstCropW = (drawW * visibleLeftFrac).roundToInt().coerceAtLeast(1)
                        drawImage(
                            image = beforeImg,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(srcCropW, beforeImg.height),
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(dstCropW, drawH.roundToInt().coerceAtLeast(1))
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
                PreviewCornerTag("ANTES", Alignment.TopStart, Modifier.align(Alignment.TopStart).padding(8.dp))
                PreviewCornerTag("DESPUÉS IA", Alignment.TopEnd, Modifier.align(Alignment.TopEnd).padding(8.dp), accentColor)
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
