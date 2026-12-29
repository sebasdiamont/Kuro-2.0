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
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.gen.CloudImageGenClient
import com.example.data.gen.ImageGenerationBatchRequest
import com.example.data.gen.ImageProviderKind
import com.example.data.gen.ImageProviderProfile
import com.example.data.gen.PerchanceLocalGalleryStore
import com.example.data.gen.PerchanceSavedImageEntry
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max

private data class CapturedWebCandidate(
    val key: String,
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
    val selected: Boolean
)

private sealed interface DownloadDialogTarget {
    data class Candidate(val item: CapturedWebCandidate) : DownloadDialogTarget
    data class GalleryEntry(val entry: PerchanceSavedImageEntry) : DownloadDialogTarget
}

private class KuroWebCaptureBridge(
    private val onImagesExtracted: (List<String>) -> Unit,
    private val onDownloadExtracted: (String) -> Unit,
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
    fun deliverDownloadSource(source: String) {
        val clean = source.trim()
        if (clean.isNotEmpty()) onDownloadExtracted(clean)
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
    val kuro = LocalKuroColors.current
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
    var showGalleryView by remember { mutableStateOf(false) }
    var sniffedCount by remember { mutableIntStateOf(0) }
    val candidates = remember { mutableStateListOf<CapturedWebCandidate>() }
    val sniffedImageUrls = remember { java.util.Collections.synchronizedList(ArrayList<String>()) }

    var galleryEntries by remember { mutableStateOf<List<PerchanceSavedImageEntry>>(emptyList()) }
    var isLoadingGallery by remember { mutableStateOf(true) }
    val savedCandidateIds = remember { mutableStateMapOf<String, String>() }
    val savingCandidateKeys = remember { mutableStateMapOf<String, Boolean>() }
    val selectedGalleryIds = remember { mutableStateListOf<String>() }
    var previewCandidate by remember { mutableStateOf<CapturedWebCandidate?>(null) }
    var previewGalleryEntry by remember { mutableStateOf<PerchanceSavedImageEntry?>(null) }
    var pendingDeleteEntry by remember { mutableStateOf<PerchanceSavedImageEntry?>(null) }
    var downloadDialogTarget by remember { mutableStateOf<DownloadDialogTarget?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { PerchanceLocalGalleryStore.loadAll(context) }
        galleryEntries = loaded
        isLoadingGallery = false
    }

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

    fun saveCandidateLocally(item: CapturedWebCandidate) {
        if (item.key in savedCandidateIds) {
            Toast.makeText(context, "Esta imagen ya está en la galería local.", Toast.LENGTH_SHORT).show()
            return
        }
        if (savingCandidateKeys[item.key] == true) return
        val copyBmp = runCatching {
            if (item.bitmap.isRecycled) null else item.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: run {
            Toast.makeText(context, "La imagen ya no está disponible.", Toast.LENGTH_SHORT).show()
            return
        }

        savingCandidateKeys[item.key] = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    PerchanceLocalGalleryStore.saveBitmap(
                        context = context,
                        bitmap = copyBmp,
                        prompt = fullPromptText,
                        providerId = provider.id,
                        providerName = provider.name,
                        pageUrl = currentPageUrl
                    )
                } finally {
                    runCatching { copyBmp.recycle() }
                }
            }
            savingCandidateKeys.remove(item.key)
            res.onSuccess { savedEntry ->
                savedCandidateIds[item.key] = savedEntry.id
                galleryEntries = listOf(savedEntry) + galleryEntries.filterNot { it.id == savedEntry.id }
                statusText = "Imagen guardada en la galería local (${galleryEntries.size})."
                Toast.makeText(context, "Guardada en galería local.", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "No se pudo guardar localmente.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun saveAllCandidatesLocally() {
        val pending = candidates.filter { it.key !in savedCandidateIds && savingCandidateKeys[it.key] != true }
        if (pending.isEmpty()) {
            Toast.makeText(context, "Todas las imágenes capturadas ya están guardadas.", Toast.LENGTH_SHORT).show()
            return
        }
        val copies = pending.mapNotNull { item ->
            val bmpCopy = runCatching {
                if (item.bitmap.isRecycled) null else item.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }.getOrNull() ?: return@mapNotNull null
            savingCandidateKeys[item.key] = true
            item.key to bmpCopy
        }
        if (copies.isEmpty()) return

        scope.launch {
            val savedNow = withContext(Dispatchers.IO) {
                val created = mutableListOf<Pair<String, PerchanceSavedImageEntry>>()
                try {
                    copies.forEach { (key, bmpCopy) ->
                        PerchanceLocalGalleryStore.saveBitmap(
                            context = context,
                            bitmap = bmpCopy,
                            prompt = fullPromptText,
                            providerId = provider.id,
                            providerName = provider.name,
                            pageUrl = currentPageUrl
                        ).onSuccess { entry ->
                            created += key to entry
                        }
                    }
                } finally {
                    copies.forEach { (_, bmpCopy) -> runCatching { bmpCopy.recycle() } }
                }
                created
            }
            pending.forEach { savingCandidateKeys.remove(it.key) }
            if (savedNow.isNotEmpty()) {
                savedNow.forEach { (key, entry) -> savedCandidateIds[key] = entry.id }
                galleryEntries = withContext(Dispatchers.IO) { PerchanceLocalGalleryStore.loadAll(context) }
                statusText = "${savedNow.size} imagen(es) guardada(s) en la galería local."
                Toast.makeText(context, "${savedNow.size} guardada(s) en galería local.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun importGalleryEntries(entries: List<PerchanceSavedImageEntry>) {
        if (entries.isEmpty()) return
        scope.launch {
            val bitmaps = withContext(Dispatchers.IO) {
                entries.take(4).mapNotNull { PerchanceLocalGalleryStore.decodeBitmapForImport(context, it) }
            }
            if (bitmaps.isNotEmpty()) {
                onImportBitmaps(bitmaps)
            } else {
                Toast.makeText(context, "No se pudieron cargar las imágenes seleccionadas.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deleteGalleryEntry(entry: PerchanceSavedImageEntry) {
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                PerchanceLocalGalleryStore.deleteEntry(context, entry.id)
            }
            galleryEntries = updated
            selectedGalleryIds.remove(entry.id)
            val linkedKeys = savedCandidateIds.filterValues { it == entry.id }.keys.toList()
            linkedKeys.forEach { savedCandidateIds.remove(it) }
            if (previewGalleryEntry?.id == entry.id) previewGalleryEntry = null
            Toast.makeText(context, "Eliminada de la galería local.", Toast.LENGTH_SHORT).show()
        }
    }

    fun exportGalleryEntryToDevice(entry: PerchanceSavedImageEntry) {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                PerchanceLocalGalleryStore.exportToDevicePictures(context, entry)
            }
            res.onSuccess { path ->
                Toast.makeText(context, "Descargada en el exterior: $path", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "No se pudo exportar al dispositivo.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun exportCandidateToDevice(item: CapturedWebCandidate) {
        val copyBmp = runCatching {
            if (item.bitmap.isRecycled) null else item.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull() ?: run {
            Toast.makeText(context, "La imagen ya no está disponible.", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    PerchanceLocalGalleryStore.exportBitmapToDevicePictures(context, copyBmp)
                } finally {
                    runCatching { copyBmp.recycle() }
                }
            }
            res.onSuccess { path ->
                Toast.makeText(context, "Descargada en el exterior: $path", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "No se pudo exportar al dispositivo.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun handleWebDownloadSource(source: String) {
        val referer = currentPageUrl.ifBlank { startUrl }
        val ua = webViewRef?.settings?.userAgentString.orEmpty()
        val cookies = runCatching { CookieManager.getInstance().getCookie(referer) }.getOrNull().orEmpty()
        scope.launch {
            val decoded = decodeWebCapturedSources(listOf(source), referer, cookies, ua)
            val bmp = decoded.firstOrNull()
            if (bmp == null) {
                Toast.makeText(context, "No se pudo obtener la imagen descargada desde la web.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val newCandidate = CapturedWebCandidate(
                key = "dl_${System.currentTimeMillis()}",
                bitmap = bmp,
                width = bmp.width,
                height = bmp.height,
                selected = true
            )
            candidates.add(0, newCandidate)
            statusText = "Imagen lista para descargar dentro de la app o fuera."
            downloadDialogTarget = DownloadDialogTarget.Candidate(newCandidate)
        }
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
                previewCandidate = null
                savedCandidateIds.clear()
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
            shape = RoundedCornerShape(16.dp),
            color = kuro.bgBase,
            border = BorderStroke(0.75.dp, kuro.borderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.name,
                            color = kuro.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentPageUrl,
                            color = kuro.textMuted,
                            fontFamily = KuroMonoFont,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { showRawWebView = !showRawWebView },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            width = if (showRawWebView) 1.25.dp else 0.75.dp,
                            color = if (showRawWebView) kuro.accent else kuro.borderSubtle
                        )
                    ) {
                        Text(
                            text = if (showRawWebView) "Interfaz" else "Vista web",
                            color = if (showRawWebView) kuro.accentSecondary else kuro.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    IconButton(onClick = { webViewRef?.reload() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Recargar", tint = kuro.textSecondary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = kuro.textSecondary)
                    }
                }

                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = kuro.accent,
                        trackColor = kuro.bgElevated
                    )
                }

                // Prompt assist bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(kuro.bgSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = fullPromptText.ifBlank { "Sin prompt previo — escribe directamente en la web." },
                        color = kuro.textPrimary,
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
                            Text("Copiar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = ::applyPromptToPageDom,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Rellenar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = ::scanImagesInPage,
                            enabled = !isCapturing,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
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
                            Text("Capturar imágenes", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        text = statusText,
                        color = kuro.accentSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)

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
                                    onDownloadExtracted = { source ->
                                        handleWebDownloadSource(source)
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
                                            dlUrl.startsWith("blob:", ignoreCase = true) ||
                                            dlUrl.startsWith("data:image/", ignoreCase = true) ||
                                            dlUrl.contains("downloadTemporaryImage", ignoreCase = true))
                                    ) {
                                        if (dlUrl.startsWith("blob:", ignoreCase = true)) {
                                            val quoted = JSONObject.quote(dlUrl)
                                            val blobJs = """
                                                (function(){
                                                  try {
                                                    fetch($quoted).then(function(r){ return r.blob(); }).then(function(b){
                                                      if (!b || (b.type && b.type.indexOf('image/') !== 0)) return;
                                                      var reader = new FileReader();
                                                      reader.onloadend = function(){
                                                        if (reader.result && window.KuroWebCapture) {
                                                          window.KuroWebCapture.deliverDownloadSource(reader.result);
                                                        }
                                                      };
                                                      reader.readAsDataURL(b);
                                                    }).catch(function(){});
                                                  } catch(e) {}
                                                })();
                                            """.trimIndent()
                                            this.post { this.evaluateJavascript(blobJs, null) }
                                        } else {
                                            synchronized(sniffedImageUrls) {
                                                if (dlUrl !in sniffedImageUrls) sniffedImageUrls.add(dlUrl)
                                            }
                                            handleWebDownloadSource(dlUrl)
                                        }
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
                                .background(kuro.bgBase)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Studio / Local Gallery mode switcher inside the new Perchance UI
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(kuro.bgCard)
                                    .border(0.75.dp, kuro.borderSubtle, RoundedCornerShape(10.dp))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    onClick = { showGalleryView = false },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (!showGalleryView) kuro.accent else Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.AutoFixHigh,
                                            contentDescription = null,
                                            tint = if (!showGalleryView) Color.White else kuro.textMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (candidates.isNotEmpty()) "Estudio (${candidates.size})" else "Estudio",
                                            color = if (!showGalleryView) Color.White else kuro.textSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { showGalleryView = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (showGalleryView) kuro.accent else Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            Icons.Default.Collections,
                                            contentDescription = null,
                                            tint = if (showGalleryView) Color.White else kuro.textMuted,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Galería local (${galleryEntries.size})",
                                            color = if (showGalleryView) Color.White else kuro.textSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (!showGalleryView) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = kuro.bgCard,
                                    border = BorderStroke(0.75.dp, kuro.accent.copy(alpha = 0.40f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = provider.name,
                                                color = kuro.textPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (sniffedCount > 0) "$sniffedCount detectada(s)" else "Motor activo",
                                                color = if (sniffedCount > 0) kuro.success else kuro.textMuted,
                                                fontFamily = KuroMonoFont,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Text(
                                            text = if (pageProgress in 1..99) {
                                                "Conectando motor en segundo plano ($pageProgress%)…"
                                            } else {
                                                "Motor listo en segundo plano. Usa los controles abajo o abre «Vista web» si el sitio pide pulsar Generar."
                                            },
                                            color = kuro.textSecondary,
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
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                                            ) {
                                                Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Generar en sitio", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                            OutlinedButton(
                                                onClick = ::scanImagesInPage,
                                                enabled = !isCapturing,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp)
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
                                                Text("Capturar", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }

                                if (candidates.isEmpty()) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        shape = RoundedCornerShape(14.dp),
                                        color = kuro.bgCard,
                                        border = BorderStroke(0.75.dp, kuro.borderSubtle)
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
                                                    tint = kuro.accent.copy(alpha = 0.78f),
                                                    modifier = Modifier.size(38.dp)
                                                )
                                                Text(
                                                    text = if (sniffedCount > 0) {
                                                        "Hay $sniffedCount imagen(es) detectada(s). Pulsa «Capturar» para verlas aquí."
                                                    } else {
                                                        "Las imágenes generadas aparecerán aquí"
                                                    },
                                                    color = kuro.textPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    textAlign = TextAlign.Center
                                                )
                                                Text(
                                                    text = "Funciona con Perchance y cualquier otra página web compatible usando esta misma interfaz.",
                                                    color = kuro.textSecondary,
                                                    fontSize = 12.sp,
                                                    textAlign = TextAlign.Center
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Resultados capturados (${candidates.size})",
                                                color = kuro.textPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            val allSaved = candidates.all { it.key in savedCandidateIds }
                                            Surface(
                                                onClick = ::saveAllCandidatesLocally,
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (allSaved) kuro.success.copy(alpha = 0.16f) else kuro.bgElevated,
                                                border = BorderStroke(
                                                    width = 0.75.dp,
                                                    color = if (allSaved) kuro.success.copy(alpha = 0.55f) else kuro.borderSubtle
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (allSaved) Icons.Outlined.Check else Icons.Default.SaveAlt,
                                                        contentDescription = null,
                                                        tint = if (allSaved) kuro.success else kuro.textPrimary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = if (allSaved) "Todas en app" else "Guardar en app",
                                                        color = if (allSaved) kuro.success else kuro.textPrimary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(candidates, key = { _, item -> "studio_${item.key}" }) { idx, item ->
                                                val isSaved = item.key in savedCandidateIds
                                                val isSavingItem = savingCandidateKeys[item.key] == true
                                                Box(
                                                    modifier = Modifier
                                                        .width(176.dp)
                                                        .height(236.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .border(
                                                            width = if (item.selected) 1.5.dp else 0.75.dp,
                                                            color = if (item.selected) kuro.accent else kuro.borderSubtle,
                                                            shape = RoundedCornerShape(14.dp)
                                                        )
                                                        .clickable {
                                                            candidates[idx] = item.copy(selected = !item.selected)
                                                        }
                                                ) {
                                                    if (!item.bitmap.isRecycled) {
                                                        Image(
                                                            bitmap = item.bitmap.asImageBitmap(),
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                    // Zoom and Download options buttons at TopStart
                                                    Row(
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(8.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Surface(
                                                            onClick = { previewCandidate = item },
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color.Black.copy(alpha = 0.68f),
                                                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Default.ZoomIn,
                                                                    contentDescription = "Ampliar",
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }
                                                        Surface(
                                                            onClick = { downloadDialogTarget = DownloadDialogTarget.Candidate(item) },
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color.Black.copy(alpha = 0.68f),
                                                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.22f)),
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Default.SaveAlt,
                                                                    contentDescription = "Opciones de descarga",
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    // Resolution tag at BottomStart
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = Color.Black.copy(alpha = 0.68f),
                                                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f)),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(8.dp)
                                                    ) {
                                                        Text(
                                                            text = "${item.width}×${item.height}",
                                                            color = Color.White,
                                                            fontFamily = KuroMonoFont,
                                                            fontSize = 10.sp,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                        )
                                                    }
                                                    // Per-image in-app local save button at BottomEnd
                                                    Surface(
                                                        onClick = { saveCandidateLocally(item) },
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = if (isSaved) Color(0xDD059669) else Color.Black.copy(alpha = 0.72f),
                                                        border = BorderStroke(
                                                            width = 0.75.dp,
                                                            color = if (isSaved) Color(0xFF34D399) else Color.White.copy(alpha = 0.28f)
                                                        ),
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(8.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            if (isSavingItem) {
                                                                CircularProgressIndicator(
                                                                    modifier = Modifier.size(12.dp),
                                                                    strokeWidth = 1.8.dp,
                                                                    color = Color.White
                                                                )
                                                            } else {
                                                                Icon(
                                                                    imageVector = if (isSaved) Icons.Outlined.Check else Icons.Default.Collections,
                                                                    contentDescription = "Guardar dentro de la app",
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(13.dp)
                                                                )
                                                            }
                                                            Text(
                                                                text = if (isSaved) "En app" else "Guardar",
                                                                color = Color.White,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                softWrap = false
                                                            )
                                                        }
                                                    }
                                                    // Selection check indicator at TopEnd
                                                    if (item.selected) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .padding(8.dp)
                                                                .size(24.dp)
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .background(kuro.accent),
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
                            } else {
                                // Local persistent Perchance gallery tab
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Galería local (${galleryEntries.size})",
                                                color = kuro.textPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Guardadas dentro de la app (almacenamiento privado de Kuro).",
                                                color = kuro.textSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                        if (selectedGalleryIds.isNotEmpty()) {
                                            Button(
                                                onClick = {
                                                    val chosen = galleryEntries.filter { it.id in selectedGalleryIds }.take(4)
                                                    importGalleryEntries(chosen)
                                                },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                                            ) {
                                                Text(
                                                    text = "Usar (${selectedGalleryIds.size.coerceAtMost(4)})",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    if (isLoadingGallery) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = kuro.accent)
                                        }
                                    } else if (galleryEntries.isEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                            shape = RoundedCornerShape(14.dp),
                                            color = kuro.bgCard,
                                            border = BorderStroke(0.75.dp, kuro.borderSubtle)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(24.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Collections,
                                                        contentDescription = null,
                                                        tint = kuro.accent.copy(alpha = 0.78f),
                                                        modifier = Modifier.size(38.dp)
                                                    )
                                                    Text(
                                                        text = "Tu galería local está vacía",
                                                        color = kuro.textPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        textAlign = TextAlign.Center
                                                    )
                                                    Text(
                                                        text = "Genera o captura imágenes en Estudio y pulsa el botón «Guardar» de cada imagen para conservarlas aquí localmente.",
                                                        color = kuro.textSecondary,
                                                        fontSize = 12.sp,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(2),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(galleryEntries, key = { it.id }) { entry ->
                                                val isGallerySelected = entry.id in selectedGalleryIds
                                                val file = remember(entry.id) {
                                                    PerchanceLocalGalleryStore.imageFileFor(context, entry)
                                                }
                                                val dateLabel = remember(entry.savedAtMs) {
                                                    SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault())
                                                        .format(Date(entry.savedAtMs))
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = kuro.bgCard,
                                                    border = BorderStroke(
                                                        width = if (isGallerySelected) 1.5.dp else 0.75.dp,
                                                        color = if (isGallerySelected) kuro.accent else kuro.borderSubtle
                                                    )
                                                ) {
                                                    Column {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .aspectRatio(0.85f)
                                                                .clickable { previewGalleryEntry = entry }
                                                        ) {
                                                            AsyncImage(
                                                                model = file,
                                                                contentDescription = entry.prompt.ifBlank { "Imagen guardada" },
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = Color.Black.copy(alpha = 0.68f),
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomStart)
                                                                    .padding(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = "${entry.width}×${entry.height}",
                                                                    color = Color.White,
                                                                    fontFamily = KuroMonoFont,
                                                                    fontSize = 10.sp,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.TopEnd)
                                                                    .padding(6.dp)
                                                                    .size(26.dp)
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .background(
                                                                        if (isGallerySelected) kuro.accent else Color.Black.copy(alpha = 0.62f)
                                                                    )
                                                                    .border(
                                                                        0.75.dp,
                                                                        if (isGallerySelected) Color.White else Color.White.copy(alpha = 0.35f),
                                                                        RoundedCornerShape(8.dp)
                                                                    )
                                                                    .clickable {
                                                                        if (isGallerySelected) {
                                                                            selectedGalleryIds.remove(entry.id)
                                                                        } else if (selectedGalleryIds.size < 4) {
                                                                            selectedGalleryIds.add(entry.id)
                                                                        } else {
                                                                            Toast.makeText(context, "Máximo 4 imágenes por lote.", Toast.LENGTH_SHORT).show()
                                                                        }
                                                                    },
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                if (isGallerySelected) {
                                                                    Icon(
                                                                        Icons.Outlined.Check,
                                                                        contentDescription = null,
                                                                        tint = Color.White,
                                                                        modifier = Modifier.size(14.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Column(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                                        ) {
                                                            Text(
                                                                text = entry.prompt.ifBlank { entry.providerName.ifBlank { "Perchance AI" } },
                                                                color = kuro.textPrimary,
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = dateLabel,
                                                                color = kuro.textMuted,
                                                                fontFamily = KuroMonoFont,
                                                                fontSize = 10.sp,
                                                                maxLines = 1
                                                            )
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                OutlinedButton(
                                                                    onClick = { importGalleryEntries(listOf(entry)) },
                                                                    modifier = Modifier
                                                                        .weight(1f)
                                                                        .height(30.dp),
                                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                                                    shape = RoundedCornerShape(8.dp),
                                                                    border = BorderStroke(0.75.dp, kuro.borderSubtle)
                                                                ) {
                                                                    Text("Usar", color = kuro.textPrimary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                                                                }
                                                                Surface(
                                                                    onClick = { downloadDialogTarget = DownloadDialogTarget.GalleryEntry(entry) },
                                                                    shape = RoundedCornerShape(8.dp),
                                                                    color = kuro.bgElevated,
                                                                    border = BorderStroke(0.75.dp, kuro.borderSubtle),
                                                                    modifier = Modifier.size(30.dp)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Icon(
                                                                            Icons.Default.SaveAlt,
                                                                            contentDescription = "Descargar imagen",
                                                                            tint = kuro.textPrimary,
                                                                            modifier = Modifier.size(15.dp)
                                                                        )
                                                                    }
                                                                }
                                                                Surface(
                                                                    onClick = { pendingDeleteEntry = entry },
                                                                    shape = RoundedCornerShape(8.dp),
                                                                    color = kuro.danger.copy(alpha = 0.12f),
                                                                    border = BorderStroke(0.75.dp, kuro.danger.copy(alpha = 0.45f)),
                                                                    modifier = Modifier.size(30.dp)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Icon(
                                                                            Icons.Default.DeleteOutline,
                                                                            contentDescription = "Eliminar",
                                                                            tint = kuro.danger,
                                                                            modifier = Modifier.size(16.dp)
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
                            }
                        }
                    }
                }

                // Captured results dock
                if (candidates.isNotEmpty() && (!showGalleryView || showRawWebView)) {
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    val selectedList = candidates.filter { it.selected }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(candidates, key = { _, item -> item.key }) { idx, item ->
                                val isSavedThumb = item.key in savedCandidateIds
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (item.selected) 1.5.dp else 0.75.dp,
                                            color = if (item.selected) kuro.accent else kuro.borderSubtle,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            candidates[idx] = item.copy(selected = !item.selected)
                                        }
                                ) {
                                    if (!item.bitmap.isRecycled) {
                                        Image(
                                            bitmap = item.bitmap.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    if (isSavedThumb) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(0xDD059669)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.SaveAlt,
                                                contentDescription = "Guardada",
                                                tint = Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                    if (item.selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(kuro.accent),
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    previewCandidate = null
                                    savedCandidateIds.clear()
                                    candidates.forEach { runCatching { it.bitmap.recycle() } }
                                    candidates.clear()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Limpiar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = ::saveAllCandidatesLocally,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Guardar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = {
                                    val chosen = candidates.filter { it.selected && !it.bitmap.isRecycled }.take(4).map {
                                        it.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    }
                                    if (chosen.isNotEmpty()) {
                                        onImportBitmaps(chosen)
                                    }
                                },
                                enabled = selectedList.isNotEmpty(),
                                modifier = Modifier.weight(1.6f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                            ) {
                                Text("Usar (${selectedList.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    // Fullscreen zoom preview for a newly captured candidate
    previewCandidate?.let { cand ->
        val isSaved = cand.key in savedCandidateIds
        var scale by remember(cand.key) { mutableFloatStateOf(1f) }
        var offsetX by remember(cand.key) { mutableFloatStateOf(0f) }
        var offsetY by remember(cand.key) { mutableFloatStateOf(0f) }
        Dialog(
            onDismissRequest = { previewCandidate = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(color = Color(0xFF090B10), modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Vista previa (${cand.width}×${cand.height})",
                            color = kuro.textPrimary,
                            fontFamily = KuroMonoFont,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { previewCandidate = null }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = kuro.textPrimary)
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!cand.bitmap.isRecycled) {
                            Image(
                                bitmap = cand.bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(cand.key) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val ns = (scale * zoom).coerceIn(1f, 4f)
                                            scale = ns
                                            if (ns > 1f) {
                                                offsetX += pan.x
                                                offsetY += pan.y
                                            } else {
                                                offsetX = 0f
                                                offsetY = 0f
                                            }
                                        }
                                    }
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY
                                    )
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { downloadDialogTarget = DownloadDialogTarget.Candidate(cand) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.75.dp, if (isSaved) kuro.success else kuro.borderSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SaveAlt,
                                contentDescription = null,
                                tint = if (isSaved) kuro.success else kuro.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Descargar",
                                color = if (isSaved) kuro.success else kuro.textPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Button(
                            onClick = {
                                if (!cand.bitmap.isRecycled) {
                                    val bmpCopy = cand.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    previewCandidate = null
                                    onImportBitmaps(listOf(bmpCopy))
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                        ) {
                            Text("Usar imagen", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    // Fullscreen zoom preview for a saved local gallery image
    previewGalleryEntry?.let { entry ->
        val file = remember(entry.id) { PerchanceLocalGalleryStore.imageFileFor(context, entry) }
        var scale by remember(entry.id) { mutableFloatStateOf(1f) }
        var offsetX by remember(entry.id) { mutableFloatStateOf(0f) }
        var offsetY by remember(entry.id) { mutableFloatStateOf(0f) }
        Dialog(
            onDismissRequest = { previewGalleryEntry = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(color = Color(0xFF090B10), modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${entry.width}×${entry.height} · ${entry.providerName.ifBlank { "Perchance" }}",
                                color = kuro.textPrimary,
                                fontFamily = KuroMonoFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (entry.prompt.isNotBlank()) {
                                Text(
                                    text = entry.prompt,
                                    color = kuro.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = { previewGalleryEntry = null }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = kuro.textPrimary)
                        }
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = file,
                            contentDescription = entry.prompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(entry.id) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val ns = (scale * zoom).coerceIn(1f, 4f)
                                        scale = ns
                                        if (ns > 1f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                    }
                                }
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offsetX,
                                    translationY = offsetY
                                )
                        )
                    }
                    HorizontalDivider(thickness = 0.75.dp, color = kuro.borderSubtle)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(kuro.bgSurface)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { downloadDialogTarget = DownloadDialogTarget.GalleryEntry(entry) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Descargar", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { pendingDeleteEntry = entry },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.75.dp, kuro.danger.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = kuro.danger,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Borrar", color = kuro.danger, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                previewGalleryEntry = null
                                importGalleryEntries(listOf(entry))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = kuro.accent)
                        ) {
                            Text("Usar imagen", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    downloadDialogTarget?.let { target ->
        val alreadyInApp = when (target) {
            is DownloadDialogTarget.Candidate -> target.item.key in savedCandidateIds
            is DownloadDialogTarget.GalleryEntry -> true
        }
        AlertDialog(
            onDismissRequest = { downloadDialogTarget = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = kuro.bgElevated,
            titleContentColor = kuro.textPrimary,
            textContentColor = kuro.textSecondary,
            title = { Text("Descargar imagen", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Elige dónde descargar esta imagen:",
                        color = kuro.textSecondary,
                        fontSize = 13.sp
                    )
                    Surface(
                        onClick = {
                            downloadDialogTarget = null
                            when (target) {
                                is DownloadDialogTarget.Candidate -> {
                                    saveCandidateLocally(target.item)
                                }
                                is DownloadDialogTarget.GalleryEntry -> {
                                    showGalleryView = true
                                    Toast.makeText(context, "Ya está guardada dentro de la app (Galería local).", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = kuro.accentSubtle,
                        border = BorderStroke(0.75.dp, kuro.accent.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.Collections,
                                contentDescription = null,
                                tint = kuro.accentSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (alreadyInApp) "Dentro de la app (Ya guardada ✓)" else "Dentro de la app (Galería local)",
                                    color = kuro.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Se guarda de forma privada dentro de Kuro sin salir a Fotos.",
                                    color = kuro.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            downloadDialogTarget = null
                            when (target) {
                                is DownloadDialogTarget.Candidate -> exportCandidateToDevice(target.item)
                                is DownloadDialogTarget.GalleryEntry -> exportGalleryEntryToDevice(target.entry)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = kuro.bgCard,
                        border = BorderStroke(0.75.dp, kuro.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.SaveAlt,
                                contentDescription = null,
                                tint = kuro.accentSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "En el exterior (Fotos del teléfono)",
                                    color = kuro.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Exporta una copia a Pictures/Kuro Perchance.",
                                    color = kuro.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { downloadDialogTarget = null }, shape = RoundedCornerShape(10.dp)) {
                    Text("Cerrar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    pendingDeleteEntry?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = kuro.bgElevated,
            titleContentColor = kuro.textPrimary,
            textContentColor = kuro.textSecondary,
            title = { Text("Eliminar de galería local", fontWeight = FontWeight.SemiBold) },
            text = { Text("¿Quieres borrar esta imagen guardada del almacenamiento local dentro de Kuro?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteEntry = null
                        deleteGalleryEntry(target)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Eliminar", color = kuro.danger, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }, shape = RoundedCornerShape(10.dp)) {
                    Text("Cancelar", color = kuro.textSecondary, maxLines = 1, softWrap = false)
                }
            }
        )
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
