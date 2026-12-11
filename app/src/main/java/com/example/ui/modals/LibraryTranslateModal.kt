package com.example.ui.modals

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import android.text.Html
import android.text.TextUtils
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.data.audio.AudiobookChapterText
import com.example.data.audio.AudiobookTextExtractor
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.model.ReadingStatus
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.Series
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.repository.KuroRepository
import com.example.data.repository.OfflineStatusStore
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.DocxConverter
import com.example.data.web.DocxGenerationBatchResult
import com.example.data.web.EpubExtractedPackage
import com.example.data.web.PdfDocumentBuilder
import com.example.data.web.WebTranslatorService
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
import java.util.UUID

private enum class TranslateModalPhase {
    CONFIG,
    PREPARING,
    WEB_DOCS,
    TRANSLATING_BLOCKS,
    REBUILDING,
    DONE,
    FAILED
}

private enum class LibraryTranslateEngine(val id: String, val label: String) {
    KURO_BLOCKS("kuro_blocks", "Automático en Kuro"),
    GOOGLE_DOCS("google_docs", "Google Docs (Respaldo manual)"),
    WORDBRIDGE("wordbridge", "WordBridge (Respaldo manual)")
}

private enum class LibraryOutputMode(val id: String, val label: String) {
    SAVE_TO_LIBRARY("library", "Guardar en Kuro"),
    EXPORT_DEVICE("export", "Exportar archivo"),
    SHARE("share", "Compartir")
}

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun LibraryTranslateModal(
    manga: MangaItem,
    defaultTargetLang: String,
    adGuardEnabled: Boolean,
    cleanIntermediateDocxDefault: Boolean,
    repository: KuroRepository,
    offlineStatusStore: OfflineStatusStore,
    seriesList: List<Series> = emptyList(),
    onEnqueueBackground: (
        outputName: String,
        sourceLang: String,
        targetLang: String,
        seriesId: String?,
        keepOriginal: Boolean,
        localSourceFile: File
    ) -> Unit = { _, _, _, _, _, _ -> },
    onSavedToLibrary: (MangaItem, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isPdf = manga.format == SupportedFormat.PDF
    val availableEngines = remember {
        listOf(
            LibraryTranslateEngine.KURO_BLOCKS,
            LibraryTranslateEngine.GOOGLE_DOCS,
            LibraryTranslateEngine.WORDBRIDGE
        )
    }

    var sourceLang by remember { mutableStateOf("auto") }
    var targetLang by remember { mutableStateOf(defaultTargetLang.takeIf { it != "auto" } ?: "es") }
    var engine by remember { mutableStateOf(LibraryTranslateEngine.KURO_BLOCKS) }
    var outputMode by remember { mutableStateOf(LibraryOutputMode.SAVE_TO_LIBRARY) }
    var selectedSeriesId by remember(manga.seriesId) { mutableStateOf(manga.seriesId) }
    var keepOriginal by remember { mutableStateOf(true) }
    var outputNameEdited by remember { mutableStateOf(false) }
    var outputDisplayName by remember(manga.id, defaultTargetLang) {
        val initLang = (defaultTargetLang.takeIf { it != "auto" } ?: "es").uppercase(Locale.ROOT)
        mutableStateOf("${manga.title} ($initLang)")
    }
    var cleanTempDocx by remember { mutableStateOf(cleanIntermediateDocxDefault) }
    var isScannedPdfFallbackSuggested by remember { mutableStateOf(false) }

    var phase by remember { mutableStateOf(TranslateModalPhase.CONFIG) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var blockProgress by remember { mutableFloatStateOf(0f) }

    var sourceCopyFile by remember { mutableStateOf<File?>(null) }
    var extractedEpubPkg by remember { mutableStateOf<EpubExtractedPackage?>(null) }
    var docxBatch by remember { mutableStateOf<DocxGenerationBatchResult?>(null) }
    var currentPartIndex by remember { mutableIntStateOf(0) }
    val translatedFiles = remember { mutableStateListOf<File>() }
    var webPageHint by remember { mutableStateOf("Preparando documento...") }
    var pendingFileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    var finalOutputFile by remember { mutableStateOf<File?>(null) }
    var savedLibraryItem by remember { mutableStateOf<MangaItem?>(null) }

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            if (isPdf) "application/pdf" else "application/epub+zip"
        )
    ) { destUri: Uri? ->
        val src = finalOutputFile ?: return@rememberLauncherForActivityResult
        if (destUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("No se pudo escribir en la ubicación seleccionada.")
                }
                statusText = "Archivo traducido exportado correctamente al dispositivo."
            }.onFailure { err ->
                errorText = err.message ?: "Error al exportar archivo."
            }
        }
    }

    fun triggerShareFile(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (isPdf) "application/pdf" else "application/epub+zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${manga.title} ($targetLang)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Compartir archivo traducido"))
        }.onFailure { err ->
            errorText = err.message ?: "No se pudo compartir el archivo."
        }
    }

    suspend fun materializeSourceFile(workDir: File): File = withContext(Dispatchers.IO) {
        val ext = if (isPdf) "pdf" else "epub"
        val dest = File(workDir, "src_${manga.id}.$ext")
        if (manga.storageType == StorageType.INTERNAL && !manga.internalFilePath.isNullOrBlank()) {
            val src = File(manga.internalFilePath)
            if (!src.exists() || !src.isFile || src.length() == 0L) {
                error("No se encontró el archivo interno de \"${manga.title}\".")
            }
            src.copyTo(dest, overwrite = true)
        } else {
            val uriStr = manga.fileUri ?: error("El archivo de referencia ya no tiene un URI accesible.")
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            } ?: error("No se pudo abrir el archivo de origen desde el almacenamiento.")
        }
        if (!dest.exists() || dest.length() == 0L) {
            error("El archivo de origen está vacío o dañado.")
        }
        dest
    }

    fun finalizeTranslatedPdf(pdfFile: File) {
        phase = TranslateModalPhase.REBUILDING
        statusText = "Validando PDF traducido y finalizando..."
        scope.launch {
            runCatching {
                val pagesCount = withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer -> renderer.pageCount.coerceAtLeast(1) }
                    }
                }
                val newId = "manga_tr_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
                val filesDir = File(context.filesDir, "kuro_files").apply { mkdirs() }
                val safeTitle = manga.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36)
                val permanentPdf = File(filesDir, "${newId}_${safeTitle}_${targetLang}.pdf")
                withContext(Dispatchers.IO) {
                    pdfFile.copyTo(permanentPdf, overwrite = true)
                }
                finalOutputFile = permanentPdf

                if (outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                    val created = MangaItem(
                        id = newId,
                        title = "${manga.title} (${targetLang.uppercase(Locale.ROOT)})",
                        originalFilename = "${safeTitle}_${targetLang}.pdf",
                        author = manga.author,
                        description = manga.description,
                        format = SupportedFormat.PDF,
                        coverPath = manga.coverPath,
                        pageCount = pagesCount,
                        currentPage = 1,
                        addedDate = System.currentTimeMillis(),
                        status = ReadingStatus.PLAN_TO_READ,
                        seriesId = manga.seriesId,
                        storageType = StorageType.INTERNAL,
                        isAvailable = true,
                        internalFilePath = permanentPdf.absolutePath,
                        fileSize = permanentPdf.length()
                    )
                    repository.saveManga(created)
                    offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                    savedLibraryItem = created
                    onSavedToLibrary(created, false)
                    statusText = "PDF traducido guardado como copia nueva sin alterar el original."
                } else if (outputMode == LibraryOutputMode.SHARE) {
                    triggerShareFile(permanentPdf)
                    statusText = "PDF traducido listo para compartir."
                } else {
                    statusText = "PDF traducido listo. Pulsa Exportar para guardarlo en tu dispositivo."
                }
                phase = TranslateModalPhase.DONE
            }.onFailure { err ->
                errorText = err.message ?: "No se pudo validar el PDF traducido."
                phase = TranslateModalPhase.FAILED
            }
        }
    }

    fun finalizeTranslatedEpubFromDocx() {
        val pkg = extractedEpubPkg ?: return
        phase = TranslateModalPhase.REBUILDING
        statusText = "Reconstruyendo EPUB traducido manteniendo el original intacto..."
        scope.launch {
            runCatching {
                val created = withContext(Dispatchers.IO) {
                    DocxConverter.rebuildTranslatedEpubFromDocx(
                        context = context,
                        docxFiles = translatedFiles.toList(),
                        title = pkg.title.ifBlank { manga.title },
                        author = pkg.author.ifBlank { manga.author },
                        summary = pkg.summary.ifBlank { manga.description },
                        sourceUrl = "",
                        seriesId = manga.seriesId,
                        targetLang = targetLang,
                        originalCoverBytes = pkg.coverBytes,
                        expectedChapterCount = pkg.chapters.size
                    )
                }
                val rebuiltFile = created.internalFilePath?.let { File(it) }
                if (rebuiltFile == null || !rebuiltFile.exists()) {
                    error("El archivo EPUB reconstruido no existe.")
                }
                finalOutputFile = rebuiltFile

                if (outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                    repository.saveManga(created)
                    if (created.chapters.size >= pkg.chapters.size) {
                        offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                    } else {
                        offlineStatusStore.recordPartial(
                            mangaId = created.id,
                            savedUnits = created.chapters.size,
                            expectedUnits = pkg.chapters.size,
                            failedItems = emptyList(),
                            sourceUrl = "",
                            lastError = "Capítulos reconstruidos: ${created.chapters.size}/${pkg.chapters.size}"
                        )
                    }
                    savedLibraryItem = created
                    onSavedToLibrary(created, false)
                    statusText = "EPUB traducido guardado (${created.chapters.size} cap.). El original permanece intacto."
                } else if (outputMode == LibraryOutputMode.SHARE) {
                    triggerShareFile(rebuiltFile)
                    statusText = "EPUB traducido listo para compartir."
                } else {
                    statusText = "EPUB traducido generado. Pulsa Exportar para guardarlo en tu carpeta."
                }

                if (cleanTempDocx) {
                    withContext(Dispatchers.IO) {
                        docxBatch?.docxFiles?.forEach { runCatching { it.delete() } }
                        translatedFiles.forEach { runCatching { it.delete() } }
                    }
                }
                phase = TranslateModalPhase.DONE
            }.onFailure { err ->
                KuroDiagnostics.recordError("library_translate", "REBUILD", err)
                errorText = err.message ?: "Error al reconstruir el EPUB traducido."
                phase = TranslateModalPhase.FAILED
            }
        }
    }

    fun enqueueBackgroundTranslationFlow() {
        errorText = null
        phase = TranslateModalPhase.PREPARING
        statusText = "Preparando copia de trabajo para la cola en segundo plano..."
        scope.launch {
            runCatching {
                val workDir = File(context.filesDir, "kuro_translate/bg_${manga.id}_${System.currentTimeMillis()}").apply { mkdirs() }
                val localCopy = materializeSourceFile(workDir)
                val resolvedTitle = outputDisplayName.trim().ifBlank {
                    "${manga.title} (${targetLang.uppercase(Locale.ROOT)})"
                }
                onEnqueueBackground(
                    resolvedTitle,
                    sourceLang,
                    targetLang,
                    selectedSeriesId,
                    keepOriginal,
                    localCopy
                )
            }.onFailure { err ->
                KuroDiagnostics.recordError("library_translate", "BG_QUEUE", err)
                errorText = err.message ?: "No se pudo enviar la traducción a segundo plano."
                phase = TranslateModalPhase.FAILED
            }
        }
    }

    fun startTranslationFlow(forceEngine: LibraryTranslateEngine = engine) {
        engine = forceEngine
        errorText = null
        isScannedPdfFallbackSuggested = false
        phase = TranslateModalPhase.PREPARING
        statusText = "Preparando archivo original (sin modificarlo)..."
        translatedFiles.clear()
        currentPartIndex = 0
        finalOutputFile = null
        savedLibraryItem = null

        scope.launch {
            runCatching {
                val workDir = File(context.filesDir, "kuro_translate/${manga.id}_${System.currentTimeMillis()}").apply { mkdirs() }
                val localCopy = materializeSourceFile(workDir)
                sourceCopyFile = localCopy

                val resolvedTitle = outputDisplayName.trim().ifBlank {
                    "${manga.title} (${targetLang.uppercase(Locale.ROOT)})"
                }

                if (isPdf) {
                    docxBatch = null
                    extractedEpubPkg = null
                    if (forceEngine == LibraryTranslateEngine.KURO_BLOCKS) {
                        statusText = "Extrayendo texto real del PDF..."
                        val extraction = withContext(Dispatchers.IO) {
                            AudiobookTextExtractor.extractFromLocalFile(
                                file = localCopy,
                                format = SupportedFormat.PDF,
                                fallbackTitle = manga.title
                            )
                        }
                        if (extraction.isScannedImageOnlyPdf || extraction.chapters.isEmpty()) {
                            isScannedPdfFallbackSuggested = true
                            error(
                                extraction.warningMessage
                                    ?: "Este PDF no contiene texto seleccionable (parece escaneado como imagen). Puedes traducirlo usando el respaldo manual de Google Docs."
                            )
                        }

                        val chaptersToTranslate = extraction.chapters.mapIndexed { idx, ch ->
                            val htmlBody = ch.paragraphs.joinToString("\n") { para ->
                                "<p>${TextUtils.htmlEncode(para)}</p>"
                            }
                            ExtractedNovelChapter(
                                id = "pdf_sec_${idx + 1}",
                                chapterNumber = idx + 1,
                                title = ch.title.ifBlank { "Sección ${idx + 1}" },
                                htmlBody = htmlBody,
                                plainPreview = ch.paragraphs.firstOrNull().orEmpty().take(160),
                                wordCount = ch.paragraphs.sumOf { it.split(' ').size },
                                selected = true
                            )
                        }

                        phase = TranslateModalPhase.TRANSLATING_BLOCKS
                        blockProgress = 0f
                        val profile = AdaptiveResourceManager.recommendProfile(context)
                        val translatedChapters = WebTranslatorService.translateChaptersAsGroupedDocument(
                            chapters = chaptersToTranslate,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            batchCharLimit = profile.translationBatchChars,
                            maxConcurrency = profile.translationConcurrency,
                            onProgress = { p ->
                                val tot = p.totalChapters.coerceAtLeast(1)
                                blockProgress = (p.currentChapter.toFloat() / tot).coerceIn(0f, 1f)
                                statusText = "Traduciendo sección ${p.currentChapter}/${p.totalChapters}: ${p.chapterTitle}"
                            }
                        )

                        phase = TranslateModalPhase.REBUILDING
                        statusText = "Generando PDF UTF-8 en ${targetLang.uppercase(Locale.ROOT)}..."
                        val translatedSections = translatedChapters.mapIndexed { idx, tr ->
                            val decoded = Html.fromHtml(tr.htmlBody, Html.FROM_HTML_MODE_COMPACT)
                                .toString()
                                .split('\n')
                                .map { it.trim() }
                                .filter { it.isNotBlank() }
                            AudiobookChapterText(
                                chapterIndex = idx,
                                title = tr.title,
                                paragraphs = if (decoded.isNotEmpty()) decoded else listOf(tr.plainPreview.ifBlank { tr.title })
                            )
                        }

                        val created = PdfDocumentBuilder.createTranslatedPdfMangaItem(
                            context = context,
                            outputBaseName = resolvedTitle,
                            displayTitle = resolvedTitle,
                            author = manga.author,
                            description = manga.description,
                            coverPath = manga.coverPath,
                            seriesId = selectedSeriesId,
                            targetLang = targetLang,
                            sections = translatedSections,
                            onProgress = { done, tot ->
                                statusText = "Maquetando PDF ($done/$tot secciones)..."
                            }
                        )
                        val createdFile = created.internalFilePath?.let { File(it) }
                        if (createdFile == null || !createdFile.exists() || createdFile.length() <= 128L) {
                            error("El archivo PDF traducido resultó vacío.")
                        }
                        finalOutputFile = createdFile

                        if (outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                            repository.saveManga(created)
                            offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                            if (!keepOriginal && created.id != manga.id) {
                                repository.deleteManga(manga.id, internalOnly = true)
                            }
                            savedLibraryItem = created
                            onSavedToLibrary(created, false)
                            statusText = if (keepOriginal) {
                                "PDF traducido y guardado (${created.pageCount} págs.). Original conservado."
                            } else {
                                "PDF traducido guardado (${created.pageCount} págs.) reemplazando el original."
                            }
                        } else {
                            if (outputMode == LibraryOutputMode.SHARE) {
                                triggerShareFile(createdFile)
                                statusText = "PDF traducido listo para compartir."
                            } else {
                                statusText = "PDF traducido listo. Pulsa Exportar para guardarlo en tu dispositivo."
                            }
                        }
                        phase = TranslateModalPhase.DONE
                    } else {
                        phase = TranslateModalPhase.WEB_DOCS
                        statusText = "PDF listo (${localCopy.length() / 1024} KB). Adjúntalo en el traductor web manual."
                    }
                } else {
                    statusText = "Extrayendo estructura del EPUB..."
                    val pkg = withContext(Dispatchers.IO) { DocxConverter.extractPackageFromEpubFile(localCopy) }
                    extractedEpubPkg = pkg

                    if (forceEngine == LibraryTranslateEngine.KURO_BLOCKS) {
                        phase = TranslateModalPhase.TRANSLATING_BLOCKS
                        blockProgress = 0f
                        val profile = AdaptiveResourceManager.recommendProfile(context)
                        val translatedChapters = WebTranslatorService.translateChaptersAsGroupedDocument(
                            chapters = pkg.chapters,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            batchCharLimit = profile.translationBatchChars,
                            maxConcurrency = profile.translationConcurrency,
                            onProgress = { p ->
                                val tot = p.totalChapters.coerceAtLeast(1)
                                blockProgress = (p.currentChapter.toFloat() / tot).coerceIn(0f, 1f)
                                statusText = "Traduciendo capítulo ${p.currentChapter}/${p.totalChapters}: ${p.chapterTitle}"
                            }
                        )
                        phase = TranslateModalPhase.REBUILDING
                        statusText = "Empaquetando EPUB traducido..."
                        val created = repository.createNovelEpubFromWeb(
                            title = resolvedTitle,
                            author = pkg.author.ifBlank { manga.author },
                            summary = pkg.summary.ifBlank { manga.description },
                            sourceUrl = "",
                            seriesId = selectedSeriesId,
                            chapters = translatedChapters
                        )
                        val createdFile = created.internalFilePath?.let { File(it) }
                        finalOutputFile = createdFile
                        if (outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                            offlineStatusStore.recordComplete(created.id, created.pageCount, "")
                            if (!keepOriginal && created.id != manga.id) {
                                repository.deleteManga(manga.id, internalOnly = true)
                            }
                            savedLibraryItem = created
                            onSavedToLibrary(created, false)
                            statusText = "EPUB traducido y guardado (${created.chapters.size} cap.)."
                        } else {
                            repository.deleteManga(created.id, internalOnly = false)
                            if (createdFile != null && createdFile.exists() && outputMode == LibraryOutputMode.SHARE) {
                                triggerShareFile(createdFile)
                            }
                            statusText = "EPUB traducido listo."
                        }
                        phase = TranslateModalPhase.DONE
                    } else {
                        statusText = "Convirtiendo capítulos EPUB a DOCX..."
                        val batch = withContext(Dispatchers.IO) {
                            DocxConverter.generateDocxBatchesFromChapters(
                                outputDir = File(workDir, "docx"),
                                baseName = pkg.title.ifBlank { manga.title },
                                title = pkg.title.ifBlank { manga.title },
                                author = pkg.author.ifBlank { manga.author },
                                summary = pkg.summary.ifBlank { manga.description },
                                coverBytes = pkg.coverBytes,
                                chapters = pkg.chapters
                            )
                        }
                        docxBatch = batch
                        phase = TranslateModalPhase.WEB_DOCS
                        statusText = if (batch.wasSplitBySizeLimit) {
                            "EPUB dividido en ${batch.docxFiles.size} bloques DOCX para respetar el límite de subida."
                        } else {
                            "DOCX generado (${batch.totalChapters} cap.). Listo para subir."
                        }
                    }
                }
            }.onFailure { err ->
                KuroDiagnostics.recordError("library_translate", "PREPARE", err)
                errorText = err.message ?: "No se pudo preparar el archivo para traducir."
                phase = TranslateModalPhase.FAILED
            }
        }
    }

    val manualResultPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val ext = if (isPdf) "pdf" else "docx"
                val outDir = File(context.filesDir, "kuro_translate/manual").apply { mkdirs() }
                val dest = File(outDir, "manual_${currentPartIndex + 1}_${System.currentTimeMillis()}.$ext")
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        FileOutputStream(dest).use { out -> inp.copyTo(out) }
                    } ?: error("No se pudo leer el archivo elegido.")
                    if (!isPdf && !DocxConverter.validateDocxFile(dest)) {
                        dest.delete()
                        error("El archivo elegido no es un .docx válido.")
                    }
                }
                if (isPdf) {
                    finalizeTranslatedPdf(dest)
                } else {
                    translatedFiles.add(dest)
                    val totalParts = docxBatch?.docxFiles?.size ?: 1
                    if (translatedFiles.size < totalParts) {
                        currentPartIndex = translatedFiles.size
                        activeWebView?.reload()
                    } else {
                        finalizeTranslatedEpubFromDocx()
                    }
                }
            }.onFailure { err ->
                errorText = err.message ?: "Archivo incompatible."
            }
        }
    }

    Dialog(
        onDismissRequest = {
            if (phase != TranslateModalPhase.PREPARING && phase != TranslateModalPhase.REBUILDING) onDismiss()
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
                .testTag("library_translate_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.Translate, contentDescription = null, tint = kuro.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Traducir ${if (isPdf) "PDF" else "EPUB"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .defaultMinSize(48.dp, 48.dp)
                            .testTag("library_translate_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = kuro.textMuted)
                    }
                }
                HorizontalDivider(color = kuro.border)

                when (phase) {
                    TranslateModalPhase.CONFIG -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            Surface(
                                color = kuro.bgCard,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (isPdf) {
                                        "Kuro extrae el texto real del PDF y lo reconstruye automáticamente en un PDF UTF-8 legible en tu biblioteca o en segundo plano. Si el PDF es solo imagen escaneada, puedes usar Google Docs como respaldo manual."
                                    } else {
                                        "Traduce el EPUB completo de forma automática en Kuro (directo o en segundo plano en Descargas) manteniendo intacto el archivo original."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = kuro.textSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }

                            OutlinedTextField(
                                value = outputDisplayName,
                                onValueChange = {
                                    outputNameEdited = true
                                    outputDisplayName = it
                                },
                                label = { Text("Nombre del libro traducido") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lib_translate_filename_input")
                            )

                            Text("Idioma de origen", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SUPPORTED_TRANSLATION_LANGUAGES.take(6).forEach { opt ->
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

                            Text("Modo / Motor de traducción", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                availableEngines.forEach { item ->
                                    FilterChip(
                                        selected = engine == item,
                                        onClick = { engine = item },
                                        label = { Text(item.label, maxLines = 1, softWrap = false) },
                                        modifier = Modifier.testTag("lib_translate_engine_${item.id}")
                                    )
                                }
                            }

                            if (seriesList.isNotEmpty() && outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                                Text("Serie de destino", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = selectedSeriesId == null,
                                        onClick = { selectedSeriesId = null },
                                        label = { Text("Individual", maxLines = 1, softWrap = false) }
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

                            Text("Resultado y destino", style = MaterialTheme.typography.labelLarge, color = kuro.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LibraryOutputMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = outputMode == mode,
                                        onClick = { outputMode = mode },
                                        label = { Text(mode.label, maxLines = 1, softWrap = false) },
                                        modifier = Modifier.testTag("lib_translate_output_${mode.id}")
                                    )
                                }
                            }

                            if (outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(kuro.bgCard)
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            "Conservar archivo original sin modificar",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = kuro.textPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            if (keepOriginal) "Se creará una copia nueva traducida." else "Se reemplazará el original tras completar.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = kuro.textSecondary
                                        )
                                    }
                                    Switch(
                                        checked = keepOriginal,
                                        onCheckedChange = { keepOriginal = it }
                                    )
                                }
                            }

                            if (!isPdf && engine != LibraryTranslateEngine.KURO_BLOCKS) {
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
                                        "Limpiar DOCX temporales tras generar el EPUB",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = kuro.textSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = cleanTempDocx,
                                        onCheckedChange = { cleanTempDocx = it }
                                    )
                                }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            if (engine == LibraryTranslateEngine.KURO_BLOCKS && outputMode == LibraryOutputMode.SAVE_TO_LIBRARY) {
                                OutlinedButton(
                                    onClick = ::enqueueBackgroundTranslationFlow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("lib_translate_background_btn")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = kuro.accent)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Traducir en segundo plano (Descargas)",
                                        color = kuro.accent,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Cancelar", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { startTranslationFlow(engine) },
                                    modifier = Modifier
                                        .weight(1.6f)
                                        .heightIn(min = 48.dp)
                                        .testTag("lib_translate_start_btn")
                                ) {
                                    Icon(Icons.Default.Translate, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Traducir ahora", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    TranslateModalPhase.PREPARING,
                    TranslateModalPhase.REBUILDING,
                    TranslateModalPhase.TRANSLATING_BLOCKS -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CircularProgressIndicator(color = kuro.accent, modifier = Modifier.size(48.dp))
                                Text(statusText, style = MaterialTheme.typography.titleSmall, color = kuro.textPrimary)
                                if (phase == TranslateModalPhase.TRANSLATING_BLOCKS) {
                                    LinearProgressIndicator(
                                        progress = { blockProgress },
                                        color = kuro.accent,
                                        modifier = Modifier.fillMaxWidth(0.78f)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = kuro.accent,
                                        modifier = Modifier.fillMaxWidth(0.78f)
                                    )
                                }
                            }
                        }
                    }

                    TranslateModalPhase.WEB_DOCS -> {
                        val files = if (isPdf) listOfNotNull(sourceCopyFile) else docxBatch?.docxFiles.orEmpty()
                        val currentUploadFile = files.getOrNull(currentPartIndex)

                        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                        text = "Parte ${currentPartIndex + 1}/${files.size.coerceAtLeast(1)}: ${currentUploadFile?.name ?: "—"}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = kuro.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Listos: ${translatedFiles.size}/${files.size.coerceAtLeast(1)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = kuro.accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(webPageHint, style = MaterialTheme.typography.bodySmall, color = kuro.textSecondary)

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    FilterChip(
                                        selected = engine == LibraryTranslateEngine.GOOGLE_DOCS,
                                        onClick = {
                                            engine = LibraryTranslateEngine.GOOGLE_DOCS
                                            activeWebView?.loadUrl("https://translate.google.com/?sl=auto&tl=$targetLang&op=docs")
                                        },
                                        label = { Text("Google Docs", maxLines = 1, softWrap = false) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    FilterChip(
                                        selected = engine == LibraryTranslateEngine.WORDBRIDGE,
                                        onClick = {
                                            engine = LibraryTranslateEngine.WORDBRIDGE
                                            activeWebView?.loadUrl("https://wordbridge-traduction.lovable.app/#")
                                        },
                                        label = { Text("WordBridge", maxLines = 1, softWrap = false) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            manualResultPicker.launch(
                                                if (isPdf) arrayOf("application/pdf", "*/*")
                                                else arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "*/*")
                                            )
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.FileOpen, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Elegir", maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                val startUrl = remember(engine, targetLang) {
                                    if (engine == LibraryTranslateEngine.WORDBRIDGE) {
                                        "https://wordbridge-traduction.lovable.app/#"
                                    } else {
                                        "https://translate.google.com/?sl=auto&tl=$targetLang&op=docs"
                                    }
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

                                            class LibTranslateBridge {
                                                @JavascriptInterface
                                                fun onTranslatedBlob(base64: String, name: String) {
                                                    runCatching {
                                                        val pure = base64.substringAfter("base64,", base64)
                                                        val bytes = Base64.decode(pure, Base64.DEFAULT)
                                                        val outDir = File(ctx.filesDir, "kuro_translate/out").apply { mkdirs() }
                                                        val ext = if (isPdf) "pdf" else "docx"
                                                        val dest = File(outDir, "lib_tr_${currentPartIndex + 1}_${System.currentTimeMillis()}.$ext")
                                                        FileOutputStream(dest).use { it.write(bytes) }
                                                        val valid = if (isPdf) {
                                                            dest.length() > 256L
                                                        } else {
                                                            DocxConverter.validateDocxFile(dest)
                                                        }
                                                        if (valid) {
                                                            post {
                                                                if (isPdf) {
                                                                    finalizeTranslatedPdf(dest)
                                                                } else {
                                                                    translatedFiles.add(dest)
                                                                    val total = files.size.coerceAtLeast(1)
                                                                    if (translatedFiles.size < total) {
                                                                        currentPartIndex = translatedFiles.size
                                                                        webPageHint = "Parte ${translatedFiles.size}/$total descargada. Cargando siguiente..."
                                                                        reload()
                                                                    } else {
                                                                        finalizeTranslatedEpubFromDocx()
                                                                    }
                                                                }
                                                            }
                                                        } else {
                                                            dest.delete()
                                                            post { webPageHint = "El archivo descargado no pasó la validación de formato." }
                                                        }
                                                    }
                                                }
                                            }
                                            addJavascriptInterface(LibTranslateBridge(), "KuroLibDocs")

                                            setDownloadListener { url, _, _, _, _ ->
                                                if (url.startsWith("blob:")) {
                                                    evaluateJavascript(
                                                        """
                                                        (async function() {
                                                          try {
                                                            const r = await fetch(${org.json.JSONObject.quote(url)});
                                                            const b = await r.blob();
                                                            const fr = new FileReader();
                                                            fr.onloadend = function() { KuroLibDocs.onTranslatedBlob(fr.result, 'translated'); };
                                                            fr.readAsDataURL(b);
                                                          } catch(e) {}
                                                        })();
                                                        """.trimIndent(),
                                                        null
                                                    )
                                                } else if (url.startsWith("http")) {
                                                    scope.launch(Dispatchers.IO) {
                                                        val ext = if (isPdf) "pdf" else "docx"
                                                        val outDir = File(ctx.filesDir, "kuro_translate/out").apply { mkdirs() }
                                                        val dest = File(outDir, "lib_tr_${currentPartIndex + 1}_${System.currentTimeMillis()}.$ext")
                                                        val cookies = CookieManager.getInstance().getCookie(url).orEmpty()
                                                        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                                                            connectTimeout = 12_000
                                                            readTimeout = 25_000
                                                            if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                                                        }
                                                        val ok = runCatching {
                                                            if (conn.responseCode in 200..299) {
                                                                conn.inputStream.use { inp -> FileOutputStream(dest).use { out -> inp.copyTo(out) } }
                                                                if (isPdf) dest.length() > 256L else DocxConverter.validateDocxFile(dest)
                                                            } else false
                                                        }.getOrDefault(false)
                                                        conn.disconnect()
                                                        withContext(Dispatchers.Main) {
                                                            if (ok) {
                                                                if (isPdf) {
                                                                    finalizeTranslatedPdf(dest)
                                                                } else {
                                                                    translatedFiles.add(dest)
                                                                    val total = files.size.coerceAtLeast(1)
                                                                    if (translatedFiles.size < total) {
                                                                        currentPartIndex = translatedFiles.size
                                                                        reload()
                                                                    } else {
                                                                        finalizeTranslatedEpubFromDocx()
                                                                    }
                                                                }
                                                            } else {
                                                                dest.delete()
                                                                webPageHint = "La descarga no devolvió un archivo válido. Usa 'Elegir' para seleccionarlo manualmente."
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
                                                    val uploadTarget = files.getOrNull(currentPartIndex)
                                                    if (uploadTarget != null && uploadTarget.exists() && filePathCallback != null) {
                                                        val uri = FileProvider.getUriForFile(
                                                            ctx,
                                                            "${ctx.packageName}.fileprovider",
                                                            uploadTarget
                                                        )
                                                        filePathCallback.onReceiveValue(arrayOf(uri))
                                                        webPageHint = "Archivo (${uploadTarget.name}) adjuntado automáticamente. Pulsa 'Traducir' y luego 'Descargar traducción'."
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
                                                    webPageHint = "Pulsa 'Explorar en tu ordenador' o 'Upload' en la web: Kuro entregará el archivo automáticamente."
                                                }
                                            }
                                            loadUrl(startUrl)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (!isPdf && translatedFiles.isNotEmpty()) {
                                Button(
                                    onClick = ::finalizeTranslatedEpubFromDocx,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Reconstruir EPUB con ${translatedFiles.size} DOCX recibido(s)")
                                }
                            }
                        }
                    }

                    TranslateModalPhase.DONE -> {
                        val saved = savedLibraryItem
                        val outFile = finalOutputFile
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, null, tint = kuro.success, modifier = Modifier.size(56.dp))
                            Text("Traducción completada", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(statusText, style = MaterialTheme.typography.bodyMedium, color = kuro.textSecondary)
                            Spacer(Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                if (outFile != null) {
                                    OutlinedButton(
                                        onClick = {
                                            val ext = if (isPdf) "pdf" else "epub"
                                            exportDocLauncher.launch("${manga.title}_${targetLang}.$ext")
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Exportar", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = { triggerShareFile(outFile) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Default.IosShare, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Compartir", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cerrar", maxLines = 1, softWrap = false)
                                }
                                if (saved != null) {
                                    Button(
                                        onClick = { onSavedToLibrary(saved, true) },
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .heightIn(min = 48.dp)
                                            .testTag("lib_translate_read_btn")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Leer ahora", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    TranslateModalPhase.FAILED -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = kuro.danger, modifier = Modifier.size(52.dp))
                            Text("No se pudo traducir", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = kuro.textPrimary)
                            Text(errorText ?: "Error inesperado", style = MaterialTheme.typography.bodySmall, color = kuro.danger)
                            Spacer(Modifier.weight(1f))
                            if (isScannedPdfFallbackSuggested) {
                                Button(
                                    onClick = { startTranslationFlow(LibraryTranslateEngine.GOOGLE_DOCS) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Text("Abrir respaldo manual Google Docs (OCR)")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                    Text("Cerrar", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { phase = TranslateModalPhase.CONFIG; errorText = null },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Text("Configurar", maxLines = 1, softWrap = false)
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
