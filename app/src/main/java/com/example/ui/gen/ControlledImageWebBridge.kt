package com.example.ui.gen

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.gen.CloudImageGenClient
import com.example.data.gen.ImageGenerationBatchRequest
import com.example.data.gen.ImageProviderKind
import com.example.data.gen.ImageProviderProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.max

private data class CapturedWebCandidate(
    val key: String,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val selected: Boolean
)

private class KuroWebCaptureBridge(
    private val onImagesExtracted: (List<String>) -> Unit,
    private val onApplyPromptResult: (String) -> Unit
) {
    @JavascriptInterface
    fun deliverCapturedSources(jsonArrayStr: String) {
        val sources = runCatching {
            val arr = JSONArray(jsonArrayStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
        onImagesExtracted(sources)
    }

    @JavascriptInterface
    fun notifyPromptApply(message: String) {
        onApplyPromptResult(message)
    }
}

private val webBridgeHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

/**
 * Isolated WebView dialog for Perchance AI (https://perchance.org/ai-text-to-image-generator)
 * and any custom web-based image generator URL added by the user.
 *
 * Does NOT attempt any ad, Turnstile, CAPTCHA, or authentication bypass: the user interacts
 * directly with the official web interface inside Kuro while keeping prompt copy/prefill helpers
 * and direct image capture into Kuro's result gallery.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ControlledImageWebBridgeDialog(
    provider: ImageProviderProfile,
    request: ImageGenerationBatchRequest,
    onDismiss: () -> Unit,
    onImportBitmaps: (List<Bitmap>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val startUrl = remember(provider.id, provider.endpointUrl) {
        provider.endpointUrl.trim().ifBlank { "https://perchance.org/ai-text-to-image-generator" }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var currentPageUrl by remember { mutableStateOf(startUrl) }
    var statusText by remember {
        mutableStateOf(
            if (provider.kind == ImageProviderKind.PERCHANCE_WEB) {
                "Perchance cargado en WebView aislada. Genera aquí y pulsa «Capturar imágenes» cuando aparezcan."
            } else {
                "Genera la imagen en el sitio y luego pulsa «Capturar imágenes» para importarla al chat."
            }
        )
    }
    var isCapturing by remember { mutableStateOf(false) }
    var showRawWebView by remember { mutableStateOf(false) }
    var sniffedCount by remember { mutableIntStateOf(0) }
    val candidates = remember { mutableStateListOf<CapturedWebCandidate>() }
    val sniffedImageUrls = remember { java.util.Collections.synchronizedList(ArrayList<String>()) }

    val fullPromptText = remember(request) {
        val styleObj = provider.resolvedStyles().firstOrNull { it.id == request.styleId }
        buildString {
            append(request.positivePrompt.trim())
            val suffix = if (request.styleId == "custom") {
                request.customStyleText.trim()
            } else {
                styleObj?.promptSuffix.orEmpty().trim()
            }
            if (suffix.isNotEmpty() && provider.kind != ImageProviderKind.PERCHANCE_WEB) {
                if (isNotEmpty()) append(", ")
                append(suffix)
            }
        }.trim()
    }

    fun copyPromptToClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Prompt de Kuro", fullPromptText))
        Toast.makeText(context, "Prompt copiado al portapapeles.", Toast.LENGTH_SHORT).show()
    }

    fun applyPromptToPageDom() {
        val wv = webViewRef ?: return
        val styleLabel = provider.resolvedStyles().firstOrNull { it.id == request.styleId }?.labelEs.orEmpty()
        val payloadJson = JSONObject().apply {
            put("prompt", fullPromptText)
            put("negative", request.negativePrompt.trim())
            put("style", styleLabel)
            put("aspect", request.aspectOption.id)
        }.toString()

        val js = """
            (function() {
              try {
                var cfg = $payloadJson;
                var docs = [document];
                var frames = document.querySelectorAll('iframe');
                for (var i = 0; i < frames.length; i++) {
                  try {
                    if (frames[i].contentDocument) docs.push(frames[i].contentDocument);
                  } catch (e) {}
                }
                var filledPrompt = false;
                var filledNeg = false;
                function setNativeValue(el, val) {
                  var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
                  var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                  if (desc && desc.set) { desc.set.call(el, val); } else { el.value = val; }
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                }
                for (var d = 0; d < docs.length; d++) {
                  var doc = docs[d];
                  var inputs = doc.querySelectorAll('textarea, input[type="text"], input:not([type])');
                  for (var j = 0; j < inputs.length; j++) {
                    var el = inputs[j];
                    var rect = el.getBoundingClientRect();
                    if (rect.width < 40 || rect.height < 14) continue;
                    var hint = ((el.placeholder || '') + ' ' + (el.name || '') + ' ' + (el.id || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                    if (!filledNeg && cfg.negative && (hint.indexOf('negative') >= 0 || hint.indexOf('anti') >= 0 || hint.indexOf('exclude') >= 0)) {
                      setNativeValue(el, cfg.negative);
                      filledNeg = true;
                    } else if (!filledPrompt && (hint.indexOf('negative') < 0 && hint.indexOf('search') < 0)) {
                      setNativeValue(el, cfg.prompt);
                      filledPrompt = true;
                    }
                  }
                  var selects = doc.querySelectorAll('select');
                  for (var s = 0; s < selects.length; s++) {
                    var sel = selects[s];
                    var opts = sel.options || [];
                    for (var o = 0; o < opts.length; o++) {
                      var t = (opts[o].text || opts[o].value || '').toLowerCase();
                      if (cfg.aspect && t.indexOf(cfg.aspect.toLowerCase()) >= 0) {
                        sel.selectedIndex = o;
                        sel.dispatchEvent(new Event('change', { bubbles: true }));
                        break;
                      }
                      if (cfg.style && cfg.style !== 'Ninguno' && t.indexOf(cfg.style.toLowerCase()) >= 0) {
                        sel.selectedIndex = o;
                        sel.dispatchEvent(new Event('change', { bubbles: true }));
                        break;
                      }
                    }
                  }
                }
                if (window.KuroWebCapture) {
                  window.KuroWebCapture.notifyPromptApply(
                    filledPrompt
                      ? 'Prompt rellenado en la página. Pulsa el botón de generar de la web.'
                      : 'No se detectó un campo editable directo (quizá está en iframe externo). Usa «Copiar» y pega manualmente.'
                  );
                }
              } catch (err) {
                if (window.KuroWebCapture) {
                  window.KuroWebCapture.notifyPromptApply('Usa «Copiar» para pegar el prompt manualmente en esta página.');
                }
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    fun scanImagesInPage() {
        val wv = webViewRef ?: return
        isCapturing = true
        statusText = "Buscando imágenes generadas en la página…"
        val js = """
            (function() {
              try {
                var docs = [document];
                var frames = document.querySelectorAll('iframe');
                for (var i = 0; i < frames.length; i++) {
                  try {
                    if (frames[i].contentDocument) docs.push(frames[i].contentDocument);
                  } catch (e) {}
                }
                var rawUrls = [];
                var blobPromises = [];
                function pushUnique(u) {
                  if (u && rawUrls.indexOf(u) < 0) rawUrls.push(u);
                }
                for (var d = 0; d < docs.length; d++) {
                  var doc = docs[d];
                  var imgs = doc.querySelectorAll('img');
                  for (var j = 0; j < imgs.length; j++) {
                    var im = imgs[j];
                    var w = im.naturalWidth || im.width || 0;
                    var h = im.naturalHeight || im.height || 0;
                    if (w < 192 || h < 192) continue;
                    var src = im.currentSrc || im.src || '';
                    if (!src) continue;
                    if (src.indexOf('blob:') === 0) {
                      (function(bSrc) {
                        blobPromises.push(
                          fetch(bSrc).then(function(r){ return r.blob(); }).then(function(blob) {
                            return new Promise(function(res) {
                              var reader = new FileReader();
                              reader.onloadend = function() { res(reader.result || ''); };
                              reader.onerror = function() { res(''); };
                              reader.readAsDataURL(blob);
                            });
                          }).catch(function() { return ''; })
                        );
                      })(src);
                    } else if (src.indexOf('data:image/') === 0 || src.indexOf('http://') === 0 || src.indexOf('https://') === 0) {
                      pushUnique(src);
                    }
                  }
                  var canvases = doc.querySelectorAll('canvas');
                  for (var c = 0; c < canvases.length; c++) {
                    var cv = canvases[c];
                    if ((cv.width || 0) >= 220 && (cv.height || 0) >= 220) {
                      try { pushUnique(cv.toDataURL('image/png')); } catch (e) {}
                    }
                  }
                }
                Promise.all(blobPromises).then(function(resolved) {
                  for (var k = 0; k < resolved.length; k++) {
                    if (resolved[k]) pushUnique(resolved[k]);
                  }
                  if (window.KuroWebCapture) {
                    window.KuroWebCapture.deliverCapturedSources(JSON.stringify(rawUrls.slice(0, 12)));
                  }
                });
              } catch (e) {
                if (window.KuroWebCapture) {
                  window.KuroWebCapture.deliverCapturedSources('[]');
                }
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    fun mergeAndDecodeCapturedSources(domSources: List<String>) {
        val sniffedSnapshot = synchronized(sniffedImageUrls) {
            sniffedImageUrls.reversed().distinct()
        }
        val merged = (sniffedSnapshot + domSources)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(16)
        val referer = currentPageUrl.ifBlank { startUrl }
        val ua = webViewRef?.settings?.userAgentString.orEmpty()
        val cookies = runCatching { CookieManager.getInstance().getCookie(referer) }.getOrNull().orEmpty()
        scope.launch {
            val decoded = decodeWebCapturedSources(merged, referer, cookies, ua)
            isCapturing = false
            if (decoded.isEmpty()) {
                statusText = "No se encontraron imágenes grandes aún. Genera primero y vuelve a pulsar «Capturar imágenes»."
            } else {
                candidates.forEach { old -> runCatching { old.bitmap.recycle() } }
                candidates.clear()
                decoded.forEachIndexed { idx, bmp ->
                    candidates += CapturedWebCandidate(
                        key = "web_${System.currentTimeMillis()}_$idx",
                        bitmap = bmp,
                        width = bmp.width,
                        height = bmp.height,
                        selected = idx < request.count.coerceIn(1, 4)
                    )
                }
                statusText = "${decoded.size} imagen(es) capturada(s). Toca para marcar y confirma abajo."
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            candidates.forEach { runCatching { it.bitmap.recycle() } }
            candidates.clear()
            webViewRef?.apply {
                stopLoading()
                removeJavascriptInterface("KuroWebCapture")
                destroy()
            }
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF10131C),
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, Color(0xFF283044))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF171C28))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.name,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentPageUrl,
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { showRawWebView = !showRawWebView },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (showRawWebView) Color(0xFF7C3AED) else Color(0xFF334155))
                    ) {
                        Text(
                            text = if (showRawWebView) "Interfaz" else "Vista web",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Recargar", tint = Color(0xFFCBD5E1))
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color(0xFFCBD5E1))
                    }
                }

                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Prompt assist bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141824))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = fullPromptText.ifBlank { "Sin prompt previo — escribe directamente en la web." },
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = ::copyPromptToClipboard,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copiar", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = ::applyPromptToPageDom,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Rellenar", fontSize = 12.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = ::scanImagesInPage,
                            enabled = !isCapturing,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Capturar imágenes", fontSize = 12.sp)
                        }
                    }
                    Text(
                        text = statusText,
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Isolated WebView Container
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.White)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    setSupportMultipleWindows(false)
                                    val cleanUa = userAgentString.orEmpty()
                                        .replace("; wv", "")
                                        .replace(Regex("\\s+Version/\\d+\\.\\d+"), "")
                                    if (cleanUa.isNotBlank()) userAgentString = cleanUa
                                }
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                val bridge = KuroWebCaptureBridge(
                                    onImagesExtracted = { sources ->
                                        mergeAndDecodeCapturedSources(sources)
                                    },
                                    onApplyPromptResult = { msg ->
                                        scope.launch { statusText = msg }
                                    }
                                )
                                addJavascriptInterface(bridge, "KuroWebCapture")
                                setDownloadListener { dlUrl, _, _, mime, _ ->
                                    val lowMime = mime.orEmpty().lowercase()
                                    if (!dlUrl.isNullOrBlank() &&
                                        (lowMime.startsWith("image/") ||
                                            dlUrl.startsWith("data:image/", ignoreCase = true) ||
                                            dlUrl.contains("downloadTemporaryImage", ignoreCase = true))
                                    ) {
                                        synchronized(sniffedImageUrls) {
                                            if (dlUrl !in sniffedImageUrls) sniffedImageUrls.add(dlUrl)
                                        }
                                        mergeAndDecodeCapturedSources(listOf(dlUrl))
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        pageProgress = newProgress
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): android.webkit.WebResourceResponse? {
                                        val reqUrl = request?.url?.toString().orEmpty()
                                        if (reqUrl.startsWith("http://", true) || reqUrl.startsWith("https://", true)) {
                                            val low = reqUrl.lowercase()
                                            val accept = request?.requestHeaders?.get("Accept")
                                                ?: request?.requestHeaders?.get("accept")
                                                ?: ""
                                            val isPerchanceGen = low.contains("perchance.org") && (
                                                low.contains("downloadtemporaryimage") ||
                                                    low.contains("getgeneratedimage") ||
                                                    low.contains("image-generation.") ||
                                                    low.contains("user-uploads.")
                                                )
                                            val isImgExt = Regex("\\.(png|jpe?g|webp)(\\?|$|#)").containsMatchIn(low)
                                            val isImgAccept = accept.contains("image/", ignoreCase = true)
                                            val isNoise = low.contains("favicon") ||
                                                low.contains("logo") ||
                                                low.contains("icon") ||
                                                low.contains("avatar") ||
                                                low.contains("emoji") ||
                                                low.contains("doubleclick") ||
                                                low.contains("googlesyndication") ||
                                                low.contains("analytics") ||
                                                low.endsWith(".svg") ||
                                                low.endsWith(".gif")
                                            if (!isNoise && (isPerchanceGen || (isImgExt && (isImgAccept || low.contains("cdn") || low.contains("gen"))))) {
                                                val newCount = synchronized(sniffedImageUrls) {
                                                    if (reqUrl !in sniffedImageUrls) {
                                                        if (sniffedImageUrls.size >= 40) sniffedImageUrls.removeAt(0)
                                                        sniffedImageUrls.add(reqUrl)
                                                    }
                                                    sniffedImageUrls.size
                                                }
                                                scope.launch {
                                                    sniffedCount = newCount
                                                }
                                            }
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        return scheme != "http" && scheme != "https"
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank()) currentPageUrl = url
                                    }
                                }
                                loadUrl(startUrl)
                                webViewRef = this
                            }
                        }
                    )

                    // Native unified Kuro Studio UI (shown by default over live WebView engine)
                    if (!showRawWebView) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0E111A))
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF161A28),
                                border = BorderStroke(1.dp, Color(0xFF7C3AED).copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = provider.name,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (sniffedCount > 0) Color(0xFF10B981).copy(alpha = 0.18f) else Color(0xFF334155).copy(alpha = 0.45f)
                                        ) {
                                            Text(
                                                text = if (sniffedCount > 0) "$sniffedCount detectada(s)" else "Motor activo",
                                                color = if (sniffedCount > 0) Color(0xFF6EE7B7) else Color(0xFFCBD5E1),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (pageProgress in 1..99) {
                                            "Conectando motor en segundo plano ($pageProgress%)…"
                                        } else {
                                            "Motor listo en segundo plano. Usa los controles abajo o abre «Vista web» si el sitio pide pulsar Generar."
                                        },
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                applyPromptToPageDom()
                                                showRawWebView = true
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Generar en sitio", fontSize = 12.sp, maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = ::scanImagesInPage,
                                            enabled = !isCapturing,
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            if (isCapturing) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(Modifier.width(6.dp))
                                            Text("Capturar", fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }

                            if (candidates.isEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color(0xFF131722),
                                    border = BorderStroke(1.dp, Color(0xFF262D42))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.PhotoLibrary,
                                                contentDescription = null,
                                                tint = Color(0xFF7C3AED).copy(alpha = 0.75f),
                                                modifier = Modifier.size(40.dp)
                                            )
                                            Text(
                                                text = if (sniffedCount > 0) {
                                                    "Hay $sniffedCount imagen(es) detectada(s). Pulsa «Capturar» para verlas aquí."
                                                } else {
                                                    "Las imágenes generadas aparecerán aquí"
                                                },
                                                color = Color(0xFFE2E8F0),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "Funciona con Perchance y cualquier otra página web compatible usando esta misma interfaz.",
                                                color = Color(0xFF94A3B8),
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Resultados capturados (${candidates.size})",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        itemsIndexed(candidates, key = { _, item -> "studio_${item.key}" }) { idx, item ->
                                            Box(
                                                modifier = Modifier
                                                    .width(176.dp)
                                                    .height(236.dp)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .border(
                                                        width = if (item.selected) 2.5.dp else 1.dp,
                                                        color = if (item.selected) Color(0xFF7C3AED) else Color(0xFF334155),
                                                        shape = RoundedCornerShape(16.dp)
                                                    )
                                                    .clickable {
                                                        candidates[idx] = item.copy(selected = !item.selected)
                                                    }
                                            ) {
                                                Image(
                                                    bitmap = item.bitmap.asImageBitmap(),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = Color(0xAA0F172A),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(8.dp)
                                                ) {
                                                    Text(
                                                        text = "${item.width}×${item.height}",
                                                        color = Color.White,
                                                        fontSize = 10.sp,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                                if (item.selected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .padding(8.dp)
                                                            .size(24.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0xFF7C3AED)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            Icons.Outlined.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Captured results dock
                if (candidates.isNotEmpty()) {
                    val selectedList = candidates.filter { it.selected }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF151926))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(candidates, key = { _, item -> item.key }) { idx, item ->
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (item.selected) 2.dp else 1.dp,
                                            color = if (item.selected) MaterialTheme.colorScheme.primary else Color(0xFF334155),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            candidates[idx] = item.copy(selected = !item.selected)
                                        }
                                ) {
                                    Image(
                                        bitmap = item.bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (item.selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Outlined.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    candidates.forEach { runCatching { it.bitmap.recycle() } }
                                    candidates.clear()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Limpiar", fontSize = 13.sp)
                            }
                            Button(
                                onClick = {
                                    val chosen = candidates.filter { it.selected }.take(4).map {
                                        it.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    }
                                    if (chosen.isNotEmpty()) {
                                        onImportBitmaps(chosen)
                                    }
                                },
                                enabled = selectedList.isNotEmpty(),
                                modifier = Modifier.weight(2f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text("Usar seleccionadas (${selectedList.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun decodeWebCapturedSources(
    sources: List<String>,
    referer: String = "",
    cookies: String = "",
    userAgent: String = ""
): List<Bitmap> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Bitmap>()
    for (src in sources.take(12)) {
        val bytes = when {
            src.startsWith("data:image/", ignoreCase = true) -> {
                val payload = src.substringAfter("base64,", "")
                if (payload.isEmpty()) null else runCatching { Base64.decode(payload, Base64.DEFAULT) }.getOrNull()
            }
            src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true) -> {
                runCatching {
                    val reqBuilder = Request.Builder()
                        .url(src)
                        .get()
                        .header("Accept", "image/avif,image/webp,image/png,image/jpeg,image/*;q=0.9,*/*;q=0.8")
                    if (referer.isNotBlank()) reqBuilder.header("Referer", referer)
                    if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)
                    if (userAgent.isNotBlank()) reqBuilder.header("User-Agent", userAgent)
                    webBridgeHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.bytes() else null
                    }
                }.getOrNull()
            }
            else -> null
        } ?: continue

        val bmp = decodeBoundedWebBitmap(bytes)
        if (bmp != null && bmp.width >= 192 && bmp.height >= 192) {
            out += bmp
        } else {
            bmp?.recycle()
        }
    }
    out
}

private fun decodeBoundedWebBitmap(bytes: ByteArray): Bitmap? {
    if (bytes.size < 64) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val maxEdge = max(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (maxEdge / sample > 2048) sample *= 2
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    )
}
