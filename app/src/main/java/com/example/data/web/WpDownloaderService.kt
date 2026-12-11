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
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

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
 * validating the EPUB archive and chapter count, and automatically falling back to AO3 official
 * EPUB or Kuro's native multi-chapter fast extractor if unavailable or blocked.
 */
object WpDownloaderService {

    const val WP_DOWNLOADER_URL = "https://wpd.my/webnovel-to-epub/"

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
        onStatus: (String) -> Unit
    ): NovelEpubAcquisitionResult {
        val cleanUrl = novelUrl.trim()
        val platform = detectPlatform(cleanUrl)
        val workDir = File(context.filesDir, "kuro_novel_pipeline").apply { mkdirs() }

        // 1. Priority 1: WP Downloader (https://wpd.my/webnovel-to-epub/)
        onStatus("Conectando con WP Downloader ($platform)...")
        KuroDiagnostics.record(
            operation = "auto_novel_acquire",
            stage = "WPD_PRIORITY",
            message = "Intentando descarga prioritaria en WP Downloader para $platform"
        )
        val wpdAttempt = runCatching {
            tryDownloadViaWpDownloader(context, cleanUrl, workDir, adGuardEnabled, onStatus)
        }
        val wpdFile = wpdAttempt.getOrNull()
        if (wpdFile != null && wpdFile.exists() && wpdFile.length() > 512L) {
            val parsedPkg = runCatching { DocxConverter.extractPackageFromEpubFile(wpdFile) }.getOrNull()
            if (parsedPkg != null && parsedPkg.chapters.isNotEmpty()) {
                val expected = maxOf(expectedChapterCountHint, parsedPkg.chapters.size)
                val complete = expectedChapterCountHint <= 0 || parsedPkg.chapters.size >= expectedChapterCountHint
                return NovelEpubAcquisitionResult(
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
            } else {
                wpdFile.delete()
                KuroDiagnostics.record(
                    operation = "auto_novel_acquire",
                    stage = "WPD_CORRUPT",
                    message = "El EPUB devuelto por WP Downloader no superó la validación de integridad"
                )
            }
        }

        // 2. Priority 2 (AO3 official EPUB when applicable)
        val ao3Match = Regex("""archiveofourown\.org/works/(\d+)""", RegexOption.IGNORE_CASE).find(cleanUrl)
        val ao3Id = ao3Match?.groupValues?.getOrNull(1)
        if (!ao3Id.isNullOrBlank()) {
            onStatus("Descargando EPUB oficial de AO3...")
            val ao3Result = runCatching {
                val cookies = runCatching { CookieManager.getInstance().getCookie(cleanUrl).orEmpty() }.getOrDefault("")
                val ao3Item = repository.downloadAo3OfficialEpub(
                    workId = ao3Id,
                    fallbackTitle = "AO3_$ao3Id",
                    seriesId = seriesId,
                    userAgent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36",
                    cookies = cookies
                )
                val path = ao3Item.internalFilePath ?: error("Archivo AO3 vacío")
                val file = File(path)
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
            }.getOrNull()
            if (ao3Result != null) return ao3Result
        }

        // 3. Priority 3: Kuro Native Fast Novel Crawler Fallback
        onStatus("WP Downloader no disponible/incompatible. Activando extractor nativo de Kuro...")
        KuroDiagnostics.record(
            operation = "auto_novel_acquire",
            stage = "NATIVE_FALLBACK",
            message = "Fallback al extractor nativo para $platform"
        )
        val draft = WebSeriesCrawler.discoverChaptersFromUrlOffscreen(
            context = context,
            url = cleanUrl,
            adGuardEnabled = adGuardEnabled
        ) ?: throw IllegalStateException("No se pudo detectar el índice ni descargar capítulos desde $cleanUrl.")

        val unlocked = draft.chapters.filter { !it.isLocked }
        if (unlocked.isEmpty()) {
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
                val created = EpubBuilder.createNovelEpubMangaItem(
                    context = context,
                    title = draft.seriesTitle.ifBlank { singleChapter.title },
                    author = draft.author,
                    summary = draft.summary,
                    sourceUrl = cleanUrl,
                    seriesId = seriesId,
                    chapters = listOf(singleChapter.copy(chapterNumber = 1))
                )
                val file = File(created.internalFilePath!!)
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                return NovelEpubAcquisitionResult(
                    sourceUsed = "Extractor Nativo Kuro (página directa)",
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
            throw IllegalStateException(
                draft.warningMessage ?: "Todos los capítulos detectados están bloqueados/VIP o no hay capítulos accesibles."
            )
        }

        val extractedChapters = mutableListOf<ExtractedNovelChapter>()
        var failedCount = 0
        unlocked.forEachIndexed { idx, link ->
            onStatus("Extrayendo capítulo nativo ${idx + 1}/${unlocked.size}: ${link.title}")
            val res = WebSeriesCrawler.extractSingleNovelChapterFast(context, link, adGuardEnabled)
            if (res.chapter != null) {
                extractedChapters.add(res.chapter.copy(chapterNumber = extractedChapters.size + 1))
            } else {
                failedCount++
            }
        }
        if (extractedChapters.isEmpty()) {
            throw IllegalStateException("El extractor nativo no obtuvo texto legible en ninguno de los ${unlocked.size} capítulos.")
        }

        val built = EpubBuilder.createNovelEpubMangaItem(
            context = context,
            title = draft.seriesTitle,
            author = draft.author,
            summary = draft.summary,
            sourceUrl = cleanUrl,
            seriesId = seriesId,
            chapters = extractedChapters
        )
        val builtFile = File(built.internalFilePath ?: throw IllegalStateException("Fallo al guardar EPUB original."))
        val pkg = DocxConverter.extractPackageFromEpubFile(builtFile)
        val totalExpected = maxOf(draft.chapters.size, expectedChapterCountHint)
        val complete = failedCount == 0 && draft.chapters.none { it.isLocked }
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
            warningMessage = if (!complete) {
                "Se obtuvieron ${extractedChapters.size}/$totalExpected capítulos (bloqueados o fallidos: ${totalExpected - extractedChapters.size})."
            } else null
        )
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private suspend fun tryDownloadViaWpDownloader(
        context: Context,
        novelUrl: String,
        workDir: File,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): File? = withTimeoutOrNull(38_000L) {
        val capturedDownloadUrl = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Pair<String?, ByteArray?>> { cont ->
                val webView = WebView(context)
                var finished = false
                fun finish(urlOrNull: String?, bytesOrNull: ByteArray?) {
                    if (finished) return
                    finished = true
                    Handler(Looper.getMainLooper()).post {
                        runCatching {
                            webView.stopLoading()
                            webView.destroy()
                        }
                    }
                    if (cont.isActive) cont.resume(urlOrNull to bytesOrNull)
                }

                cont.invokeOnCancellation { finish(null, null) }

                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(webView, true)
                }

                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }

                class WpdBridge {
                    @JavascriptInterface
                    fun onBlobCaptured(base64: String, fileName: String) {
                        runCatching {
                            val pure = base64.substringAfter("base64,", base64)
                            val decoded = Base64.decode(pure, Base64.DEFAULT)
                            if (decoded.size > 512) finish(fileName, decoded)
                        }
                    }

                    @JavascriptInterface
                    fun onWpdError(msg: String) {
                        KuroDiagnostics.record("wpd_bridge", "WPD_UI_MSG", msg)
                    }
                }
                webView.addJavascriptInterface(WpdBridge(), "KuroWpd")

                webView.setDownloadListener { url, _, _, _, _ ->
                    if (url.startsWith("blob:")) {
                        val jsBlob = """
                            (async function() {
                              try {
                                const res = await fetch(${org.json.JSONObject.quote(url)});
                                const blob = await res.blob();
                                const reader = new FileReader();
                                reader.onloadend = function() { KuroWpd.onBlobCaptured(reader.result, 'wpd_novel.epub'); };
                                reader.readAsDataURL(blob);
                              } catch (e) { KuroWpd.onWpdError(String(e)); }
                            })();
                        """.trimIndent()
                        webView.evaluateJavascript(jsBlob, null)
                    } else if (url.startsWith("http")) {
                        finish(url, null)
                    }
                }

                val submitJs = """
                    (function() {
                      try {
                        var input = document.querySelector('input[type="url"], input[type="text"], input[name*="url" i], input[placeholder*="wattpad" i], input[placeholder*="http" i]');
                        if (!input) return 'NO_INPUT';
                        var nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                        nativeSetter.call(input, ${org.json.JSONObject.quote(novelUrl)});
                        input.dispatchEvent(new Event('input', { bubbles: true }));
                        input.dispatchEvent(new Event('change', { bubbles: true }));
                        var sel = document.querySelector('select');
                        if (sel) {
                          for (var i = 0; i < sel.options.length; i++) {
                            if (/epub/i.test(sel.options[i].value) || /epub/i.test(sel.options[i].text)) {
                              sel.selectedIndex = i;
                              sel.dispatchEvent(new Event('change', { bubbles: true }));
                              break;
                            }
                          }
                        }
                        var radios = document.querySelectorAll('input[type="radio"], button[data-format]');
                        radios.forEach(function(r) {
                          if (/epub/i.test(r.value || r.textContent || '')) r.click();
                        });
                        var btn = document.querySelector('button[type="submit"], input[type="submit"], button');
                        if (btn) { btn.click(); return 'SUBMITTED'; }
                        return 'NO_BTN';
                      } catch (e) { return 'ERR:' + e; }
                    })();
                """.trimIndent()

                val pollLinkJs = """
                    (function() {
                      try {
                        var txt = (document.body ? document.body.innerText : '') || '';
                        if (/cloudflare|verify you are human|captcha/i.test(txt)) return 'CAPTCHA';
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
                    if (step > 26) {
                        finish(null, null)
                        return
                    }
                    webView.evaluateJavascript(pollLinkJs) { res ->
                        if (finished) return@evaluateJavascript
                        if (res?.contains("CAPTCHA") == true) {
                            finish(null, null)
                        } else if (res?.contains("FOUND:http") == true) {
                            val link = res.trim('"').removePrefix("FOUND:")
                            finish(link, null)
                        } else {
                            Handler(Looper.getMainLooper()).postDelayed({ pollLoop(step + 1) }, 950L)
                        }
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        if (!adGuardEnabled) return null
                        val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                        return if (AdGuardDnsBlocker.isHostBlocked(host, true)) {
                            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        } else null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (finished || injected) return
                        injected = true
                        onStatus("Enviando enlace a WP Downloader (wpd.my)...")
                        Handler(Looper.getMainLooper()).postDelayed({
                            view?.evaluateJavascript(submitJs) { submitStatus ->
                                if (submitStatus?.contains("SUBMITTED") == true) {
                                    onStatus("WP Downloader generando EPUB...")
                                    pollLoop(0)
                                } else {
                                    finish(null, null)
                                }
                            }
                        }, 900L)
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                        if (request?.isForMainFrame == true) finish(null, null)
                    }
                }
                webView.loadUrl(WP_DOWNLOADER_URL)
            }
        }

        val (dlUrl, directBytes) = capturedDownloadUrl
        val outFile = File(workDir, "wpd_${System.currentTimeMillis()}.epub")
        if (directBytes != null && directBytes.size > 512) {
            FileOutputStream(outFile).use { it.write(directBytes) }
            return@withTimeoutOrNull outFile
        }
        if (!dlUrl.isNullOrBlank() && dlUrl.startsWith("http")) {
            return@withTimeoutOrNull withContext(Dispatchers.IO) {
                val cookies = runCatching { CookieManager.getInstance().getCookie(dlUrl).orEmpty() }.getOrDefault("")
                val conn = (URL(dlUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Chrome/120.0 Mobile Safari/537.36")
                    if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
                    setRequestProperty("Referer", WP_DOWNLOADER_URL)
                }
                try {
                    if (conn.responseCode !in 200..299) return@withContext null
                    AdaptiveResourceManager.writeFileAtomically(outFile) { tmp ->
                        conn.inputStream.use { input ->
                            FileOutputStream(tmp).use { output -> input.copyTo(output) }
                        }
                    }
                    outFile
                } finally {
                    conn.disconnect()
                }
            }
        }
        null
    }
}
