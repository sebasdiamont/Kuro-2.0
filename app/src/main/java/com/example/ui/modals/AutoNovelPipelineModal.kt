package com.example.ui.modals

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AppSettings
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.MangaItem
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.parser.FileParserService
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.system.KuroDiagnostics
import com.example.data.web.DeviceDownloadExporter
import com.example.data.web.DocumentWebTranslatorEngine
import com.example.data.web.NovelAcquisitionSource
import com.example.data.web.NovelEpubAcquisitionResult
import com.example.data.web.WpDownloaderService
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class PipelinePhase {
    INPUT,
    ACQUIRING_EPUB,
    TRANSLATING_INTERNAL,
    REBUILDING_EPUB,
    COMPLETED,
    FAILED
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoNovelPipelineModal(
    initialUrl: String,
    settings: AppSettings,
    repository: KuroRepository,
    offlineStatusStore: OfflineStatusStore,
    onOriginalSaved: (MangaItem) -> Unit,
    onTranslatedCreated: (MangaItem) -> Unit,
    onReadCreated: (MangaItem) -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var novelUrl by remember { mutableStateOf(initialUrl.ifBlank { "" }) }
    var targetLang by remember {
        mutableStateOf(settings.webTranslationTargetLang.takeIf { it != "auto" && it.isNotBlank() } ?: "es")
    }
    var preferredSource by remember { mutableStateOf(NovelAcquisitionSource.AUTO_WPD_PRIORITY) }
    var translateEnabled by remember { mutableStateOf(true) }
    var selectedProvider by remember(settings.translatorProviderId) {
        mutableStateOf(DocumentTranslationProvider.fromId(settings.translatorProviderId))
    }

    var phase by remember { mutableStateOf(PipelinePhase.INPUT) }
    var statusText by remember { mutableStateOf("") }
    var progressRatio by remember { mutableFloatStateOf(0f) }
    var errorText by remember { mutableStateOf<String?>(null) }

    var acquired by remember { mutableStateOf<NovelEpubAcquisitionResult?>(null) }
    var savedOriginalItem by remember { mutableStateOf<MangaItem?>(null) }
    var builtTranslatedItem by remember { mutableStateOf<MangaItem?>(null) }
    var exportNotice by remember { mutableStateOf<String?>(null) }

    val safCreateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { destUri ->
        val srcPath = (builtTranslatedItem ?: savedOriginalItem)?.internalFilePath
        if (destUri != null && !srcPath.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    DeviceDownloadExporter.saveFileToSafUri(context, File(srcPath), destUri)
                }.onSuccess {
                    exportNotice = "EPUB guardado en la carpeta elegida del dispositivo."
                }.onFailure { err ->
                    exportNotice = "No se pudo exportar: ${err.message}"
                }
            }
        }
    }

    fun startPipeline() {
        val rawInput = novelUrl.trim()
        if (rawInput.isBlank() || (!rawInput.contains('.') && !rawInput.startsWith("http", ignoreCase = true))) {
            errorText = "Introduce un enlace válido (ejemplo: https://www.wattpad.com/story/...)"
            return
        }
        val urlClean = if (rawInput.startsWith("http://", true) || rawInput.startsWith("https://", true)) {
            rawInput
        } else {
            "https://$rawInput"
        }
        novelUrl = urlClean
        errorText = null
        phase = PipelinePhase.ACQUIRING_EPUB
        progressRatio = 0f
        statusText = "Identificando plataforma y descargando capítulos..."
        builtTranslatedItem = null

        scope.launch {
            var stagingEpub: File? = null
            try {
                val acq = WpDownloaderService.acquireNovelAsValidatedEpub(
                    context = context,
                    repository = repository,
                    novelUrl = urlClean,
                    seriesId = null,
                    adGuardEnabled = settings.adGuardDnsEnabled,
                    preferredSource = preferredSource,
                    onStatus = { msg -> statusText = msg }
                )
                acquired = acq
                if (acq.epubFile.absolutePath.contains("kuro_novel_pipeline")) {
                    stagingEpub = acq.epubFile
                }

                statusText = "Guardando versión original validada (${acq.chapters.size} cap.)..."
                val originalManga = repository.importValidatedEpubFromWeb(
                    sourceEpubFile = acq.epubFile,
                    title = acq.title,
                    author = acq.author,
                    summary = acq.summary,
                    sourceUrl = urlClean,
                    seriesId = null,
                    coverBytesOverride = acq.coverBytes
                )
                if (acq.isComplete) {
                    offlineStatusStore.recordComplete(originalManga.id, originalManga.pageCount, urlClean)
                } else {
                    offlineStatusStore.recordPartial(
                        mangaId = originalManga.id,
                        savedUnits = acq.chapters.size,
                        expectedUnits = acq.expectedChapterCount,
                        failedItems = emptyList(),
                        sourceUrl = urlClean,
                        lastError = acq.warningMessage ?: "Capítulos parciales"
                    )
                }
                savedOriginalItem = originalManga
                onOriginalSaved(originalManga)

                if (!translateEnabled) {
                    builtTranslatedItem = originalManga
                    phase = PipelinePhase.COMPLETED
                    statusText = "EPUB original validado y guardado (${acq.sourceUsed})."
                    return@launch
                }

                phase = PipelinePhase.TRANSLATING_INTERNAL
                progressRatio = 0f
                statusText = "Traduciendo ${acq.chapters.size} capítulos de forma invisible con ${selectedProvider.labelEs}..."
                val translatedTitle = "${acq.title} (${targetLang.uppercase()})"
                val sourceForTranslation = originalManga.internalFilePath?.let { File(it) }?.takeIf { it.exists() } ?: acq.epubFile
                val translatedRes = DocumentWebTranslatorEngine.translateEpubInvisible(
                    context = context,
                    sourceEpub = sourceForTranslation,
                    outputTitle = translatedTitle,
                    author = acq.author,
                    summary = acq.summary,
                    sourceLang = "auto",
                    targetLang = targetLang,
                    provider = selectedProvider,
                    adGuardEnabled = settings.adGuardDnsEnabled,
                    onStatus = { msg, done, tot ->
                        statusText = msg
                        if (tot > 0) {
                            progressRatio = (done.toFloat() / tot.toFloat()).coerceIn(0f, 1f)
                        }
                    }
                )

                phase = PipelinePhase.REBUILDING_EPUB
                statusText = "Guardando y validando EPUB traducido..."
                val created = repository.createNovelEpubFromWeb(
                    title = translatedTitle,
                    author = translatedRes.author,
                    summary = translatedRes.summary,
                    sourceUrl = "",
                    seriesId = null,
                    chapters = translatedRes.chapters,
                    coverBytesOverride = translatedRes.coverBytes
                )
                val valid = withContext(Dispatchers.IO) {
                    FileParserService.openEpubSession(context, created)?.chapters?.isNotEmpty() == true
                }
                if (!valid) error("El EPUB traducido no superó la validación offline.")
                offlineStatusStore.recordComplete(created.id, created.pageCount, urlClean)
                builtTranslatedItem = created
                onTranslatedCreated(created)
                phase = PipelinePhase.COMPLETED
                statusText = "EPUB traducido listo y guardado (${created.pageCount} cap.)."
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_novel_pipeline", "PIPELINE_INTERNAL", t)
                errorText = t.message?.takeIf { it.isNotBlank() } ?: cat.userMessage
                phase = PipelinePhase.FAILED
            } finally {
                stagingEpub?.let { f -> runCatching { f.delete() } }
            }
        }
    }

    fun retryTranslationFromSavedOriginal(overrideProvider: DocumentTranslationProvider) {
        val original = savedOriginalItem ?: return
        val sourceFile = original.internalFilePath?.let { File(it) }?.takeIf { it.exists() } ?: return
        selectedProvider = overrideProvider
        errorText = null
        phase = PipelinePhase.TRANSLATING_INTERNAL
        progressRatio = 0f
        statusText = "Reintentando traducción con ${overrideProvider.labelEs}..."
        scope.launch {
            try {
                val translatedTitle = "${original.title} (${targetLang.uppercase()})"
                val translatedRes = DocumentWebTranslatorEngine.translateEpubInvisible(
                    context = context,
                    sourceEpub = sourceFile,
                    outputTitle = translatedTitle,
                    author = original.author,
                    summary = original.description,
                    sourceLang = "auto",
                    targetLang = targetLang,
                    provider = overrideProvider,
                    adGuardEnabled = settings.adGuardDnsEnabled,
                    onStatus = { msg, done, tot ->
                        statusText = msg
                        if (tot > 0) progressRatio = (done.toFloat() / tot.toFloat()).coerceIn(0f, 1f)
                    }
                )
                phase = PipelinePhase.REBUILDING_EPUB
                statusText = "Guardando y validando EPUB traducido..."
                val created = repository.createNovelEpubFromWeb(
                    title = translatedTitle,
                    author = translatedRes.author,
                    summary = translatedRes.summary,
                    sourceUrl = "",
                    seriesId = null,
                    chapters = translatedRes.chapters,
                    coverBytesOverride = translatedRes.coverBytes
                )
                val valid = withContext(Dispatchers.IO) {
                    FileParserService.openEpubSession(context, created)?.chapters?.isNotEmpty() == true
                }
                if (!valid) error("El EPUB traducido no superó la validación offline.")
                offlineStatusStore.recordComplete(created.id, created.pageCount, novelUrl)
                builtTranslatedItem = created
                onTranslatedCreated(created)
                phase = PipelinePhase.COMPLETED
                statusText = "EPUB traducido listo y guardado (${created.pageCount} cap.)."
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_novel_pipeline", "PIPELINE_RETRY_TRANSLATE", t)
                errorText = t.message?.takeIf { it.isNotBlank() } ?: cat.userMessage
                phase = PipelinePhase.FAILED
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (phase != PipelinePhase.ACQUIRING_EPUB &&
                phase != PipelinePhase.TRANSLATING_INTERNAL &&
                phase != PipelinePhase.REBUILDING_EPUB
            ) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(12.dp)
                .border(1.dp, kuro.border, RoundedCornerShape(20.dp))
                .testTag("auto_novel_pipeline_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = kuro.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Novela Automática (Enlace -> EPUB)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            "WP Downloader / Extractor Kuro · Traducción invisible en la app",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("auto_novel_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textMuted)
                    }
                }
                HorizontalDivider(color = kuro.border)

                when (phase) {
                    PipelinePhase.INPUT -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            OutlinedTextField(
                                value = novelUrl,
                                onValueChange = { novelUrl = it; errorText = null },
                                label = { Text("Enlace de la novela (Wattpad, WebNovel, AO3...)") },
                                placeholder = { Text("https://www.wattpad.com/story/...") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auto_novel_url_input")
                            )

                            Text("Fuente de descarga", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NovelAcquisitionSource.entries.forEach { src ->
                                    FilterChip(
                                        selected = preferredSource == src,
                                        onClick = { preferredSource = src },
                                        label = {
                                            Text(src.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        },
                                        modifier = Modifier.testTag("auto_novel_src_${src.id}")
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(kuro.bgCard)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Traducir novela en la app", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        "Proceso invisible en Kuro con Google Translator (Documentos) o WordBridge, guardado directo en tu biblioteca.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary
                                    )
                                }
                                Switch(
                                    checked = translateEnabled,
                                    onCheckedChange = { translateEnabled = it },
                                    modifier = Modifier.testTag("auto_novel_translate_switch")
                                )
                            }

                            if (translateEnabled) {
                                Text("Motor de traducción", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    DocumentTranslationProvider.entries.forEach { prov ->
                                        FilterChip(
                                            selected = selectedProvider == prov,
                                            onClick = { selectedProvider = prov },
                                            label = { Text(prov.labelEs, maxLines = 1, softWrap = false) }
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
                                            onClick = { targetLang = opt.code },
                                            label = { Text(opt.labelEs) },
                                            modifier = Modifier.testTag("auto_novel_lang_${opt.code}")
                                        )
                                    }
                                }
                            }

                            if (!errorText.isNullOrBlank()) {
                                Text(errorText!!, color = kuro.danger, style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Cancelar", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = ::startPipeline,
                                modifier = Modifier
                                    .weight(1.6f)
                                    .heightIn(min = 48.dp)
                                    .testTag("auto_novel_start_btn")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Iniciar proceso", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    PipelinePhase.ACQUIRING_EPUB,
                    PipelinePhase.TRANSLATING_INTERNAL,
                    PipelinePhase.REBUILDING_EPUB -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(48.dp))
                                Text(
                                    text = statusText.ifBlank { "Procesando..." },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = kuro.textPrimary
                                )
                                if (phase == PipelinePhase.TRANSLATING_INTERNAL && progressRatio > 0f) {
                                    LinearProgressIndicator(
                                        progress = { progressRatio },
                                        modifier = Modifier.fillMaxWidth(0.8f),
                                        color = kuro.accent
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(0.8f),
                                        color = kuro.accent
                                    )
                                }
                            }
                        }
                    }

                    PipelinePhase.COMPLETED -> {
                        val finalItem = builtTranslatedItem
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = kuro.success, modifier = Modifier.size(56.dp))
                            Text("Proceso completado", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(statusText, style = MaterialTheme.typography.bodyMedium, color = kuro.textSecondary)
                            if (savedOriginalItem != null && builtTranslatedItem != null && savedOriginalItem?.id != builtTranslatedItem?.id) {
                                Text(
                                    "Original conservado: ${savedOriginalItem!!.title} (${savedOriginalItem!!.chapters.size} cap.)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.accent
                                )
                            }
                            if (acquired?.warningMessage != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(kuro.warning.copy(alpha = 0.14f))
                                        .padding(10.dp)
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = kuro.warning)
                                    Text(acquired!!.warningMessage!!, style = MaterialTheme.typography.bodySmall, color = kuro.warning)
                                }
                            }
                            if (!exportNotice.isNullOrBlank()) {
                                Text(exportNotice!!, style = MaterialTheme.typography.bodySmall, color = kuro.success)
                            }
                            Spacer(Modifier.weight(1f))
                            if (finalItem != null && !finalItem.internalFilePath.isNullOrBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = {
                                            val src = File(finalItem.internalFilePath!!)
                                            val fname = finalItem.originalFilename.ifBlank { "${finalItem.title}.epub" }
                                            scope.launch {
                                                runCatching {
                                                    DeviceDownloadExporter.saveFileToDeviceDownloads(context, src, fname, "application/epub+zip")
                                                }.onSuccess { res ->
                                                    exportNotice = "Guardado en dispositivo: ${res.displayLocation}"
                                                }.onFailure { err ->
                                                    exportNotice = "Error al guardar: ${err.message}"
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("auto_novel_export_device_btn")
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("En dispositivo (.epub)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val fname = finalItem.originalFilename.ifBlank { "${finalItem.title}.epub" }
                                            safCreateLauncher.launch(DeviceDownloadExporter.sanitizeFilename(fname, "novela.epub"))
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("auto_novel_export_saf_btn")
                                    ) {
                                        Text("Elegir carpeta", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cerrar", maxLines = 1, softWrap = false)
                                }
                                if (finalItem != null) {
                                    Button(
                                        onClick = { onReadCreated(finalItem) },
                                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("auto_novel_read_result_btn")
                                    ) {
                                        Text("Leer ahora", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    PipelinePhase.FAILED -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = kuro.danger, modifier = Modifier.size(52.dp))
                            Text("El proceso se detuvo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(errorText ?: "Error inesperado", style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                            if (savedOriginalItem != null) {
                                Text(
                                    "Tu EPUB original se guardó en la biblioteca para que no pierdas el trabajo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            if (savedOriginalItem != null) {
                                Button(
                                    onClick = { retryTranslationFromSavedOriginal(DocumentTranslationProvider.GOOGLE_DOCS) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("auto_novel_retry_google_btn")
                                ) {
                                    Icon(Icons.Default.Translate, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar solo traducción (Google Translator)", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (onOpenInBrowser != null && novelUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val clean = novelUrl.trim().let {
                                            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
                                        }
                                        onDismiss()
                                        onOpenInBrowser(clean)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_novel_open_browser_btn")
                                ) {
                                    Icon(Icons.Default.Language, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir enlace en Navegador Web", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cerrar", maxLines = 1, softWrap = false)
                                }
                                Button(onClick = ::startPipeline, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
