package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.audio.AudiobookChapterText
import com.example.data.audio.AudiobookTextExtractor
import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.model.SUPPORTED_TRANSLATION_LANGUAGES
import com.example.data.model.StorageType
import com.example.data.model.SupportedFormat
import com.example.data.parser.UniversalFormatHelper
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

/**
 * Motor invisible dentro de la app para traducir documentos EPUB y PDF usando:
 * - Google Translator (Documentos): https://translate.google.com/?op=docs (con respaldo automático Google GTX)
 * - WordBridge: https://wordbridge-traduction.lovable.app
 *
 * Nunca abre navegadores externos; automatiza carga, selección de idioma y captura de descarga
 * de archivos (blob:, data: o http:) directamente al almacenamiento interno de Kuro.
 */
object DocumentWebTranslatorEngine {

    const val WORDBRIDGE_URL = "https://wordbridge-traduction.lovable.app"
    private const val GOOGLE_DOCS_TRANSLATE_BASE = "https://translate.google.com/?op=docs"
    private const val WORD_CHECK_MIN_FILE_BYTES = 1_000_000L

    data class TranslatedEpubResult(
        val epubFile: File,
        val chapters: List<ExtractedNovelChapter>,
        val title: String,
        val author: String,
        val summary: String,
        val coverBytes: ByteArray?,
        val engineUsedLabel: String
    )

    data class TranslatedPdfResult(
        val pdfFile: File,
        val pageCount: Int,
        val engineUsedLabel: String
    )

    private data class CapturedPortalDownload(
        val bytes: ByteArray,
        val fileName: String,
        val mimeType: String
    )

    private data class PortalUploadPlan(
        val sourceFile: File,
        val mimeType: String
    )

    data class InteractivePortalPackage(
        val initialUrl: String,
        val workDir: File,
        val uploadFiles: List<File>,
        val uploadMimeType: String,
        val originalCoverBytes: ByteArray?,
        val originalTitle: String,
        val originalAuthor: String,
        val originalSummary: String,
        val isPdfSource: Boolean,
        val provider: DocumentTranslationProvider
    )

    data class InteractivePortalFinalizedFile(
        val file: File,
        val isPdf: Boolean,
        val chapters: List<ExtractedNovelChapter>?,
        val coverBytes: ByteArray?,
        val engineLabel: String
    )

    fun prepareStandaloneWordBridgePortalPackage(context: Context): InteractivePortalPackage {
        val workDir = File(context.cacheDir, "wordbridge_cloud_${System.currentTimeMillis()}").apply { mkdirs() }
        return InteractivePortalPackage(
            initialUrl = WORDBRIDGE_URL,
            workDir = workDir,
            uploadFiles = emptyList(),
            uploadMimeType = "application/epub+zip",
            originalCoverBytes = null,
            originalTitle = "WordBridge",
            originalAuthor = "WordBridge",
            originalSummary = "Documento descargado desde WordBridge",
            isPdfSource = false,
            provider = DocumentTranslationProvider.WORDBRIDGE
        )
    }

    fun buildPortalUrl(
        provider: DocumentTranslationProvider,
        sourceLang: String,
        targetLang: String
    ): String = when (provider) {
        DocumentTranslationProvider.WORDBRIDGE -> WORDBRIDGE_URL
        DocumentTranslationProvider.GOOGLE_DOCS -> buildGoogleDocsUrl(sourceLang, targetLang)
    }

    suspend fun prepareInteractivePortalPackage(
        context: Context,
        manga: MangaItem,
        sourceLang: String,
        targetLang: String,
        provider: DocumentTranslationProvider
    ): InteractivePortalPackage = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "doc_translate_portal/${manga.id}_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        val cleanBase = sanitizeFileName(manga.title.ifBlank { "documento" })
        val rawSrcFile = File(workDir, "raw_source.${manga.format.ext.ifBlank { "bin" }}")
        if (manga.storageType == StorageType.INTERNAL && !manga.internalFilePath.isNullOrBlank()) {
            val internal = File(manga.internalFilePath)
            if (!internal.exists() || internal.length() == 0L) {
                throw IOException("No se encontró el archivo interno de \"${manga.title}\".")
            }
            internal.copyTo(rawSrcFile, overwrite = true)
        } else {
            val uriStr = manga.fileUri ?: throw IOException("El documento no tiene un URI accesible.")
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { inp ->
                FileOutputStream(rawSrcFile).use { out -> inp.copyTo(out) }
            } ?: throw IOException("No se pudo leer el archivo origen.")
        }

        val fallbackCoverBytes = manga.coverPath.takeIf { it.isNotBlank() }?.let { p ->
            runCatching { File(p).takeIf { it.exists() && it.length() > 64L }?.readBytes() }.getOrNull()
        }
        val initialUrl = buildPortalUrl(provider, sourceLang, targetLang)

        if (manga.format == SupportedFormat.PDF) {
            if (provider == DocumentTranslationProvider.WORDBRIDGE) {
                val stagedPdf = File(workDir, "${cleanBase}.pdf")
                rawSrcFile.copyTo(stagedPdf, overwrite = true)
                return@withContext InteractivePortalPackage(
                    initialUrl = initialUrl,
                    workDir = workDir,
                    uploadFiles = listOf(stagedPdf),
                    uploadMimeType = "application/pdf",
                    originalCoverBytes = fallbackCoverBytes,
                    originalTitle = manga.title,
                    originalAuthor = manga.author,
                    originalSummary = manga.description,
                    isPdfSource = true,
                    provider = provider
                )
            }
            // Google Docs: keep as single PDF unless extracted word count strictly exceeds 1,000,000 words
            val pdfExtraction = if (rawSrcFile.length() >= WORD_CHECK_MIN_FILE_BYTES) {
                runCatching {
                    AudiobookTextExtractor.extractFromLocalFile(rawSrcFile, SupportedFormat.PDF, manga.title)
                }.getOrNull()
            } else null
            val pdfWordCount = pdfExtraction?.chapters?.sumOf { ch ->
                ch.paragraphs.sumOf { DocxConverter.countWordsInText(it) }
            } ?: 0L

            if (pdfExtraction == null || pdfExtraction.chapters.isEmpty() ||
                pdfWordCount <= DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
            ) {
                val stagedPdf = File(workDir, "${cleanBase}.pdf")
                rawSrcFile.copyTo(stagedPdf, overwrite = true)
                return@withContext InteractivePortalPackage(
                    initialUrl = initialUrl,
                    workDir = workDir,
                    uploadFiles = listOf(stagedPdf),
                    uploadMimeType = "application/pdf",
                    originalCoverBytes = fallbackCoverBytes,
                    originalTitle = manga.title,
                    originalAuthor = manga.author,
                    originalSummary = manga.description,
                    isPdfSource = true,
                    provider = provider
                )
            }

            val chapters = pdfExtraction.chapters.mapIndexed { idx, ch ->
                val plain = ch.paragraphs.joinToString("\n\n")
                ExtractedNovelChapter(
                    id = "pdf_p_${idx + 1}",
                    chapterNumber = idx + 1,
                    title = ch.title,
                    htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                    plainPreview = plain.take(200),
                    wordCount = DocxConverter.countWordsInText(plain).toInt(),
                    selected = true
                )
            }
            val batch = DocxConverter.generateDocxBatchesFromChapters(
                outputDir = File(workDir, "batches"),
                baseName = cleanBase,
                title = manga.title,
                author = manga.author,
                summary = manga.description,
                coverBytes = fallbackCoverBytes,
                chapters = chapters,
                allowSplitting = true,
                splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
            )
            return@withContext InteractivePortalPackage(
                initialUrl = initialUrl,
                workDir = workDir,
                uploadFiles = batch.docxFiles,
                uploadMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                originalCoverBytes = fallbackCoverBytes,
                originalTitle = manga.title,
                originalAuthor = manga.author,
                originalSummary = manga.description,
                isPdfSource = true,
                provider = provider
            )
        }

        if (manga.format == SupportedFormat.DOCX) {
            val shouldKeepSingleDocx = if (provider == DocumentTranslationProvider.WORDBRIDGE) {
                true
            } else {
                val docxWords = if (rawSrcFile.length() < WORD_CHECK_MIN_FILE_BYTES) {
                    0L
                } else {
                    DocxConverter.countWordsInDocxFile(rawSrcFile)
                }
                docxWords <= DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
            }
            if (shouldKeepSingleDocx) {
                val stagedDocx = File(workDir, "${cleanBase}.docx")
                rawSrcFile.copyTo(stagedDocx, overwrite = true)
                return@withContext InteractivePortalPackage(
                    initialUrl = initialUrl,
                    workDir = workDir,
                    uploadFiles = listOf(stagedDocx),
                    uploadMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    originalCoverBytes = fallbackCoverBytes,
                    originalTitle = manga.title,
                    originalAuthor = manga.author,
                    originalSummary = manga.description,
                    isPdfSource = false,
                    provider = provider
                )
            }
        }

        // EPUB and all other book formats (or DOCX >1M words for Google Docs)
        val epubFile = if (manga.format == SupportedFormat.EPUB) {
            rawSrcFile
        } else {
            UniversalFormatHelper.materializeCachedEpubFromBookFile(
                context = context,
                mangaId = manga.id,
                sourceFile = rawSrcFile,
                filename = manga.originalFilename.ifBlank { "${cleanBase}.${manga.format.ext}" },
                format = manga.format,
                fallbackTitle = manga.title,
                fallbackAuthor = manga.author
            )
        }
        val pkg = DocxConverter.extractPackageFromEpubFile(epubFile)
        val resolvedCover = pkg.coverBytes ?: fallbackCoverBytes
        val resolvedAuthor = manga.author.ifBlank { pkg.author }
        val resolvedSummary = manga.description.ifBlank { pkg.summary }
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = File(workDir, "batches"),
            baseName = cleanBase,
            title = manga.title.ifBlank { pkg.title },
            author = resolvedAuthor,
            summary = resolvedSummary,
            coverBytes = resolvedCover,
            chapters = pkg.chapters,
            allowSplitting = (provider == DocumentTranslationProvider.GOOGLE_DOCS),
            splitOnlyIfWordsExceed = if (provider == DocumentTranslationProvider.GOOGLE_DOCS) {
                DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
            } else {
                0L
            }
        )
        InteractivePortalPackage(
            initialUrl = initialUrl,
            workDir = workDir,
            uploadFiles = batch.docxFiles,
            uploadMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            originalCoverBytes = resolvedCover,
            originalTitle = manga.title.ifBlank { pkg.title },
            originalAuthor = resolvedAuthor,
            originalSummary = resolvedSummary,
            isPdfSource = false,
            provider = provider
        )
    }

    suspend fun finalizeInteractivePortalDownload(
        context: Context,
        bytes: ByteArray,
        downloadedFileName: String,
        pkg: InteractivePortalPackage,
        outputTitle: String,
        targetLang: String
    ): InteractivePortalFinalizedFile = withContext(Dispatchers.IO) {
        if (bytes.size < 64) {
            throw IOException("El archivo descargado está vacío o incompleto.")
        }
        if (looksLikeHtmlPage(bytes) && !downloadedFileName.endsWith(".html", ignoreCase = true)) {
            throw IOException("${pkg.provider.labelEs} devolvió una página web en lugar del documento traducido.")
        }

        val cleanOutName = sanitizeFileName(outputTitle)
        val ts = System.currentTimeMillis()
        val translationsDir = File(context.filesDir, "kuro_translations").apply { mkdirs() }
        val tmpDownload = File(pkg.workDir, "dl_${ts}_${sanitizeFileName(downloadedFileName)}")
        AdaptiveResourceManager.writeFileAtomically(tmpDownload) { tmp ->
            FileOutputStream(tmp).use { it.write(bytes) }
        }

        if (looksLikePdf(bytes)) {
            val destPdf = File(translationsDir, "${cleanOutName}_${ts}.pdf")
            tmpDownload.copyTo(destPdf, overwrite = true)
            val pages = PdfDocumentBuilder.validateAndCountPdfPages(destPdf)
            if (pages <= 0) throw IOException("El PDF descargado no contiene páginas válidas.")
            return@withContext InteractivePortalFinalizedFile(
                file = destPdf,
                isPdf = true,
                chapters = null,
                coverBytes = pkg.originalCoverBytes,
                engineLabel = pkg.provider.labelEs
            )
        }

        if (looksLikeZip(bytes) && isArchiveValidEpub(tmpDownload)) {
            val destEpub = File(translationsDir, "${cleanOutName}_${ts}.epub")
            tmpDownload.copyTo(destEpub, overwrite = true)
            val extracted = runCatching { DocxConverter.extractPackageFromEpubFile(destEpub) }.getOrNull()
            return@withContext InteractivePortalFinalizedFile(
                file = destEpub,
                isPdf = false,
                chapters = extracted?.chapters,
                coverBytes = extracted?.coverBytes ?: pkg.originalCoverBytes,
                engineLabel = pkg.provider.labelEs
            )
        }

        if (looksLikeZip(bytes) && DocxConverter.validateDocxFile(tmpDownload)) {
            val chapters = DocxConverter.parseTranslatedDocxFilesToChapters(listOf(tmpDownload))
            if (pkg.isPdfSource) {
                val destPdf = File(translationsDir, "${cleanOutName}_${ts}.pdf")
                val sections = chapters.mapIndexed { idx, ch ->
                    AudiobookChapterText(idx, ch.title, AudiobookTextExtractor.htmlToCleanParagraphs(ch.htmlBody))
                }
                val pages = PdfDocumentBuilder.createTranslatedPdfFile(
                    context = context,
                    destFile = destPdf,
                    title = outputTitle,
                    subtitle = "Traducido con ${pkg.provider.labelEs} (${targetLang.uppercase(Locale.ROOT)})",
                    sections = sections
                )
                if (pages <= 0) throw IOException("No se pudo generar el PDF traducido.")
                return@withContext InteractivePortalFinalizedFile(
                    file = destPdf,
                    isPdf = true,
                    chapters = chapters,
                    coverBytes = pkg.originalCoverBytes,
                    engineLabel = pkg.provider.labelEs
                )
            } else {
                val destEpub = File(translationsDir, "${cleanOutName}_${ts}.epub")
                EpubBuilder.buildEpub(
                    outputFile = destEpub,
                    title = outputTitle,
                    author = pkg.originalAuthor,
                    summary = pkg.originalSummary,
                    chapters = chapters,
                    coverBytes = pkg.originalCoverBytes
                )
                return@withContext InteractivePortalFinalizedFile(
                    file = destEpub,
                    isPdf = false,
                    chapters = chapters,
                    coverBytes = pkg.originalCoverBytes,
                    engineLabel = pkg.provider.labelEs
                )
            }
        }

        // Plain text / HTML / Markdown fallback
        val decodedText = bytes.toString(Charsets.UTF_8).trim()
        if (decodedText.length < 24) {
            throw IOException("Formato de archivo descargado no compatible ($downloadedFileName).")
        }
        val bodyHtml = if (downloadedFileName.endsWith(".html", true) || downloadedFileName.endsWith(".htm", true)) {
            decodedText
        } else {
            WebTextStorage.plainTextToHtmlBody(decodedText)
        }
        val singleChapter = ExtractedNovelChapter(
            id = "tr_1",
            chapterNumber = 1,
            title = outputTitle,
            htmlBody = bodyHtml,
            plainPreview = decodedText.take(220),
            wordCount = decodedText.split(Regex("\\s+")).count { it.isNotBlank() },
            selected = true
        )
        val destEpub = File(translationsDir, "${cleanOutName}_${ts}.epub")
        EpubBuilder.buildEpub(
            outputFile = destEpub,
            title = outputTitle,
            author = pkg.originalAuthor,
            summary = pkg.originalSummary,
            chapters = listOf(singleChapter),
            coverBytes = pkg.originalCoverBytes
        )
        InteractivePortalFinalizedFile(
            file = destEpub,
            isPdf = false,
            chapters = listOf(singleChapter),
            coverBytes = pkg.originalCoverBytes,
            engineLabel = pkg.provider.labelEs
        )
    }

    fun buildInteractiveBlobHooksJs(bridgeName: String = "__kuroInteractive"): String = """
        (function() {
          try {
            window.__kuroBlobMap = window.__kuroBlobMap || {};
            window.__kuroRecentCaptured = window.__kuroRecentCaptured || {};

            function kuroShouldSkipDup(key) {
              try {
                var now = Date.now();
                var prev = window.__kuroRecentCaptured[key] || 0;
                if (now - prev < 1500) return true;
                window.__kuroRecentCaptured[key] = now;
              } catch (e) {}
              return false;
            }

            async function kuroSendBlob(blob, fileName, explicitMime) {
              try {
                if (!blob || !window.$bridgeName) return;
                var bridge = window.$bridgeName;
                var mime = explicitMime || blob.type || 'application/octet-stream';
                var name = fileName || 'descarga_kuro';
                var size = blob.size || 0;
                if (size <= 0) {
                  if (bridge.onDownloadError) bridge.onDownloadError('El archivo descargado está vacío (0 bytes).');
                  return;
                }
                if (size <= 384 * 1024 || !bridge.onDownloadChunkStart) {
                  var r = new FileReader();
                  r.onloadend = function() {
                    if (r.result && bridge.onDownloadCaptured) {
                      bridge.onDownloadCaptured(String(r.result), name, mime);
                    } else if (bridge.onDownloadError) {
                      bridge.onDownloadError('No se pudo codificar el archivo descargado.');
                    }
                  };
                  r.onerror = function() {
                    if (bridge.onDownloadError) bridge.onDownloadError('Error leyendo datos de la descarga.');
                  };
                  r.readAsDataURL(blob);
                  return;
                }
                // Chunked transfer (multiple of 3 bytes = 393216) for arbitrarily large blobs
                var tid = 'kuro_' + Date.now() + '_' + Math.floor(Math.random() * 100000);
                bridge.onDownloadChunkStart(tid, name, mime);
                var buf = await blob.arrayBuffer();
                var bytes = new Uint8Array(buf);
                var chunkSize = 393216;
                for (var off = 0; off < bytes.length; off += chunkSize) {
                  var slice = bytes.subarray(off, Math.min(off + chunkSize, bytes.length));
                  var bin = '';
                  for (var i = 0; i < slice.length; i += 8192) {
                    bin += String.fromCharCode.apply(null, slice.subarray(i, Math.min(i + 8192, slice.length)));
                  }
                  bridge.onDownloadChunk(tid, btoa(bin));
                }
                bridge.onDownloadChunkEnd(tid);
              } catch (err) {
                if (window.$bridgeName && window.$bridgeName.onDownloadError) {
                  window.$bridgeName.onDownloadError('Error procesando blob: ' + String(err));
                }
              }
            }

            async function kuroHandleAnchorOrUrl(href, dlName, forceHttpFetch) {
              try {
                if (!href) return;
                if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
                  if (kuroShouldSkipDup(href)) return;
                  var blob = (window.__kuroBlobMap && window.__kuroBlobMap[href]) || await (await fetch(href)).blob();
                  await kuroSendBlob(blob, dlName || 'descarga_kuro', blob ? blob.type : '');
                } else if (forceHttpFetch && (href.indexOf('http://') === 0 || href.indexOf('https://') === 0)) {
                  if (window.$bridgeName && window.$bridgeName.onHttpUrlTriggered) {
                    if (!kuroShouldSkipDup('http:' + href)) {
                      window.$bridgeName.onHttpUrlTriggered(href, dlName || '');
                    }
                  }
                }
              } catch (err) {
                if (window.$bridgeName && window.$bridgeName.onDownloadError) {
                  window.$bridgeName.onDownloadError('Error capturando descarga: ' + String(err));
                }
              }
            }

            window.__kuroSendBlobToBridge = kuroSendBlob;
            if (window.__kuroInteractiveHooksInstalled) return 'OK';
            window.__kuroInteractiveHooksInstalled = true;

            // 1. Preserve created object URLs and delay revokeObjectURL so async captures never see revoked blobs
            var origCreate = URL.createObjectURL;
            var origRevoke = URL.revokeObjectURL;
            URL.createObjectURL = function(obj) {
              var u = origCreate.call(URL, obj);
              try {
                if (obj && typeof obj.size === 'number' && obj.size > 16) {
                  window.__kuroBlobMap[u] = obj;
                  window.__kuroLastBlobUrl = u;
                  window.__kuroLastBlobObj = obj;
                }
              } catch (e) {}
              return u;
            };
            URL.revokeObjectURL = function(u) {
              setTimeout(function() {
                try {
                  if (window.__kuroBlobMap) delete window.__kuroBlobMap[u];
                  origRevoke.call(URL, u);
                } catch (e) {}
              }, 90000);
            };

            // 2. Intercept programmatic anchor.click() AND dispatchEvent(new MouseEvent('click'))
            var origAnchorClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
              try {
                var href = this.href || this.getAttribute('href') || '';
                var dlAttr = this.getAttribute('download');
                var dlName = dlAttr || (this.innerText || '').trim().slice(0, 60) || 'descarga_kuro';
                if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
                  kuroHandleAnchorOrUrl(href, dlName, false);
                }
              } catch (e) {}
              return origAnchorClick.apply(this, arguments);
            };

            var origDispatch = EventTarget.prototype.dispatchEvent;
            EventTarget.prototype.dispatchEvent = function(ev) {
              try {
                if (ev && ev.type === 'click' && this && this.tagName === 'A') {
                  var href = this.href || this.getAttribute('href') || '';
                  var dlName = this.getAttribute('download') || 'descarga_kuro';
                  if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
                    kuroHandleAnchorOrUrl(href, dlName, false);
                  }
                }
              } catch (e) {}
              return origDispatch.apply(this, arguments);
            };

            // 3. Intercept real user taps on <a href="blob:..."> / <a download> in capture phase
            document.addEventListener('click', function(ev) {
              try {
                var el = ev && ev.target ? (ev.target.closest ? ev.target.closest('a[href], a[download]') : null) : null;
                if (!el) return;
                var href = el.href || el.getAttribute('href') || '';
                var dlAttr = el.getAttribute('download');
                var dlName = dlAttr || (el.innerText || '').trim().slice(0, 60) || 'descarga_kuro';
                if (href.indexOf('blob:') === 0 || href.indexOf('data:') === 0) {
                  kuroHandleAnchorOrUrl(href, dlName, false);
                } else if (dlAttr !== null && (href.indexOf('http://') === 0 || href.indexOf('https://') === 0)) {
                  kuroHandleAnchorOrUrl(href, dlName, true);
                }
              } catch (e) {}
            }, true);

            // 4. Intercept navigator.msSaveBlob / msSaveOrOpenBlob
            try {
              if (navigator) {
                navigator.msSaveBlob = function(blob, defaultName) {
                  kuroSendBlob(blob, defaultName || 'descarga_kuro', blob ? blob.type : '');
                  return true;
                };
                navigator.msSaveOrOpenBlob = navigator.msSaveBlob;
              }
            } catch (e) {}

            // 5. Polyfill window.showSaveFilePicker (used by modern React/Vite/Lovable apps)
            try {
              window.showSaveFilePicker = async function(options) {
                var suggested = (options && options.suggestedName) ? String(options.suggestedName) : 'descarga_kuro';
                var chunks = [];
                var mimeType = 'application/octet-stream';
                return {
                  name: suggested,
                  createWritable: async function() {
                    return {
                      write: async function(data) {
                        if (data && typeof data === 'object' && data.type === 'write' && data.data !== undefined) {
                          data = data.data;
                        }
                        if (data instanceof Blob) {
                          if (data.type) mimeType = data.type;
                          chunks.push(data);
                        } else if (data !== undefined && data !== null) {
                          chunks.push(new Blob([data]));
                        }
                      },
                      close: async function() {
                        var finalBlob = new Blob(chunks, { type: mimeType });
                        await kuroSendBlob(finalBlob, suggested, mimeType);
                      },
                      abort: async function() { chunks = []; }
                    };
                  }
                };
              };
            } catch (e) {}

            // 6. Intercept window.open for blob:/data: or direct download URLs
            var origOpen = window.open;
            window.open = function(url, target, features) {
              try {
                var u = url ? String(url) : '';
                if (u.indexOf('blob:') === 0 || u.indexOf('data:') === 0) {
                  kuroHandleAnchorOrUrl(u, 'descarga_kuro', false);
                  return null;
                }
              } catch (e) {}
              return origOpen ? origOpen.apply(window, arguments) : null;
            };

            return 'INSTALLED';
          } catch (e) { return 'ERR:' + String(e); }
        })();
    """.trimIndent()

    fun fetchHttpBytesForInteractivePortal(
        urlStr: String,
        cookies: String,
        userAgent: String,
        referer: String
    ): ByteArray? = downloadHttpBytes(urlStr, cookies, userAgent, referer)

    fun extractDispositionFilename(disposition: String?): String? =
        DeviceDownloadExporter.extractFilenameFromDisposition(disposition) ?: extractFilenameFromDisposition(disposition)

    suspend fun translateEpubInvisible(
        context: Context,
        sourceEpub: File,
        outputTitle: String,
        author: String,
        summary: String,
        sourceLang: String,
        targetLang: String,
        provider: DocumentTranslationProvider,
        adGuardEnabled: Boolean,
        isCancelledOrPaused: () -> Boolean = { false },
        onStatus: (String, Int, Int) -> Unit = { _, _, _ -> }
    ): TranslatedEpubResult {
        coroutineContext.ensureActive()
        if (!sourceEpub.exists() || sourceEpub.length() < 64L) {
            throw IOException("El archivo EPUB de origen no existe o está vacío.")
        }

        val workDir = File(context.cacheDir, "kuro_web_translator/epub_${System.currentTimeMillis()}").apply { mkdirs() }
        return try {
            val pkg = withContext(Dispatchers.IO) { DocxConverter.extractPackageFromEpubFile(sourceEpub) }
            val resolvedAuthor = author.ifBlank { pkg.author }
            val resolvedSummary = summary.ifBlank { pkg.summary }

            when (provider) {
                DocumentTranslationProvider.WORDBRIDGE -> {
                    onStatus("Conectando con WordBridge...", 0, pkg.chapters.size.coerceAtLeast(1))
                    translateEpubViaWordBridge(
                        context = context,
                        workDir = workDir,
                        sourceEpub = sourceEpub,
                        pkg = pkg,
                        outputTitle = outputTitle,
                        author = resolvedAuthor,
                        summary = resolvedSummary,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        adGuardEnabled = adGuardEnabled,
                        isCancelledOrPaused = isCancelledOrPaused,
                        onStatus = onStatus
                    )
                }

                DocumentTranslationProvider.GOOGLE_DOCS -> {
                    translateEpubViaGoogleDocsWithFallback(
                        context = context,
                        workDir = workDir,
                        sourceEpub = sourceEpub,
                        pkg = pkg,
                        outputTitle = outputTitle,
                        author = resolvedAuthor,
                        summary = resolvedSummary,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        adGuardEnabled = adGuardEnabled,
                        isCancelledOrPaused = isCancelledOrPaused,
                        onStatus = onStatus
                    )
                }
            }
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    suspend fun translatePdfInvisible(
        context: Context,
        sourcePdf: File,
        outputTitle: String,
        author: String,
        sourceLang: String,
        targetLang: String,
        provider: DocumentTranslationProvider,
        adGuardEnabled: Boolean,
        isCancelledOrPaused: () -> Boolean = { false },
        onStatus: (String, Int, Int) -> Unit = { _, _, _ -> }
    ): TranslatedPdfResult {
        coroutineContext.ensureActive()
        if (!sourcePdf.exists() || sourcePdf.length() < 64L) {
            throw IOException("El archivo PDF de origen no existe o está vacío.")
        }

        val workDir = File(context.cacheDir, "kuro_web_translator/pdf_${System.currentTimeMillis()}").apply { mkdirs() }
        val finalDest = File(context.filesDir, "kuro_translations/${sanitizeFileName(outputTitle)}.pdf").apply {
            parentFile?.mkdirs()
        }

        return try {
            when (provider) {
                DocumentTranslationProvider.WORDBRIDGE -> {
                    onStatus("Subiendo PDF a WordBridge...", 0, 1)
                    val downloaded = runInvisiblePortalTranslation(
                        context = context,
                        portalUrl = WORDBRIDGE_URL,
                        provider = DocumentTranslationProvider.WORDBRIDGE,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        adGuardEnabled = adGuardEnabled,
                        timeoutMs = 135_000L,
                        chooseUploadFile = { acceptAttr ->
                            if (acceptAttr.isNotBlank() &&
                                !acceptAttr.contains("pdf", true) &&
                                acceptAttr.contains("docx", true)
                            ) {
                                val ext = AudiobookTextExtractor.extractFromLocalFile(sourcePdf, SupportedFormat.PDF, outputTitle)
                                val asChapters = ext.chapters.mapIndexed { idx, ch ->
                                    val plain = ch.paragraphs.joinToString("\n\n")
                                    ExtractedNovelChapter(
                                        id = "pdf_wb_${idx + 1}",
                                        chapterNumber = idx + 1,
                                        title = ch.title,
                                        htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                                        plainPreview = plain.take(200),
                                        wordCount = plain.split(Regex("\\s+")).count { it.isNotBlank() },
                                        selected = true
                                    )
                                }
                                val batch = DocxConverter.generateDocxBatchesFromChapters(
                                    outputDir = File(workDir, "wb_docx"),
                                    baseName = outputTitle,
                                    title = outputTitle,
                                    author = author,
                                    summary = "",
                                    coverBytes = null,
                                    chapters = asChapters,
                                    allowSplitting = false
                                )
                                PortalUploadPlan(
                                    batch.docxFiles.first(),
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                )
                            } else {
                                val uploadCopy = File(workDir, "upload_${sanitizeFileName(outputTitle)}.pdf")
                                sourcePdf.copyTo(uploadCopy, overwrite = true)
                                PortalUploadPlan(uploadCopy, "application/pdf")
                            }
                        },
                        isCancelledOrPaused = isCancelledOrPaused,
                        onStatus = { msg -> onStatus(msg, 0, 1) }
                    )

                    val savedPdf = File(workDir, "downloaded_wb_result")
                    withContext(Dispatchers.IO) {
                        AdaptiveResourceManager.writeFileAtomically(savedPdf) { tmp ->
                            FileOutputStream(tmp).use { it.write(downloaded.bytes) }
                        }
                    }

                    val pages = if (looksLikePdf(downloaded.bytes)) {
                        withContext(Dispatchers.IO) {
                            savedPdf.copyTo(finalDest, overwrite = true)
                            PdfDocumentBuilder.validateAndCountPdfPages(finalDest)
                        }
                    } else if (looksLikeZip(downloaded.bytes) && DocxConverter.validateDocxFile(savedPdf)) {
                        val chapters = DocxConverter.parseTranslatedDocxFilesToChapters(listOf(savedPdf))
                        val sections = chapters.mapIndexed { idx, ch ->
                            AudiobookChapterText(idx, ch.title, AudiobookTextExtractor.htmlToCleanParagraphs(ch.htmlBody))
                        }
                        PdfDocumentBuilder.createTranslatedPdfFile(
                            context = context,
                            destFile = finalDest,
                            title = outputTitle,
                            subtitle = "Traducido con WordBridge (${targetLang.uppercase(Locale.ROOT)})",
                            sections = sections,
                            isCancelledOrPaused = isCancelledOrPaused
                        )
                    } else {
                        throw IOException("WordBridge devolvió un archivo no reconocido (${downloaded.fileName}).")
                    }

                    if (pages <= 0) {
                        throw IOException("El PDF descargado desde WordBridge no superó la validación.")
                    }
                    TranslatedPdfResult(
                        pdfFile = finalDest,
                        pageCount = pages,
                        engineUsedLabel = "WordBridge"
                    )
                }

                DocumentTranslationProvider.GOOGLE_DOCS -> {
                    val preExtraction = if (sourcePdf.length() >= WORD_CHECK_MIN_FILE_BYTES) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                AudiobookTextExtractor.extractFromLocalFile(sourcePdf, SupportedFormat.PDF, outputTitle)
                            }.getOrNull()
                        }
                    } else null
                    val pdfWordCount = preExtraction?.chapters?.sumOf { ch ->
                        ch.paragraphs.sumOf { DocxConverter.countWordsInText(it) }
                    } ?: 0L

                    val portalAttempt = runCatching {
                        val portalUrl = buildGoogleDocsUrl(sourceLang, targetLang)
                        if (preExtraction != null &&
                            preExtraction.chapters.isNotEmpty() &&
                            pdfWordCount > DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
                        ) {
                            val asChapters = preExtraction.chapters.mapIndexed { idx, ch ->
                                val plain = ch.paragraphs.joinToString("\n\n")
                                ExtractedNovelChapter(
                                    id = "pdf_gdoc_${idx + 1}",
                                    chapterNumber = idx + 1,
                                    title = ch.title,
                                    htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                                    plainPreview = plain.take(200),
                                    wordCount = DocxConverter.countWordsInText(plain).toInt(),
                                    selected = true
                                )
                            }
                            val batches = withContext(Dispatchers.IO) {
                                DocxConverter.generateDocxBatchesFromChapters(
                                    outputDir = File(workDir, "gdocs_pdf_batches"),
                                    baseName = outputTitle,
                                    title = outputTitle,
                                    author = author,
                                    summary = "",
                                    coverBytes = null,
                                    chapters = asChapters,
                                    allowSplitting = true,
                                    splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
                                )
                            }
                            val downloadedDocx = mutableListOf<File>()
                            for ((idx, batchDocx) in batches.docxFiles.withIndex()) {
                                if (isCancelledOrPaused()) throw kotlinx.coroutines.CancellationException("Pausado por usuario")
                                onStatus(
                                    "Google Translator (Documentos): enviando parte ${idx + 1}/${batches.docxFiles.size}...",
                                    idx,
                                    batches.docxFiles.size
                                )
                                val dl = runInvisiblePortalTranslation(
                                    context = context,
                                    portalUrl = portalUrl,
                                    provider = DocumentTranslationProvider.GOOGLE_DOCS,
                                    sourceLang = sourceLang,
                                    targetLang = targetLang,
                                    adGuardEnabled = adGuardEnabled,
                                    timeoutMs = 80_000L,
                                    chooseUploadFile = {
                                        PortalUploadPlan(
                                            batchDocx,
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                        )
                                    },
                                    isCancelledOrPaused = isCancelledOrPaused,
                                    onStatus = { msg -> onStatus(msg, idx, batches.docxFiles.size) }
                                )
                                val outDocx = File(workDir, "gdocs_pdf_out_${idx}.docx")
                                withContext(Dispatchers.IO) {
                                    AdaptiveResourceManager.writeFileAtomically(outDocx) { tmp ->
                                        FileOutputStream(tmp).use { it.write(dl.bytes) }
                                    }
                                }
                                if (!DocxConverter.validateDocxFile(outDocx)) {
                                    throw IOException("Google Docs no devolvió un DOCX válido para parte ${idx + 1}.")
                                }
                                downloadedDocx.add(outDocx)
                            }
                            val parsedChapters = withContext(Dispatchers.IO) {
                                DocxConverter.parseTranslatedDocxFilesToChapters(downloadedDocx, asChapters.size)
                            }
                            val sections = parsedChapters.mapIndexed { idx, ch ->
                                AudiobookChapterText(idx, ch.title, AudiobookTextExtractor.htmlToCleanParagraphs(ch.htmlBody))
                            }
                            val pages = PdfDocumentBuilder.createTranslatedPdfFile(
                                context = context,
                                destFile = finalDest,
                                title = outputTitle,
                                subtitle = "Traducido con Google Translator (${targetLang.uppercase(Locale.ROOT)})",
                                sections = sections,
                                isCancelledOrPaused = isCancelledOrPaused
                            )
                            if (pages <= 0) throw IOException("El PDF traducido no superó la validación.")
                            TranslatedPdfResult(
                                pdfFile = finalDest,
                                pageCount = pages,
                                engineUsedLabel = "Google Translator (Documentos)"
                            )
                        } else {
                            onStatus("Subiendo PDF a Google Translator (Documentos)...", 0, 1)
                            val downloaded = runInvisiblePortalTranslation(
                                context = context,
                                portalUrl = portalUrl,
                                provider = DocumentTranslationProvider.GOOGLE_DOCS,
                                sourceLang = sourceLang,
                                targetLang = targetLang,
                                adGuardEnabled = adGuardEnabled,
                                timeoutMs = 80_000L,
                                chooseUploadFile = {
                                    val uploadCopy = File(workDir, "gdocs_${sanitizeFileName(outputTitle)}.pdf")
                                    sourcePdf.copyTo(uploadCopy, overwrite = true)
                                    PortalUploadPlan(uploadCopy, "application/pdf")
                                },
                                isCancelledOrPaused = isCancelledOrPaused,
                                onStatus = { msg -> onStatus(msg, 0, 1) }
                            )
                            if (!looksLikePdf(downloaded.bytes)) {
                                throw IOException("Google Docs no devolvió un PDF válido.")
                            }
                            withContext(Dispatchers.IO) {
                                AdaptiveResourceManager.writeFileAtomically(finalDest) { tmp ->
                                    FileOutputStream(tmp).use { it.write(downloaded.bytes) }
                                }
                            }
                            val pages = PdfDocumentBuilder.validateAndCountPdfPages(finalDest)
                            if (pages <= 0) throw IOException("PDF descargado inválido o sin páginas.")
                            TranslatedPdfResult(
                                pdfFile = finalDest,
                                pageCount = pages,
                                engineUsedLabel = "Google Translator (Documentos)"
                            )
                        }
                    }

                    if (portalAttempt.isSuccess) {
                        return portalAttempt.getOrThrow()
                    }

                    KuroDiagnostics.record(
                        operation = "doc_web_translator",
                        stage = "GOOGLE_DOCS_PDF_GTX_FALLBACK",
                        message = portalAttempt.exceptionOrNull()?.message ?: "Usando motor directo Google GTX tras bloqueo del portal Docs"
                    )
                    onStatus("Traduciendo PDF con Google Translator...", 0, 1)
                    val extraction = preExtraction ?: withContext(Dispatchers.IO) {
                        AudiobookTextExtractor.extractFromLocalFile(sourcePdf, SupportedFormat.PDF, outputTitle)
                    }
                    if (extraction.chapters.isEmpty()) {
                        throw IllegalStateException(
                            extraction.warningMessage
                                ?: portalAttempt.exceptionOrNull()?.message
                                ?: "Este PDF parece escaneado y Google Docs no devolvió archivo descargable."
                        )
                    }
                    val blocks = extraction.chapters.mapIndexed { idx, ch ->
                        val plain = ch.paragraphs.joinToString("\n\n")
                        ExtractedNovelChapter(
                            id = "pdf_g_${idx + 1}",
                            chapterNumber = idx + 1,
                            title = ch.title,
                            htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                            plainPreview = plain.take(220),
                            wordCount = plain.split(Regex("\\s+")).count { it.isNotBlank() },
                            selected = true
                        )
                    }
                    val profile = AdaptiveResourceManager.recommendProfile(context)
                    val translatedBlocks = WebTranslatorService.translateChaptersAsGroupedDocument(
                        chapters = blocks,
                        sourceLang = sourceLang,
                        targetLang = targetLang,
                        batchCharLimit = profile.translationBatchChars,
                        maxConcurrency = profile.translationConcurrency,
                        config = TranslatorConfig(provider = DocumentTranslationProvider.GOOGLE_DOCS),
                        onProgress = { p ->
                            onStatus("Traduciendo sección ${p.currentChapter}/${p.totalChapters}...", p.currentChapter, p.totalChapters)
                        }
                    )
                    val sections = translatedBlocks.mapIndexed { idx, ch ->
                        AudiobookChapterText(idx, ch.title, AudiobookTextExtractor.htmlToCleanParagraphs(ch.htmlBody))
                    }
                    val pages = PdfDocumentBuilder.createTranslatedPdfFile(
                        context = context,
                        destFile = finalDest,
                        title = outputTitle,
                        subtitle = "Traducido con Google Translator (${targetLang.uppercase(Locale.ROOT)})",
                        sections = sections,
                        isCancelledOrPaused = isCancelledOrPaused
                    )
                    if (pages <= 0) throw IOException("El PDF traducido no superó la validación.")
                    TranslatedPdfResult(
                        pdfFile = finalDest,
                        pageCount = pages,
                        engineUsedLabel = "Google Translator"
                    )
                }
            }
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    private suspend fun translateEpubViaWordBridge(
        context: Context,
        workDir: File,
        sourceEpub: File,
        pkg: EpubExtractedPackage,
        outputTitle: String,
        author: String,
        summary: String,
        sourceLang: String,
        targetLang: String,
        adGuardEnabled: Boolean,
        isCancelledOrPaused: () -> Boolean,
        onStatus: (String, Int, Int) -> Unit
    ): TranslatedEpubResult {
        val totalChapters = pkg.chapters.size.coerceAtLeast(1)
        val docxBatchDir = File(workDir, "wb_batches").apply { mkdirs() }
        val finalEpub = File(context.filesDir, "kuro_translations/${sanitizeFileName(outputTitle)}.epub").apply {
            parentFile?.mkdirs()
        }

        // First probe WordBridge with batch #1 or direct EPUB depending on <input accept>
        var generatedBatches: DocxGenerationBatchResult? = null
        fun ensureBatches(): DocxGenerationBatchResult {
            return generatedBatches ?: DocxConverter.generateDocxBatchesFromChapters(
                outputDir = docxBatchDir,
                baseName = outputTitle,
                title = outputTitle,
                author = author,
                summary = summary,
                coverBytes = pkg.coverBytes,
                chapters = pkg.chapters,
                allowSplitting = false
            ).also { generatedBatches = it }
        }

        val firstDownload = runInvisiblePortalTranslation(
            context = context,
            portalUrl = WORDBRIDGE_URL,
            provider = DocumentTranslationProvider.WORDBRIDGE,
            sourceLang = sourceLang,
            targetLang = targetLang,
            adGuardEnabled = adGuardEnabled,
            timeoutMs = 150_000L,
            chooseUploadFile = { acceptAttr ->
                val acceptsEpub = acceptAttr.contains("epub", ignoreCase = true)
                if (acceptsEpub) {
                    val copy = File(workDir, "wb_src_${sanitizeFileName(outputTitle)}.epub")
                    sourceEpub.copyTo(copy, overwrite = true)
                    PortalUploadPlan(copy, "application/epub+zip")
                } else {
                    val batches = ensureBatches()
                    onStatus(
                        if (batches.docxFiles.size > 1) "WordBridge procesando lote 1/${batches.docxFiles.size}..."
                        else "WordBridge procesando documento completo...",
                        0,
                        totalChapters
                    )
                    PortalUploadPlan(
                        batches.docxFiles.first(),
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )
                }
            },
            isCancelledOrPaused = isCancelledOrPaused,
            onStatus = { msg -> onStatus(msg, 0, totalChapters) }
        )

        val firstOutFile = File(workDir, "wb_out_0_${sanitizeFileName(firstDownload.fileName)}")
        withContext(Dispatchers.IO) {
            AdaptiveResourceManager.writeFileAtomically(firstOutFile) { tmp ->
                FileOutputStream(tmp).use { it.write(firstDownload.bytes) }
            }
        }

        // Case 1: WordBridge returned a valid EPUB directly!
        if (looksLikeZip(firstDownload.bytes) && isArchiveValidEpub(firstOutFile)) {
            val translatedPkg = withContext(Dispatchers.IO) {
                DocxConverter.extractPackageFromEpubFile(firstOutFile)
            }
            withContext(Dispatchers.IO) {
                firstOutFile.copyTo(finalEpub, overwrite = true)
            }
            return TranslatedEpubResult(
                epubFile = finalEpub,
                chapters = translatedPkg.chapters,
                title = outputTitle.ifBlank { translatedPkg.title },
                author = author.ifBlank { translatedPkg.author },
                summary = summary.ifBlank { translatedPkg.summary },
                coverBytes = translatedPkg.coverBytes ?: pkg.coverBytes,
                engineUsedLabel = "WordBridge"
            )
        }

        // Case 2: WordBridge returned DOCX (either single batch or multi-batch)
        if (!DocxConverter.validateDocxFile(firstOutFile)) {
            throw IOException("WordBridge devolvió un archivo inválido o vacío (${firstDownload.fileName}).")
        }

        val receivedDocxFiles = mutableListOf(firstOutFile)
        val batches = generatedBatches
        if (batches != null && batches.docxFiles.size > 1) {
            for (idx in 1 until batches.docxFiles.size) {
                if (isCancelledOrPaused()) throw kotlinx.coroutines.CancellationException("Pausado por usuario")
                val batchFile = batches.docxFiles[idx]
                onStatus("WordBridge traduciendo parte ${idx + 1}/${batches.docxFiles.size}...", idx, batches.docxFiles.size)
                val partDownload = runInvisiblePortalTranslation(
                    context = context,
                    portalUrl = WORDBRIDGE_URL,
                    provider = DocumentTranslationProvider.WORDBRIDGE,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    adGuardEnabled = adGuardEnabled,
                    timeoutMs = 150_000L,
                    chooseUploadFile = {
                        PortalUploadPlan(
                            batchFile,
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        )
                    },
                    isCancelledOrPaused = isCancelledOrPaused,
                    onStatus = { msg -> onStatus(msg, idx, batches.docxFiles.size) }
                )
                val partOut = File(workDir, "wb_out_${idx}.docx")
                withContext(Dispatchers.IO) {
                    AdaptiveResourceManager.writeFileAtomically(partOut) { tmp ->
                        FileOutputStream(tmp).use { it.write(partDownload.bytes) }
                    }
                }
                if (!DocxConverter.validateDocxFile(partOut)) {
                    throw IOException("WordBridge devolvió parte ${idx + 1} inválida.")
                }
                receivedDocxFiles.add(partOut)
            }
        }

        onStatus("Reconstruyendo EPUB traducido desde WordBridge...", totalChapters, totalChapters)
        val chapters = withContext(Dispatchers.IO) {
            DocxConverter.parseTranslatedDocxFilesToChapters(receivedDocxFiles, pkg.chapters.size)
        }
        withContext(Dispatchers.IO) {
            EpubBuilder.buildEpub(
                outputFile = finalEpub,
                title = outputTitle,
                author = author,
                summary = summary,
                chapters = chapters,
                coverBytes = pkg.coverBytes
            )
        }
        return TranslatedEpubResult(
            epubFile = finalEpub,
            chapters = chapters,
            title = outputTitle,
            author = author,
            summary = summary,
            coverBytes = pkg.coverBytes,
            engineUsedLabel = "WordBridge"
        )
    }

    private suspend fun translateEpubViaGoogleDocsWithFallback(
        context: Context,
        workDir: File,
        sourceEpub: File,
        pkg: EpubExtractedPackage,
        outputTitle: String,
        author: String,
        summary: String,
        sourceLang: String,
        targetLang: String,
        adGuardEnabled: Boolean,
        isCancelledOrPaused: () -> Boolean,
        onStatus: (String, Int, Int) -> Unit
    ): TranslatedEpubResult {
        val totalChapters = pkg.chapters.size.coerceAtLeast(1)
        val finalEpub = File(context.filesDir, "kuro_translations/${sanitizeFileName(outputTitle)}.epub").apply {
            parentFile?.mkdirs()
        }

        val portalAttempt = runCatching {
            val docxDir = File(workDir, "gdocs_batches").apply { mkdirs() }
            val batches = withContext(Dispatchers.IO) {
                DocxConverter.generateDocxBatchesFromChapters(
                    outputDir = docxDir,
                    baseName = outputTitle,
                    title = outputTitle,
                    author = author,
                    summary = summary,
                    coverBytes = pkg.coverBytes,
                    chapters = pkg.chapters,
                    allowSplitting = true,
                    splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
                )
            }
            val portalUrl = buildGoogleDocsUrl(sourceLang, targetLang)
            val downloadedDocx = mutableListOf<File>()
            for ((idx, batchDocx) in batches.docxFiles.withIndex()) {
                if (isCancelledOrPaused()) throw kotlinx.coroutines.CancellationException("Pausado por usuario")
                onStatus(
                    if (batches.docxFiles.size > 1) {
                        "Google Translator (Documentos): enviando parte ${idx + 1}/${batches.docxFiles.size}..."
                    } else {
                        "Google Translator (Documentos): enviando documento completo..."
                    },
                    idx,
                    batches.docxFiles.size
                )
                val dl = runInvisiblePortalTranslation(
                    context = context,
                    portalUrl = portalUrl,
                    provider = DocumentTranslationProvider.GOOGLE_DOCS,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    adGuardEnabled = adGuardEnabled,
                    timeoutMs = 75_000L,
                    chooseUploadFile = {
                        PortalUploadPlan(
                            batchDocx,
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        )
                    },
                    isCancelledOrPaused = isCancelledOrPaused,
                    onStatus = { msg -> onStatus(msg, idx, batches.docxFiles.size) }
                )
                val outDocx = File(workDir, "gdocs_out_${idx}.docx")
                withContext(Dispatchers.IO) {
                    AdaptiveResourceManager.writeFileAtomically(outDocx) { tmp ->
                        FileOutputStream(tmp).use { it.write(dl.bytes) }
                    }
                }
                if (!DocxConverter.validateDocxFile(outDocx)) {
                    throw IOException("Google Translator (Documentos) no devolvió un DOCX válido.")
                }
                downloadedDocx.add(outDocx)
            }
            onStatus("Reconstruyendo EPUB desde Google Translator...", totalChapters, totalChapters)
            val chapters = withContext(Dispatchers.IO) {
                DocxConverter.parseTranslatedDocxFilesToChapters(downloadedDocx, pkg.chapters.size)
            }
            withContext(Dispatchers.IO) {
                EpubBuilder.buildEpub(
                    outputFile = finalEpub,
                    title = outputTitle,
                    author = author,
                    summary = summary,
                    chapters = chapters,
                    coverBytes = pkg.coverBytes
                )
            }
            TranslatedEpubResult(
                epubFile = finalEpub,
                chapters = chapters,
                title = outputTitle,
                author = author,
                summary = summary,
                coverBytes = pkg.coverBytes,
                engineUsedLabel = "Google Translator (Documentos)"
            )
        }

        if (portalAttempt.isSuccess) {
            return portalAttempt.getOrThrow()
        }

        KuroDiagnostics.record(
            operation = "doc_web_translator",
            stage = "GOOGLE_DOCS_EPUB_GTX_FALLBACK",
            message = portalAttempt.exceptionOrNull()?.message ?: "Usando motor directo Google GTX tras bloqueo del portal Docs"
        )
        onStatus("Traduciendo capítulos con Google Translator...", 0, totalChapters)
        val profile = AdaptiveResourceManager.recommendProfile(context)
        val translatedChapters = WebTranslatorService.translateChaptersAsGroupedDocument(
            chapters = pkg.chapters,
            sourceLang = sourceLang,
            targetLang = targetLang,
            batchCharLimit = profile.translationBatchChars,
            maxConcurrency = profile.translationConcurrency,
            config = TranslatorConfig(provider = DocumentTranslationProvider.GOOGLE_DOCS),
            onProgress = { p ->
                onStatus("Google Translator: cap. ${p.currentChapter}/${p.totalChapters}", p.currentChapter, p.totalChapters)
            }
        )
        withContext(Dispatchers.IO) {
            EpubBuilder.buildEpub(
                outputFile = finalEpub,
                title = outputTitle,
                author = author,
                summary = summary,
                chapters = translatedChapters,
                coverBytes = pkg.coverBytes
            )
        }
        return TranslatedEpubResult(
            epubFile = finalEpub,
            chapters = translatedChapters,
            title = outputTitle,
            author = author,
            summary = summary,
            coverBytes = pkg.coverBytes,
            engineUsedLabel = "Google Translator"
        )
    }

    private fun buildGoogleDocsUrl(sourceLang: String, targetLang: String): String {
        val sl = URLEncoder.encode(sourceLang.ifBlank { "auto" }, "UTF-8")
        val tl = URLEncoder.encode(targetLang.ifBlank { "es" }, "UTF-8")
        return "$GOOGLE_DOCS_TRANSLATE_BASE&sl=$sl&tl=$tl"
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private suspend fun runInvisiblePortalTranslation(
        context: Context,
        portalUrl: String,
        provider: DocumentTranslationProvider,
        sourceLang: String,
        targetLang: String,
        adGuardEnabled: Boolean,
        timeoutMs: Long,
        chooseUploadFile: suspend (acceptAttr: String) -> PortalUploadPlan,
        isCancelledOrPaused: () -> Boolean,
        onStatus: (String) -> Unit
    ): CapturedPortalDownload {
        val result = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<CapturedPortalDownload> { cont ->
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = true
                    )
                    val webView = attached.webView
                    webView.settings.setSupportMultipleWindows(true)
                    webView.settings.javaScriptCanOpenWindowsAutomatically = true
                    val mainHandler = Handler(Looper.getMainLooper())
                    val completed = AtomicBoolean(false)
                    val portalScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                    val chunkAssembler = WebBlobChunkAssembler(context.cacheDir)

                    var activePlan: PortalUploadPlan? = null
                    var activeFileChooserCallback: ValueCallback<Array<Uri>>? = null
                    var downloadFetchDispatched = false

                    fun cleanup() {
                        runCatching { chunkAssembler.cleanupAll() }
                        runCatching {
                            activeFileChooserCallback?.onReceiveValue(null)
                            activeFileChooserCallback = null
                        }
                        runCatching { portalScope.cancel() }
                        attached.cleanup()
                    }

                    fun finishSuccess(dl: CapturedPortalDownload) {
                        if (!completed.compareAndSet(false, true)) return
                        mainHandler.post { cleanup() }
                        if (cont.isActive) cont.resume(dl)
                    }

                    fun finishError(err: Throwable) {
                        if (!completed.compareAndSet(false, true)) return
                        mainHandler.post { cleanup() }
                        if (cont.isActive) cont.resumeWith(Result.failure(err))
                    }

                    cont.invokeOnCancellation {
                        if (completed.compareAndSet(false, true)) {
                            mainHandler.post { cleanup() }
                        }
                    }

                    val targetNames = buildLangAliases(targetLang)
                    val sourceNames = if (sourceLang.equals("auto", true) || sourceLang.isBlank()) {
                        listOf("auto", "detect", "detectar")
                    } else {
                        buildLangAliases(sourceLang)
                    }

                    class PortalBridge {
                        @JavascriptInterface
                        fun getUploadFileName(): String = activePlan?.sourceFile?.name ?: "document.docx"

                        @JavascriptInterface
                        fun getUploadMimeType(): String = activePlan?.mimeType ?: "application/octet-stream"

                        @JavascriptInterface
                        fun getUploadBase64(): String {
                            val plan = activePlan ?: return ""
                            return runCatching {
                                val bytes = plan.sourceFile.readBytes()
                                Base64.encodeToString(bytes, Base64.NO_WRAP)
                            }.getOrDefault("")
                        }

                        @JavascriptInterface
                        fun onDownloadCaptured(dataUrlOrBase64: String, fileName: String, mimeType: String) {
                            runCatching {
                                val pure = dataUrlOrBase64.substringAfter("base64,", dataUrlOrBase64).trim()
                                val decoded = Base64.decode(pure, Base64.DEFAULT)
                                if (decoded.size < 128) return
                                if (looksLikeHtmlPage(decoded)) return
                                KuroDiagnostics.record(
                                    operation = "doc_web_translator",
                                    stage = "DOWNLOAD_CAPTURED_JS",
                                    message = "${provider.id} descargó $fileName (${decoded.size} B)"
                                )
                                finishSuccess(
                                    CapturedPortalDownload(
                                        bytes = decoded,
                                        fileName = fileName.ifBlank { "translated_document" },
                                        mimeType = mimeType
                                    )
                                )
                            }
                        }

                        @JavascriptInterface
                        fun onDownloadChunkStart(transferId: String, fileName: String, mimeType: String) {
                            chunkAssembler.start(transferId, fileName, mimeType)
                        }

                        @JavascriptInterface
                        fun onDownloadChunk(transferId: String, base64Chunk: String) {
                            chunkAssembler.appendChunk(transferId, base64Chunk)
                        }

                        @JavascriptInterface
                        fun onDownloadChunkEnd(transferId: String) {
                            val resultFile = chunkAssembler.finish(transferId) ?: return
                            val (tmpFile, fName, fMime) = resultFile
                            runCatching {
                                val bytes = tmpFile.readBytes()
                                tmpFile.delete()
                                if (bytes.size >= 128 && !looksLikeHtmlPage(bytes)) {
                                    finishSuccess(
                                        CapturedPortalDownload(
                                            bytes = bytes,
                                            fileName = fName.ifBlank { "translated_document" },
                                            mimeType = fMime
                                        )
                                    )
                                }
                            }.onFailure { runCatching { tmpFile.delete() } }
                        }

                        @JavascriptInterface
                        fun onHttpUrlTriggered(urlStr: String, suggestedName: String) {
                            if (completed.get() || downloadFetchDispatched) return
                            downloadFetchDispatched = true
                            val cookies = runCatching { CookieManager.getInstance().getCookie(urlStr).orEmpty() }.getOrDefault("")
                            val ua = HiddenWebViewHost.resolveBrowserUserAgent(context)
                            Thread {
                                val bytes = downloadHttpBytes(urlStr, cookies, ua, portalUrl)
                                if (bytes != null && bytes.size >= 128 && !looksLikeHtmlPage(bytes)) {
                                    finishSuccess(
                                        CapturedPortalDownload(
                                            bytes = bytes,
                                            fileName = suggestedName.ifBlank { "translated_document" },
                                            mimeType = ""
                                        )
                                    )
                                } else {
                                    downloadFetchDispatched = false
                                }
                            }.start()
                        }

                        @JavascriptInterface
                        fun onDownloadError(msg: String) {
                            if (msg.isNotBlank()) onStatus(msg)
                        }

                        @JavascriptInterface
                        fun onPortalStatus(msg: String) {
                            if (msg.isNotBlank()) onStatus(msg)
                        }

                        @JavascriptInterface
                        fun onPortalFatalError(msg: String) {
                            finishError(IOException(msg.ifBlank { "${provider.labelEs} reportó un error." }))
                        }
                    }

                    webView.addJavascriptInterface(PortalBridge(), "__kuroPortal")

                    webView.webChromeClient = object : WebChromeClient() {
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: android.os.Message?
                        ): Boolean {
                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                            val popup = WebView(context).apply {
                                settings.javaScriptEnabled = true
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
                                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                                        val targetUrl = req?.url?.toString().orEmpty()
                                        if (targetUrl.startsWith("http", ignoreCase = true) && !completed.get()) {
                                            PortalBridge().onHttpUrlTriggered(targetUrl, "translated_document")
                                        }
                                        mainHandler.post { runCatching { destroy() } }
                                        return true
                                    }
                                }
                                setDownloadListener { dlUrl, _, disp, mime, _ ->
                                    val fn = extractFilenameFromDisposition(disp) ?: "translated_document"
                                    if (dlUrl.startsWith("http", ignoreCase = true)) {
                                        PortalBridge().onHttpUrlTriggered(dlUrl, fn)
                                    }
                                    mainHandler.post { runCatching { destroy() } }
                                }
                            }
                            transport.webView = popup
                            resultMsg.sendToTarget()
                            return true
                        }

                        override fun onShowFileChooser(
                            view: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            val existing = activePlan
                            if (existing != null && existing.sourceFile.exists()) {
                                val uri = runCatching {
                                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", existing.sourceFile)
                                }.getOrNull()
                                activeFileChooserCallback = null
                                filePathCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
                                return true
                            }
                            activeFileChooserCallback?.onReceiveValue(null)
                            activeFileChooserCallback = filePathCallback
                            val accept = fileChooserParams?.acceptTypes?.joinToString(",") ?: ""
                            portalScope.launch {
                                val plan = runCatching {
                                    withContext(Dispatchers.IO) { chooseUploadFile(accept) }
                                }.getOrNull()
                                if (plan != null) activePlan = plan
                                val uri = if (plan != null && plan.sourceFile.exists()) {
                                    runCatching {
                                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", plan.sourceFile)
                                    }.getOrNull()
                                } else null
                                val cb = activeFileChooserCallback
                                activeFileChooserCallback = null
                                cb?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
                            }
                            return true
                        }
                    }

                    webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        if (completed.get() || downloadFetchDispatched) return@setDownloadListener
                        val dlName = extractFilenameFromDisposition(contentDisposition)
                            ?: url.substringAfterLast('/').substringBefore('?').ifBlank { "translated_doc" }

                        when {
                            url.startsWith("data:", ignoreCase = true) -> {
                                PortalBridge().onDownloadCaptured(url, dlName, mimeType)
                            }

                            url.startsWith("blob:", ignoreCase = true) -> {
                                downloadFetchDispatched = true
                                val blobScript = """
                                    (async function() {
                                      try {
                                        var bUrl = ${JSONObject.quote(url)};
                                        var cached = window.__kuroBlobMap && window.__kuroBlobMap[bUrl];
                                        var blob = cached || await (await fetch(bUrl)).blob();
                                        var reader = new FileReader();
                                        reader.onloadend = function() {
                                          if (reader.result) {
                                            window.__kuroPortal.onDownloadCaptured(String(reader.result), ${JSONObject.quote(dlName)}, blob.type || ${JSONObject.quote(mimeType)});
                                          }
                                        };
                                        reader.readAsDataURL(blob);
                                      } catch (e) {}
                                    })();
                                """.trimIndent()
                                webView.evaluateJavascript(blobScript, null)
                            }

                            url.startsWith("http", ignoreCase = true) -> {
                                downloadFetchDispatched = true
                                // Try in-page credentialed fetch first; fall back to HttpURLConnection
                                val httpFetchJs = """
                                    (async function() {
                                      try {
                                        var resp = await fetch(${JSONObject.quote(url)}, { credentials: 'include' });
                                        if (!resp.ok) throw new Error('HTTP ' + resp.status);
                                        var blob = await resp.blob();
                                        var reader = new FileReader();
                                        reader.onloadend = function() {
                                          window.__kuroPortal.onDownloadCaptured(String(reader.result || ''), ${JSONObject.quote(dlName)}, blob.type || ${JSONObject.quote(mimeType)});
                                        };
                                        reader.readAsDataURL(blob);
                                      } catch (e) {
                                        window.__kuroPortal.onPortalStatus('DOWNLOAD_HTTP_FALLBACK:' + ${JSONObject.quote(url)});
                                      }
                                    })();
                                """.trimIndent()
                                webView.evaluateJavascript(httpFetchJs, null)

                                // Also launch native IO download as parallel safety net after brief delay
                                val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
                                Thread {
                                    runCatching {
                                        Thread.sleep(1500L)
                                        if (completed.get()) return@Thread
                                        val bytes = downloadHttpBytes(url, cookies, userAgent, portalUrl)
                                        if (bytes != null && bytes.size >= 128 && !looksLikeHtmlPage(bytes)) {
                                            finishSuccess(CapturedPortalDownload(bytes, dlName, mimeType))
                                        }
                                    }
                                }.start()
                            }
                        }
                    }

                    val installHooksJs = buildInteractiveBlobHooksJs("__kuroPortal")

                    val inspectAcceptJs = """
                        (function() {
                          var inp = document.querySelector('input[type="file"]');
                          if (!inp) return 'NO_INPUT';
                          return 'ACCEPT:' + (inp.getAttribute('accept') || '');
                        })();
                    """.trimIndent()

                    val targetAliasesJson = JSONObject.wrap(targetNames).toString()
                    val sourceAliasesJson = JSONObject.wrap(sourceNames).toString()

                    val injectFileAndLangJs = """
                        (async function() {
                          try {
                            var inp = document.querySelector('input[type="file"]');
                            if (!inp) return 'NO_INPUT';

                            var b64 = window.__kuroPortal.getUploadBase64();
                            if (!b64 || b64.length < 16) return 'NO_FILE_DATA';
                            var bin = atob(b64);
                            var arr = new Uint8Array(bin.length);
                            for (var i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
                            var fName = window.__kuroPortal.getUploadFileName();
                            var fMime = window.__kuroPortal.getUploadMimeType();
                            var fileObj = new File([arr], fName, { type: fMime });
                            var dt = new DataTransfer();
                            dt.items.add(fileObj);
                            inp.files = dt.files;
                            inp.dispatchEvent(new Event('input', { bubbles: true }));
                            inp.dispatchEvent(new Event('change', { bubbles: true }));

                            // Select languages if controls exist in DOM
                            var targetAliases = $targetAliasesJson;
                            var sourceAliases = $sourceAliasesJson;
                            function matchesAlias(txt, aliases) {
                              var low = (txt || '').trim().toLowerCase();
                              if (!low) return false;
                              for (var k = 0; k < aliases.length; k++) {
                                var a = aliases[k].toLowerCase();
                                if (low === a || low.indexOf(a) !== -1) return true;
                              }
                              return false;
                            }

                            var selects = document.querySelectorAll('select');
                            if (selects.length === 1) {
                              for (var o = 0; o < selects[0].options.length; o++) {
                                var ot = selects[0].options[o].text + ' ' + selects[0].options[o].value;
                                if (matchesAlias(ot, targetAliases)) {
                                  selects[0].selectedIndex = o;
                                  selects[0].dispatchEvent(new Event('change', { bubbles: true }));
                                  break;
                                }
                              }
                            } else if (selects.length >= 2) {
                              for (var o0 = 0; o0 < selects[0].options.length; o0++) {
                                var s0t = selects[0].options[o0].text + ' ' + selects[0].options[o0].value;
                                if (matchesAlias(s0t, sourceAliases)) {
                                  selects[0].selectedIndex = o0;
                                  selects[0].dispatchEvent(new Event('change', { bubbles: true }));
                                  break;
                                }
                              }
                              var dstSel = selects[selects.length - 1];
                              for (var o1 = 0; o1 < dstSel.options.length; o1++) {
                                var s1t = dstSel.options[o1].text + ' ' + dstSel.options[o1].value;
                                if (matchesAlias(s1t, targetAliases)) {
                                  dstSel.selectedIndex = o1;
                                  dstSel.dispatchEvent(new Event('change', { bubbles: true }));
                                  break;
                                }
                              }
                            }

                            // Custom Radix / Lovable / Google chip language selectors
                            var targetCode = targetAliases[0] || '';
                            if (selects.length === 0) {
                              var langButtons = document.querySelectorAll('[role="combobox"], button[aria-haspopup="listbox"], button[data-language]');
                              for (var lb = 0; lb < langButtons.length; lb++) {
                                var btn = langButtons[lb];
                                var bText = (btn.innerText || btn.textContent || '').toLowerCase();
                                // Skip if already matches target language
                                if (matchesAlias(bText, targetAliases)) continue;
                                // Heuristic: last combobox usually controls target language
                                if (lb === langButtons.length - 1 || /target|destino|to|traducir a/i.test(btn.getAttribute('aria-label') || bText)) {
                                  btn.click();
                                  await new Promise(function(r) { setTimeout(r, 220); });
                                  var opts = document.querySelectorAll('[role="option"], [data-radix-collection-item], li');
                                  for (var op = 0; op < opts.length; op++) {
                                    var ot2 = (opts[op].innerText || opts[op].textContent || '').trim();
                                    if (matchesAlias(ot2, targetAliases)) {
                                      opts[op].click();
                                      break;
                                    }
                                  }
                                }
                              }
                            }
                            return 'UPLOADED:' + (inp.files ? inp.files.length : 0);
                          } catch (err) {
                            return 'ERR:' + String(err);
                          }
                        })();
                    """.trimIndent()

                    val clickTranslateAndPollDownloadJs = """
                        (function() {
                          try {
                            var bodyText = (document.body ? document.body.innerText : '') || '';
                            var lowBody = bodyText.toLowerCase();
                            if (/unusual traffic|verify you are human|captcha|recaptcha|sign in to continue/i.test(lowBody)) {
                              return 'BLOCKED_CAPTCHA';
                            }

                            // 1. Check if a download link/button already appeared
                            var anchors = document.querySelectorAll('a[href]');
                            for (var i = 0; i < anchors.length; i++) {
                              var a = anchors[i];
                              var href = a.href || '';
                              var dl = a.getAttribute('download') || '';
                              var aTxt = (a.innerText || a.textContent || '').trim();
                              if (dl || href.indexOf('blob:') === 0 ||
                                  /\.(docx|epub|pdf)(\?|$)/i.test(href) ||
                                  /download translation|descargar traducción|descargar documento|download file|descargar/i.test(aTxt)) {
                                a.click();
                                return 'TRIGGERED_DOWNLOAD:' + href;
                              }
                            }

                            var buttons = document.querySelectorAll('button, input[type="submit"]');
                            for (var b = 0; b < buttons.length; b++) {
                              var bt = buttons[b];
                              if (bt.disabled) continue;
                              var txt = (bt.innerText || bt.value || bt.textContent || '').trim();
                              if (/download translation|descargar traducción|descargar epub|descargar pdf|descargar docx|descargar archivo|download/i.test(txt)) {
                                bt.click();
                                return 'CLICKED_DOWNLOAD_BTN';
                              }
                            }

                            // 2. If last Blob URL captured and not yet auto-downloaded
                            if (window.__kuroLastBlobObj && !window.__kuroBlobAlreadySent) {
                              window.__kuroBlobAlreadySent = true;
                              var r = new FileReader();
                              r.onloadend = function() {
                                if (r.result) {
                                  window.__kuroPortal.onDownloadCaptured(String(r.result), 'translated_doc', window.__kuroLastBlobObj.type || '');
                                }
                              };
                              r.readAsDataURL(window.__kuroLastBlobObj);
                              return 'STREAMING_BLOB';
                            }

                            // 3. Otherwise click Translate button if visible & enabled
                            if (!window.__kuroTranslateClicked) {
                              for (var t = 0; t < buttons.length; t++) {
                                var tb = buttons[t];
                                if (tb.disabled) continue;
                                var tTxt = (tb.innerText || tb.value || tb.textContent || '').trim();
                                var aria = (tb.getAttribute('aria-label') || '').trim();
                                if (/^(traducir|translate|convert|convertir|iniciar|start|translate document|traducir documento)$/i.test(tTxt) ||
                                    /traducir|translate/i.test(tTxt) || /traducir|translate/i.test(aria)) {
                                  window.__kuroTranslateClicked = true;
                                  tb.click();
                                  return 'CLICKED_TRANSLATE';
                                }
                              }
                            }

                            return 'WAIT';
                          } catch (e) {
                            return 'WAIT';
                          }
                        })();
                    """.trimIndent()

                    var pageStartedAutomation = false
                    var uploadTriggered = false

                    fun pollPortalLoop(step: Int) {
                        if (completed.get() || !cont.isActive) return
                        if (isCancelledOrPaused()) {
                            finishError(kotlinx.coroutines.CancellationException("Tarea pausada o cancelada"))
                            return
                        }
                        if (step > 180) {
                            finishError(IOException("Tiempo de espera agotado en ${provider.labelEs}."))
                            return
                        }
                        webView.evaluateJavascript(installHooksJs, null)

                        if (!uploadTriggered) {
                            webView.evaluateJavascript(inspectAcceptJs) { raw ->
                                if (completed.get()) return@evaluateJavascript
                                val res = unwrapJsString(raw)
                                if (res.startsWith("ACCEPT:")) {
                                    val acceptAttr = res.removePrefix("ACCEPT:")
                                    uploadTriggered = true
                                    portalScope.launch {
                                        val planResult = runCatching {
                                            withContext(Dispatchers.IO) { chooseUploadFile(acceptAttr) }
                                        }
                                        val plan = planResult.getOrElse { err ->
                                            finishError(err)
                                            return@launch
                                        }
                                        if (completed.get()) return@launch
                                        activePlan = plan
                                        onStatus("Subiendo archivo a ${provider.labelEs}...")
                                        webView.evaluateJavascript(injectFileAndLangJs) { uploadRes ->
                                            val uStr = unwrapJsString(uploadRes)
                                            if (uStr.startsWith("ERR:") || uStr == "NO_FILE_DATA") {
                                                uploadTriggered = false
                                            }
                                            mainHandler.postDelayed({ pollPortalLoop(step + 1) }, 500L)
                                        }
                                    }
                                } else {
                                    mainHandler.postDelayed({ pollPortalLoop(step + 1) }, 350L)
                                }
                            }
                            return
                        }

                        webView.evaluateJavascript(clickTranslateAndPollDownloadJs) { raw ->
                            if (completed.get()) return@evaluateJavascript
                            val status = unwrapJsString(raw)
                            when {
                                status == "BLOCKED_CAPTCHA" -> {
                                    finishError(IOException("${provider.labelEs} solicitó verificación CAPTCHA."))
                                }
                                status == "CLICKED_TRANSLATE" -> {
                                    onStatus("${provider.labelEs} traduciendo documento...")
                                    mainHandler.postDelayed({ pollPortalLoop(step + 1) }, 700L)
                                }
                                status.startsWith("TRIGGERED_DOWNLOAD:") -> {
                                    onStatus("Descargando archivo traducido desde ${provider.labelEs}...")
                                    mainHandler.postDelayed({ pollPortalLoop(step + 1) }, 900L)
                                }
                                else -> {
                                    mainHandler.postDelayed({ pollPortalLoop(step + 1) }, 650L)
                                }
                            }
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            return AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (completed.get() || pageStartedAutomation) return
                            pageStartedAutomation = true
                            webView.evaluateJavascript(installHooksJs, null)
                            mainHandler.postDelayed({ pollPortalLoop(0) }, 300L)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !completed.get()) {
                                val desc = error?.description?.toString().orEmpty().ifBlank { "Error de red en ${provider.labelEs}" }
                                finishError(IOException(desc))
                            }
                        }
                    }

                    onStatus("Cargando ${provider.labelEs} de forma invisible...")
                    webView.loadUrl(portalUrl)
                }
            }
        }
        return result ?: throw IOException("Tiempo de espera agotado al descargar desde ${provider.labelEs}.")
    }

    private fun downloadHttpBytes(urlStr: String, cookies: String, userAgent: String, referer: String): ByteArray? {
        return runCatching {
            var currentUrl = urlStr.trim()
            var currentReferer = referer
            val mergedCookies = LinkedHashMap<String, String>()
            fun absorbCookies(raw: String?) {
                raw?.split(';')?.forEach { part ->
                    val eq = part.indexOf('=')
                    if (eq > 0) {
                        val k = part.substring(0, eq).trim()
                        val v = part.substring(eq + 1).trim()
                        if (k.isNotEmpty()) mergedCookies[k] = v
                    }
                }
            }
            absorbCookies(cookies)

            var hop = 0
            while (hop < 10) {
                hop++
                val parsed = URL(currentUrl)
                val wmCookies = runCatching { CookieManager.getInstance().getCookie(currentUrl).orEmpty() }.getOrDefault("")
                absorbCookies(wmCookies)
                val cookieHeader = mergedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    setRequestProperty(
                        "User-Agent",
                        userAgent.ifBlank { "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36" }
                    )
                    setRequestProperty("Accept", "*/*")
                    if (cookieHeader.isNotBlank()) setRequestProperty("Cookie", cookieHeader)
                    if (currentReferer.isNotBlank()) setRequestProperty("Referer", currentReferer)
                }
                try {
                    conn.headerFields?.forEach { (k, vals) ->
                        if (k.equals("Set-Cookie", ignoreCase = true)) {
                            vals.forEach { sc -> absorbCookies(sc.substringBefore(';')) }
                        }
                    }
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return null
                        currentReferer = currentUrl
                        currentUrl = URL(parsed, loc).toString()
                        continue
                    }
                    if (code !in 200..299) return null
                    return conn.inputStream.use { it.readBytes() }
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }

    private fun unwrapJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            when (val tok = JSONTokener(raw).nextValue()) {
                is String -> tok
                else -> raw.trim('"')
            }
        }.getOrDefault(raw.trim('"'))
    }

    private fun extractFilenameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        return Regex("""filename\*?=(?:UTF-8'')?"?([^";]+)"?""", RegexOption.IGNORE_CASE)
            .find(disposition)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun buildLangAliases(code: String): List<String> {
        val norm = code.trim().lowercase(Locale.ROOT)
        val entry = SUPPORTED_TRANSLATION_LANGUAGES.firstOrNull { it.code.equals(norm, true) }
        val englishName = when (norm) {
            "es" -> "spanish"
            "en" -> "english"
            "ja" -> "japanese"
            "ko" -> "korean"
            "zh-cn", "zh" -> "chinese"
            "fr" -> "french"
            "de" -> "german"
            "it" -> "italian"
            "pt" -> "portuguese"
            "ru" -> "russian"
            else -> norm
        }
        return listOfNotNull(
            norm,
            norm.substringBefore('-'),
            entry?.labelEs?.lowercase(Locale.ROOT),
            englishName
        ).distinct()
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim().replace(Regex("""[^a-zA-Z0-9._-]"""), "_").take(72).ifBlank { "documento_traducido" }

    private fun looksLikePdf(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        return bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        return bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
    }

    private fun looksLikeHtmlPage(bytes: ByteArray): Boolean {
        val head = bytes.take(128).toByteArray().toString(Charsets.UTF_8).trim().lowercase(Locale.ROOT)
        return head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("<head")
    }

    private fun isArchiveValidEpub(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 256L) return false
        ZipFile(file).use { zip ->
            zip.getEntry("META-INF/container.xml") != null ||
                zip.entries().asSequence().any { it.name.endsWith(".opf", ignoreCase = true) }
        }
    }.getOrDefault(false)
}
