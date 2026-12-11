package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.repository.KuroRepository
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

enum class NovelAcquisitionSource(val id: String, val label: String, val shortLabel: String) {
    AUTO_WPD_PRIORITY("auto", "Automático (WP prioridad)", "Auto (WP→AO3→Nativo)"),
    WPD_ONLY("wpd", "Solo WP Downloader (wpd.my)", "WP Downloader"),
    AO3_OFFICIAL("ao3", "AO3 EPUB Oficial", "AO3 Oficial"),
    KURO_NATIVE("native", "Extractor Nativo Kuro", "Nativo Kuro");

    companion object {
        fun fromId(id: String?): NovelAcquisitionSource =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO_WPD_PRIORITY
    }
}

data class NovelEpubAcquisitionResult(
    val sourceUsed: String,
    val epubFile: File,
    val title: String,
    val author: String,
    val summary: String,
    val coverBytes: ByteArray?,
    val chapters: List<ExtractedNovelChapter>,
    val expectedChapterCount: Int,
    val isComplete: Boolean,
    val warningMessage: String? = null
)

/**
 * Automated novel downloader prioritizing WP Downloader (https://wpd.my/webnovel-to-epub/),
 * validating the EPUB archive and chapter count, and either strictly enforcing a user-chosen
 * source or transparently reporting any automatic fallback to AO3 official / native extractor.
 */
object WpDownloaderService {

    const val WP_DOWNLOADER_URL = "https://wpd.my/webnovel-to-epub/"
    const val WPD_TIMEOUT_MS = 90_000L
    const val WPD_MAX_ATTEMPTS = 3

    private data class WpdAttemptOutcome(
        val file: File? = null,
        val failureReason: String? = null,
        val retryable: Boolean = true
    )

    fun isEpubPackageAcceptable(
        chapters: List<ExtractedNovelChapter>,
        expectedHint: Int
    ): Boolean {
        if (chapters.isEmpty()) return false
        if (chapters.size == 1) {
            val only = chapters.first()
            val lower = only.plainPreview.lowercase(Locale.ROOT)
            val looksLikeStubError = only.wordCount < 45 && (
                lower.contains("error") ||
                    lower.contains("cloudflare") ||
                    lower.contains("not found") ||
                    lower.contains("captcha") ||
                    lower.contains("failed")
                )
            if (looksLikeStubError) return false
        }
        if (expectedHint >= 4) {
            val minRequired = kotlin.math.ceil(expectedHint * 0.4).toInt().coerceAtLeast(2)
            if (chapters.size < minRequired) return false
        }
        return true
    }

    fun detectPlatform(novelUrl: String): String {
        val host = runCatching { URI(novelUrl.trim()).host?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        return when {
            host.contains("wattpad") -> "Wattpad"
            host.contains("webnovel") -> "WebNovel"
            host.contains("archiveofourown") -> "AO3"
            host.contains("royalroad") -> "RoyalRoad"
            host.contains("scribblehub") -> "ScribbleHub"
            host.contains("fanfiction") -> "FanFiction"
            else -> host.ifBlank { "Web" }
        }
    }

    suspend fun acquireNovelAsValidatedEpub(
        context: Context,
        repository: KuroRepository,
        novelUrl: String,
        seriesId: String?,
        adGuardEnabled: Boolean,
        expectedChapterCountHint: Int = 0,
        preferredSource: NovelAcquisitionSource = NovelAcquisitionSource.AUTO_WPD_PRIORITY,
        onStatus: (String) -> Unit
    ): NovelEpubAcquisitionResult {
        val cleanUrl = novelUrl.trim()
        val platform = detectPlatform(cleanUrl)
        val workDir = File(context.filesDir, "kuro_novel_pipeline").apply { mkdirs() }
        var wpdFailureReason: String? = null

        // 0. Direct EPUB file URL fast-path
        val directEpub = withContext(Dispatchers.IO) {
            runCatching { tryDownloadDirectEpubUrl(cleanUrl, workDir, onStatus) }.getOrNull()
        }
        if (directEpub != null) {
            return directEpub
        }

        // 1. AO3 Official EPUB fast-path (try immediately for AO3 links instead of waiting on wpd.my)
        val ao3Match = Regex("""archiveofourown\.org/works/(\d+)""", RegexOption.IGNORE_CASE).find(cleanUrl)
        val ao3Id = ao3Match?.groupValues?.getOrNull(1)
        if (preferredSource == NovelAcquisitionSource.AO3_OFFICIAL && ao3Id.isNullOrBlank()) {
            throw IllegalStateException("La fuente AO3 EPUB Oficial requiere un enlace válido de archiveofourown.org/works/ID.")
        }
        if (!ao3Id.isNullOrBlank() &&
            (preferredSource == NovelAcquisitionSource.AUTO_WPD_PRIORITY ||
                preferredSource == NovelAcquisitionSource.AO3_OFFICIAL)
        ) {
            onStatus("Descargando EPUB oficial de AO3...")
            val ao3Attempt = runCatching {
                val cookies = runCatching { CookieManager.getInstance().getCookie(cleanUrl).orEmpty() }.getOrDefault("")
                val file = WebNovelExtractor.downloadAo3OfficialEpubToFile(
                    destDir = workDir,
                    workId = ao3Id,
                    userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                    cookies = cookies
                )
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                NovelEpubAcquisitionResult(
                    sourceUsed = "AO3 EPUB Oficial",
                    epubFile = file,
                    title = pkg.title,
                    author = pkg.author,
                    summary = pkg.summary,
                    coverBytes = pkg.coverBytes,
                    chapters = pkg.chapters,
                    expectedChapterCount = pkg.chapters.size,
                    isComplete = true
                )
            }
            val ao3Result = ao3Attempt.getOrNull()
            if (ao3Result != null) return ao3Result
            if (preferredSource == NovelAcquisitionSource.AO3_OFFICIAL) {
                throw IllegalStateException(
                    "Falló AO3 EPUB Oficial: ${ao3Attempt.exceptionOrNull()?.message ?: "error de red"}. Cambia de fuente manualmente si deseas probar otro extractor."
                )
            }
        }

        // 2. WP Downloader (for WPD_ONLY or WPD-supported platforms in AUTO mode) with retry + backoff
        val isWpdSupportedPlatform = platform in setOf("Wattpad", "WebNovel", "RoyalRoad", "ScribbleHub", "AO3") ||
            cleanUrl.contains("inkitt.com", ignoreCase = true)
        if (preferredSource == NovelAcquisitionSource.WPD_ONLY ||
            (preferredSource == NovelAcquisitionSource.AUTO_WPD_PRIORITY && isWpdSupportedPlatform)
        ) {
            var resolvedWpdResult: NovelEpubAcquisitionResult? = null
            for (attempt in 1..WPD_MAX_ATTEMPTS) {
                onStatus(
                    if (attempt == 1) "Conectando con WP Downloader ($platform)…"
                    else "Reintentando WP Downloader (intento $attempt/$WPD_MAX_ATTEMPTS)…"
                )
                KuroDiagnostics.record(
                    operation = "auto_novel_acquire",
                    stage = "WPD_ATTEMPT_$attempt",
                    message = "Intentando descarga en WP Downloader ($preferredSource) intento $attempt/$WPD_MAX_ATTEMPTS para $platform"
                )
                val outcome = runCatching {
                    tryDownloadViaWpDownloader(context, cleanUrl, workDir, adGuardEnabled, onStatus)
                }.getOrElse { err ->
                    WpdAttemptOutcome(
                        file = null,
                        failureReason = err.message?.takeIf { it.isNotBlank() } ?: "error inesperado",
                        retryable = true
                    )
                }
                val wpdFile = outcome.file
                if (wpdFile != null && wpdFile.exists() && wpdFile.length() > 512L) {
                    val parsedPkg = runCatching { DocxConverter.extractPackageFromEpubFile(wpdFile) }.getOrNull()
                    if (parsedPkg != null && isEpubPackageAcceptable(parsedPkg.chapters, expectedChapterCountHint)) {
                        val expected = maxOf(expectedChapterCountHint, parsedPkg.chapters.size)
                        val complete = expectedChapterCountHint <= 0 || parsedPkg.chapters.size >= expectedChapterCountHint
                        resolvedWpdResult = NovelEpubAcquisitionResult(
                            sourceUsed = "WP Downloader (wpd.my)",
                            epubFile = wpdFile,
                            title = parsedPkg.title,
                            author = parsedPkg.author,
                            summary = parsedPkg.summary,
                            coverBytes = parsedPkg.coverBytes,
                            chapters = parsedPkg.chapters,
                            expectedChapterCount = expected,
                            isComplete = complete,
                            warningMessage = if (!complete) {
                                "WP Downloader incluyó ${parsedPkg.chapters.size}/$expected capítulos detectados."
                            } else null
                        )
                        break
                    } else {
                        val chapterCount = parsedPkg?.chapters?.size ?: 0
                        wpdFile.delete()
                        wpdFailureReason = if (parsedPkg != null && chapterCount > 0 && expectedChapterCountHint >= 4) {
                            "WP Downloader devolvió un EPUB incompleto ($chapterCount/$expectedChapterCountHint cap.)"
                        } else {
                            "WP Downloader devolvió un archivo inválido o sin capítulos"
                        }
                        KuroDiagnostics.record(
                            operation = "auto_novel_acquire",
                            stage = "WPD_INCOMPLETE",
                            message = "$wpdFailureReason (intento $attempt/$WPD_MAX_ATTEMPTS)",
                            severity = DiagnosticSeverity.WARN
                        )
                    }
                } else {
                    wpdFailureReason = outcome.failureReason
                        ?: "WP Downloader (wpd.my) no respondió o no devolvió el EPUB"
                    KuroDiagnostics.record(
                        operation = "auto_novel_acquire",
                        stage = "WPD_FAIL",
                        message = "Intento $attempt/$WPD_MAX_ATTEMPTS fallido: $wpdFailureReason",
                        severity = DiagnosticSeverity.WARN
                    )
                    if (!outcome.retryable) break
                }

                if (attempt < WPD_MAX_ATTEMPTS) {
                    val backoffMs = 1_500L * attempt
                    onStatus("WP Downloader ocupado; reintentando en ${backoffMs / 1000}s…")
                    delay(backoffMs)
                }
            }

            if (resolvedWpdResult != null) return resolvedWpdResult

            if (preferredSource == NovelAcquisitionSource.WPD_ONLY) {
                throw IllegalStateException(
                    "WP Downloader (wpd.my) falló tras $WPD_MAX_ATTEMPTS intentos: $wpdFailureReason. Cambia la fuente manualmente a Automático o Extractor Nativo Kuro para continuar."
                )
            }
        }

        // 3. Kuro Native Fast Novel Crawler
        val fallbackNotice = if (preferredSource == NovelAcquisitionSource.AUTO_WPD_PRIORITY && wpdFailureReason != null) {
            "WP Downloader no disponible ($wpdFailureReason). Cambiando a Extractor Nativo Kuro…"
        } else {
            "Descubriendo capítulos con Extractor Nativo Kuro…"
        }
        onStatus(fallbackNotice)
        KuroDiagnostics.record(
            operation = "auto_novel_acquire",
            stage = if (preferredSource == NovelAcquisitionSource.KURO_NATIVE) "NATIVE_EXPLICIT" else "NATIVE_FALLBACK",
            message = "Extractor nativo ($preferredSource) para $platform" + (wpdFailureReason?.let { " tras wpd.my: $it" } ?: "")
        )
        val draft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
            context = context,
            url = cleanUrl,
            adGuardEnabled = adGuardEnabled,
            onStatus = onStatus
        )
        if (draft == null) {
            val detail = wpdFailureReason?.let { " (WP Downloader también falló: $it)" }.orEmpty()
            throw IllegalStateException("No se pudo detectar el índice ni descargar capítulos desde $cleanUrl$detail.")
        }

        val unlocked = draft.chapters.filter { !it.isLocked }
        if (unlocked.isEmpty()) {
            if (!draft.warningMessage.isNullOrBlank() && draft.warningMessage == WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR) {
                throw IllegalStateException(WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR)
            }
            // Single-chapter page fallback
            val singleRes = WebSeriesCrawler.extractSingleNovelChapterFast(
                context = context,
                chapterLink = DiscoveredChapterLink(
                    id = cleanUrl,
                    index = 1,
                    title = draft.seriesTitle.ifBlank { "Capítulo 1" },
                    url = cleanUrl
                ),
                adGuardEnabled = adGuardEnabled
            )
            val singleChapter = singleRes.chapter
            if (singleChapter != null) {
                val file = File(workDir, "native_single_${System.currentTimeMillis()}.epub")
                EpubBuilder.buildEpub(
                    outputFile = file,
                    title = draft.seriesTitle.ifBlank { singleChapter.title },
                    author = draft.author,
                    summary = draft.summary,
                    chapters = listOf(singleChapter.copy(chapterNumber = 1))
                )
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                val singleFallbackWarn = if (preferredSource == NovelAcquisitionSource.AUTO_WPD_PRIORITY && wpdFailureReason != null) {
                    "Respaldo automático: WP Downloader no disponible ($wpdFailureReason); se usó Extractor Nativo Kuro."
                } else null
                return NovelEpubAcquisitionResult(
                    sourceUsed = "Extractor Nativo Kuro (página directa)",
                    epubFile = file,
                    title = pkg.title,
                    author = pkg.author,
                    summary = pkg.summary,
                    coverBytes = pkg.coverBytes,
                    chapters = pkg.chapters,
                    expectedChapterCount = pkg.chapters.size,
                    isComplete = true,
                    warningMessage = singleFallbackWarn
                )
            }
            val combinedErr = listOfNotNull(
                singleRes.skippedReason?.takeIf { it.isNotBlank() },
                draft.warningMessage?.takeIf { it.isNotBlank() },
                wpdFailureReason?.let { "WP Downloader: $it" }
            ).distinct().joinToString(" · ")
            throw IllegalStateException(
                combinedErr.ifBlank { "Todos los capítulos detectados están bloqueados/VIP o no hay capítulos accesibles." }
            )
        }

        val concurrency = AdaptiveResourceManager.recommendAdaptiveNetConcurrency(context).coerceIn(4, 14)
        val workerCount = concurrency.coerceAtMost(unlocked.size.coerceAtLeast(1))
        val channel = Channel<Pair<Int, DiscoveredChapterLink>>(unlocked.size)
        unlocked.forEachIndexed { idx, link -> channel.trySend(idx to link) }
        channel.close()
        val resultsMap = ConcurrentHashMap<Int, ExtractedNovelChapter?>()
        val doneCounter = AtomicInteger(0)
        val lastUiReportMs = AtomicLong(0L)
        coroutineScope {
            repeat(workerCount) {
                launch(Dispatchers.IO) {
                    for ((idx, link) in channel) {
                        val res = WebSeriesCrawler.extractSingleNovelChapterFast(context, link, adGuardEnabled)
                        resultsMap[idx] = res.chapter
                        val done = doneCounter.incrementAndGet()
                        val now = System.currentTimeMillis()
                        val prev = lastUiReportMs.get()
                        if (done == unlocked.size || (now - prev >= 220L && lastUiReportMs.compareAndSet(prev, now))) {
                            onStatus("Extrayendo nativo (${workerCount}x) $done/${unlocked.size}: ${link.title}")
                        }
                    }
                }
            }
        }
        val extractedPairs = (0 until unlocked.size).map { idx -> idx to resultsMap[idx] }

        val extractedChapters = mutableListOf<ExtractedNovelChapter>()
        var failedCount = 0
        extractedPairs.forEach { (_, ch) ->
            if (ch != null) {
                extractedChapters.add(ch.copy(chapterNumber = extractedChapters.size + 1))
            } else {
                failedCount++
            }
        }
        if (extractedChapters.isEmpty()) {
            throw IllegalStateException("El extractor nativo no obtuvo texto legible en ninguno de los ${unlocked.size} capítulos.")
        }

        val builtFile = File(workDir, "native_${System.currentTimeMillis()}.epub")
        EpubBuilder.buildEpub(
            outputFile = builtFile,
            title = draft.seriesTitle.ifBlank { "Novela Web" },
            author = draft.author,
            summary = draft.summary,
            chapters = extractedChapters
        )
        val pkg = DocxConverter.extractPackageFromEpubFile(builtFile)
        val totalExpected = maxOf(draft.chapters.size, expectedChapterCountHint)
        val complete = failedCount == 0 && draft.chapters.none { it.isLocked }
        val nativeWarn = buildList {
            if (preferredSource == NovelAcquisitionSource.AUTO_WPD_PRIORITY && wpdFailureReason != null) {
                add("Respaldo automático: WP Downloader no disponible ($wpdFailureReason); se usó Extractor Nativo Kuro.")
            }
            if (!complete) {
                add("Se obtuvieron ${extractedChapters.size}/$totalExpected capítulos (bloqueados o fallidos: ${totalExpected - extractedChapters.size}).")
            }
        }.joinToString(" ").ifBlank { null }
        return NovelEpubAcquisitionResult(
            sourceUsed = "Extractor Nativo Kuro",
            epubFile = builtFile,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes,
            chapters = pkg.chapters,
            expectedChapterCount = totalExpected,
            isComplete = complete,
            warningMessage = nativeWarn
        )
    }

    private fun tryDownloadDirectEpubUrl(
        novelUrl: String,
        workDir: File,
        onStatus: (String) -> Unit
    ): NovelEpubAcquisitionResult? {
        val pathLower = runCatching { URI(novelUrl).path?.lowercase(Locale.ROOT).orEmpty() }.getOrDefault("")
        val looksEpubExt = pathLower.endsWith(".epub")
        var currentUrl = novelUrl
        if (!looksEpubExt) {
            // Quick HEAD probe only to detect direct application/epub+zip links
            val isDirectEpubHeader = runCatching {
                val conn = (URL(novelUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    requestMethod = "HEAD"
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Chrome/120.0 Mobile Safari/537.36")
                }
                try {
                    val ct = conn.contentType?.lowercase(Locale.ROOT).orEmpty()
                    val disp = conn.getHeaderField("Content-Disposition")?.lowercase(Locale.ROOT).orEmpty()
                    currentUrl = conn.url.toString()
                    conn.responseCode in 200..299 && (ct.contains("epub") || disp.contains(".epub"))
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
            if (!isDirectEpubHeader) return null
        }

        onStatus("Descargando archivo EPUB directo...")
        val outFile = File(workDir, "direct_${System.currentTimeMillis()}.epub")
        val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 25_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Chrome/120.0 Mobile Safari/537.36")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            AdaptiveResourceManager.writeFileAtomically(outFile) { tmp ->
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output -> input.copyTo(output) }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!outFile.exists() || outFile.length() < 512L) {
            outFile.delete()
            return null
        }
        val pkg = runCatching { DocxConverter.extractPackageFromEpubFile(outFile) }.getOrNull()
        if (pkg == null || pkg.chapters.isEmpty()) {
            outFile.delete()
            return null
        }
        return NovelEpubAcquisitionResult(
            sourceUsed = "EPUB Directo",
            epubFile = outFile,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes,
            chapters = pkg.chapters,
            expectedChapterCount = pkg.chapters.size,
            isComplete = true
        )
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private suspend fun tryDownloadViaWpDownloader(
        context: Context,
        novelUrl: String,
        workDir: File,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): WpdAttemptOutcome {
        val captured = withTimeoutOrNull(WPD_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Triple<String?, ByteArray?, String?>> { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = false
                    )
                    val webView = attached.webView
                    webView.settings.setSupportMultipleWindows(true)
                    webView.settings.javaScriptCanOpenWindowsAutomatically = true
                    val mainHandler = Handler(Looper.getMainLooper())
                    val chunkAssembler = WebBlobChunkAssembler(context.cacheDir)
                    var finished = false
                    var lastCapturedError: String? = null
                    fun finish(urlOrNull: String?, bytesOrNull: ByteArray?, errOrNull: String? = lastCapturedError) {
                        if (finished) return
                        finished = true
                        runCatching { chunkAssembler.cleanupAll() }
                        mainHandler.post {
                            HiddenWebViewHost.flushCookies()
                            attached.cleanup()
                        }
                        if (cont.isActive) cont.resume(Triple(urlOrNull, bytesOrNull, errOrNull))
                    }

                    cont.invokeOnCancellation { finish(null, null, "Operación cancelada") }

                    class WpdBridge {
                        @JavascriptInterface
                        fun onDownloadCaptured(base64: String, fileName: String, mimeType: String = "") {
                            runCatching {
                                val pure = base64.substringAfter("base64,", base64)
                                val decoded = Base64.decode(pure, Base64.DEFAULT)
                                if (decoded.size > 512) finish(fileName, decoded, null)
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
                            val res = chunkAssembler.finish(transferId) ?: return
                            val (tmpFile, fName, _) = res
                            runCatching {
                                val bytes = tmpFile.readBytes()
                                tmpFile.delete()
                                if (bytes.size > 512) finish(fName, bytes, null)
                            }.onFailure { runCatching { tmpFile.delete() } }
                        }

                        @JavascriptInterface
                        fun onHttpUrlTriggered(urlStr: String, suggestedName: String) {
                            if (urlStr.startsWith("http", ignoreCase = true)) {
                                finish(urlStr, null, null)
                            }
                        }

                        @JavascriptInterface
                        fun onDownloadError(msg: String) {
                            if (msg.isNotBlank()) lastCapturedError = msg.trim()
                            KuroDiagnostics.record("wpd_bridge", "WPD_UI_ERR", msg)
                        }

                        @JavascriptInterface
                        fun onWpdError(msg: String) {
                            if (msg.isNotBlank()) lastCapturedError = msg.trim()
                            KuroDiagnostics.record("wpd_bridge", "WPD_UI_MSG", msg)
                        }
                    }
                    webView.addJavascriptInterface(WpdBridge(), "KuroWpd")

                    webView.webChromeClient = object : android.webkit.WebChromeClient() {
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
                                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                                        val u = req?.url?.toString().orEmpty()
                                        if (u.startsWith("http", ignoreCase = true)) finish(u, null, null)
                                        mainHandler.post { runCatching { destroy() } }
                                        return true
                                    }
                                }
                                setDownloadListener { dlUrl, _, _, _, _ ->
                                    if (dlUrl.startsWith("http", ignoreCase = true)) finish(dlUrl, null, null)
                                    mainHandler.post { runCatching { destroy() } }
                                }
                            }
                            transport.webView = popup
                            resultMsg.sendToTarget()
                            return true
                        }
                    }

                    webView.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
                        val dlName = DeviceDownloadExporter.extractFilenameFromDisposition(contentDisposition) ?: "wpd_novel.epub"
                        when {
                            url.startsWith("data:", ignoreCase = true) -> {
                                WpdBridge().onDownloadCaptured(url, dlName, mimeType)
                            }
                            url.startsWith("blob:", ignoreCase = true) -> {
                                val jsBlob = """
                                    (async function() {
                                      try {
                                        var bUrl = ${org.json.JSONObject.quote(url)};
                                        var blob = (window.__kuroBlobMap && window.__kuroBlobMap[bUrl]) || await (await fetch(bUrl)).blob();
                                        if (window.__kuroSendBlobToBridge) {
                                          await window.__kuroSendBlobToBridge(blob, ${org.json.JSONObject.quote(dlName)}, blob.type || 'application/epub+zip');
                                        }
                                      } catch (e) { KuroWpd.onWpdError(String(e)); }
                                    })();
                                """.trimIndent()
                                webView.evaluateJavascript(jsBlob, null)
                            }
                            url.startsWith("http", ignoreCase = true) -> {
                                finish(url, null, null)
                            }
                        }
                    }

                    val submitJs = """
                        (function() {
                          try {
                            var input = document.querySelector('input[type="url"], input[name*="url" i], input[placeholder*="wattpad" i], input[placeholder*="http" i], input[type="text"]');
                            if (!input) return 'NO_INPUT';
                            var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                            nativeSetter.call(input, ${org.json.JSONObject.quote(novelUrl)});
                            input.dispatchEvent(new Event('input', { bubbles: true }));
                            input.dispatchEvent(new Event('change', { bubbles: true }));
                            var formEl = input.closest('form');
                            var scopeEl = formEl || document;
                            var sel = scopeEl.querySelector('select') || document.querySelector('select');
                            if (sel) {
                              for (var i = 0; i < sel.options.length; i++) {
                                if (/epub/i.test(sel.options[i].value) || /epub/i.test(sel.options[i].text)) {
                                  sel.selectedIndex = i;
                                  sel.dispatchEvent(new Event('change', { bubbles: true }));
                                  break;
                                }
                              }
                            }
                            var radios = scopeEl.querySelectorAll('input[type="radio"], button[data-format]');
                            radios.forEach(function(r) {
                              if (/epub/i.test(r.value || r.textContent || '')) r.click();
                            });
                            var candidates = scopeEl.querySelectorAll('button[type="submit"], input[type="submit"], button');
                            var btn = null;
                            for (var b = 0; b < candidates.length; b++) {
                              if (candidates[b].disabled) continue;
                              var bTxt = (candidates[b].innerText || candidates[b].value || candidates[b].textContent || '').trim();
                              if (candidates[b].type === 'submit' || /convert|download|descargar|epub|start|get|fetch|enviar|submit/i.test(bTxt)) {
                                btn = candidates[b];
                                break;
                              }
                            }
                            if (btn) { btn.click(); return 'SUBMITTED'; }
                            if (formEl) {
                              if (formEl.requestSubmit) formEl.requestSubmit(); else formEl.submit();
                              return 'SUBMITTED';
                            }
                            return 'NO_BTN';
                          } catch (e) { return 'ERR:' + e; }
                        })();
                    """.trimIndent()

                    val pollLinkJs = """
                        (function() {
                          try {
                            var txt = (document.body ? document.body.innerText : '') || '';
                            if (/cloudflare|verify you are human|captcha|turnstile/i.test(txt)) return 'CAPTCHA';
                            if (/not supported|unsupported url|invalid url|error converting|failed to fetch/i.test(txt)) {
                              var errNode = document.querySelector('.error, .alert-danger, [role="alert"]');
                              return 'WPD_ERR:' + ((errNode && errNode.innerText) ? errNode.innerText.trim().slice(0, 120) : 'El sitio no es compatible con wpd.my');
                            }
                            var links = document.querySelectorAll('a[href]');
                            for (var i = 0; i < links.length; i++) {
                              var h = links[i].href || '';
                              var dl = links[i].getAttribute('download') || '';
                              if (/\.epub(\?|$)/i.test(h) || /download/i.test(dl) || (h.startsWith('blob:') && links[i].offsetParent !== null)) {
                                links[i].click();
                                return 'FOUND:' + h;
                              }
                            }
                            return 'WAIT';
                          } catch (e) { return 'WAIT'; }
                        })();
                    """.trimIndent()

                    var injected = false
                    fun pollLoop(step: Int) {
                        if (finished || !cont.isActive) return
                        if (step > 120) {
                            finish(null, null, "Tiempo de espera agotado en WP Downloader (wpd.my)")
                            return
                        }
                        webView.evaluateJavascript(DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("KuroWpd"), null)
                        webView.evaluateJavascript(pollLinkJs) { res ->
                            if (finished) return@evaluateJavascript
                            val unwrapped = runCatching {
                                when (val tok = JSONTokener(res ?: "").nextValue()) {
                                    is String -> tok
                                    else -> res.orEmpty()
                                }
                            }.getOrDefault(res.orEmpty())
                            when {
                                unwrapped.contains("CAPTCHA") -> {
                                    finish(null, null, "WP Downloader bloqueado por verificación captcha/anti-bot")
                                }
                                unwrapped.startsWith("WPD_ERR:") -> {
                                    finish(null, null, unwrapped.removePrefix("WPD_ERR:").ifBlank { "wpd.my rechazó el enlace" })
                                }
                                unwrapped.startsWith("FOUND:http") -> {
                                    val link = unwrapped.removePrefix("FOUND:")
                                    finish(link, null, null)
                                }
                                else -> {
                                    val delayMs = if (step < 16) 450L else 650L
                                    mainHandler.postDelayed({ pollLoop(step + 1) }, delayMs)
                                }
                            }
                        }
                    }

                    fun trySubmitWithReadiness(attempt: Int) {
                        if (finished || !cont.isActive) return
                        webView.evaluateJavascript(submitJs) { submitStatus ->
                            if (finished) return@evaluateJavascript
                            when {
                                submitStatus?.contains("SUBMITTED") == true -> {
                                    onStatus("WP Downloader generando EPUB…")
                                    pollLoop(0)
                                }
                                submitStatus?.contains("NO_INPUT") == true && attempt < 25 -> {
                                    mainHandler.postDelayed({ trySubmitWithReadiness(attempt + 1) }, 220L)
                                }
                                else -> finish(null, null, "No se pudo enviar el formulario de WP Downloader (wpd.my)")
                            }
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            view?.evaluateJavascript(DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("KuroWpd"), null)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            view?.evaluateJavascript(DocumentWebTranslatorEngine.buildInteractiveBlobHooksJs("KuroWpd"), null)
                            if (finished || injected) return
                            injected = true
                            onStatus("Enviando enlace a WP Downloader (wpd.my)…")
                            mainHandler.postDelayed({ trySubmitWithReadiness(0) }, 200L)
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                val desc = error?.description?.toString().orEmpty().ifBlank { "Error de red en wpd.my" }
                                finish(null, null, desc)
                            }
                        }
                    }
                    webView.loadUrl(WP_DOWNLOADER_URL)
                }
            }
        } ?: Triple(null, null, "Tiempo de espera agotado en WP Downloader (90s)")

        val (dlUrl, directBytes, errReason) = captured
        val outFile = File(workDir, "wpd_${System.currentTimeMillis()}.epub")
        if (directBytes != null && directBytes.size > 512) {
            FileOutputStream(outFile).use { it.write(directBytes) }
            return WpdAttemptOutcome(file = outFile)
        }
        if (!dlUrl.isNullOrBlank() && dlUrl.startsWith("http")) {
            val streamedOutcome = runCatching {
                val cookies = HiddenWebViewHost.getCookiesForUrl(dlUrl)
                val streamed = DeviceDownloadExporter.streamHttpDownloadToFile(
                    urlStr = dlUrl,
                    destFile = outFile,
                    initialCookies = cookies,
                    userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                    referer = WP_DOWNLOADER_URL
                )
                val head = streamed.file.inputStream().use { inp -> ByteArray(4).also { inp.read(it) } }
                if (head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()) {
                    WpdAttemptOutcome(file = streamed.file)
                } else {
                    streamed.file.delete()
                    WpdAttemptOutcome(null, "El enlace de wpd.my no devolvió un EPUB válido", retryable = true)
                }
            }.getOrElse { err ->
                runCatching { outFile.delete() }
                WpdAttemptOutcome(null, err.message ?: "Error al descargar el EPUB desde wpd.my", retryable = true)
            }
            return streamedOutcome
        }
        val nonRetryable = errReason?.contains("compatible", ignoreCase = true) == true
        return WpdAttemptOutcome(
            file = null,
            failureReason = errReason ?: "WP Downloader (wpd.my) no devolvió un archivo EPUB",
            retryable = !nonRetryable
        )
    }
}
