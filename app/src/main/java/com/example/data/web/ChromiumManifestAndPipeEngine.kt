package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Motor completamente nuevo basado en el stack real de red de Chromium (TLS/JA3/HTTP2/HTTP3,
 * cookies vivas, `cf_clearance`, `Sec-Ch-Ua` y DOM autenticado), diseñado para eliminar la lentitud
 * del sondeo secuencial de OkHttp y los bloqueos 403/Cloudflare en galerías como 3hentai, nhentai
 * y el selector manual de imágenes.
 *
 * Tres tecnologías integradas:
 * 1. **Harvest de manifiesto en 1 disparo (`harvestGalleryManifestViaWebView`)**: extrae URLs reales
 *    desde `performance.getEntriesByType('resource')`, JSON embebido (`_gallery`/`images.pages`)
 *    y 1 sola petición `fetch()` al visor de página 1 para deducir origen CDN + carpeta + extensión
 *    exacta de toda la galería en ~100 ms.
 * 2. **Carrera paralela `Promise.any()` dentro de Chromium (`raceOriginalCandidatesViaWebView`)**:
 *    prueba todos los candidatos de una imagen simultáneamente en HTTP/2, leyendo cabeceras binarias
 *    (`Uint8Array`) en JS para descartar miniaturas y HTML sin salir del navegador.
 * 3. **Tubería binaria directa Chromium → Kotlin (`streamImagesDirectToCallbacksViaChromium`)**:
 *    transmite bytes originales intactos (sin recomprimir) en fragmentos Base64 de 256 KB vía
 *    `@JavascriptInterface`, con fallback automático de CORS a `<img crossOrigin='anonymous'> + canvas`
 *    y re-anclaje al origen CDN si hace falta.
 */
object ChromiumManifestAndPipeEngine {

    private const val PIPE_BRIDGE_NAME = "__kuroCrPipe"
    private const val HARVEST_BRIDGE_NAME = "__kuroCrHarvest"
    private const val RACE_BRIDGE_NAME = "__kuroCrRace"
    private const val CHUNK_SIZE_B64 = 256 * 1024

    data class GalleryManifestResult(
        val cdnOrigin: String = "",
        val dirPrefix: String = "",
        val defaultExt: String = "",
        val verifiedByPageNum: Map<Int, String> = emptyMap(),
        val resourceImageUrls: List<String> = emptyList(),
        val viewerUrls: List<String> = emptyList(),
        val discoveredPairs: List<Pair<String, String>> = emptyList()
    )

    data class PipeFetchedImage(
        val urlUsed: String,
        val mimeType: String,
        val bytes: ByteArray
    )

    /**
     * Inspecciona el WebView vivo (sin recargar la página) para cosechar URLs originales reales
     * desde PerformanceResourceTiming, JSON de galería embebido y 1 única petición al visor #1.
     */
    suspend fun harvestGalleryManifestViaWebView(
        webView: WebView,
        pageUrl: String,
        timeoutMs: Long = 3_500L
    ): GalleryManifestResult {
        val rawJson = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<String> { cont ->
                    val done = AtomicBoolean(false)
                    val bridge = object {
                        @JavascriptInterface
                        fun onResult(json: String?) {
                            if (done.compareAndSet(false, true) && cont.isActive) {
                                cont.resume(json.orEmpty())
                            }
                        }
                    }
                    runCatching {
                        webView.removeJavascriptInterface(HARVEST_BRIDGE_NAME)
                        webView.addJavascriptInterface(bridge, HARVEST_BRIDGE_NAME)
                    }
                    cont.invokeOnCancellation {
                        done.set(true)
                        webView.post { runCatching { webView.removeJavascriptInterface(HARVEST_BRIDGE_NAME) } }
                    }
                    webView.evaluateJavascript(buildManifestHarvestJs(HARVEST_BRIDGE_NAME), null)
                }
            }
        }.orEmpty()
        withContext(Dispatchers.Main) {
            runCatching { webView.removeJavascriptInterface(HARVEST_BRIDGE_NAME) }
        }
        return parseManifestJson(rawJson, pageUrl)
    }

    /**
     * Compite todos los candidatos de cada imagen simultáneamente usando `Promise.any()` dentro
     * de Chromium HTTP/2 y verifica dimensiones reales (> minLongestSide) leyendo bytes de cabecera.
     */
    suspend fun raceOriginalCandidatesViaWebView(
        webView: WebView,
        items: List<Pair<String, List<String>>>,
        concurrency: Int = 20,
        minLongestSide: Int = 480,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, String> {
        val cleanItems = items.mapNotNull { (id, urls) ->
            val filtered = urls.asSequence()
                .map { it.trim() }
                .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                .distinct()
                .take(10)
                .toList()
            if (id.isNotBlank() && filtered.isNotEmpty()) id to filtered else null
        }
        if (cleanItems.isEmpty()) return emptyMap()

        val payloadArr = JSONArray().apply {
            cleanItems.forEach { (id, urls) ->
                put(JSONObject().apply {
                    put("id", id)
                    put("urls", JSONArray().apply { urls.forEach { put(it) } })
                })
            }
        }.toString()

        val total = cleanItems.size
        val timeoutMs = minOf(18_000L, maxOf(6_000L, total * 220L))
        val outMap = ConcurrentHashMap<String, String>()

        val completed = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    val finished = AtomicBoolean(false)
                    val doneCount = AtomicInteger(0)
                    val bridge = object {
                        @JavascriptInterface
                        fun onHit(id: String?, url: String?) {
                            if (!id.isNullOrBlank() && !url.isNullOrBlank()) {
                                outMap[id] = url
                            }
                            onProgress(doneCount.incrementAndGet().coerceAtMost(total), total)
                        }

                        @JavascriptInterface
                        fun onMiss() {
                            onProgress(doneCount.incrementAndGet().coerceAtMost(total), total)
                        }

                        @JavascriptInterface
                        fun onDone() {
                            if (finished.compareAndSet(false, true) && cont.isActive) {
                                cont.resume(true)
                            }
                        }
                    }
                    runCatching {
                        webView.removeJavascriptInterface(RACE_BRIDGE_NAME)
                        webView.addJavascriptInterface(bridge, RACE_BRIDGE_NAME)
                    }
                    cont.invokeOnCancellation {
                        finished.set(true)
                        webView.post { runCatching { webView.removeJavascriptInterface(RACE_BRIDGE_NAME) } }
                    }
                    val js = buildParallelRaceJs(
                        payloadJson = payloadArr,
                        bridgeName = RACE_BRIDGE_NAME,
                        concurrency = concurrency.coerceIn(4, 24),
                        minLongestSide = minLongestSide
                    )
                    webView.evaluateJavascript(js, null)
                }
            }
        }
        withContext(Dispatchers.Main) {
            runCatching { webView.removeJavascriptInterface(RACE_BRIDGE_NAME) }
        }
        if (completed == null && outMap.isEmpty()) {
            return emptyMap()
        }
        return outMap.toMap()
    }

    /**
     * Descarga un lote de imágenes directamente con Chromium (TLS/HTTP2 + cookies + cf_clearance)
     * y transmite los bytes originales en fragmentos Base64 de 256 KB hacia los callbacks Kotlin.
     *
     * Si `anchorToCdnOrigin = true`, ancla el WebView invisible al origen CDN para eliminar
     * restricciones CORS en `fetch()` (ideal para 3hentai/nhentai y CDNs separados).
     */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    suspend fun streamImagesDirectToCallbacksViaChromium(
        context: Context,
        items: List<Pair<String, List<String>>>,
        pageReferer: String,
        anchorToCdnOrigin: Boolean = false,
        adGuardEnabled: Boolean = true,
        jsConcurrency: Int = 20,
        onImageFetched: (slotKey: String, image: PipeFetchedImage) -> Unit,
        onImageFailed: (slotKey: String, error: String) -> Unit = { _, _ -> }
    ): Int {
        val cleanItems = items.mapNotNull { (key, cands) ->
            val filtered = cands.asSequence()
                .map { it.trim() }
                .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
                .distinct()
                .take(8)
                .toList()
            if (key.isNotBlank() && filtered.isNotEmpty()) key to filtered else null
        }
        if (cleanItems.isEmpty()) return 0

        val firstUrl = cleanItems.first().second.first()
        val anchorUrl = if (anchorToCdnOrigin) {
            extractOriginUrl(firstUrl).ifBlank { firstUrl }
        } else {
            pageReferer.trim().takeIf { it.startsWith("http", true) }
                ?: extractOriginUrl(firstUrl).ifBlank { firstUrl }
        }
        val safeConcurrency = jsConcurrency.coerceIn(6, 32)
        val dynamicTimeoutMs = maxOf(35_000L, (cleanItems.size * 1_200L).coerceAtMost(180_000L))
        val successCount = AtomicInteger(0)

        withTimeoutOrNull(dynamicTimeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = true
                    )
                    val webView = attached.webView
                    val destroyed = AtomicBoolean(false)
                    val finished = AtomicBoolean(false)
                    val scriptStarted = AtomicBoolean(false)
                    val reported = ConcurrentHashMap.newKeySet<String>()
                    val chunkBuffers = ConcurrentHashMap<String, ByteArrayOutputStream>()
                    val chunkMeta = ConcurrentHashMap<String, Pair<String, String>>() // key -> (urlUsed, mime)
                    var pollRunnable: Runnable? = null
                    var fallbackRunnable: Runnable? = null

                    fun cleanup() {
                        if (!destroyed.compareAndSet(false, true)) return
                        pollRunnable?.let { webView.removeCallbacks(it) }
                        fallbackRunnable?.let { webView.removeCallbacks(it) }
                        pollRunnable = null
                        fallbackRunnable = null
                        chunkBuffers.clear()
                        chunkMeta.clear()
                        runCatching { webView.removeJavascriptInterface(PIPE_BRIDGE_NAME) }
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }

                    fun finishSession() {
                        if (!finished.compareAndSet(false, true)) return
                        cleanup()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    cont.invokeOnCancellation {
                        webView.post { cleanup() }
                    }

                    val bridge = object {
                        @JavascriptInterface
                        fun onChunkStart(slotKey: String?, urlUsed: String?, mimeType: String?) {
                            val key = slotKey?.trim().orEmpty()
                            if (key.isEmpty()) return
                            chunkBuffers[key] = ByteArrayOutputStream(64 * 1024)
                            chunkMeta[key] = (urlUsed?.trim().orEmpty()) to (mimeType?.trim().orEmpty())
                        }

                        @JavascriptInterface
                        fun onChunkData(slotKey: String?, b64Slice: String?) {
                            val key = slotKey?.trim().orEmpty()
                            if (key.isEmpty() || b64Slice.isNullOrEmpty()) return
                            val bos = chunkBuffers[key] ?: return
                            runCatching {
                                val decoded = Base64.decode(b64Slice, Base64.DEFAULT)
                                if (decoded.isNotEmpty()) {
                                    synchronized(bos) { bos.write(decoded) }
                                }
                            }
                        }

                        @JavascriptInterface
                        fun onChunkEnd(slotKey: String?) {
                            val key = slotKey?.trim().orEmpty()
                            if (key.isEmpty() || !reported.add(key)) return
                            val bos = chunkBuffers.remove(key)
                            val meta = chunkMeta.remove(key)
                            if (bos == null || meta == null) {
                                onImageFailed(key, "Buffer vacío en tubería Chromium")
                                return
                            }
                            val bytes = synchronized(bos) { bos.toByteArray() }
                            if (bytes.size < 64 || looksLikeHtmlChallenge(bytes)) {
                                onImageFailed(key, "Respuesta HTML/vacía en tubería Chromium")
                                return
                            }
                            successCount.incrementAndGet()
                            onImageFetched(
                                key,
                                PipeFetchedImage(
                                    urlUsed = meta.first,
                                    mimeType = meta.second.ifBlank { "image/jpeg" },
                                    bytes = bytes
                                )
                            )
                        }

                        @JavascriptInterface
                        fun onFail(slotKey: String?, reason: String?) {
                            val key = slotKey?.trim().orEmpty()
                            if (key.isEmpty() || !reported.add(key)) return
                            chunkBuffers.remove(key)
                            chunkMeta.remove(key)
                            onImageFailed(key, reason?.ifBlank { "Fallo en Chromium" } ?: "Fallo en Chromium")
                        }

                        @JavascriptInterface
                        fun onAllDone() {
                            webView.post { finishSession() }
                        }
                    }

                    fun launchPipeScript() {
                        if (destroyed.get() || finished.get() || !scriptStarted.compareAndSet(false, true)) return
                        val itemsJson = JSONArray().apply {
                            cleanItems.forEach { (k, cands) ->
                                put(JSONObject().apply {
                                    put("k", k)
                                    put("urls", JSONArray().apply { cands.forEach { put(it) } })
                                })
                            }
                        }.toString()
                        val js = buildBinaryPipeJs(
                            itemsJson = itemsJson,
                            bridgeName = PIPE_BRIDGE_NAME,
                            concurrency = safeConcurrency,
                            chunkSizeB64 = CHUNK_SIZE_B64
                        )
                        webView.evaluateJavascript(js, null)
                    }

                    webView.addJavascriptInterface(bridge, PIPE_BRIDGE_NAME)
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
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (adGuardEnabled && reqUrl.isNotBlank() && AdGuardDnsBlocker.isAdRequestUrl(reqUrl, anchorUrl)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        @SuppressLint("WebViewClientOnReceivedSslError")
                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            handler?.cancel()
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (destroyed.get() || finished.get()) return
                            val r = Runnable {
                                if (!destroyed.get() && !finished.get()) {
                                    launchPipeScript()
                                }
                            }
                            pollRunnable = r
                            webView.postDelayed(r, 450L)
                        }
                    }

                    val headers = if (pageReferer.isNotBlank() && pageReferer.startsWith("http", true) && !anchorToCdnOrigin) {
                        mapOf("Referer" to pageReferer)
                    } else {
                        emptyMap()
                    }
                    // Si anclamos al origen CDN y devuelve 404/403 en raíz, onPageFinished igual dispara
                    // en ese mismo origen y nos da contexto TLS/HTTP2/same-origin limpio para fetch().
                    if (headers.isNotEmpty()) {
                        webView.loadUrl(anchorUrl, headers)
                    } else {
                        webView.loadUrl(anchorUrl)
                    }

                    // Salvaguarda por si onPageFinished tarda demasiado en un origen CDN sin índice HTML.
                    val fallbackStart = Runnable {
                        if (!destroyed.get() && !finished.get()) {
                            launchPipeScript()
                        }
                    }
                    fallbackRunnable = fallbackStart
                    webView.postDelayed(fallbackStart, 6_500L)
                }
            }
        }
        return successCount.get()
    }

    private fun extractOriginUrl(urlStr: String): String = runCatching {
        val u = URI(urlStr.trim())
        if (!u.scheme.isNullOrBlank() && !u.authority.isNullOrBlank()) {
            "${u.scheme}://${u.authority}/"
        } else ""
    }.getOrDefault("")

    private fun looksLikeHtmlChallenge(bytes: ByteArray): Boolean {
        val take = minOf(bytes.size, 96)
        val head = String(bytes, 0, take, Charsets.ISO_8859_1).trimStart().lowercase(Locale.ROOT)
        return head.startsWith("<!doctype") ||
            head.startsWith("<html") ||
            head.startsWith("<head") ||
            head.startsWith("<script") ||
            head.startsWith("<?xml") ||
            head.startsWith("{")
    }

    private fun parseManifestJson(rawJson: String, pageUrl: String): GalleryManifestResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return GalleryManifestResult()
        return runCatching {
            val obj = JSONObject(trimmed)
            val verifiedByPage = LinkedHashMap<Int, String>()
            val pagesObj = obj.optJSONObject("pages")
            if (pagesObj != null) {
                val keys = pagesObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val num = k.toIntOrNull() ?: continue
                    val v = pagesObj.optString(k).trim()
                    if (v.startsWith("http", true)) {
                        verifiedByPage[num] = v
                    }
                }
            }
            val resUrls = buildList {
                val arr = obj.optJSONArray("resources")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i).trim()
                        if (u.startsWith("http", true)) add(u)
                    }
                }
            }.distinct()
            val viewerUrls = buildList {
                val arr = obj.optJSONArray("viewers")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i).trim()
                        if (u.startsWith("http", true)) add(u)
                    }
                }
            }.distinct()
            val pairs = buildList {
                val arr = obj.optJSONArray("pairs")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        val low = p.optString("low").trim()
                        val hi = p.optString("hi").trim()
                        if (low.startsWith("http", true) && hi.startsWith("http", true) && !low.equals(hi, true)) {
                            add(low to hi)
                        }
                    }
                }
            }
            GalleryManifestResult(
                cdnOrigin = obj.optString("cdnOrigin").trim(),
                dirPrefix = obj.optString("dirPrefix").trim(),
                defaultExt = obj.optString("defaultExt").trim().lowercase(Locale.ROOT),
                verifiedByPageNum = verifiedByPage,
                resourceImageUrls = resUrls,
                viewerUrls = viewerUrls,
                discoveredPairs = pairs
            )
        }.getOrDefault(GalleryManifestResult())
    }

    private fun buildManifestHarvestJs(bridgeName: String): String = """
        (async function() {
          try {
            var extMap = { j: 'jpg', p: 'png', w: 'webp', g: 'gif', a: 'avif' };
            var pages = {};
            var resources = [];
            var viewers = [];
            var pairs = [];
            var cdnOrigin = '';
            var dirPrefix = '';
            var defaultExt = '';

            function absUrl(raw) {
              try { return raw ? new URL(raw, location.href).href : ''; } catch (e) { return ''; }
            }
            function isJunk(u) {
              if (!u || !/^https?:\/\//i.test(u)) return true;
              return /(logo|avatar|banner|icon|favicon|badge|button|spinner|loader|analytics|ads|doubleclick|emoji|blank\.|pixel\.)/i.test(u);
            }

            // 1. PerformanceResourceTiming: real URLs already loaded by Chromium
            try {
              var entries = performance.getEntriesByType('resource') || [];
              for (var i = 0; i < entries.length; i++) {
                var e = entries[i];
                if (!e || !e.name) continue;
                if (/\.(jpe?g|png|webp|avif|gif)(\?|$)/i.test(e.name) && !isJunk(e.name)) {
                  resources.push(e.name);
                  if (!/\/cover\./i.test(e.name) && !/\/\d+t\./i.test(e.name)) {
                    var m = e.name.match(/^(https?:\/\/[^\/]+)(\/[^?#]*?)\/(\d+)\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i);
                    if (m) {
                      cdnOrigin = m[1]; dirPrefix = m[2]; defaultExt = m[4].toLowerCase();
                      pages[parseInt(m[3], 10)] = e.name;
                    }
                  }
                }
              }
            } catch (e) {}

            // 2. DOM anchors & thumb->viewer pairs
            var anchors = document.querySelectorAll('a[href]');
            for (var a = 0; a < anchors.length; a++) {
              var anc = anchors[a];
              var href = absUrl(anc.getAttribute('href'));
              if (!href) continue;
              var im = anc.querySelector('img');
              var imSrc = im ? absUrl(im.currentSrc || im.getAttribute('data-src') || im.getAttribute('data-original') || im.getAttribute('src')) : '';
              if (/\.(jpe?g|png|webp|avif|gif)(\?|$)/i.test(href) && !isJunk(href)) {
                if (imSrc && !isJunk(imSrc) && imSrc !== href) pairs.push({ low: imSrc, hi: href });
                var mh = href.match(/^(https?:\/\/[^\/]+)(\/[^?#]*?)\/(\d+)\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i);
                if (mh) {
                  cdnOrigin = cdnOrigin || mh[1]; dirPrefix = dirPrefix || mh[2]; defaultExt = defaultExt || mh[4].toLowerCase();
                  pages[parseInt(mh[3], 10)] = href;
                }
              } else if (im && /\/(?:d|g|gallery|doujin|read|page|view|image)\/[^\/]+\/\d+\/?$/i.test(href)) {
                viewers.push(href);
              }
            }

            // 3. Inline <script> gallery JSON harvesting (nhentai/3hentai/similar)
            // Detect real CDN subdomain already used on the page (e.g. t3.nhentai.net -> i3.nhentai.net)
            var detectedNhHost = '';
            try {
              var probeNodes = document.querySelectorAll('img');
              for (var pn = 0; pn < probeNodes.length; pn++) {
                var ps = probeNodes[pn].currentSrc || probeNodes[pn].getAttribute('data-src') || probeNodes[pn].getAttribute('src') || '';
                var pm = ps.match(/^https?:\/\/([it]\d*\.nhentai\.net)\//i);
                if (pm) {
                  var ph = pm[1].toLowerCase();
                  detectedNhHost = ph.charAt(0) === 't' ? ('i' + ph.slice(1)) : ph;
                  if (ph.charAt(0) === 'i') break;
                }
              }
              if (!detectedNhHost && resources.length > 0) {
                for (var ri = 0; ri < resources.length; ri++) {
                  var rm = resources[ri].match(/^https?:\/\/([it]\d*\.nhentai\.net)\//i);
                  if (rm) {
                    var rh = rm[1].toLowerCase();
                    detectedNhHost = rh.charAt(0) === 't' ? ('i' + rh.slice(1)) : rh;
                    if (rh.charAt(0) === 'i') break;
                  }
                }
              }
            } catch (e) {}

            var scripts = document.querySelectorAll('script');
            for (var s = 0; s < scripts.length; s++) {
              var rawTxt = scripts[s].textContent || '';
              if (!rawTxt || rawTxt.length > 450000) continue;
              if (rawTxt.indexOf('media_id') !== -1 && rawTxt.indexOf('pages') !== -1) {
                var txt = rawTxt.indexOf('\\"media_id\\"') !== -1 ? rawTxt.replace(/\\"/g, '"') : rawTxt;
                var midMatch = txt.match(/["']?media_id["']?\s*[:=]\s*["']?(\d{3,14})["']?/);
                var pagesArrMatch = txt.match(/["']pages["']\s*:\s*(\[\s*\{[\s\S]*?\}\s*\])/);
                if (midMatch && pagesArrMatch) {
                  var mediaId = midMatch[1];
                  try {
                    var pArr = JSON.parse(pagesArrMatch[1]);
                    var nhHost = detectedNhHost || 'i.nhentai.net';
                    var hostBase = /nhentai/i.test(location.hostname)
                      ? ('https://' + nhHost + '/galleries/' + mediaId)
                      : ('https://cdn.' + location.hostname.replace(/^www\./i, '') + '/d/' + mediaId);
                    for (var pi = 0; pi < pArr.length; pi++) {
                      var tCode = (pArr[pi] && pArr[pi].t) ? String(pArr[pi].t).toLowerCase() : 'j';
                      var realExt = extMap[tCode] || 'jpg';
                      pages[pi + 1] = hostBase + '/' + (pi + 1) + '.' + realExt;
                      if (!defaultExt) defaultExt = realExt;
                    }
                    if (!cdnOrigin) {
                      var u0 = pages[1];
                      if (u0) {
                        var mo = u0.match(/^(https?:\/\/[^\/]+)(\/[^?#]*?)\/\d+\./);
                        if (mo) { cdnOrigin = mo[1]; dirPrefix = mo[2]; }
                      }
                    }
                  } catch (e) {}
                }
              }
            }

            // 4. Single-request viewer #1 probe to learn exact CDN + dir + extension without 100 probes
            if (Object.keys(pages).length === 0 && viewers.length > 0) {
              try {
                var v1Resp = await fetch(viewers[0], { credentials: 'include' });
                if (v1Resp && v1Resp.ok) {
                  var v1Html = await v1Resp.text();
                  var doc = new DOMParser().parseFromString(v1Html, 'text/html');
                  var vImgs = doc.querySelectorAll('#image-container img, .reader img, main img, img');
                  for (var vi = 0; vi < vImgs.length; vi++) {
                    var viUrl = absUrl(vImgs[vi].getAttribute('data-original') || vImgs[vi].getAttribute('data-src') || vImgs[vi].getAttribute('src'));
                    var mv = viUrl.match(/^(https?:\/\/[^\/]+)(\/[^?#]*?)\/(\d+)\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i);
                    if (mv && !isJunk(viUrl) && !/\/\d+t\./i.test(viUrl)) {
                      cdnOrigin = mv[1]; dirPrefix = mv[2]; defaultExt = mv[4].toLowerCase();
                      pages[parseInt(mv[3], 10)] = viUrl;
                      break;
                    }
                  }
                }
              } catch (e) {}
            }

            window.$bridgeName.onResult(JSON.stringify({
              cdnOrigin: cdnOrigin,
              dirPrefix: dirPrefix,
              defaultExt: defaultExt,
              pages: pages,
              resources: resources.slice(0, 120),
              viewers: viewers.slice(0, 200),
              pairs: pairs.slice(0, 60)
            }));
          } catch (err) {
            window.$bridgeName.onResult('{}');
          }
        })();
    """.trimIndent()

    private fun buildParallelRaceJs(
        payloadJson: String,
        bridgeName: String,
        concurrency: Int,
        minLongestSide: Int
    ): String = """
        (async function() {
          var items = $payloadJson;
          var minSide = $minLongestSide;
          var conc = Math.min($concurrency, items.length);
          var cursor = 0;

          function parseDims(u8) {
            if (!u8 || u8.length < 16) return null;
            // PNG
            if (u8[0] === 0x89 && u8[1] === 0x50 && u8[2] === 0x4E && u8[3] === 0x47 && u8.length >= 24) {
              var pw = (u8[16]<<24)|(u8[17]<<16)|(u8[18]<<8)|u8[19];
              var ph = (u8[20]<<24)|(u8[21]<<16)|(u8[22]<<8)|u8[23];
              return (pw > 0 && ph > 0) ? [pw>>>0, ph>>>0] : null;
            }
            // GIF
            if (u8[0] === 0x47 && u8[1] === 0x49 && u8[2] === 0x46 && u8.length >= 10) {
              return [u8[6]|(u8[7]<<8), u8[8]|(u8[9]<<8)];
            }
            // JPEG
            if (u8[0] === 0xFF && u8[1] === 0xD8) {
              var i = 2;
              while (i + 9 < u8.length) {
                if (u8[i] !== 0xFF) { i++; continue; }
                var marker = u8[i + 1];
                if (marker === 0xC0 || marker === 0xC1 || marker === 0xC2 || marker === 0xC3) {
                  var jh = (u8[i+5]<<8)|u8[i+6];
                  var jw = (u8[i+7]<<8)|u8[i+8];
                  return (jw > 0 && jh > 0) ? [jw, jh] : null;
                }
                var segLen = (u8[i+2]<<8)|u8[i+3];
                if (segLen < 2) break;
                i += 2 + segLen;
              }
            }
            // WEBP VP8X / VP8 / VP8L
            if (u8.length >= 30 && u8[0] === 0x52 && u8[1] === 0x49 && u8[2] === 0x46 && u8[3] === 0x46 &&
                u8[8] === 0x57 && u8[9] === 0x45 && u8[10] === 0x42 && u8[11] === 0x50) {
              var tag = String.fromCharCode(u8[12], u8[13], u8[14], u8[15]);
              if (tag === 'VP8X' && u8.length >= 30) {
                var ww = 1 + (u8[24]|(u8[25]<<8)|(u8[26]<<16));
                var wh = 1 + (u8[27]|(u8[28]<<8)|(u8[29]<<16));
                return [ww, wh];
              }
              if (tag === 'VP8 ' && u8.length >= 30) {
                var vw = ((u8[26]|(u8[27]<<8)) & 0x3FFF);
                var vh = ((u8[28]|(u8[29]<<8)) & 0x3FFF);
                return (vw > 0 && vh > 0) ? [vw, vh] : null;
              }
              if (tag === 'VP8L' && u8.length >= 25) {
                var b0 = u8[21], b1 = u8[22], b2 = u8[23], b3 = u8[24];
                var lw = 1 + (((b1 & 0x3F) << 8) | b0);
                var lh = 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6));
                return [lw, lh];
              }
            }
            return null;
          }

          var consecutiveMisses = 0;
          var hitsCount = 0;
          var abortedEarly = false;

          async function probeUrl(url) {
            var ctrl = new AbortController();
            var timer = setTimeout(function() { ctrl.abort(); }, 2200);
            try {
              var resp = await fetch(url, { method: 'HEAD', credentials: 'include', signal: ctrl.signal });
              var ct = (resp.headers.get('content-type') || '').toLowerCase();
              var cl = parseInt(resp.headers.get('content-length') || '0', 10);
              if (resp.ok && ct.indexOf('image/') === 0 && ct.indexOf('svg') === -1 && cl >= 45000) {
                return url;
              }
              if (resp.status === 405 || resp.status === 403 || resp.status === 501 || !ct || ct.indexOf('octet-stream') !== -1 || (resp.ok && cl < 45000)) {
                var r2 = await fetch(url, {
                  method: 'GET',
                  credentials: 'include',
                  headers: { 'Range': 'bytes=0-4095' },
                  signal: ctrl.signal
                });
                var ct2 = (r2.headers.get('content-type') || '').toLowerCase();
                if (!r2.ok || (ct2.indexOf('html') !== -1 || ct2.indexOf('svg') !== -1)) throw new Error('bad');
                var buf = new Uint8Array(await r2.arrayBuffer());
                var dims = parseDims(buf);
                if (dims && Math.max(dims[0], dims[1]) >= minSide) return url;
                if (!dims && buf.length >= 2048 && ct2.indexOf('image/') === 0) return url;
              }
              throw new Error('miss');
            } finally {
              clearTimeout(timer);
            }
          }

          async function worker() {
            while (!abortedEarly && cursor < items.length) {
              var idx = cursor++;
              var it = items[idx];
              try {
                var winner = await Promise.any(it.urls.map(function(u) { return probeUrl(u); }));
                hitsCount++;
                consecutiveMisses = 0;
                window.$bridgeName.onHit(it.id, winner);
              } catch (e) {
                consecutiveMisses++;
                window.$bridgeName.onMiss();
                if (hitsCount === 0 && consecutiveMisses >= 4) {
                  abortedEarly = true;
                  break;
                }
              }
            }
          }

          var workers = [];
          for (var w = 0; w < conc; w++) workers.push(worker());
          await Promise.all(workers);
          window.$bridgeName.onDone();
        })();
    """.trimIndent()

    private fun buildBinaryPipeJs(
        itemsJson: String,
        bridgeName: String,
        concurrency: Int,
        chunkSizeB64: Int
    ): String = """
        (async function() {
          var items = $itemsJson;
          var conc = Math.min($concurrency, items.length);
          var chunkLen = $chunkSizeB64;
          var cursor = 0;

          function arrayBufToB64(buf) {
            var bytes = new Uint8Array(buf);
            var step = 0x8000;
            var out = [];
            for (var i = 0; i < bytes.length; i += step) {
              out.push(String.fromCharCode.apply(null, bytes.subarray(i, Math.min(i + step, bytes.length))));
            }
            return btoa(out.join(''));
          }

          function sendBufferToKotlin(slotKey, urlUsed, mime, arrayBuf) {
            var b64 = arrayBufToB64(arrayBuf);
            if (!b64 || b64.length < 64) return false;
            window.$bridgeName.onChunkStart(slotKey, urlUsed, mime || 'image/jpeg');
            for (var off = 0; off < b64.length; off += chunkLen) {
              window.$bridgeName.onChunkData(slotKey, b64.slice(off, off + chunkLen));
            }
            window.$bridgeName.onChunkEnd(slotKey);
            return true;
          }

          function tryCanvasFallback(url) {
            return new Promise(function(resolve) {
              var img = new Image();
              var done = false;
              var t = setTimeout(function() { if (!done) { done = true; resolve(null); } }, 6500);
              img.crossOrigin = 'anonymous';
              img.decoding = 'async';
              img.onload = function() {
                if (done) return;
                done = true;
                clearTimeout(t);
                try {
                  if (!img.naturalWidth || !img.naturalHeight || Math.max(img.naturalWidth, img.naturalHeight) < 120) {
                    resolve(null); return;
                  }
                  var cv = document.createElement('canvas');
                  cv.width = img.naturalWidth;
                  cv.height = img.naturalHeight;
                  var ctx = cv.getContext('2d');
                  ctx.drawImage(img, 0, 0);
                  cv.toBlob(function(blob) {
                    if (!blob) { resolve(null); return; }
                    blob.arrayBuffer().then(function(ab) {
                      resolve({ ab: ab, mime: blob.type || 'image/png' });
                    }).catch(function() { resolve(null); });
                  }, 'image/png');
                } catch (e) {
                  resolve(null);
                }
              };
              img.onerror = function() {
                if (!done) { done = true; clearTimeout(t); resolve(null); }
              };
              img.src = url;
            });
          }

          async function fetchOneCandidate(url, refPolicy) {
            var ctrl = new AbortController();
            var t = setTimeout(function() { ctrl.abort(); }, 8000);
            try {
              var resp = await fetch(url, {
                method: 'GET',
                credentials: 'include',
                referrerPolicy: refPolicy,
                signal: ctrl.signal
              });
              if (!resp) return null;
              if (resp.status === 404 || resp.status === 410) return { notFound: true };
              if (!resp.ok) return null;
              var ct = (resp.headers.get('content-type') || '').toLowerCase();
              if (ct.indexOf('html') !== -1 || ct.indexOf('json') !== -1 || ct.indexOf('svg') !== -1) return null;
              var ab = await resp.arrayBuffer();
              if (!ab || ab.byteLength < 256) return null;
              return { ab: ab, mime: ct || 'image/jpeg' };
            } catch (e) {
              return null;
            } finally {
              clearTimeout(t);
            }
          }

          async function worker() {
            while (cursor < items.length) {
              var idx = cursor++;
              var it = items[idx];
              var saved = false;
              for (var ci = 0; ci < it.urls.length && !saved; ci++) {
                var u = it.urls[ci];
                var got = await fetchOneCandidate(u, 'no-referrer-when-downgrade');
                if (got && got.notFound) continue;
                if (!got) got = await fetchOneCandidate(u, 'no-referrer');
                if (got && got.notFound) continue;
                if (!got) got = await tryCanvasFallback(u);
                if (got && got.ab && got.ab.byteLength >= 256) {
                  saved = sendBufferToKotlin(it.k, u, got.mime, got.ab);
                }
              }
              if (!saved) {
                window.$bridgeName.onFail(it.k, 'No se pudo obtener desde Chromium');
              }
            }
          }

          var workers = [];
          for (var w = 0; w < conc; w++) workers.push(worker());
          await Promise.all(workers);
          window.$bridgeName.onAllDone();
        })();
    """.trimIndent()
}
