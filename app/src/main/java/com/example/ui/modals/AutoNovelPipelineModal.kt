package com.example.ui.modals

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.data.model.MangaItem
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.DocxConverter
import com.example.data.web.DocxGenerationBatchResult
import com.example.data.web.NovelAcquisitionSource
import com.example.data.web.NovelEpubAcquisitionResult
import com.example.data.web.WpDownloaderService
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private enum class PipelinePhase {
    INPUT,
    ACQUIRING_EPUB,
    TRANSLATE_WEB_DOCS,
    REBUILDING_EPUB,
    COMPLETED,
    FAILED
}

private enum class DocsTranslateProvider(val label: String, val baseUrl: String) {
    GOOGLE_DOCS("Google Translate Docs", "https://translate.google.com/?op=docs"),
    WORDBRIDGE("WordBridge (Respaldo)", "https://wordbridge-traduction.lovable.app/#")
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun AutoNovelPipelineModal(
    initialUrl: String,
    defaultTargetLang: String,
    adGuardEnabled: Boolean,
    cleanIntermediateDocxDefault: Boolean,
    repository: KuroRepository,
    offlineStatusStore: OfflineStatusStore,
    onOriginalSaved: (MangaItem) -> Unit,
    onTranslatedCreated: (MangaItem) -> Unit,
    onReadCreated: (MangaItem) -> Unit,
    onFallbackKuroChunkTranslate: (NovelEpubAcquisitionResult, String) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var novelUrl by remember { mutableStateOf(initialUrl.ifBlank { "" }) }
    var targetLang by remember { mutableStateOf(defaultTargetLang.takeIf { it != "auto" } ?: "es") }
    var preferredSource by remember { mutableStateOf(NovelAcquisitionSource.AUTO_WPD_PRIORITY) }
    var translateEnabled by remember { mutableStateOf(true) }
    var deleteIntermediateDocx by remember { mutableStateOf(cleanIntermediateDocxDefault) }

    var phase by remember { mutableStateOf(PipelinePhase.INPUT) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    var acquired by remember { mutableStateOf<NovelEpubAcquisitionResult?>(null) }
    var savedOriginalItem by remember { mutableStateOf<MangaItem?>(null) }
    var docxBatch by remember { mutableStateOf<DocxGenerationBatchResult?>(null) }
    var currentPartIndex by remember { mutableIntStateOf(0) }
    val translatedDocxFiles = remember { mutableStateListOf<File>() }

    var selectedProvider by remember { mutableStateOf(DocsTranslateProvider.GOOGLE_DOCS) }
    var wordBridgeReachable by remember { mutableStateOf<Boolean?>(null) }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var webPageHint by remember { mutableStateOf("Cargando traductor de documentos...") }
    var builtTranslatedItem by remember { mutableStateOf<MangaItem?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    val manualDocxPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val outDir = File(context.filesDir, "kuro_novel_pipeline/translated").apply { mkdirs() }
                val dest = File(outDir, "manual_part_${currentPartIndex + 1}_${System.currentTimeMillis()}.docx")
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { output -> input.copyTo(output) }
                    } ?: error("No se pudo leer el archivo seleccionado.")
                    if (!DocxConverter.validateDocxFile(dest)) {
                        dest.delete()
                        error("El archivo seleccionado no es un .docx válido.")
                    }
                }
                translatedDocxFiles.add(dest)
                val totalParts = docxBatch?.docxFiles?.size ?: 1
                if (translatedDocxFiles.size < totalParts) {
                    currentPartIndex = translatedDocxFiles.size
                    activeWebView?.reload()
                } else {
                    phase = PipelinePhase.REBUILDING_EPUB
                    statusText = "Reconstruyendo EPUB traducido..."
                }
            }.onFailure { err ->
                errorText = err.message ?: "Error al importar DOCX."
            }
        }
    }

    fun startPipeline() {
        val urlClean = novelUrl.trim()
        if (!urlClean.startsWith("http://", true) && !urlClean.startsWith("https://", true)) {
            errorText = "Introduce un enlace válido que empiece por http:// o https://"
            return
        }
        errorText = null
        phase = PipelinePhase.ACQUIRING_EPUB
        statusText = "Identificando plataforma y preparando descarga..."
        translatedDocxFiles.clear()
        currentPartIndex = 0
        builtTranslatedItem = null

        scope.launch {
            try {
                val acq = WpDownloaderService.acquireNovelAsValidatedEpub(
                    context = context,
                    repository = repository,
                    novelUrl = urlClean,
                    seriesId = null,
                    adGuardEnabled = adGuardEnabled,
                    preferredSource = preferredSource,
                    onStatus = { msg -> statusText = msg }
                )
                acquired = acq

                statusText = "Guardando versión original validada (${acq.chapters.size} cap.)..."
                val originalManga = repository.createNovelEpubFromWeb(
                    title = acq.title,
                    author = acq.author,
                    summary = acq.summary,
                    sourceUrl = urlClean,
                    seriesId = null,
                    chapters = acq.chapters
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

                statusText = "Convirtiendo EPUB a documento DOCX estructurado..."
                val docxWorkDir = File(context.filesDir, "kuro_novel_pipeline/docx_${System.currentTimeMillis()}")
                val genResult = withContext(Dispatchers.IO) {
                    DocxConverter.generateDocxBatchesFromChapters(
                        outputDir = docxWorkDir,
                        baseName = acq.title,
                        title = acq.title,
                        author = acq.author,
                        summary = acq.summary,
                        coverBytes = acq.coverBytes,
                        chapters = acq.chapters
                    )
                }
                docxBatch = genResult

                // Probe WordBridge backup reachability silently so UI shows real status
                launch(Dispatchers.IO) {
                    val reachable = runCatching {
                        val c = (URL(DocsTranslateProvider.WORDBRIDGE.baseUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 4_000
                            readTimeout = 4_000
                            requestMethod = "HEAD"
                        }
                        try { c.responseCode in 200..405 } finally { c.disconnect() }
                    }.getOrDefault(false)
                    wordBridgeReachable = reachable
                }

                phase = PipelinePhase.TRANSLATE_WEB_DOCS
                statusText = if (genResult.wasSplitBySizeLimit) {
                    "Documento dividido limpiamente en ${genResult.docxFiles.size} bloques por límite de tamaño."
                } else {
                    "DOCX completo generado (${genResult.totalChapters} cap.). Listo para Google Translate Docs."
                }
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_novel_pipeline", "ACQUIRE_OR_CONVERT", t)
                errorText = cat.userMessage
                phase = PipelinePhase.FAILED
            }
        }
    }

    fun launchRebuildFromTranslatedDocx() {
        val acq = acquired ?: return
        phase = PipelinePhase.REBUILDING_EPUB
        statusText = "Analizando marcadores estructurales y reconstruyendo EPUB traducido..."
        scope.launch {
            try {
                val created = withContext(Dispatchers.IO) {
                    DocxConverter.rebuildTranslatedEpubFromDocx(
                        context = context,
                        docxFiles = translatedDocxFiles.toList(),
                        title = acq.title,
                        author = acq.author,
                        summary = acq.summary,
                        sourceUrl = novelUrl.trim(),
                        seriesId = null,
                        targetLang = targetLang,
                        originalCoverBytes = acq.coverBytes,
                        expectedChapterCount = acq.chapters.size
                    )
                }
                repository.saveManga(created)
                val valid = withContext(Dispatchers.IO) {
                    com.example.data.parser.FileParserService.openEpubSession(context, created)?.chapters?.isNotEmpty() == true
                }
                if (!valid) {
                    error("El EPUB reconstruido falló la comprobación offline.")
                }
                if (created.chapters.size >= acq.chapters.size) {
                    offlineStatusStore.recordComplete(created.id, created.pageCount, novelUrl.trim())
                } else {
                    offlineStatusStore.recordPartial(
                        mangaId = created.id,
                        savedUnits = created.chapters.size,
                        expectedUnits = acq.chapters.size,
                        failedItems = emptyList(),
                        sourceUrl = novelUrl.trim(),
                        lastError = "Capítulos reconstruidos: ${created.chapters.size}/${acq.chapters.size}"
                    )
                }
                if (deleteIntermediateDocx) {
                    withContext(Dispatchers.IO) {
                        docxBatch?.docxFiles?.forEach { runCatching { it.delete() } }
                        translatedDocxFiles.forEach { runCatching { it.delete() } }
                    }
                }
                builtTranslatedItem = created
                onTranslatedCreated(created)
                phase = PipelinePhase.COMPLETED
                statusText = "EPUB traducido validado y guardado (${created.chapters.size} cap.)."
            } catch (t: Throwable) {
                val cat = KuroDiagnostics.recordError("auto_novel_pipeline", "REBUILD_EPUB", t)
                errorText = cat.userMessage
                phase = PipelinePhase.FAILED
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (phase != PipelinePhase.ACQUIRING_EPUB && phase != PipelinePhase.REBUILDING_EPUB) onDismiss()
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
                // Header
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
                            "WP Downloader (wpd.my) · DOCX · Google Translate Docs",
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

                            Text(
                                "Fuente de descarga",
                                style = MaterialTheme.typography.labelLarge,
                                color = kuro.textPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NovelAcquisitionSource.entries.forEach { src ->
                                    FilterChip(
                                        selected = preferredSource == src,
                                        onClick = { preferredSource = src },
                                        label = {
                                            Text(
                                                src.label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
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
                                    Text("Traducir novela automáticamente", fontWeight = FontWeight.SemiBold, color = kuro.textPrimary)
                                    Text(
                                        "Genera DOCX y usa translate.google.com/?op=docs (WordBridge como respaldo)",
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

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgCard)
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        "Limpiar archivos DOCX temporales tras validar EPUB final",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = deleteIntermediateDocx,
                                        onCheckedChange = { deleteIntermediateDocx = it }
                                    )
                                }
                            }

                            if (!errorText.isNullOrBlank()) {
                                Text(errorText!!, color = kuro.danger, style = MaterialTheme.typography.bodySmall)
                            }

                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Flujo automático Kuro:", style = MaterialTheme.typography.labelLarge, color = kuro.accent)
                                    Text("1. Prioriza WP Downloader (wpd.my) para generar y verificar el EPUB original.", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                    Text("2. Si falla o está bloqueado, usa descarga oficial AO3 o extractor nativo Kuro.", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                    Text("3. Conserva el EPUB original intacto y convierte a DOCX único (o bloques por capítulo).", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                    Text("4. Abre Google Translate Docs con carga directa de archivo y reconstruye el EPUB traducido.", style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)
                                }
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

                    PipelinePhase.ACQUIRING_EPUB, PipelinePhase.REBUILDING_EPUB -> {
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
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(0.75f),
                                    color = kuro.accent
                                )
                            }
                        }
                    }

                    PipelinePhase.TRANSLATE_WEB_DOCS -> {
                        val batch = docxBatch
                        val files = batch?.docxFiles.orEmpty()
                        val activeDocx = files.getOrNull(currentPartIndex)

                        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            // Top status + provider switcher
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(kuro.bgCard)
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Archivo ${currentPartIndex + 1}/${files.size.coerceAtLeast(1)}: ${activeDocx?.name ?: "—"}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Recibidos: ${translatedDocxFiles.size}/${files.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Text(
                                    text = webPageHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    DocsTranslateProvider.entries.forEach { provider ->
                                        val isBackup = provider == DocsTranslateProvider.WORDBRIDGE
                                        val suffix = if (isBackup && wordBridgeReachable == false) " (Sin respuesta)" else ""
                                        FilterChip(
                                            selected = selectedProvider == provider,
                                            onClick = {
                                                selectedProvider = provider
                                                val targetUrl = if (provider == DocsTranslateProvider.GOOGLE_DOCS) {
                                                    "https://translate.google.com/?sl=auto&tl=$targetLang&op=docs"
                                                } else provider.baseUrl
                                                activeWebView?.loadUrl(targetUrl)
                                            },
                                            label = { Text(provider.label + suffix, maxLines = 1, softWrap = false) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            manualDocxPicker.launch(
                                                arrayOf(
                                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Elegir DOCX", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val acq = acquired
                                            if (acq != null) {
                                                onFallbackKuroChunkTranslate(acq, targetLang)
                                                onDismiss()
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Traducir en Kuro", maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            // Managed Translator WebView that auto-supplies the generated DOCX to onShowFileChooser
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                val initialBridgeUrl = remember(selectedProvider, targetLang) {
                                    if (selectedProvider == DocsTranslateProvider.GOOGLE_DOCS) {
                                        "https://translate.google.com/?sl=auto&tl=$targetLang&op=docs"
                                    } else selectedProvider.baseUrl
                                }
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            activeWebView = this
                                            runCatching {
                                                CookieManager.getInstance().setAcceptCookie(true)
                                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                            }
                                            settings.apply {
                                                javaScriptEnabled = true
                                                domStorageEnabled = true
                                                allowFileAccess = true
                                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                            }

                                            class DocsBlobBridge {
                                                @JavascriptInterface
                                                fun onTranslatedDocxBlob(base64: String, name: String) {
                                                    runCatching {
                                                        val pure = base64.substringAfter("base64,", base64)
                                                        val bytes = Base64.decode(pure, Base64.DEFAULT)
                                                        val outDir = File(ctx.filesDir, "kuro_novel_pipeline/translated").apply { mkdirs() }
                                                        val dest = File(outDir, "tr_${currentPartIndex + 1}_${System.currentTimeMillis()}.docx")
                                                        FileOutputStream(dest).use { it.write(bytes) }
                                                        if (DocxConverter.validateDocxFile(dest)) {
                                                            post {
                                                                translatedDocxFiles.add(dest)
                                                                val total = batch?.docxFiles?.size ?: 1
                                                                if (translatedDocxFiles.size < total) {
                                                                    currentPartIndex = translatedDocxFiles.size
                                                                    webPageHint = "Parte ${translatedDocxFiles.size}/$total descargada. Cargando siguiente bloque..."
                                                                    reload()
                                                                } else {
                                                                    launchRebuildFromTranslatedDocx()
                                                                }
                                                            }
                                                        } else {
                                                            dest.delete()
                                                            post { webPageHint = "El archivo capturado no es un .docx válido." }
                                                        }
                                                    }
                                                }
                                            }
                                            addJavascriptInterface(DocsBlobBridge(), "KuroDocs")

                                            setDownloadListener { url, _, _, _, _ ->
                                                if (url.startsWith("blob:")) {
                                                    evaluateJavascript(
                                                        """
                                                        (async function() {
                                                          try {
                                                            const r = await fetch(${org.json.JSONObject.quote(url)});
                                                            const b = await r.blob();
                                                            const fr = new FileReader();
                                                            fr.onloadend = function() { KuroDocs.onTranslatedDocxBlob(fr.result, 'translated.docx'); };
                                                            fr.readAsDataURL(b);
                                                          } catch(e) {}
                                                        })();
                                                        """.trimIndent(),
                                                        null
                                                    )
                                                } else if (url.startsWith("http")) {
                                                    scope.launch(Dispatchers.IO) {
                                                        val dest = File(
                                                            File(ctx.filesDir, "kuro_novel_pipeline/translated").apply { mkdirs() },
                                                            "tr_${currentPartIndex + 1}_${System.currentTimeMillis()}.docx"
                                                        )
                                                        val cookies = CookieManager.getInstance().getCookie(url).orEmpty()
                                                        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                                                            connectTimeout = 12_000
                                                            readTimeout = 25_000
                                                            if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                                                        }
                                                        val ok = runCatching {
                                                            if (conn.responseCode in 200..299) {
                                                                conn.inputStream.use { inp -> FileOutputStream(dest).use { out -> inp.copyTo(out) } }
                                                                DocxConverter.validateDocxFile(dest)
                                                            } else false
                                                        }.getOrDefault(false)
                                                        conn.disconnect()
                                                        withContext(Dispatchers.Main) {
                                                            if (ok) {
                                                                translatedDocxFiles.add(dest)
                                                                val total = batch?.docxFiles?.size ?: 1
                                                                if (translatedDocxFiles.size < total) {
                                                                    currentPartIndex = translatedDocxFiles.size
                                                                    reload()
                                                                } else {
                                                                    launchRebuildFromTranslatedDocx()
                                                                }
                                                            } else {
                                                                dest.delete()
                                                                webPageHint = "La descarga HTTP no devolvió un DOCX válido; reintenta o elige el archivo manual."
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            webChromeClient = object : WebChromeClient() {
                                                override fun onShowFileChooser(
                                                    webView: WebView?,
                                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                                    fileChooserParams: FileChooserParams?
                                                ): Boolean {
                                                    val targetFile = files.getOrNull(currentPartIndex)
                                                    if (targetFile != null && targetFile.exists() && filePathCallback != null) {
                                                        val uri = FileProvider.getUriForFile(
                                                            ctx,
                                                            "${ctx.packageName}.fileprovider",
                                                            targetFile
                                                        )
                                                        filePathCallback.onReceiveValue(arrayOf(uri))
                                                        webPageHint = "DOCX (${targetFile.name}) adjuntado automáticamente. Pulsa 'Traducir' y luego 'Descargar traducción'."
                                                        return true
                                                    }
                                                    pendingFileChooserCallback = filePathCallback
                                                    return false
                                                }
                                            }

                                            webViewClient = object : WebViewClient() {
                                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                                    if (!adGuardEnabled) return null
                                                    val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                                                    return if (AdGuardDnsBlocker.isHostBlocked(host, true)) {
                                                        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                                    } else null
                                                }

                                                override fun onPageFinished(view: WebView?, url: String?) {
                                                    val probeDomJs = """
                                                        (function() {
                                                          var txt = (document.body ? document.body.innerText : '') || '';
                                                          if (/captcha|unusual traffic|robot|verify/i.test(txt)) return 'CAPTCHA';
                                                          var fileInp = document.querySelector('input[type="file"]');
                                                          var browseBtn = document.querySelector('label[for], button');
                                                          return fileInp ? 'READY_FILE_INPUT' : (browseBtn ? 'READY_PAGE' : 'WAIT');
                                                        })();
                                                    """.trimIndent()
                                                    view?.evaluateJavascript(probeDomJs) { state ->
                                                        webPageHint = when {
                                                            state?.contains("CAPTCHA") == true ->
                                                                "Google solicitó verificación/captcha en la página. Complétalo abajo o usa WordBridge / Traducir en Kuro."
                                                            state?.contains("READY") == true ->
                                                                "Pulsa 'Explorar en tu ordenador' / 'Upload' en la web: Kuro entregará el DOCX automáticamente."
                                                            else ->
                                                                "Interactúa con la página de traducción para subir y descargar el DOCX traducido."
                                                        }
                                                    }
                                                }
                                            }

                                            loadUrl(initialBridgeUrl)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (translatedDocxFiles.isNotEmpty()) {
                                Button(
                                    onClick = ::launchRebuildFromTranslatedDocx,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                        .heightIn(min = 48.dp)
                                        .testTag("auto_novel_rebuild_now_btn")
                                ) {
                                    Text("Reconstruir EPUB con ${translatedDocxFiles.size} DOCX recibido(s)")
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
                            Spacer(Modifier.weight(1f))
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

    DisposableEffect(Unit) {
        onDispose {
            pendingFileChooserCallback?.onReceiveValue(null)
            runCatching {
                activeWebView?.stopLoading()
                activeWebView?.destroy()
            }
        }
    }
}
