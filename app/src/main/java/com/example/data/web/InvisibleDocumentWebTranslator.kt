package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import android.view.MotionEvent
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
import com.example.data.model.DocumentTranslationProvider
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class InvisibleWebTranslationResult(
    val downloadedFile: File,
    val detectedExtension: String
)

/**
 * Automatiza de forma invisible dentro de la ventana de Kuro (HiddenWebViewHost)
 * la subida, traducción y descarga real dentro de la app de:
 * 1) Google Traductor (Documentos): https://translate.google.com/?op=docs
 * 2) WordBridge: https://wordbridge-traduction.lovable.app
 */
object InvisibleDocumentWebTranslator {

    private const val PAGE_READY_TIMEOUT_MS = 28_000L
    private const val TRANSLATION_WAIT_TIMEOUT_MS = 240_000L
    private const val UPLOAD_CHUNK_SIZE = 220_000

    private data class UrlDownloadRequest(
        val url: String,
        val userAgent: String,
        val contentDisposition: String,
        val mimeType: String,
        val referer: String
    )

    private class BlobDownloadBridge(
        private val onBytesReady: (fileName: String, mimeType: String, bytes: ByteArray) -> Unit,
        private val onBlobError: (String) -> Unit
    ) {
        private var currentName: String = "translated_doc"
        private var currentMime: String = "application/octet-stream"
        private val buffer = StringBuilder()

        @JavascriptInterface
        fun beginFile(fileName: String?, mimeType: String?) {
            synchronized(this) {
                currentName = fileName?.trim().orEmpty().ifBlank { "translated_doc" }
                currentMime = mimeType?.trim().orEmpty().ifBlank { "application/octet-stream" }
                buffer.setLength(0)
            }
        }

        @JavascriptInterface
        fun appendChunk(chunk: String?) {
            if (chunk.isNullOrEmpty()) return
            synchronized(this) {
                buffer.append(chunk)
            }
        }

        @JavascriptInterface
        fun finishFile() {
            val (name, mime, b64) = synchronized(this) {
                val payload = buffer.toString()
                buffer.setLength(0)
                Triple(currentName, currentMime, payload)
            }
            if (b64.isBlank()) {
                onBlobError("El archivo descargado del portal llegó vacío.")
                return
            }
            runCatching {
                val cleanB64 = if (b64.contains(",")) b64.substringAfter(",") else b64
                Base64.decode(cleanB64, Base64.DEFAULT)
            }.onSuccess { bytes ->
                if (bytes.isEmpty()) {
                    onBlobError("El archivo descargado está vacío (0 bytes).")
                } else {
                    onBytesReady(name, mime, bytes)
                }
            }.onFailure { err ->
                onBlobError("Error decodificando archivo descargado: ${err.message}")
            }
        }

        @JavascriptInterface
        fun reportError(message: String?) {
            onBlobError(message?.trim().orEmpty().ifBlank { "Error al capturar la descarga." })
        }
    }

    suspend fun inspectPortalAcceptedExtensions(
        context: Context,
        provider: DocumentTranslationProvider,
        sourceLang: String,
        targetLang: String
    ): String {
        if (provider == DocumentTranslationProvider.GOOGLE_DOCS) {
            return ".doc,.docx,.odf,.pdf,.ppt,.pptx,.ps,.rtf,.txt,.xls,.xlsx"
        }
        return withContext(Dispatchers.Main) {
            val attached = HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
            val webView = attached.webView
            val pageFinished = CompletableDeferred<Unit>()
            try {
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (!pageFinished.isCompleted) pageFinished.complete(Unit)
                    }
                }
                webView.loadUrl(provider.portalUrl)
                withTimeoutOrNull(18_000L) { pageFinished.await() }
                repeat(15) {
                    delay(400L)
                    val acc = evalJsString(
                        webView,
                        "(function(){ var i=document.querySelector('input[type=file]'); return i ? (i.getAttribute('accept')||'') : '__NO_INPUT__'; })()"
                    )
                    if (acc != null && acc != "__NO_INPUT__") {
                        return@withContext acc
                    }
                }
                ""
            } finally {
                attached.cleanup()
            }
        }
    }

    suspend fun translateFileViaInvisiblePortal(
        context: Context,
        provider: DocumentTranslationProvider,
        uploadFile: File,
        sourceLang: String,
        targetLang: String,
        outputDir: File,
        outputBaseName: String,
        isCancelled: () -> Boolean,
        onStatus: suspend (String) -> Unit
    ): InvisibleWebTranslationResult {
        if (!uploadFile.exists() || !uploadFile.isFile || uploadFile.length() == 0L) {
            throw IllegalStateException("El archivo a traducir no existe o está vacío.")
        }
        outputDir.mkdirs()

        val portalUrl = when (provider) {
            DocumentTranslationProvider.GOOGLE_DOCS -> {
                val sl = normalizeGoogleLang(sourceLang, allowAuto = true)
                val tl = normalizeGoogleLang(targetLang, allowAuto = false)
                "https://translate.google.com/?sl=${URLEncoder.encode(sl, "UTF-8")}&tl=${URLEncoder.encode(tl, "UTF-8")}&op=docs"
            }
            DocumentTranslationProvider.WORDBRIDGE -> provider.portalUrl
        }

        val mimeType = mimeForExtension(uploadFile.extension)
        val stageCopyDir = File(context.cacheDir, "invisible_translate_upload").apply { mkdirs() }
        val safeStageFile = File(
            stageCopyDir,
            "upload_${System.currentTimeMillis()}.${uploadFile.extension.ifBlank { "bin" }}"
        )
        withContext(Dispatchers.IO) {
            uploadFile.copyTo(safeStageFile, overwrite = true)
        }
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", safeStageFile)
        }.getOrElse { Uri.fromFile(safeStageFile) }

        val b64Payload = withContext(Dispatchers.IO) {
            Base64.encodeToString(safeStageFile.readBytes(), Base64.NO_WRAP)
        }

        var attached: HiddenWebViewHost.AttachedHiddenWebView? = null
        val pageReadyDeferred = CompletableDeferred<Unit>()
        val blobBytesDeferred = CompletableDeferred<Triple<String, String, ByteArray>>()
        val urlDownloadDeferred = CompletableDeferred<UrlDownloadRequest>()
        var pendingFileChooserCallback: ValueCallback<Array<Uri>>? = null

        try {
            val webView = withContext(Dispatchers.Main) {
                val created = HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
                attached = created
                val wv = created.webView
                wv.settings.allowFileAccess = true
                wv.settings.allowContentAccess = true
                wv.settings.javaScriptCanOpenWindowsAutomatically = true

                val bridge = BlobDownloadBridge(
                    onBytesReady = { name, mime, bytes ->
                        if (!blobBytesDeferred.isCompleted) {
                            blobBytesDeferred.complete(Triple(name, mime, bytes))
                        }
                    },
                    onBlobError = { msg ->
                        if (!blobBytesDeferred.isCompleted) {
                            blobBytesDeferred.completeExceptionally(IllegalStateException(msg))
                        }
                    }
                )
                @SuppressLint("JavascriptInterface")
                wv.addJavascriptInterface(bridge, "KuroDocBridge")

                wv.webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        webView: WebView?,
                        filePathCallback: ValueCallback<Array<Uri>>?,
                        fileChooserParams: FileChooserParams?
                    ): Boolean {
                        if (filePathCallback == null) return false
                        pendingFileChooserCallback?.onReceiveValue(null)
                        pendingFileChooserCallback = null
                        filePathCallback.onReceiveValue(arrayOf(contentUri))
                        return true
                    }
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (view != null) {
                            view.evaluateJavascript(DOWNLOAD_AND_BLOB_HOOK_JS, null)
                        }
                        if (!pageReadyDeferred.isCompleted) {
                            pageReadyDeferred.complete(Unit)
                        }
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val reqUrl = request?.url?.toString().orEmpty()
                        if (reqUrl.isBlank()) return false
                        if (reqUrl.startsWith("blob:") || reqUrl.startsWith("data:")) {
                            if (reqUrl.startsWith("blob:") && view != null) {
                                view.evaluateJavascript(buildReadBlobUrlJs(reqUrl, ""), null)
                            } else if (reqUrl.startsWith("data:")) {
                                decodeDataUriToDeferred(reqUrl, blobBytesDeferred)
                            }
                            return true
                        }
                        val lower = reqUrl.lowercase(Locale.ROOT)
                        if (lower.contains("translate.googleusercontent.com/translate_f") ||
                            lower.endsWith(".pdf") ||
                            lower.endsWith(".docx") ||
                            lower.endsWith(".epub")
                        ) {
                            if (!urlDownloadDeferred.isCompleted) {
                                urlDownloadDeferred.complete(
                                    UrlDownloadRequest(
                                        url = reqUrl,
                                        userAgent = view?.settings?.userAgentString.orEmpty(),
                                        contentDisposition = "",
                                        mimeType = "",
                                        referer = view?.url.orEmpty()
                                    )
                                )
                            }
                            return true
                        }
                        return false
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !pageReadyDeferred.isCompleted) {
                            val desc = error?.description?.toString().orEmpty()
                            pageReadyDeferred.completeExceptionally(
                                IllegalStateException(
                                    "No se pudo conectar con ${provider.labelEs}: ${desc.ifBlank { "error de red" }}"
                                )
                            )
                        }
                    }

                    override fun onReceivedHttpError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        errorResponse: WebResourceResponse?
                    ) {
                        if (request?.isForMainFrame == true &&
                            (errorResponse?.statusCode ?: 200) >= 500 &&
                            !pageReadyDeferred.isCompleted
                        ) {
                            pageReadyDeferred.completeExceptionally(
                                IllegalStateException("${provider.labelEs} devolvió HTTP ${errorResponse?.statusCode}")
                            )
                        }
                    }
                }

                wv.setDownloadListener { dlUrl, userAgent, contentDisposition, dlMime, _ ->
                    when {
                        dlUrl.startsWith("blob:") -> {
                            wv.post {
                                wv.evaluateJavascript(
                                    buildReadBlobUrlJs(dlUrl, extractFileNameFromDisposition(contentDisposition)),
                                    null
                                )
                            }
                        }
                        dlUrl.startsWith("data:") -> {
                            decodeDataUriToDeferred(dlUrl, blobBytesDeferred)
                        }
                        dlUrl.startsWith("http://") || dlUrl.startsWith("https://") -> {
                            if (!urlDownloadDeferred.isCompleted) {
                                urlDownloadDeferred.complete(
                                    UrlDownloadRequest(
                                        url = dlUrl,
                                        userAgent = userAgent.ifBlank { wv.settings.userAgentString },
                                        contentDisposition = contentDisposition.orEmpty(),
                                        mimeType = dlMime.orEmpty(),
                                        referer = wv.url.orEmpty()
                                    )
                                )
                            }
                        }
                    }
                }

                wv.loadUrl(portalUrl)
                wv
            }

            onStatus("Conectando con ${provider.labelEs}...")
            withTimeoutOrNull(PAGE_READY_TIMEOUT_MS) {
                pageReadyDeferred.await()
            } ?: throw IllegalStateException("${provider.labelEs} tardó demasiado en cargar.")

            coroutineContext.ensureActive()
            if (isCancelled()) throw CancellationException("Cancelado")

            // Handle cookie consent if redirected (Google Docs)
            if (provider == DocumentTranslationProvider.GOOGLE_DOCS) {
                handleGoogleConsentIfPresent(webView)
            }

            // Wait until file input appears in DOM
            onStatus("Preparando carga en ${provider.labelEs}...")
            val inputReady = waitForFileInputAndInstallHooks(webView, isCancelled)
            if (!inputReady) {
                val blocked = detectCaptchaOrPortalError(webView, provider)
                throw IllegalStateException(
                    blocked ?: "No se encontró el campo de subida de archivos en ${provider.labelEs}."
                )
            }

            // Configure language BEFORE or AFTER upload depending on portal
            if (provider == DocumentTranslationProvider.WORDBRIDGE) {
                onStatus("Configurando idioma (${targetLang.uppercase(Locale.ROOT)}) en WordBridge...")
                selectLanguagesInWordBridge(webView, sourceLang, targetLang)
            }

            // Upload file bytes into <input type="file"> invisibly
            onStatus("Subiendo ${safeStageFile.extension.uppercase(Locale.ROOT)} (${uploadFile.length() / 1024} KB)...")
            val uploaded = attachFileToPage(
                webView = webView,
                fileName = safeStageFile.name,
                mimeType = mimeType,
                base64Payload = b64Payload
            )
            if (!uploaded) {
                throw IllegalStateException("No se pudo adjuntar el documento en ${provider.labelEs}.")
            }

            delay(900L)
            coroutineContext.ensureActive()
            if (isCancelled()) throw CancellationException("Cancelado")

            // Re-verify language on WordBridge in case upload step reveals language controls dynamically
            if (provider == DocumentTranslationProvider.WORDBRIDGE) {
                selectLanguagesInWordBridge(webView, sourceLang, targetLang)
                delay(350L)
            }

            // Click Translate button
            onStatus("Iniciando traducción en ${provider.labelEs}...")
            val clickedTranslate = clickTranslateSubmitButton(webView, provider, isCancelled)
            if (!clickedTranslate) {
                val captchaOrErr = detectCaptchaOrPortalError(webView, provider)
                throw IllegalStateException(
                    captchaOrErr ?: "No apareció o no se habilitó el botón de traducir en ${provider.labelEs}."
                )
            }

            // Poll until translated file download starts (blob, data, or http) or fail on portal error/CAPTCHA
            onStatus("Traduciendo documento en ${provider.labelEs} (invisible)...")
            val waitStart = SystemClock.elapsedRealtime()
            var downloadClicked = false

            while (!blobBytesDeferred.isCompleted && !urlDownloadDeferred.isCompleted) {
                coroutineContext.ensureActive()
                if (isCancelled()) throw CancellationException("Cancelado")

                if (SystemClock.elapsedRealtime() - waitStart > TRANSLATION_WAIT_TIMEOUT_MS) {
                    throw IllegalStateException(
                        "Tiempo de espera agotado esperando la descarga de ${provider.labelEs}."
                    )
                }

                // Re-inject blob/click hooks in case SPA re-rendered / navigated
                withContext(Dispatchers.Main) {
                    webView.evaluateJavascript(DOWNLOAD_AND_BLOB_HOOK_JS, null)
                }

                val captchaOrErr = detectCaptchaOrPortalError(webView, provider)
                if (captchaOrErr != null) {
                    throw IllegalStateException(captchaOrErr)
                }

                if (!downloadClicked) {
                    val triggered = checkAndTriggerDownloadButton(webView, provider)
                    if (triggered) {
                        downloadClicked = true
                        onStatus("Descargando archivo traducido dentro de Kuro...")
                    }
                }

                delay(850L)
            }

            onStatus("Recibiendo archivo traducido en Kuro...")
            val (rawFileName, rawMime, downloadedBytes) = if (blobBytesDeferred.isCompleted) {
                blobBytesDeferred.await()
            } else {
                val req = urlDownloadDeferred.await()
                downloadHttpFileWithWebViewCookies(req)
            }

            if (downloadedBytes.isEmpty()) {
                throw IllegalStateException("El archivo descargado desde ${provider.labelEs} está vacío.")
            }

            // Detect real extension from magic bytes first, then filename/mime
            val detectedExt = detectExtensionFromMagicAndMeta(
                bytes = downloadedBytes,
                fileNameHint = rawFileName,
                mimeHint = rawMime,
                fallbackExt = safeStageFile.extension.lowercase(Locale.ROOT)
            )
            if (detectedExt == "html") {
                throw IllegalStateException(
                    "${provider.labelEs} devolvió una página HTML en lugar del documento traducido (posible verificación o límite temporal)."
                )
            }

            val cleanBase = outputBaseName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .trim('_')
                .ifBlank { "translated_document" }
            val finalFile = File(outputDir, "${cleanBase}_${System.currentTimeMillis()}.$detectedExt")
            withContext(Dispatchers.IO) {
                AdaptiveResourceManager.writeFileAtomically(finalFile) { tmp ->
                    FileOutputStream(tmp).use { it.write(downloadedBytes) }
                }
            }

            KuroDiagnostics.record(
                operation = "invisible_doc_translate",
                stage = "DOWNLOADED",
                message = "${provider.labelEs}: descargado ${finalFile.name} (${downloadedBytes.size} bytes, .$detectedExt)"
            )

            return InvisibleWebTranslationResult(
                downloadedFile = finalFile,
                detectedExtension = detectedExt
            )
        } finally {
            runCatching { pendingFileChooserCallback?.onReceiveValue(null) }
            runCatching { safeStageFile.delete() }
            withContext(Dispatchers.Main) {
                attached?.cleanup()
            }
        }
    }

    private suspend fun handleGoogleConsentIfPresent(webView: WebView) {
        repeat(4) {
            val clicked = evalJsBool(
                webView,
                """
                (function() {
                    var btns = Array.from(document.querySelectorAll('button, input[type=submit]'));
                    for (var i = 0; i < btns.length; i++) {
                        var t = ((btns[i].innerText || btns[i].value || btns[i].getAttribute('aria-label') || '') + '').toLowerCase();
                        if (/aceptar todo|accept all|i agree|estoy de acuerdo|rechazar todo|reject all/.test(t)) {
                            btns[i].click();
                            return true;
                        }
                    }
                    return false;
                })()
                """.trimIndent()
            )
            if (!clicked) return
            delay(1200L)
        }
    }

    private suspend fun waitForFileInputAndInstallHooks(
        webView: WebView,
        isCancelled: () -> Boolean
    ): Boolean {
        repeat(36) {
            coroutineContext.ensureActive()
            if (isCancelled()) throw CancellationException("Cancelado")
            val ready = evalJsBool(
                webView,
                """
                (function() {
                    $DOWNLOAD_AND_BLOB_HOOK_JS
                    function findFileInput(root) {
                        if (!root) return null;
                        var direct = root.querySelector('input[type="file"]');
                        if (direct) return direct;
                        var all = root.querySelectorAll('*');
                        for (var i = 0; i < all.length; i++) {
                            if (all[i].shadowRoot) {
                                var inner = findFileInput(all[i].shadowRoot);
                                if (inner) return inner;
                            }
                        }
                        return null;
                    }
                    return !!findFileInput(document);
                })()
                """.trimIndent()
            )
            if (ready) return true
            delay(650L)
        }
        return false
    }

    private suspend fun attachFileToPage(
        webView: WebView,
        fileName: String,
        mimeType: String,
        base64Payload: String
    ): Boolean {
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript("window.__kuroUploadB64Chunks = [];", null)
        }
        var offset = 0
        while (offset < base64Payload.length) {
            coroutineContext.ensureActive()
            val end = (offset + UPLOAD_CHUNK_SIZE).coerceAtMost(base64Payload.length)
            val slice = base64Payload.substring(offset, end)
            val ack = CompletableDeferred<Unit>()
            withContext(Dispatchers.Main) {
                webView.evaluateJavascript("window.__kuroUploadB64Chunks.push('$slice'); true;") {
                    if (!ack.isCompleted) ack.complete(Unit)
                }
            }
            withTimeoutOrNull(4_000L) { ack.await() }
            offset = end
        }

        val escapedName = JSONObject.quote(fileName)
        val escapedMime = JSONObject.quote(mimeType)
        val attachedOk = evalJsBool(
            webView,
            """
            (function() {
                try {
                    var b64 = (window.__kuroUploadB64Chunks || []).join('');
                    window.__kuroUploadB64Chunks = [];
                    if (!b64) return false;
                    var bin = atob(b64);
                    var len = bin.length;
                    var u8 = new Uint8Array(len);
                    for (var i = 0; i < len; i++) u8[i] = bin.charCodeAt(i);
                    var file = new File([u8], $escapedName, { type: $escapedMime, lastModified: Date.now() });
                    var dt = new DataTransfer();
                    dt.items.add(file);

                    function findInputs(root, acc) {
                        if (!root) return;
                        var list = root.querySelectorAll('input[type="file"]');
                        for (var i = 0; i < list.length; i++) acc.push(list[i]);
                        var all = root.querySelectorAll('*');
                        for (var j = 0; j < all.length; j++) {
                            if (all[j].shadowRoot) findInputs(all[j].shadowRoot, acc);
                        }
                    }
                    var inputs = [];
                    findInputs(document, inputs);
                    if (inputs.length === 0) return false;

                    var target = inputs[0];
                    for (var k = 0; k < inputs.length; k++) {
                        var accAttr = (inputs[k].getAttribute('accept') || '').toLowerCase();
                        if (!accAttr || accAttr.indexOf('pdf') >= 0 || accAttr.indexOf('doc') >= 0 || accAttr.indexOf('epub') >= 0) {
                            target = inputs[k];
                            break;
                        }
                    }

                    var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'files');
                    if (setter && setter.set) {
                        setter.set.call(target, dt.files);
                    } else {
                        target.files = dt.files;
                    }
                    target.dispatchEvent(new Event('input', { bubbles: true }));
                    target.dispatchEvent(new Event('change', { bubbles: true }));

                    // Also notify any drag-and-drop wrapper (e.g. react-dropzone)
                    var dz = target.closest('[class*="drop" i], [data-testid*="drop" i], label, form');
                    if (dz) {
                        try {
                            dz.dispatchEvent(new DragEvent('drop', { bubbles: true, cancelable: true, dataTransfer: dt }));
                        } catch (e) {}
                    }
                    return target.files && target.files.length > 0;
                } catch (e) {
                    return false;
                }
            })()
            """.trimIndent()
        )

        if (attachedOk) {
            delay(700L)
            val uiAcknowledged = evalJsBool(
                webView,
                """
                (function() {
                    var fname = $escapedName.toLowerCase();
                    var body = (document.body ? document.body.innerText : '').toLowerCase();
                    if (body.indexOf(fname) >= 0) return true;
                    var btns = Array.from(document.querySelectorAll('button, input[type="submit"]'));
                    for (var i = 0; i < btns.length; i++) {
                        if (btns[i].disabled || btns[i].getAttribute('aria-disabled') === 'true') continue;
                        var t = ((btns[i].innerText || btns[i].value || '') + '').toLowerCase();
                        if (/traducir|translate|start|iniciar|convert/.test(t)) return true;
                    }
                    return false;
                })()
                """.trimIndent()
            )
            if (uiAcknowledged) return true
        }

        // Fallback: real MotionEvent tap onto file upload trigger so WebChromeClient.onShowFileChooser runs
        val coordsJson = evalJsString(
            webView,
            """
            (function() {
                var el = document.querySelector('input[type="file"]');
                if (!el) return '';
                var target = el;
                var r = el.getBoundingClientRect();
                if (r.width < 4 || r.height < 4) {
                    target = el.closest('label, button, [role="button"], [class*="drop" i]') || el.parentElement || el;
                    r = target.getBoundingClientRect();
                }
                if (r.width < 2 || r.height < 2) {
                    var btns = Array.from(document.querySelectorAll('button, label, [role="button"]'));
                    for (var i = 0; i < btns.length; i++) {
                        var t = (btns[i].innerText || '').toLowerCase();
                        if (/explorar|browse|seleccionar|choose|upload|subir|archivo|file|documento/.test(t)) {
                            r = btns[i].getBoundingClientRect();
                            break;
                        }
                    }
                }
                if (r.width < 2 || r.height < 2) return '';
                return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 });
            })()
            """.trimIndent()
        )
        if (!coordsJson.isNullOrBlank()) {
            val coords = runCatching { JSONObject(coordsJson) }.getOrNull()
            if (coords != null) {
                val x = coords.optDouble("x", -1.0).toFloat()
                val y = coords.optDouble("y", -1.0).toFloat()
                if (x >= 0f && y >= 0f) {
                    dispatchRealTap(webView, x, y)
                    delay(900L)
                    return true
                }
            }
        }
        return false
    }

    private suspend fun selectLanguagesInWordBridge(
        webView: WebView,
        sourceLang: String,
        targetLang: String
    ) {
        val targetMatchers = languageKeywordsForCode(targetLang)
        val sourceMatchers = if (sourceLang.equals("auto", true) || sourceLang.isBlank()) {
            listOf("auto", "detect", "detectar")
        } else {
            languageKeywordsForCode(sourceLang)
        }
        val targetJson = JSONArray(targetMatchers).toString()
        val sourceJson = JSONArray(sourceMatchers).toString()

        // 1) Try native <select> elements first
        val nativeHandled = evalJsBool(
            webView,
            """
            (function() {
                var targetTerms = $targetJson;
                var sourceTerms = $sourceJson;
                var selects = Array.from(document.querySelectorAll('select'));
                if (selects.length === 0) return false;
                var setNativeValue = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set;
                function pickOption(sel, terms) {
                    var opts = Array.from(sel.options || []);
                    for (var t = 0; t < terms.length; t++) {
                        var term = terms[t].toLowerCase();
                        for (var o = 0; o < opts.length; o++) {
                            var val = (opts[o].value || '').toLowerCase();
                            var txt = (opts[o].text || '').toLowerCase();
                            if (val === term || txt === term || txt.indexOf(term) >= 0) {
                                setNativeValue.call(sel, opts[o].value);
                                sel.dispatchEvent(new Event('input', { bubbles: true }));
                                sel.dispatchEvent(new Event('change', { bubbles: true }));
                                return true;
                            }
                        }
                    }
                    return false;
                }
                if (selects.length >= 2) {
                    pickOption(selects[0], sourceTerms);
                    return pickOption(selects[selects.length - 1], targetTerms);
                } else {
                    return pickOption(selects[0], targetTerms);
                }
            })()
            """.trimIndent()
        )
        if (nativeHandled) return

        // 2) Try Radix/shadcn comboboxes or custom language dropdown triggers
        val comboCount = evalJsString(
            webView,
            """
            (function() {
                var list = Array.from(document.querySelectorAll('[role="combobox"], button[aria-haspopup="listbox"]'));
                return String(list.length);
            })()
            """.trimIndent()
        )?.toIntOrNull() ?: 0

        if (comboCount > 0) {
            // Identify target combobox (prefer one labeled target/destino/to/hacia, else last combobox)
            val targetComboIndex = evalJsString(
                webView,
                """
                (function() {
                    var list = Array.from(document.querySelectorAll('[role="combobox"], button[aria-haspopup="listbox"]'));
                    for (var i = 0; i < list.length; i++) {
                        var label = ((list[i].getAttribute('aria-label') || '') + ' ' + (list[i].closest('div')?.innerText || '')).toLowerCase();
                        if (/target|destino|traducir a|translate to|\bto\b|hacia/.test(label)) return String(i);
                    }
                    return String(list.length - 1);
                })()
                """.trimIndent()
            )?.toIntOrNull() ?: (comboCount - 1)

            evalJsBool(
                webView,
                """
                (function() {
                    var list = Array.from(document.querySelectorAll('[role="combobox"], button[aria-haspopup="listbox"]'));
                    var el = list[$targetComboIndex];
                    if (!el) return false;
                    el.click();
                    return true;
                })()
                """.trimIndent()
            )
            delay(420L)
            evalJsBool(
                webView,
                """
                (function() {
                    var terms = $targetJson;
                    var opts = Array.from(document.querySelectorAll('[role="option"], [data-radix-collection-item], [role="listbox"] button, [role="listbox"] li'));
                    for (var t = 0; t < terms.length; t++) {
                        var term = terms[t].toLowerCase();
                        for (var o = 0; o < opts.length; o++) {
                            var txt = (opts[o].innerText || opts[o].getAttribute('data-value') || '').toLowerCase().trim();
                            if (txt === term || txt.indexOf(term) >= 0) {
                                opts[o].click();
                                return true;
                            }
                        }
                    }
                    return false;
                })()
                """.trimIndent()
            )
            delay(250L)
        }
    }

    private suspend fun clickTranslateSubmitButton(
        webView: WebView,
        provider: DocumentTranslationProvider,
        isCancelled: () -> Boolean
    ): Boolean {
        repeat(24) {
            coroutineContext.ensureActive()
            if (isCancelled()) throw CancellationException("Cancelado")

            val clickedCoords = evalJsString(
                webView,
                """
                (function() {
                    function isVisible(el) {
                        var r = el.getBoundingClientRect();
                        var st = getComputedStyle(el);
                        return r.width > 12 && r.height > 12 && st.display !== 'none' && st.visibility !== 'hidden' && !el.disabled && el.getAttribute('aria-disabled') !== 'true';
                    }
                    var btns = Array.from(document.querySelectorAll('button, input[type="submit"], [role="button"]'));
                    for (var i = 0; i < btns.length; i++) {
                        var b = btns[i];
                        if (!isVisible(b)) continue;
                        var role = (b.getAttribute('role') || '').toLowerCase();
                        if (role === 'combobox' || b.getAttribute('aria-haspopup') === 'listbox') continue;
                        var txt = ((b.innerText || b.value || b.getAttribute('aria-label') || '') + '').toLowerCase().trim();
                        if (!txt || txt.length > 48) continue;
                        if (/^(traducir|translate|traducir documento|translate document|iniciar|start|comenzar|procesar|convertir|convert)/.test(txt) ||
                            (/\b(traducir|translate)\b/.test(txt) && !/descargar|download|abrir|open|explorar|browse|cambiar|switch|limpiar|clear/.test(txt))) {
                            b.scrollIntoView({ block: 'center' });
                            var r = b.getBoundingClientRect();
                            b.click();
                            return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2 });
                        }
                    }
                    return '';
                })()
                """.trimIndent()
            )
            if (!clickedCoords.isNullOrBlank()) {
                val pt = runCatching { JSONObject(clickedCoords) }.getOrNull()
                if (pt != null) {
                    val x = pt.optDouble("x", -1.0).toFloat()
                    val y = pt.optDouble("y", -1.0).toFloat()
                    if (x >= 0f && y >= 0f) {
                        dispatchRealTap(webView, x, y)
                    }
                }
                return true
            }
            val err = detectCaptchaOrPortalError(webView, provider)
            if (err != null) return false
            delay(650L)
        }
        return false
    }

    private suspend fun checkAndTriggerDownloadButton(
        webView: WebView,
        provider: DocumentTranslationProvider
    ): Boolean {
        val resultJson = evalJsString(
            webView,
            """
            (function() {
                function isVisible(el) {
                    var r = el.getBoundingClientRect();
                    var st = getComputedStyle(el);
                    return r.width > 12 && r.height > 12 && st.display !== 'none' && st.visibility !== 'hidden' && !el.disabled && el.getAttribute('aria-disabled') !== 'true';
                }
                // Priority 1: <a download> or <a href="blob:..."> or translate_f
                var anchors = Array.from(document.querySelectorAll('a[download], a[href^="blob:"], a[href^="data:"], a[href*="translate_f"]'));
                for (var i = 0; i < anchors.length; i++) {
                    var a = anchors[i];
                    var href = a.href || a.getAttribute('href') || '';
                    if (href.startsWith('blob:') && window.__kuroSendBlobToAndroid) {
                        window.__kuroSendBlobToAndroid(href, a.getAttribute('download') || '');
                        return JSON.stringify({ handled: true, x: -1, y: -1 });
                    }
                    if (isVisible(a)) {
                        var r = a.getBoundingClientRect();
                        a.click();
                        return JSON.stringify({ handled: true, x: r.left + r.width / 2, y: r.top + r.height / 2 });
                    }
                }
                // Priority 2: "Descargar traducción" / "Download translation" / "Download" button
                var btns = Array.from(document.querySelectorAll('button, a, [role="button"]'));
                for (var j = 0; j < btns.length; j++) {
                    var b = btns[j];
                    if (!isVisible(b)) continue;
                    var txt = ((b.innerText || b.getAttribute('aria-label') || '') + '').toLowerCase().trim();
                    if (/descargar traducci|download translation|descargar archivo|download file|descargar epub|descargar pdf|descargar docx|\bdescargar\b|\bdownload\b/.test(txt) &&
                        !/subir|upload|otra|another/.test(txt)) {
                        b.scrollIntoView({ block: 'center' });
                        var rect = b.getBoundingClientRect();
                        b.click();
                        return JSON.stringify({ handled: true, x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 });
                    }
                }
                return '';
            })()
            """.trimIndent()
        )
        if (resultJson.isNullOrBlank()) return false
        val obj = runCatching { JSONObject(resultJson) }.getOrNull() ?: return false
        val x = obj.optDouble("x", -1.0).toFloat()
        val y = obj.optDouble("y", -1.0).toFloat()
        if (x >= 0f && y >= 0f) {
            dispatchRealTap(webView, x, y)
        }
        return obj.optBoolean("handled", false)
    }

    private suspend fun detectCaptchaOrPortalError(
        webView: WebView,
        provider: DocumentTranslationProvider
    ): String? {
        val msg = evalJsString(
            webView,
            """
            (function() {
                var bodyTxt = (document.body ? document.body.innerText : '') || '';
                var lower = bodyTxt.toLowerCase();
                var hasRecaptcha = !!document.querySelector('iframe[src*="recaptcha"], .g-recaptcha, #captcha-form');
                if (hasRecaptcha || /unusual traffic|tráfico inusual|confirmar que eres humano|verify you are human|no soy un robot/.test(lower)) {
                    return 'CAPTCHA_REQUIRED';
                }
                if (/no se pudo traducir|can.?t translate|unable to translate|file is too large|archivo es demasiado grande|formato no compatible|unsupported file/.test(lower)) {
                    var alertEl = document.querySelector('[role="alert"], .error, [aria-live="assertive"]');
                    var snippet = (alertEl && alertEl.innerText) ? alertEl.innerText.trim() : '';
                    return 'PORTAL_ERR:' + snippet.slice(0, 180);
                }
                return '';
            })()
            """.trimIndent()
        ).orEmpty()
        return when {
            msg == "CAPTCHA_REQUIRED" ->
                "${provider.labelEs} solicitó verificación CAPTCHA en este intento. Cambia al otro traductor o reintenta más tarde."
            msg.startsWith("PORTAL_ERR:") -> {
                val detail = msg.removePrefix("PORTAL_ERR:").trim()
                if (detail.isNotBlank()) "${provider.labelEs}: $detail"
                else "${provider.labelEs} indicó que no pudo procesar este archivo."
            }
            else -> null
        }
    }

    private suspend fun downloadHttpFileWithWebViewCookies(
        req: UrlDownloadRequest
    ): Triple<String, String, ByteArray> = withContext(Dispatchers.IO) {
        val cookies = runCatching { CookieManager.getInstance().getCookie(req.url).orEmpty() }.getOrDefault("")
        val ua = req.userAgent.ifBlank { HiddenWebViewHost.resolveBrowserUserAgent(null) }
        val conn = (URL(req.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("User-Agent", ua)
            if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
            if (req.referer.isNotBlank()) setRequestProperty("Referer", req.referer)
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Error al descargar resultado traducido (HTTP $code).")
            }
            val disp = conn.getHeaderField("Content-Disposition") ?: req.contentDisposition
            val mime = conn.contentType ?: req.mimeType
            val fileName = extractFileNameFromDisposition(disp)
                .ifBlank { Uri.parse(conn.url.toString()).lastPathSegment.orEmpty() }
            val bytes = ByteArrayOutputStream().use { bos ->
                conn.inputStream.use { inp -> inp.copyTo(bos) }
                bos.toByteArray()
            }
            Triple(fileName, mime, bytes)
        } finally {
            conn.disconnect()
        }
    }

    private fun decodeDataUriToDeferred(
        dataUri: String,
        target: CompletableDeferred<Triple<String, String, ByteArray>>
    ) {
        if (target.isCompleted) return
        runCatching {
            val comma = dataUri.indexOf(',')
            require(comma > 5) { "Data URI inválido" }
            val meta = dataUri.substring(5, comma)
            val mime = meta.substringBefore(';').ifBlank { "application/octet-stream" }
            val raw = dataUri.substring(comma + 1)
            val bytes = if (meta.contains(";base64", ignoreCase = true)) {
                Base64.decode(raw, Base64.DEFAULT)
            } else {
                raw.toByteArray(Charsets.UTF_8)
            }
            Triple("translated_doc", mime, bytes)
        }.onSuccess { res ->
            if (!target.isCompleted) target.complete(res)
        }.onFailure { err ->
            if (!target.isCompleted) target.completeExceptionally(err)
        }
    }

    private suspend fun dispatchRealTap(webView: WebView, x: Float, y: Float) {
        withContext(Dispatchers.Main) {
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, x, y, 0)
            runCatching {
                webView.dispatchTouchEvent(down)
                webView.dispatchTouchEvent(up)
            }
            down.recycle()
            up.recycle()
        }
    }

    private suspend fun evalJsString(webView: WebView, script: String): String? {
        val deferred = CompletableDeferred<String?>()
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(script) { raw ->
                if (deferred.isCompleted) return@evaluateJavascript
                val unquoted = if (raw == null || raw == "null") null else runCatching {
                    JSONArray("[$raw]").optString(0)
                }.getOrDefault(raw.trim('"'))
                deferred.complete(unquoted)
            }
        }
        return withTimeoutOrNull(8_000L) { deferred.await() }
    }

    private suspend fun evalJsBool(webView: WebView, script: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript(script) { raw ->
                if (!deferred.isCompleted) {
                    deferred.complete(raw?.trim()?.equals("true", ignoreCase = true) == true)
                }
            }
        }
        return withTimeoutOrNull(8_000L) { deferred.await() } ?: false
    }

    private fun extractFileNameFromDisposition(disposition: String?): String {
        if (disposition.isNullOrBlank()) return ""
        val m = Regex("""filename\*?=(?:UTF-8'')?"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            .find(disposition)
        return m?.groupValues?.getOrNull(1)?.trim().orEmpty()
    }

    internal fun detectExtensionFromMagicAndMeta(
        bytes: ByteArray,
        fileNameHint: String,
        mimeHint: String,
        fallbackExt: String
    ): String {
        val headAscii = bytes.take(64).toByteArray().toString(Charsets.ISO_8859_1).trimStart()
        if (headAscii.startsWith("%PDF")) return "pdf"
        if (headAscii.startsWith("<!DOCTYPE", ignoreCase = true) ||
            headAscii.startsWith("<html", ignoreCase = true)
        ) {
            return "html"
        }
        val lowerName = fileNameHint.lowercase(Locale.ROOT)
        val lowerMime = mimeHint.lowercase(Locale.ROOT)
        // ZIP signature PK\x03\x04 can be .epub or .docx
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return when {
                lowerName.endsWith(".docx") || lowerMime.contains("wordprocessingml") -> "docx"
                lowerName.endsWith(".epub") || lowerMime.contains("epub") -> "epub"
                else -> {
                    val sample = bytes.take(512).toByteArray().toString(Charsets.ISO_8859_1)
                    when {
                        sample.contains("application/epub+zip") -> "epub"
                        sample.contains("word/document.xml") || sample.contains("[Content_Types].xml") -> "docx"
                        fallbackExt == "docx" -> "docx"
                        else -> "epub"
                    }
                }
            }
        }
        return when {
            lowerName.endsWith(".pdf") || lowerMime.contains("pdf") -> "pdf"
            lowerName.endsWith(".docx") || lowerMime.contains("wordprocessingml") -> "docx"
            lowerName.endsWith(".epub") || lowerMime.contains("epub") -> "epub"
            else -> fallbackExt.ifBlank { "bin" }
        }
    }

    private fun mimeForExtension(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "pdf" -> "application/pdf"
        "epub" -> "application/epub+zip"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "txt" -> "text/plain"
        else -> "application/octet-stream"
    }

    private fun normalizeGoogleLang(lang: String, allowAuto: Boolean): String {
        val clean = lang.trim()
        if (clean.isBlank() || clean.equals("auto", ignoreCase = true)) {
            return if (allowAuto) "auto" else "es"
        }
        return when (clean.lowercase(Locale.ROOT)) {
            "zh", "zh-cn", "zh_cn" -> "zh-CN"
            "zh-tw", "zh_tw" -> "zh-TW"
            else -> clean.substringBefore('_')
        }
    }

    private fun languageKeywordsForCode(code: String): List<String> {
        return when (code.trim().lowercase(Locale.ROOT)) {
            "es" -> listOf("es", "español", "espanol", "spanish")
            "en" -> listOf("en", "english", "inglés", "ingles")
            "pt" -> listOf("pt", "portugués", "portugues", "portuguese")
            "fr" -> listOf("fr", "francés", "frances", "french")
            "ja" -> listOf("ja", "jp", "japonés", "japones", "japanese")
            "ko" -> listOf("ko", "kr", "coreano", "korean")
            "zh", "zh-cn" -> listOf("zh-cn", "zh", "chino", "chinese")
            "it" -> listOf("it", "italiano", "italian")
            "de" -> listOf("de", "alemán", "aleman", "german")
            else -> listOf(code.lowercase(Locale.ROOT))
        }
    }

    private fun buildReadBlobUrlJs(blobUrl: String, suggestedName: String): String {
        val qUrl = JSONObject.quote(blobUrl)
        val qName = JSONObject.quote(suggestedName)
        return "if(window.__kuroSendBlobToAndroid){window.__kuroSendBlobToAndroid($qUrl,$qName);}"
    }

    private const val DOWNLOAD_AND_BLOB_HOOK_JS = """
        (function() {
            window.__kuroBlobs = window.__kuroBlobs || {};
            if (!window.__kuroSendBlobToAndroid) {
                window.__kuroSendBlobToAndroid = async function(blobUrl, fileName) {
                    try {
                        var blob = window.__kuroBlobs[blobUrl];
                        if (!blob) {
                            var resp = await fetch(blobUrl);
                            blob = await resp.blob();
                        }
                        if (!blob || blob.size === 0) {
                            KuroDocBridge.reportError('Archivo blob vacío.');
                            return;
                        }
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            var dataUrl = reader.result || '';
                            var idx = dataUrl.indexOf(',');
                            var b64 = idx >= 0 ? dataUrl.slice(idx + 1) : dataUrl;
                            KuroDocBridge.beginFile(fileName || 'translated_doc', blob.type || 'application/octet-stream');
                            var step = 200000;
                            for (var p = 0; p < b64.length; p += step) {
                                KuroDocBridge.appendChunk(b64.slice(p, p + step));
                            }
                            KuroDocBridge.finishFile();
                        };
                        reader.onerror = function() {
                            KuroDocBridge.reportError('No se pudo leer el archivo blob.');
                        };
                        reader.readAsDataURL(blob);
                    } catch (e) {
                        KuroDocBridge.reportError('Error leyendo blob: ' + (e && e.message ? e.message : e));
                    }
                };
            }
            if (!URL.__kuroHooked) {
                var origCreate = URL.createObjectURL.bind(URL);
                URL.createObjectURL = function(obj) {
                    var u = origCreate(obj);
                    try {
                        if (obj instanceof Blob && obj.size > 0) {
                            window.__kuroBlobs[u] = obj;
                        }
                    } catch (e) {}
                    return u;
                };
                URL.__kuroHooked = true;
            }
            if (!HTMLAnchorElement.prototype.__kuroClickHooked) {
                var origClick = HTMLAnchorElement.prototype.click;
                HTMLAnchorElement.prototype.click = function() {
                    try {
                        var href = this.href || this.getAttribute('href') || '';
                        if (href.startsWith('blob:') && window.__kuroSendBlobToAndroid) {
                            window.__kuroSendBlobToAndroid(href, this.getAttribute('download') || '');
                            return;
                        }
                    } catch (e) {}
                    return origClick.apply(this, arguments);
                };
                HTMLAnchorElement.prototype.__kuroClickHooked = true;
            }
            if (!window.__kuroOpenHooked) {
                var origOpen = window.open;
                window.open = function(u) {
                    try {
                        if (typeof u === 'string') {
                            if (u.startsWith('blob:') && window.__kuroSendBlobToAndroid) {
                                window.__kuroSendBlobToAndroid(u, '');
                                return null;
                            }
                            if (u.startsWith('data:') || u.indexOf('translate_f') >= 0 || /\.(pdf|docx|epub)(\?|$)/i.test(u)) {
                                window.location.href = u;
                                return null;
                            }
                        }
                    } catch (e) {}
                    return origOpen ? origOpen.apply(this, arguments) : null;
                };
                window.__kuroOpenHooked = true;
            }
        })();
    """
}
