package com.example.ui.modals

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.ExternalDownloadDestination
import com.example.data.web.WebBlobChunkAssembler
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.AppSettings
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.DocumentTranslationStage
import com.example.data.model.MangaItem
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskKind
import com.example.data.web.BackgroundTaskStatus
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.web.HiddenWebViewHost
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryTranslateModal(
    manga: MangaItem,
    settings: AppSettings,
    backgroundTasks: List<BackgroundBookTask>,
    seriesList: List<Series> = emptyList(),
    autoOpenPortalNonce: Long = 0L,
    autoOpenProvider: DocumentTranslationProvider? = null,
    autoOpenTargetLang: String? = null,
    onConsumeAutoOpenPortal: () -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit = {},
    onEnqueueTranslation: (
        outputName: String,
        sourceLang: String,
        targetLang: String,
        seriesId: String?,
        keepOriginal: Boolean,
        localSourceFile: File,
        provider: DocumentTranslationProvider,
        exportTreeUri: String?,
        autoImportToLibrary: Boolean
    ) -> String,
    onImportInteractiveFile: suspend (
        translatedFile: File,
        isPdf: Boolean,
        outputTitle: String,
        seriesId: String?,
        keepOriginal: Boolean,
        coverBytes: ByteArray?,
        engineLabel: String,
        targetLang: String,
        exportTreeUri: String?,
        autoImportToLibrary: Boolean
    ) -> String? = { _, _, _, _, _, _, _, _, _, _ -> null },
    onPauseTask: (String) -> Unit = {},
    onResumeTask: (String) -> Unit = {},
    onRetryDelivery: (String) -> Unit = {},
    onOpenTranslatedBook: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isPdf = manga.format == SupportedFormat.PDF
    val formatExt = if (isPdf) "pdf" else "epub"

    var sourceLang by remember { mutableStateOf("auto") }
    var targetLang by remember {
        mutableStateOf(settings.webTranslationTargetLang.takeIf { it != "auto" && it.isNotBlank() } ?: "es")
    }
    var selectedProvider by remember(settings.translatorProviderId) {
        mutableStateOf(DocumentTranslationProvider.fromId(settings.translatorProviderId))
    }
    var selectedSeriesId by remember(manga.seriesId) { mutableStateOf(manga.seriesId) }
    var keepOriginal by remember { mutableStateOf(true) }
    var autoImport by remember { mutableStateOf(true) }
    var showAdvancedOptions by remember { mutableStateOf(false) }
    var outputNameEdited by remember { mutableStateOf(false) }
    var outputDisplayName by remember(manga.id, settings.webTranslationTargetLang) {
        val initLang = (settings.webTranslationTargetLang.takeIf { it != "auto" && it.isNotBlank() } ?: "es").uppercase(Locale.ROOT)
        mutableStateOf("${manga.title} ($initLang)")
    }
    var exportTreeUri by remember { mutableStateOf<String?>(null) }

    var activeTaskId by remember(manga.id) {
        mutableStateOf(
            backgroundTasks.firstOrNull {
                it.taskKind == BackgroundTaskKind.DOCUMENT_TRANSLATION &&
                    it.existingMangaId == manga.id &&
                    it.status != BackgroundTaskStatus.CANCELLED
            }?.id
        )
    }
    var isMaterializingSource by remember { mutableStateOf(false) }
    var prepError by remember { mutableStateOf<String?>(null) }
    var localActionFeedback by remember { mutableStateOf<String?>(null) }
    var activePortalPackage by remember { mutableStateOf<DocumentWebTranslatorEngine.InteractivePortalPackage?>(null) }

    val activeTask = remember(backgroundTasks, activeTaskId) {
        activeTaskId?.let { id -> backgroundTasks.firstOrNull { it.id == id } }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeTask?.id, activeTask?.status) {
        while (activeTask?.status == BackgroundTaskStatus.RUNNING || activeTask?.status == BackgroundTaskStatus.QUEUED) {
            nowMs = System.currentTimeMillis()
            delay(800L)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            exportTreeUri = treeUri.toString()
        }
    }

    val exportCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(if (isPdf) "application/pdf" else "application/epub+zip")
    ) { destUri ->
        val outPath = activeTask?.translationOutputPath ?: return@rememberLauncherForActivityResult
        val srcFile = File(outPath)
        if (destUri == null || !srcFile.exists()) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        srcFile.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("No se pudo escribir en la ubicación elegida.")
                }
                localActionFeedback = "Copia exportada correctamente."
            }.onFailure { err ->
                prepError = err.message ?: "No se pudo exportar la copia."
            }
        }
    }

    suspend fun copySourceForTranslation(): File = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "doc_translate_src").apply { mkdirs() }
        val ext = manga.format.ext.ifBlank { formatExt }
        val dest = File(workDir, "src_${manga.id}.$ext")
        if (manga.storageType == StorageType.INTERNAL && !manga.internalFilePath.isNullOrBlank()) {
            val src = File(manga.internalFilePath)
            if (!src.exists() || src.length() == 0L) {
                error("No se encontró el archivo interno de \"${manga.title}\".")
            }
            src.copyTo(dest, overwrite = true)
        } else {
            val uriStr = manga.fileUri ?: error("El documento no tiene un URI accesible.")
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { inp ->
                FileOutputStream(dest).use { out -> inp.copyTo(out) }
            } ?: error("No se pudo leer el archivo origen.")
        }
        if (manga.format != SupportedFormat.PDF && manga.format != SupportedFormat.EPUB) {
            val convertedEpub = com.example.data.parser.UniversalFormatHelper.materializeCachedEpubFromBookFile(
                context = context,
                mangaId = manga.id,
                sourceFile = dest,
                filename = manga.originalFilename.ifBlank { dest.name },
                format = manga.format,
                fallbackTitle = manga.title,
                fallbackAuthor = manga.author
            )
            val epubCopy = File(workDir, "src_${manga.id}.epub")
            convertedEpub.copyTo(epubCopy, overwrite = true)
            return@withContext epubCopy
        }
        dest
    }

    fun persistSelectedProvider(provider: DocumentTranslationProvider) {
        onUpdateSettings { st ->
            st.copy(
                translatorProviderId = provider.id,
                webTranslationTargetLang = targetLang
            )
        }
    }

    fun openDirectTranslatorPage() {
        prepError = null
        localActionFeedback = null
        persistSelectedProvider(selectedProvider)
        isMaterializingSource = true
        scope.launch {
            runCatching {
                DocumentWebTranslatorEngine.prepareInteractivePortalPackage(
                    context = context,
                    manga = manga,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    provider = selectedProvider
                )
            }.onSuccess { pkg ->
                isMaterializingSource = false
                activePortalPackage = pkg
            }.onFailure { err ->
                isMaterializingSource = false
                prepError = err.message ?: "No se pudo preparar el archivo para el traductor."
            }
        }
    }

    LaunchedEffect(manga.id, autoOpenPortalNonce) {
        if (autoOpenPortalNonce > 0L && activePortalPackage == null && !isMaterializingSource) {
            autoOpenProvider?.let { selectedProvider = it }
            autoOpenTargetLang?.takeIf { it.isNotBlank() && it != "auto" }?.let { lang ->
                targetLang = lang
                if (!outputNameEdited) {
                    outputDisplayName = "${manga.title} (${lang.uppercase(Locale.ROOT)})"
                }
            }
            onConsumeAutoOpenPortal()
            openDirectTranslatorPage()
        }
    }

    fun launchBackgroundTranslation() {
        prepError = null
        localActionFeedback = null
        persistSelectedProvider(selectedProvider)
        isMaterializingSource = true
        scope.launch {
            runCatching {
                copySourceForTranslation()
            }.onSuccess { srcCopy ->
                val newTaskId = onEnqueueTranslation(
                    outputDisplayName.trim().ifBlank { "${manga.title} (${targetLang.uppercase(Locale.ROOT)})" },
                    sourceLang,
                    targetLang,
                    selectedSeriesId,
                    keepOriginal,
                    srcCopy,
                    selectedProvider,
                    exportTreeUri,
                    autoImport
                )
                activeTaskId = newTaskId
                isMaterializingSource = false
            }.onFailure { err ->
                isMaterializingSource = false
                prepError = err.message ?: "No se pudo preparar el archivo de origen."
            }
        }
    }

    val portalPkg = activePortalPackage
    if (portalPkg != null) {
        InAppTranslationPortalDialog(
            pkg = portalPkg,
            outputTitle = outputDisplayName.trim().ifBlank { "${manga.title} (${targetLang.uppercase(Locale.ROOT)})" },
            targetLang = targetLang,
            adGuardEnabled = settings.adGuardDnsEnabled,
            onImportFinalized = { finalized ->
                onImportInteractiveFile(
                    finalized.file,
                    finalized.isPdf,
                    outputDisplayName.trim().ifBlank { "${manga.title} (${targetLang.uppercase(Locale.ROOT)})" },
                    selectedSeriesId,
                    keepOriginal,
                    finalized.coverBytes,
                    finalized.engineLabel,
                    targetLang,
                    exportTreeUri,
                    autoImport
                )
            },
            onOpenInKuro = { createdId ->
                activePortalPackage = null
                onOpenTranslatedBook(createdId)
            },
            onDismiss = {
                runCatching { portalPkg.workDir.deleteRecursively() }
                activePortalPackage = null
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                .testTag("library_translate_dialog")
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
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("lib_translate_close_btn")
                    ) {
                        Icon(Icons.Default.Close, "Cerrar", tint = kuro.textPrimary)
                    }
                    Icon(Icons.Default.Translate, null, tint = kuro.accent)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Traductor de Documentos",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "${manga.title} · ${manga.format.displayLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Surface(
                        color = kuro.accentSubtle.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(Icons.Default.Info, null, tint = kuro.accent, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Abre Google Translator (Documentos) o WordBridge directo aquí en Kuro. Al tocar «Agregar archivo / Examinar» en la página, este documento se inserta al instante sin abrir el selector del sistema.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        }
                    }

                    if (activeTask != null) {
                        val isRunning = activeTask.status == BackgroundTaskStatus.RUNNING || activeTask.status == BackgroundTaskStatus.QUEUED
                        val isPaused = activeTask.status == BackgroundTaskStatus.PAUSED
                        val elapsed = if (isRunning) (nowMs - activeTask.startedAtMs).coerceAtLeast(activeTask.elapsedMs) else activeTask.elapsedMs
                        val hasMeasurableProgress = activeTask.totalUnits > 1
                        val borderColor = when (activeTask.status) {
                            BackgroundTaskStatus.COMPLETED -> kuro.success
                            BackgroundTaskStatus.FAILED -> kuro.danger
                            BackgroundTaskStatus.PAUSED -> kuro.warning
                            else -> kuro.accent
                        }

                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, borderColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .testTag("doc_translation_monitor_card")
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (activeTask.status) {
                                        BackgroundTaskStatus.COMPLETED -> Icon(Icons.Default.CheckCircle, null, tint = kuro.success)
                                        BackgroundTaskStatus.FAILED -> Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger)
                                        BackgroundTaskStatus.PAUSED -> Icon(Icons.Default.Pause, null, tint = kuro.warning)
                                        else -> CircularProgressIndicator(color = kuro.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeTask.translationStage?.labelEs ?: activeTask.stage.labelEs,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = kuro.textPrimary
                                        )
                                        Text(
                                            text = activeTask.errorMessage ?: activeTask.statusDetail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (activeTask.status == BackgroundTaskStatus.FAILED) kuro.danger else kuro.textSecondary
                                        )
                                    }
                                    if (hasMeasurableProgress) {
                                        Text(
                                            text = "${((activeTask.completedUnits.toFloat() / activeTask.totalUnits.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)}%",
                                            fontFamily = KuroMonoFont,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = borderColor
                                        )
                                    }
                                }

                                if (hasMeasurableProgress || activeTask.status == BackgroundTaskStatus.COMPLETED) {
                                    LinearProgressIndicator(
                                        progress = {
                                            if (activeTask.status == BackgroundTaskStatus.COMPLETED) 1f
                                            else (activeTask.completedUnits.toFloat() / activeTask.totalUnits.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        },
                                        color = borderColor,
                                        trackColor = kuro.bgElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                    )
                                } else if (isRunning) {
                                    LinearProgressIndicator(
                                        color = kuro.accent,
                                        trackColor = kuro.bgElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Servicio: ${DocumentTranslationProvider.fromId(activeTask.translationProviderId).labelEs}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    Text(
                                        text = formatDurationShort(elapsed),
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }

                                val displayStages = remember {
                                    listOf(
                                        DocumentTranslationStage.PREPARING,
                                        DocumentTranslationStage.SENDING,
                                        DocumentTranslationStage.TRANSLATING,
                                        DocumentTranslationStage.RECEIVING,
                                        DocumentTranslationStage.VALIDATING,
                                        DocumentTranslationStage.IMPORTING
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val curOrder = activeTask.translationStage?.order ?: 0
                                    displayStages.forEach { st ->
                                        val isDone = activeTask.status == BackgroundTaskStatus.COMPLETED || curOrder > st.order
                                        val isCur = curOrder == st.order && activeTask.status != BackgroundTaskStatus.COMPLETED
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(
                                                    when {
                                                        activeTask.status == BackgroundTaskStatus.FAILED && isCur -> kuro.danger
                                                        isDone -> kuro.success
                                                        isCur -> kuro.accent
                                                        else -> kuro.bgElevated
                                                    }
                                                )
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isRunning) {
                                        OutlinedButton(
                                            onClick = { onPauseTask(activeTask.id) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Pause, null, tint = kuro.warning, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Pausar", color = kuro.warning, maxLines = 1, softWrap = false)
                                        }
                                    } else if (isPaused || activeTask.status == BackgroundTaskStatus.FAILED) {
                                        Button(
                                            onClick = { onResumeTask(activeTask.id) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Reanudar", maxLines = 1, softWrap = false)
                                        }
                                        if (activeTask.translationCanRetryDeliveryOnly) {
                                            OutlinedButton(
                                                onClick = { onRetryDelivery(activeTask.id) },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Reintentar guardado", color = kuro.accent, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }

                                    val outPath = activeTask.translationOutputPath
                                    if (!outPath.isNullOrBlank() && File(outPath).exists()) {
                                        OutlinedButton(
                                            onClick = { exportCopyLauncher.launch(File(outPath).name) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.SaveAlt, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Exportar", color = kuro.accent, maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val file = File(outPath)
                                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                                val intent = Intent(Intent.ACTION_SEND).apply {
                                                    type = if (isPdf) "application/pdf" else "application/epub+zip"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(intent, file.name))
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Share, null, tint = kuro.textPrimary, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Compartir", color = kuro.textPrimary, maxLines = 1, softWrap = false)
                                        }
                                    }

                                    if (!activeTask.createdMangaId.isNullOrBlank()) {
                                        Button(
                                            onClick = { onOpenTranslatedBook(activeTask.createdMangaId) },
                                            colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Abrir en lector", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1. Translation Service Selection
                    Text("Servicio de traducción", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DocumentTranslationProvider.entries.forEach { provider ->
                            FilterChip(
                                selected = selectedProvider == provider,
                                onClick = {
                                    selectedProvider = provider
                                    onUpdateSettings { it.copy(translatorProviderId = provider.id) }
                                },
                                label = { Text(provider.labelEs, maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = kuro.accentSubtle,
                                    selectedLabelColor = kuro.accent
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("doc_provider_${provider.id}")
                            )
                        }
                    }
                    Text(
                        text = if (selectedProvider == DocumentTranslationProvider.GOOGLE_DOCS) {
                            "Abre translate.google.com/?op=docs dentro de Kuro. Envía el archivo completo y solo lo divide si supera 1,000,000 de palabras."
                        } else {
                            "Abre WordBridge (wordbridge-traduction.lovable.app) dentro de Kuro. Envía siempre el archivo completo sin dividirlo."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )

                    // 2. Output Name
                    OutlinedTextField(
                        value = outputDisplayName,
                        onValueChange = {
                            outputDisplayName = it
                            outputNameEdited = true
                        },
                        label = { Text("Nombre del documento traducido") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lib_translate_output_name")
                    )

                    Text("Idioma de destino", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SUPPORTED_TRANSLATION_LANGUAGES.filter { it.code != "auto" }.forEach { opt ->
                            FilterChip(
                                selected = targetLang == opt.code,
                                onClick = {
                                    targetLang = opt.code
                                    if (!outputNameEdited) {
                                        outputDisplayName = "${manga.title} (${opt.code.uppercase(Locale.ROOT)})"
                                    }
                                },
                                label = { Text(opt.labelEs, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("lib_translate_lang_${opt.code}")
                            )
                        }
                    }

                    // Collapsible advanced options for visual simplicity
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.bgCard)
                            .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                            .clickable { showAdvancedOptions = !showAdvancedOptions }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Opciones de idioma origen, serie y archivo",
                                style = MaterialTheme.typography.labelLarge,
                                color = kuro.textPrimary
                            )
                            Text(
                                if (keepOriginal) "Se conserva el original · Auto-importar en Kuro"
                                else "Reemplaza el original · Auto-importar en Kuro",
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.textMuted
                            )
                        }
                        Icon(
                            if (showAdvancedOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = kuro.textSecondary
                        )
                    }

                    if (showAdvancedOptions) {
                        Text("Idioma de origen", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SUPPORTED_TRANSLATION_LANGUAGES.take(7).forEach { opt ->
                                FilterChip(
                                    selected = sourceLang == opt.code,
                                    onClick = { sourceLang = opt.code },
                                    label = { Text(opt.labelEs, maxLines = 1, softWrap = false) }
                                )
                            }
                        }

                        if (seriesList.isNotEmpty()) {
                            Text("Serie de destino", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSeriesId == null,
                                    onClick = { selectedSeriesId = null },
                                    label = { Text("Sin serie") }
                                )
                                seriesList.forEach { ser ->
                                    FilterChip(
                                        selected = selectedSeriesId == ser.id,
                                        onClick = { selectedSeriesId = ser.id },
                                        label = { Text(ser.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }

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
                                        Text("Importar automáticamente a Kuro", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                        Text(
                                            "También guarda el archivo en kuro_translations/",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    Switch(checked = autoImport, onCheckedChange = { autoImport = it })
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Conservar documento original", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                        Text(
                                            if (keepOriginal) "El libro original nunca se borra ni reemplaza."
                                            else "Se eliminará tras guardar la traducción.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    Switch(checked = keepOriginal, onCheckedChange = { keepOriginal = it })
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.bgElevated)
                                        .clickable { folderPickerLauncher.launch(null) }
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.FolderOpen, null, tint = kuro.accent)
                                        Column {
                                            Text("Carpeta externa opcional", style = MaterialTheme.typography.labelMedium, color = kuro.textPrimary)
                                            val folderLabel = remember(exportTreeUri) {
                                                exportTreeUri?.let {
                                                    runCatching { DocumentFile.fromTreeUri(context, Uri.parse(it))?.name }.getOrNull() ?: "Carpeta seleccionada"
                                                } ?: "Solo almacenamiento interno de Kuro"
                                            }
                                            Text(folderLabel, style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                                        }
                                    }
                                    if (exportTreeUri != null) {
                                        TextButton(onClick = { exportTreeUri = null }) {
                                            Text("Quitar", color = kuro.danger)
                                        }
                                    }
                                }
                            }
                        }

                        val alreadyRunning = activeTask?.status == BackgroundTaskStatus.RUNNING || activeTask?.status == BackgroundTaskStatus.QUEUED
                        OutlinedButton(
                            enabled = !isMaterializingSource && !alreadyRunning,
                            onClick = ::launchBackgroundTranslation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("lib_translate_bg_btn")
                        ) {
                            Text(
                                if (alreadyRunning) "Traducción en segundo plano en curso..."
                                else "Ejecutar en segundo plano (automático)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!prepError.isNullOrBlank()) {
                        Text(prepError!!, style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                    }
                    if (!localActionFeedback.isNullOrBlank()) {
                        Text(localActionFeedback!!, style = MaterialTheme.typography.bodySmall, color = kuro.success)
                    }
                }

                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                // Footer Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cerrar", maxLines = 1, softWrap = false)
                    }
                    Button(
                        enabled = !isMaterializingSource,
                        onClick = ::openDirectTranslatorPage,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        modifier = Modifier
                            .weight(1.9f)
                            .heightIn(min = 48.dp)
                            .testTag("lib_translate_start_btn")
                    ) {
                        if (isMaterializingSource) {
                            CircularProgressIndicator(color = kuro.bgBase, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isMaterializingSource) "Preparando..." else "Abrir página",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
internal fun InAppTranslationPortalDialog(
    pkg: DocumentWebTranslatorEngine.InteractivePortalPackage,
    outputTitle: String,
    targetLang: String,
    adGuardEnabled: Boolean,
    onImportFinalized: suspend (DocumentWebTranslatorEngine.InteractivePortalFinalizedFile) -> String?,
    onOpenInKuro: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val chunkAssembler = remember(pkg) { WebBlobChunkAssembler(context.cacheDir) }

    var activePartIndex by remember(pkg) { mutableIntStateOf(0) }
    val latestPartIndex by rememberUpdatedState(activePartIndex)
    val activeFile = pkg.uploadFiles.getOrNull(activePartIndex) ?: pkg.uploadFiles.firstOrNull()
    var currentUrl by remember(pkg) { mutableStateOf(pkg.initialUrl) }
    var pageLoading by remember { mutableStateOf(true) }
    var statusBanner by remember(pkg) {
        mutableStateOf(
            if (activeFile != null) {
                "Listo: al pulsar «Examinar / Agregar archivo» se insertará ${activeFile.name}"
            } else {
                "Sesión guardada de ${pkg.provider.labelEs}: accede a tu nube o sube un archivo"
            }
        )
    }
    var destinationMode by remember(pkg) { mutableStateOf(ExternalDownloadDestination.APP_ONLY) }
    val latestDestinationMode by rememberUpdatedState(destinationMode)
    var isProcessingDownload by remember { mutableStateOf(false) }
    val latestProcessing by rememberUpdatedState(isProcessingDownload)
    var downloadError by remember { mutableStateOf<String?>(null) }
    var savedBookId by remember { mutableStateOf<String?>(null) }
    val latestSavedBookId by rememberUpdatedState(savedBookId)
    var savedFilePath by remember { mutableStateOf<String?>(null) }
    var rawFallbackFile by remember { mutableStateOf<File?>(null) }
    var rawFallbackName by remember { mutableStateOf<String?>(null) }
    var deviceSavedNotice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val manualFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val cb = pendingFileChooserCallback
        pendingFileChooserCallback = null
        if (cb != null) {
            cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        }
    }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val path = savedFilePath ?: rawFallbackFile?.absolutePath
        if (destUri != null && !path.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    DeviceDownloadExporter.saveFileToSafUri(context, File(path), destUri)
                }.onSuccess {
                    deviceSavedNotice = "Archivo guardado en la ubicación elegida del dispositivo."
                }.onFailure { err ->
                    downloadError = "Error guardando en dispositivo: ${err.message}"
                }
            }
        }
    }

    LaunchedEffect(activePartIndex) {
        val f = pkg.uploadFiles.getOrNull(activePartIndex) ?: return@LaunchedEffect
        statusBanner = "Archivo activo listo: ${f.name}"
    }

    fun exportToDeviceNow(file: File, filename: String, mime: String?) {
        scope.launch {
            runCatching {
                DeviceDownloadExporter.saveFileToDeviceDownloads(context, file, filename, mime)
            }.onSuccess { res ->
                deviceSavedNotice = "Guardado en dispositivo: ${res.displayLocation}"
            }.onFailure { err ->
                downloadError = "No se pudo guardar en Descargas: ${err.message}"
            }
        }
    }

    fun handleCapturedBytes(bytes: ByteArray, fileName: String, mimeType: String? = null) {
        if (latestProcessing) return
        isProcessingDownload = true
        downloadError = null
        deviceSavedNotice = null
        statusBanner = "Procesando descarga (${fileName})..."
        scope.launch {
            val rawDir = File(context.cacheDir, "portal_raw_captures").apply { mkdirs() }
            val resolvedRawName = DeviceDownloadExporter.sanitizeFilename(
                fileName.ifBlank { "documento_traducido" }
            )
            val rawFile = File(rawDir, "${System.currentTimeMillis()}_$resolvedRawName")
            withContext(Dispatchers.IO) {
                rawFile.writeBytes(bytes)
            }
            val finalRawName = DeviceDownloadExporter.resolveFilenameWithExtension(resolvedRawName, mimeType, rawFile)
            rawFallbackFile = rawFile
            rawFallbackName = finalRawName

            val mode = latestDestinationMode
            val baseOutputTitle = if (outputTitle == "WordBridge" || outputTitle.isBlank()) {
                finalRawName.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Documento WordBridge" }
            } else {
                outputTitle
            }
            val resolvedTitle = if (pkg.uploadFiles.size > 1) {
                "$baseOutputTitle (Parte ${latestPartIndex + 1})"
            } else {
                baseOutputTitle
            }

            if (mode == ExternalDownloadDestination.DEVICE_ONLY) {
                val finalized = runCatching {
                    DocumentWebTranslatorEngine.finalizeInteractivePortalDownload(
                        context = context,
                        bytes = bytes,
                        downloadedFileName = finalRawName,
                        pkg = pkg,
                        outputTitle = resolvedTitle,
                        targetLang = targetLang
                    )
                }.getOrNull()
                val fileToExport = finalized?.file ?: rawFile
                val exportName = finalized?.file?.name ?: finalRawName
                val exportMime = DeviceDownloadExporter.guessMimeType(exportName, mimeType)
                savedFilePath = fileToExport.absolutePath
                runCatching {
                    DeviceDownloadExporter.saveFileToDeviceDownloads(context, fileToExport, exportName, exportMime)
                }.onSuccess { res ->
                    isProcessingDownload = false
                    deviceSavedNotice = "Guardado en dispositivo: ${res.displayLocation}"
                    statusBanner = "¡Documento guardado en tu dispositivo!"
                }.onFailure { err ->
                    isProcessingDownload = false
                    downloadError = err.message ?: "No se pudo guardar en el dispositivo."
                }
                return@launch
            }

            runCatching {
                val finalized = DocumentWebTranslatorEngine.finalizeInteractivePortalDownload(
                    context = context,
                    bytes = bytes,
                    downloadedFileName = finalRawName,
                    pkg = pkg,
                    outputTitle = resolvedTitle,
                    targetLang = targetLang
                )
                savedFilePath = finalized.file.absolutePath
                val createdId = onImportFinalized(finalized)
                if (mode == ExternalDownloadDestination.APP_AND_DEVICE) {
                    val exportMime = if (finalized.isPdf) "application/pdf" else "application/epub+zip"
                    val expRes = DeviceDownloadExporter.saveFileToDeviceDownloads(
                        context = context,
                        sourceFile = finalized.file,
                        desiredFilename = finalized.file.name,
                        mimeType = exportMime
                    )
                    deviceSavedNotice = "También guardado en: ${expRes.displayLocation}"
                }
                createdId
            }.onSuccess { createdId ->
                isProcessingDownload = false
                savedBookId = createdId
                statusBanner = if (mode == ExternalDownloadDestination.APP_AND_DEVICE) {
                    "¡Guardado en Kuro y en tu dispositivo!"
                } else {
                    "¡Documento traducido guardado dentro de Kuro!"
                }
            }.onFailure { err ->
                isProcessingDownload = false
                savedFilePath = rawFile.absolutePath
                downloadError = "${err.message ?: "No se pudo convertir para Kuro."} Puedes guardarlo directo en tu dispositivo abajo."
            }
        }
    }

    fun startHttpDownloadCapture(url: String, dlName: String, userAgent: String, mimeType: String?) {
        if (latestProcessing) return
        val wv = webViewRef
        val referer = wv?.url ?: pkg.initialUrl
        val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        statusBanner = "Descargando documento traducido ($dlName)..."
        downloadError = null

        val completedFlag = java.util.concurrent.atomic.AtomicBoolean(false)

        if (wv != null) {
            val httpJs = """
                (async function() {
                  try {
                    var resp = await fetch(${JSONObject.quote(url)}, { credentials: 'include' });
                    if (!resp.ok) throw new Error('HTTP ' + resp.status);
                    var blob = await resp.blob();
                    if (window.__kuroSendBlobToBridge) {
                      await window.__kuroSendBlobToBridge(blob, ${JSONObject.quote(dlName)}, blob.type || ${JSONObject.quote(mimeType ?: "")});
                    }
                  } catch (e) {}
                })();
            """.trimIndent()
            wv.evaluateJavascript(httpJs, null)
        }

        scope.launch(Dispatchers.IO) {
            delay(700L)
            if (!completedFlag.get() && !latestProcessing) {
                val destTmp = File(context.cacheDir, "portal_http_${System.currentTimeMillis()}.tmp")
                val res = runCatching {
                    DeviceDownloadExporter.streamHttpDownloadToFile(
                        urlStr = url,
                        destFile = destTmp,
                        initialCookies = cookies,
                        userAgent = userAgent,
                        referer = referer
                    )
                }
                val streamed = res.getOrNull()
                if (streamed != null && streamed.byteCount >= 64L) {
                    val bytes = runCatching { streamed.file.readBytes() }.getOrNull()
                    runCatching { streamed.file.delete() }
                    if (bytes != null && bytes.size >= 64) {
                        val headStr = bytes.take(128).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
                        if (!headStr.startsWith("<!doctype") && !headStr.startsWith("<html")) {
                            if (completedFlag.compareAndSet(false, true)) {
                                withContext(Dispatchers.Main) {
                                    handleCapturedBytes(bytes, streamed.filename.ifBlank { dlName }, streamed.mimeType ?: mimeType)
                                }
                            }
                            return@launch
                        } else {
                            withContext(Dispatchers.Main) {
                                downloadError = "El servidor devolvió una página web en lugar del archivo traducido. Intenta pulsar descargar nuevamente cuando termine de cargar."
                            }
                        }
                    }
                } else {
                    runCatching { destTmp.delete() }
                    withContext(Dispatchers.Main) {
                        if (!latestProcessing && savedBookId == null && deviceSavedNotice == null) {
                            downloadError = res.exceptionOrNull()?.message
                                ?: "No se pudo descargar el documento desde el servidor."
                        }
                    }
                }
            }
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onDismiss()
        }
    }

    DisposableEffect(pkg) {
        onDispose {
            runCatching { pendingFileChooserCallback?.onReceiveValue(null) }
            pendingFileChooserCallback = null
            runCatching { CookieManager.getInstance().flush() }
            runCatching { chunkAssembler.cleanupAll() }
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgBase,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("in_app_translation_portal_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Portal Toolbar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("portal_close_btn")
                    ) {
                        Icon(Icons.Default.Close, "Cerrar traductor", tint = kuro.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pkg.provider.labelEs,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentUrl.removePrefix("https://"),
                            fontFamily = KuroMonoFont,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            val wv = webViewRef
                            if (wv != null && wv.canGoBack()) wv.goBack()
                        },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = kuro.textSecondary)
                    }
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, "Recargar", tint = kuro.textPrimary)
                    }
                }

                if (pageLoading || isProcessingDownload) {
                    LinearProgressIndicator(
                        color = kuro.accent,
                        trackColor = kuro.bgElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }

                // Active auto-attach status, destination selector & multi-part selector
                Surface(
                    color = kuro.bgCard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AttachFile, null, tint = kuro.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = statusBanner,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (savedBookId != null || deviceSavedNotice != null) kuro.success else kuro.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Text("Guardar en:", style = MaterialTheme.typography.labelSmall, color = kuro.textMuted)
                            ExternalDownloadDestination.entries.forEach { dest ->
                                FilterChip(
                                    selected = destinationMode == dest,
                                    onClick = { destinationMode = dest },
                                    label = { Text(dest.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("portal_dest_${dest.id}")
                                )
                            }
                        }
                        if (pkg.uploadFiles.size > 1) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                pkg.uploadFiles.forEachIndexed { idx, _ ->
                                    FilterChip(
                                        selected = activePartIndex == idx,
                                        onClick = { activePartIndex = idx },
                                        label = {
                                            Text("Parte ${idx + 1}/${pkg.uploadFiles.size}", maxLines = 1, softWrap = false)
                                        },
                                        modifier = Modifier.heightIn(min = 36.dp)
                                    )
                                }
                            }
                        }
                        if (!deviceSavedNotice.isNullOrBlank()) {
                            Text(
                                text = deviceSavedNotice!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.success
                            )
                        }
                        if (!downloadError.isNullOrBlank()) {
                            Text(
                                text = downloadError!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = kuro.danger
                            )
                        }
                    }
                }
                HorizontalDivider(color = kuro.border, thickness = 0.5.dp)

                // Interactive WebView
                Box(modifier = Modifier.weight(1f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                val wv = this
                                webViewRef = wv
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(wv, true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    allowFileAccess = true
                                    allowContentAccess = true
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    userAgentString = HiddenWebViewHost.resolveBrowserUserAgent(ctx)
                                }

                                val portalBridge = object {
                                    @JavascriptInterface
                                    fun onDownloadCaptured(dataUrlOrBase64: String, fileName: String, mimeType: String) {
                                        runCatching {
                                            val pure = dataUrlOrBase64.substringAfter("base64,", dataUrlOrBase64).trim()
                                            val decoded = android.util.Base64.decode(pure, android.util.Base64.DEFAULT)
                                            if (decoded.size >= 32) {
                                                mainHandler.post {
                                                    handleCapturedBytes(decoded, fileName.ifBlank { "translated_document" }, mimeType)
                                                }
                                            }
                                        }.onFailure { err ->
                                            mainHandler.post {
                                                downloadError = "Error leyendo archivo capturado: ${err.message}"
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onDownloadChunkStart(transferId: String, fileName: String, mimeType: String) {
                                        chunkAssembler.start(transferId, fileName, mimeType)
                                        mainHandler.post {
                                            statusBanner = "Recibiendo archivo traducido ($fileName)..."
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onDownloadChunk(transferId: String, base64Chunk: String) {
                                        chunkAssembler.appendChunk(transferId, base64Chunk)
                                    }

                                    @JavascriptInterface
                                    fun onDownloadChunkEnd(transferId: String) {
                                        val res = chunkAssembler.finish(transferId) ?: return
                                        val (tmpFile, fName, fMime) = res
                                        scope.launch(Dispatchers.IO) {
                                            val bytes = runCatching { tmpFile.readBytes() }.getOrNull()
                                            runCatching { tmpFile.delete() }
                                            if (bytes != null && bytes.size >= 32) {
                                                withContext(Dispatchers.Main) {
                                                    handleCapturedBytes(bytes, fName.ifBlank { "translated_document" }, fMime)
                                                }
                                            } else {
                                                withContext(Dispatchers.Main) {
                                                    downloadError = "El archivo descargado está vacío o incompleto."
                                                }
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onHttpUrlTriggered(urlStr: String, suggestedName: String) {
                                        if (urlStr.startsWith("http", ignoreCase = true)) {
                                            mainHandler.post {
                                                startHttpDownloadCapture(
                                                    url = urlStr,
                                                    dlName = suggestedName.ifBlank { "translated_document" },
                                                    userAgent = wv.settings.userAgentString.orEmpty(),
                                                    mimeType = null
                                                )
                                            }
                                        }
                                    }

                                    @JavascriptInterface
                                    fun onDownloadError(msg: String) {
                                        mainHandler.post {
                                            downloadError = msg.ifBlank { "Error al capturar la descarga en la página." }
                                        }
                                    }
                                }
                                addJavascriptInterface(portalBridge, "__kuroInteractive")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: android.os.Message?
                                    ): Boolean {
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val popup = WebView(ctx).apply {
                                            settings.javaScriptEnabled = true
                                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                                                    val targetUrl = req?.url?.toString().orEmpty()
                                                    if (targetUrl.startsWith("http", ignoreCase = true)) {
                                                        mainHandler.post {
                                                            startHttpDownloadCapture(
                                                                url = targetUrl,
                                                                dlName = targetUrl.substringAfterLast('/').substringBefore('?').ifBlank { "translated_document" },
                                                                userAgent = wv.settings.userAgentString.orEmpty(),
                                                                mimeType = null
                                                            )
                                                        }
                                                    }
                                                    mainHandler.post { runCatching { destroy() } }
                                                    return true
                                                }
                                            }
                                            setDownloadListener { dlUrl, ua, disp, mime, _ ->
                                                val fn = DocumentWebTranslatorEngine.extractDispositionFilename(disp)
                                                    ?: dlUrl.substringAfterLast('/').substringBefore('?').ifBlank { "translated_document" }
                                                if (dlUrl.startsWith("http", ignoreCase = true)) {
                                                    mainHandler.post { startHttpDownloadCapture(dlUrl, fn, ua.orEmpty(), mime) }
                                                }
                                                mainHandler.post { runCatching { destroy() } }
                                            }
                                        }
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        val selectedUpload = pkg.uploadFiles.getOrNull(latestPartIndex)
                                            ?: pkg.uploadFiles.firstOrNull()
                                        if (selectedUpload == null) {
                                            pendingFileChooserCallback?.onReceiveValue(null)
                                            pendingFileChooserCallback = filePathCallback
                                            val mimeTypes = fileChooserParams?.acceptTypes
                                                ?.filter { it.isNotBlank() }
                                                ?.takeIf { it.isNotEmpty() }
                                                ?.toTypedArray()
                                                ?: arrayOf("*/*")
                                            runCatching {
                                                manualFilePickerLauncher.launch(mimeTypes)
                                            }.onFailure {
                                                pendingFileChooserCallback = null
                                                filePathCallback?.onReceiveValue(null)
                                            }
                                            return true
                                        }
                                        val contentUri = runCatching {
                                            FileProvider.getUriForFile(
                                                ctx,
                                                "${ctx.packageName}.fileprovider",
                                                selectedUpload
                                            )
                                        }.getOrNull()
                                        if (contentUri != null) {
                                            mainHandler.post {
                                                statusBanner = "Archivo de Kuro cargado automáticamente: ${selectedUpload.name}"
                                            }
                                            filePathCallback?.onReceiveValue(arrayOf(contentUri))
                                        } else {
                                            filePathCallback?.onReceiveValue(null)
                                        }
                                        return true
                                    }
                                }

                                setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                    val dlName = DocumentWebTranslatorEngine.extractDispositionFilename(contentDisposition)
                                        ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "translated_doc" }
                                    when {
                                        url.startsWith("data:", ignoreCase = true) -> {
                                            portalBridge.onDownloadCaptured(url, dlName, mimeType)
                                        }

                                        url.startsWith("blob:", ignoreCase = true) -> {
                                            val js = """
                                                (async function() {
                                                  try {
                                                    var bUrl = ${JSONObject.quote(url)};
                                                    var cached = window.__kuroBlobMap && window.__kuroBlobMap[bUrl];
                                                    var blob = cached || await (await fetch(bUrl)).blob();
                                                    if (window.__kuroSendBlobToBridge) {
                                                      await window.__kuroSendBlobToBridge(blob, ${JSONObject.quote(dlName)}, blob.type || ${JSONObject.quote(mimeType ?: "")});
                                                    } else if (window.__kuroInteractive) {
                                                      window.__kuroInteractive.onDownloadError('Bridge no disponible para leer blob.');
                                                    }
                                                  } catch (e) {
                                                    if (window.__kuroInteractive) window.__kuroInteractive.onDownloadError('No se pudo leer el archivo descargado (blob): ' + String(e));
                                                  }
                                                })();
                                            """.trimIndent()
                                            wv.evaluateJavascript(js, null)
                                        }

                                        url.startsWith("http", ignoreCase = true) -> {
                                            startHttpDownloadCapture(url, dlName, userAgent.orEmpty(), mimeType)
                                        }
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) return true
                                        val lower = reqUrl.lowercase(Locale.ROOT)
                                        val isTranslateFileEndpoint = lower.contains("translate.googleusercontent.com/translate_f") ||
                                            Regex("""\.(epub|pdf|docx|doc|odt|cbz|cbr|txt)(\?|$)""").containsMatchIn(lower)
                                        if (isTranslateFileEndpoint) {
                                            val dlName = reqUrl.substringAfterLast('/').substringBefore('?').ifBlank { "translated_document" }
                                            startHttpDownloadCapture(reqUrl, dlName, wv.settings.userAgentString.orEmpty(), null)
                                            return true
                                        }
                                        return false
                                    }

                                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                        if (!adGuardEnabled) return null
                                        val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                                        return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                        } else null
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        pageLoading = true
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        view?.evaluateJavascript(
                                            DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("__kuroInteractive"),
                                            null
                                        )
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        pageLoading = false
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        runCatching { CookieManager.getInstance().flush() }
                                        view?.evaluateJavascript(
                                            DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("__kuroInteractive"),
                                            null
                                        )
                                    }

                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        view?.evaluateJavascript(
                                            DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("__kuroInteractive"),
                                            null
                                        )
                                    }
                                }

                                loadUrl(pkg.initialUrl)
                            }
                        }
                    )
                }

                // Bottom Completion / Device Save Banner
                val openableId = savedBookId
                val exportablePath = savedFilePath ?: rawFallbackFile?.absolutePath
                if (openableId != null || !exportablePath.isNullOrBlank()) {
                    HorizontalDivider(color = kuro.border, thickness = 0.5.dp)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CheckCircle, null, tint = if (openableId != null || deviceSavedNotice != null) kuro.success else kuro.accent)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        openableId != null -> "¡Traducción lista en Kuro!"
                                        deviceSavedNotice != null -> "¡Guardado en tu dispositivo!"
                                        else -> "Archivo capturado"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = kuro.textPrimary
                                )
                                Text(
                                    text = File(exportablePath.orEmpty()).name.ifBlank { rawFallbackName ?: outputTitle },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kuro.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (openableId != null) {
                                Button(
                                    onClick = { onOpenInKuro(openableId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = kuro.success),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("portal_open_in_kuro_btn")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir en Kuro", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        if (!exportablePath.isNullOrBlank() && File(exportablePath).exists()) {
                            val exportFile = File(exportablePath)
                            val exportDisplayName = rawFallbackName?.takeIf { openableId == null } ?: exportFile.name
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        exportToDeviceNow(
                                            file = exportFile,
                                            filename = exportDisplayName,
                                            mime = DeviceDownloadExporter.guessMimeType(exportDisplayName)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("portal_save_device_btn")
                                ) {
                                    Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Guardar en dispositivo", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { safExportLauncher.launch(exportDisplayName) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("portal_save_saf_btn")
                                ) {
                                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Elegir carpeta", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
