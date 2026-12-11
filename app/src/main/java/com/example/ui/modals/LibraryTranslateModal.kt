package com.example.ui.modals

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.example.data.web.BackgroundBookTask
import com.example.data.web.BackgroundTaskKind
import com.example.data.web.BackgroundTaskStatus
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    var outputNameEdited by remember { mutableStateOf(false) }
    var outputDisplayName by remember(manga.id, settings.webTranslationTargetLang) {
        val initLang = (settings.webTranslationTargetLang.takeIf { it != "auto" && it.isNotBlank() } ?: "es").uppercase(Locale.ROOT)
        mutableStateOf("${manga.title} ($initLang)")
    }
    var exportTreeUri by remember { mutableStateOf<String?>(null) }
    var showApiConfig by remember { mutableStateOf(false) }

    var libreUrlInput by remember(settings.libreTranslateUrl) {
        mutableStateOf(settings.libreTranslateUrl.ifBlank { "https://libretranslate.com" })
    }
    var libreKeyInput by remember(settings.libreTranslateApiKey) {
        mutableStateOf(settings.libreTranslateApiKey)
    }
    var deeplKeyInput by remember(settings.deeplApiKey) {
        mutableStateOf(settings.deeplApiKey)
    }
    var googleKeyInput by remember(settings.googleCloudTranslateKey) {
        mutableStateOf(settings.googleCloudTranslateKey)
    }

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
        val dest = File(workDir, "src_${manga.id}.$formatExt")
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
        dest
    }

    fun persistProviderInputs(provider: DocumentTranslationProvider) {
        onUpdateSettings { st ->
            st.copy(
                translatorProviderId = provider.id,
                libreTranslateUrl = libreUrlInput.trim().ifBlank { "https://libretranslate.com" },
                libreTranslateApiKey = libreKeyInput.trim(),
                deeplApiKey = deeplKeyInput.trim(),
                googleCloudTranslateKey = googleKeyInput.trim()
            )
        }
    }

    fun validateProviderReady(provider: DocumentTranslationProvider): String? {
        return when (provider) {
            DocumentTranslationProvider.KURO_AUTO -> null
            DocumentTranslationProvider.LIBRETRANSLATE -> {
                if (libreUrlInput.trim().isBlank()) "Indica la URL de tu servidor LibreTranslate." else null
            }
            DocumentTranslationProvider.DEEPL_API -> {
                if (deeplKeyInput.trim().isBlank()) "Introduce tu clave API de DeepL para traducir." else null
            }
            DocumentTranslationProvider.GOOGLE_CLOUD -> {
                if (googleKeyInput.trim().isBlank()) "Introduce tu clave API de Google Cloud Translation." else null
            }
        }
    }

    fun launchInternalTranslation() {
        val errMsg = validateProviderReady(selectedProvider)
        if (errMsg != null) {
            prepError = errMsg
            showApiConfig = true
            return
        }
        prepError = null
        localActionFeedback = null
        persistProviderInputs(selectedProvider)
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
                            text = "Traductor Interno de Documentos",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "${manga.title} · ${manga.format.name}",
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
                    // Honest explanation of internal architecture (replaces external webviews)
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
                                text = "Proceso 100% interno en Kuro: los portales web externos (Google Docs / WordBridge) requieren navegador y CAPTCHA. Kuro envía bloques directamente al servicio configurado, genera el ${formatExt.uppercase(Locale.ROOT)} localmente y lo importa sin salir de la app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = kuro.textSecondary
                            )
                        }
                    }

                    // Active / Recent Translation Monitor Card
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
                                        text = if (hasMeasurableProgress) {
                                            "Secciones: ${activeTask.completedUnits}/${activeTask.totalUnits}"
                                        } else {
                                            "Servicio: ${DocumentTranslationProvider.fromId(activeTask.translationProviderId).labelEs}"
                                        },
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                    Text(
                                        text = "Transcurrido: ${formatDurationShort(elapsed)}",
                                        fontFamily = KuroMonoFont,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = kuro.textMuted
                                    )
                                }

                                // Stage indicators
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

                                if (!activeTask.translationOutputPath.isNullOrBlank()) {
                                    val outFile = File(activeTask.translationOutputPath)
                                    Surface(
                                        color = kuro.bgElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(10.dp)
                                        ) {
                                            Text(
                                                text = "Recepción: ${if (outFile.exists()) "Archivo listo (${formatBytesCompact(outFile.length())})" else "Pendiente"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (outFile.exists()) kuro.success else kuro.textSecondary
                                            )
                                            Text(
                                                text = "Importación a Kuro: ${if (!activeTask.createdMangaId.isNullOrBlank()) "Importado en Biblioteca" else if (activeTask.translationAutoImport) "En proceso / pendiente" else "Solo archivo local"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textSecondary
                                            )
                                            Text(
                                                text = "Ruta: ${activeTask.translationOutputPath}",
                                                fontFamily = KuroMonoFont,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = kuro.textMuted
                                            )
                                        }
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
                                                Text("Reintentar guardado/importación", color = kuro.accent, maxLines = 1, softWrap = false)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Servicio de traducción", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                        TextButton(
                            onClick = { showApiConfig = !showApiConfig },
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Default.Key, null, tint = kuro.accent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showApiConfig) "Ocultar claves" else "Configurar API", color = kuro.accent)
                        }
                    }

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
                        text = selectedProvider.descriptionEs,
                        style = MaterialTheme.typography.bodySmall,
                        color = kuro.textMuted
                    )

                    if (showApiConfig || selectedProvider != DocumentTranslationProvider.KURO_AUTO) {
                        Surface(
                            color = kuro.bgCard,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, kuro.border, RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                when (selectedProvider) {
                                    DocumentTranslationProvider.LIBRETRANSLATE -> {
                                        OutlinedTextField(
                                            value = libreUrlInput,
                                            onValueChange = { libreUrlInput = it },
                                            label = { Text("URL servidor LibreTranslate") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedTextField(
                                            value = libreKeyInput,
                                            onValueChange = { libreKeyInput = it },
                                            label = { Text("API Key (opcional según servidor)") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    DocumentTranslationProvider.DEEPL_API -> {
                                        OutlinedTextField(
                                            value = deeplKeyInput,
                                            onValueChange = { deeplKeyInput = it },
                                            label = { Text("Clave API DeepL (Free :fx o Pro)") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    DocumentTranslationProvider.GOOGLE_CLOUD -> {
                                        OutlinedTextField(
                                            value = googleKeyInput,
                                            onValueChange = { googleKeyInput = it },
                                            label = { Text("Clave API Google Cloud Translation v2") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    DocumentTranslationProvider.KURO_AUTO -> {
                                        Text(
                                            text = "Kuro Directo funciona automáticamente sin clave API ni cuentas externas.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                }
                                if (selectedProvider != DocumentTranslationProvider.KURO_AUTO) {
                                    OutlinedButton(
                                        onClick = {
                                            persistProviderInputs(selectedProvider)
                                            localActionFeedback = "Configuración de ${selectedProvider.labelEs} guardada."
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Guardar credenciales en Ajustes")
                                    }
                                }
                            }
                        }
                    }

                    // 2. Output Name & Series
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

                    // 3. Destination & Safety Switches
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
                                    Text("Importar automáticamente a Biblioteca Kuro", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        "También guarda siempre el archivo en kuro_translations/",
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
                                    Text("Conservar documento original intacto", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        if (keepOriginal) "El libro original nunca se borra ni reemplaza."
                                        else "Solo se eliminará tras validar e importar el traducido.",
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
                    val alreadyRunning = activeTask?.status == BackgroundTaskStatus.RUNNING || activeTask?.status == BackgroundTaskStatus.QUEUED
                    Button(
                        enabled = !isMaterializingSource && !alreadyRunning,
                        onClick = ::launchInternalTranslation,
                        colors = ButtonDefaults.buttonColors(containerColor = kuro.accent),
                        modifier = Modifier
                            .weight(1.7f)
                            .heightIn(min = 48.dp)
                            .testTag("lib_translate_start_btn")
                    ) {
                        if (isMaterializingSource) {
                            CircularProgressIndicator(color = kuro.bgBase, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Default.Translate, null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (alreadyRunning) "Traducción en curso..." else "Traducir ahora",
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
