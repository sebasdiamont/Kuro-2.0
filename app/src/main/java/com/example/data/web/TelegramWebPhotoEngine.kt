package com.example.data.web

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolutor exclusivo para Telegram Web (Web K / Web A):
 * Cuando el usuario selecciona fotos en un chat o en la pestaña de archivos compartidos del perfil
 * (donde Telegram solo renderiza miniaturas comprimidas `blob:`), este motor abre brevemente cada
 * foto seleccionada en el MediaViewer de Telegram para capturar el archivo ORIGINAL a máxima
 * resolución (sin pérdida por recompresión) y guardarlo localmente para el empaquetado CBZ.
 *
 * No altera el comportamiento de ningún otro sitio web.
 */
object TelegramWebPhotoEngine {

    const val JS_BRIDGE_NAME = "__kuroTgPhotoBridge"

    data class PhotoTarget(
        val key: String,
        val url: String
    )

    data class ResolvedTelegramPhoto(
        val fileUri: String,
        val width: Int,
        val height: Int,
        val byteSize: Long
    )

    private class ActiveBatch(
        val cacheDir: File,
        val onProgress: (done: Int, total: Int) -> Unit,
        val deferred: CompletableDeferred<Map<String, ResolvedTelegramPhoto>> = CompletableDeferred()
    ) {
        val writers = ConcurrentHashMap<String, PhotoWriter>()
        val results = ConcurrentHashMap<String, ResolvedTelegramPhoto>()
    }

    private class PhotoWriter(
        val file: File,
        val stream: BufferedOutputStream,
        val ext: String
    )

    private val activeBatches = ConcurrentHashMap<String, ActiveBatch>()

    private fun photosCacheDir(context: Context): File {
        val dir = File(context.cacheDir, "kuro_tg_photos")
        if (!dir.exists()) dir.mkdirs()
        val cutoff = System.currentTimeMillis() - 12L * 3600L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                runCatching { f.delete() }
            }
        }
        return dir
    }

    private fun extFromMime(mime: String?): String {
        val m = mime?.lowercase().orEmpty()
        return when {
            m.contains("png") -> "png"
            m.contains("webp") -> "webp"
            m.contains("gif") -> "gif"
            else -> "jpg"
        }
    }

    private fun detectImageExtAndDims(file: File, fallbackExt: String): Triple<String, Int, Int> {
        var ext = fallbackExt
        runCatching {
            file.inputStream().use { inp ->
                val head = ByteArray(16)
                val n = inp.read(head)
                if (n >= 12) {
                    ext = when {
                        head[0] == 0x89.toByte() && head[1] == 0x50.toByte() && head[2] == 0x4E.toByte() && head[3] == 0x47.toByte() -> "png"
                        head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "jpg"
                        head[0] == 0x47.toByte() && head[1] == 0x49.toByte() && head[2] == 0x46.toByte() -> "gif"
                        head[0] == 0x52.toByte() && head[1] == 0x49.toByte() && head[2] == 0x46.toByte() && head[3] == 0x46.toByte() &&
                            head[8] == 0x57.toByte() && head[9] == 0x45.toByte() && head[10] == 0x42.toByte() && head[11] == 0x50.toByte() -> "webp"
                        else -> fallbackExt
                    }
                }
            }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }
        val w = opts.outWidth.coerceAtLeast(0)
        val h = opts.outHeight.coerceAtLeast(0)
        return Triple(ext, w, h)
    }

    fun createJavascriptBridge(context: Context): Any = object {
        private val appContext = context.applicationContext

        @JavascriptInterface
        fun beginPhoto(batchId: String, photoKey: String, mimeType: String): String {
            val batch = activeBatches[batchId] ?: return ""
            val ext = extFromMime(mimeType)
            val id = UUID.randomUUID().toString().replace("-", "").take(16)
            val f = File(batch.cacheDir, "tg_${System.currentTimeMillis()}_$id.$ext")
            return runCatching {
                val bos = BufferedOutputStream(FileOutputStream(f), 131_072)
                batch.writers[id] = PhotoWriter(f, bos, ext)
                id
            }.getOrDefault("")
        }

        @JavascriptInterface
        fun appendPhotoChunk(batchId: String, uploadId: String, base64Chunk: String): Boolean {
            val batch = activeBatches[batchId] ?: return false
            val writer = batch.writers[uploadId] ?: return false
            if (base64Chunk.isEmpty()) return true
            return runCatching {
                val bytes = Base64.decode(base64Chunk, Base64.NO_WRAP)
                if (bytes.isNotEmpty()) writer.stream.write(bytes)
                true
            }.getOrDefault(false)
        }

        @JavascriptInterface
        fun finishPhoto(batchId: String, uploadId: String, photoKey: String, jsWidth: Int, jsHeight: Int): String {
            val batch = activeBatches[batchId] ?: return ""
            val writer = batch.writers.remove(uploadId) ?: return ""
            return runCatching {
                writer.stream.flush()
                writer.stream.close()
                var finalFile = writer.file
                if (!finalFile.exists() || finalFile.length() <= 256L) {
                    runCatching { finalFile.delete() }
                    return ""
                }
                val (realExt, decW, decH) = detectImageExtAndDims(finalFile, writer.ext)
                if (realExt != writer.ext) {
                    val renamed = File(finalFile.parentFile, finalFile.nameWithoutExtension + ".$realExt")
                    if (finalFile.renameTo(renamed)) {
                        finalFile = renamed
                    }
                }
                val outW = if (decW > 0) decW else jsWidth.coerceAtLeast(0)
                val outH = if (decH > 0) decH else jsHeight.coerceAtLeast(0)
                val uriStr = Uri.fromFile(finalFile).toString()
                batch.results[photoKey] = ResolvedTelegramPhoto(
                    fileUri = uriStr,
                    width = outW,
                    height = outH,
                    byteSize = finalFile.length()
                )
                uriStr
            }.getOrElse {
                runCatching { writer.stream.close() }
                runCatching { writer.file.delete() }
                ""
            }
        }

        @JavascriptInterface
        fun abortPhoto(batchId: String, uploadId: String) {
            val batch = activeBatches[batchId] ?: return
            val writer = batch.writers.remove(uploadId) ?: return
            runCatching { writer.stream.close() }
            runCatching { writer.file.delete() }
        }

        @JavascriptInterface
        fun onProgress(batchId: String, done: Int, total: Int) {
            val batch = activeBatches[batchId] ?: return
            batch.onProgress(done, total)
        }

        @JavascriptInterface
        fun onBatchDone(batchId: String) {
            val batch = activeBatches.remove(batchId) ?: return
            batch.writers.values.forEach { w ->
                runCatching { w.stream.close() }
                runCatching { w.file.delete() }
            }
            batch.writers.clear()
            if (!batch.deferred.isCompleted) {
                batch.deferred.complete(batch.results.toMap())
            }
        }

        @JavascriptInterface
        fun logDebug(msg: String) {
            // Keep quiet in production
            if (msg.isEmpty() && appContext.packageName.isEmpty()) return
        }
    }

    /**
     * Intenta resolver cada foto seleccionada en Telegram Web (Web K / Web A) abriendo brevemente
     * su vista completa en MediaViewer para capturar el archivo original a máxima resolución.
     */
    suspend fun resolveSelectedPhotosToLocalFiles(
        context: Context,
        webView: WebView,
        targets: List<PhotoTarget>,
        onProgress: (done: Int, total: Int) -> Unit
    ): Map<String, ResolvedTelegramPhoto> {
        if (targets.isEmpty()) return emptyMap()
        val batchId = UUID.randomUUID().toString().replace("-", "").take(16)
        val batch = ActiveBatch(
            cacheDir = photosCacheDir(context.applicationContext),
            onProgress = onProgress
        )
        activeBatches[batchId] = batch

        val payloadArr = JSONArray()
        targets.forEach { t ->
            payloadArr.put(
                JSONObject()
                    .put("key", t.key)
                    .put("url", t.url)
            )
        }
        val targetsJsonArg = JSONObject.quote(payloadArr.toString())
        val batchIdArg = JSONObject.quote(batchId)
        val timeoutMs = (12_000L + targets.size.coerceAtMost(80) * 6_500L).coerceAtMost(180_000L)

        return try {
            withContext(Dispatchers.Main) {
                webView.evaluateJavascript(
                    TELEGRAM_PHOTO_RESOLVER_JS
                        .replace("__BATCH_ID__", batchIdArg)
                        .replace("__TARGETS_JSON__", targetsJsonArg),
                    null
                )
            }
            withTimeoutOrNull(timeoutMs) {
                batch.deferred.await()
            } ?: batch.results.toMap()
        } finally {
            activeBatches.remove(batchId)?.let { leftover ->
                leftover.writers.values.forEach { w ->
                    runCatching { w.stream.close() }
                    runCatching { w.file.delete() }
                }
                leftover.writers.clear()
            }
        }
    }

    private val TELEGRAM_PHOTO_RESOLVER_JS: String = """
        (function() {
            var BATCH_ID = __BATCH_ID__;
            var TARGETS_RAW = __TARGETS_JSON__;
            var BRIDGE = window['$JS_BRIDGE_NAME'];
            if (!BRIDGE) { return; }

            var B64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
            function uint8ToBase64(bytes) {
                var len = bytes.length;
                var out = '';
                var i = 0;
                for (; i + 2 < len; i += 3) {
                    var n = (bytes[i] << 16) | (bytes[i + 1] << 8) | bytes[i + 2];
                    out += B64_CHARS[(n >> 18) & 63] + B64_CHARS[(n >> 12) & 63] + B64_CHARS[(n >> 6) & 63] + B64_CHARS[n & 63];
                }
                if (i < len) {
                    var rem = len - i;
                    var n2 = bytes[i] << 16;
                    if (rem === 2) n2 |= bytes[i + 1] << 8;
                    out += B64_CHARS[(n2 >> 18) & 63] + B64_CHARS[(n2 >> 12) & 63];
                    out += (rem === 2) ? B64_CHARS[(n2 >> 6) & 63] : '=';
                    out += '=';
                }
                return out;
            }

            function sleep(ms) {
                return new Promise(function(resolve) { setTimeout(resolve, ms); });
            }

            function isVisible(el) {
                if (!el || !el.getBoundingClientRect) return false;
                var r = el.getBoundingClientRect();
                if (r.width < 12 || r.height < 12) return false;
                try {
                    var cs = getComputedStyle(el);
                    if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') <= 0.02) return false;
                } catch (_) {}
                return true;
            }

            function extractBgUrl(el) {
                if (!el) return '';
                try {
                    var bg = (el.style && el.style.backgroundImage) || getComputedStyle(el).backgroundImage || '';
                    var m = /url\(\s*['"]?([^'")]+)['"]?\s*\)/i.exec(bg);
                    return m ? m[1] : '';
                } catch (_) {
                    return '';
                }
            }

            function getViewerRoot() {
                var k = document.querySelector('.media-viewer-whole');
                if (k && isVisible(k)) return { kind: 'k', root: k };
                var a = document.getElementById('MediaViewer') || document.querySelector('.MediaViewer');
                if (a && isVisible(a)) return { kind: 'a', root: a };
                return null;
            }

            function dispatchEscape() {
                try {
                    var ev = new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true });
                    document.dispatchEvent(ev);
                    window.dispatchEvent(ev);
                } catch (_) {}
            }

            async function closeViewerIfOpen() {
                for (var attempt = 0; attempt < 3; attempt++) {
                    var v = getViewerRoot();
                    if (!v) return true;
                    var closeSelectors = v.kind === 'k'
                        ? ['.media-viewer-close', '.tgico-close', 'button.btn-icon.close', '[aria-label="Close"]', '.media-viewer-buttons .btn-icon']
                        : ['button[aria-label="Close"]', '.close', '.icon-close', 'button[title="Close"]'];
                    var clicked = false;
                    for (var i = 0; i < closeSelectors.length; i++) {
                        var btn = v.root.querySelector(closeSelectors[i]);
                        if (btn && isVisible(btn)) {
                            try {
                                btn.click();
                                clicked = true;
                                break;
                            } catch (_) {}
                        }
                    }
                    if (!clicked) dispatchEscape();
                    await sleep(160);
                    if (!getViewerRoot()) return true;
                }
                return !getViewerRoot();
            }

            function isBlurredOrThumbClass(img) {
                if (!img) return true;
                var cls = (img.className || '').toString().toLowerCase();
                if (cls.indexOf('thumbnail') !== -1 || cls.indexOf('blurred') !== -1 || cls.indexOf('thumb') !== -1) return true;
                try {
                    var cs = getComputedStyle(img);
                    if (cs.filter && cs.filter.indexOf('blur') !== -1) return true;
                } catch (_) {}
                return false;
            }

            function findBestViewerImage(v) {
                if (!v || !v.root) return null;
                var preferredSelectors = v.kind === 'k'
                    ? [
                        '.media-viewer-aspecter img.media-photo',
                        '.media-viewer-mover.active img.media-photo',
                        '.media-viewer-movers img.media-photo',
                        '.media-viewer-aspecter img',
                        'img.media-photo'
                    ]
                    : [
                        '.MediaViewerSlide--active img.full-media',
                        '.MediaViewerSlide--active img.MediaViewerContent',
                        '.MediaViewerSlide--active img',
                        '.MediaViewerContent img',
                        'img.full-media'
                    ];

                var seen = [];
                var candidates = [];
                for (var s = 0; s < preferredSelectors.length; s++) {
                    var nodes = v.root.querySelectorAll(preferredSelectors[s]);
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (seen.indexOf(el) !== -1) continue;
                        seen.push(el);
                        if (!isVisible(el)) continue;
                        var src = el.currentSrc || el.src || '';
                        if (!src || src.indexOf('data:image/svg') === 0) continue;
                        var nw = el.naturalWidth || 0;
                        var nh = el.naturalHeight || 0;
                        var cls = (el.className || '').toString().toLowerCase();
                        if (cls.indexOf('avatar') !== -1 || cls.indexOf('emoji') !== -1) continue;
                        if (nw > 0 && nh > 0 && el.complete) {
                            var rect = el.getBoundingClientRect();
                            if (rect.width < 80 && rect.height < 80) continue;
                            var thumbFlag = isBlurredOrThumbClass(el);
                            var area = nw * nh;
                            var score = area + (thumbFlag ? -1000000000 : 1000000000);
                            candidates.push({ el: el, src: src, w: nw, h: nh, area: area, thumb: thumbFlag, score: score });
                        }
                    }
                }
                if (!candidates.length) return null;
                candidates.sort(function(a, b) { return b.score - a.score; });
                return candidates[0];
            }

            function viewerHasActiveVideo(v) {
                if (!v || !v.root) return false;
                var videos = v.root.querySelectorAll('video');
                for (var i = 0; i < videos.length; i++) {
                    if (isVisible(videos[i])) return true;
                }
                return false;
            }

            function isElementVideoTile(el) {
                if (!el) return false;
                var box = el.closest('.grid-item, .media-container, .attachment, .album-item, .Media, .media-inner, .message') || el.parentElement;
                if (!box) return false;
                if (box.querySelector('.video-time, .video-play, .icon-play, .tgico-play, .media-video, .message-media-duration, .video-duration')) return true;
                var vid = box.querySelector('video');
                if (vid && isVisible(vid)) return true;
                return false;
            }

            function normalizeStripUrl(u) {
                if (!u) return '';
                return String(u).split('#')[0];
            }

            function findTargetElement(target) {
                var wantUrl = normalizeStripUrl(target.url || '');
                var wantKey = String(target.key || '');
                // Extract trailing canonical token if key uses "__kuro" or raw url
                var wantBase = wantKey.split('||')[0];
                var imgs = document.querySelectorAll('img');
                var best = null;
                var bestScore = -1;

                for (var i = 0; i < imgs.length; i++) {
                    var img = imgs[i];
                    if (img.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
                    var src = normalizeStripUrl(img.currentSrc || img.src || '');
                    if (!src) continue;
                    var match = false;
                    var score = 0;
                    if (wantUrl && src === wantUrl) { match = true; score = 100; }
                    else if (wantBase && src === wantBase) { match = true; score = 95; }
                    else if (wantUrl && src.indexOf(wantUrl) === 0) { match = true; score = 80; }
                    if (match) {
                        var visBonus = isVisible(img) ? 20 : 0;
                        var area = (img.naturalWidth || 0) * (img.naturalHeight || 0);
                        var total = score + visBonus + Math.min(10, Math.floor(area / 50000));
                        if (total > bestScore) {
                            bestScore = total;
                            best = { el: img, src: src, w: img.naturalWidth || 0, h: img.naturalHeight || 0, isImg: true };
                        }
                    }
                }
                if (best) return best;

                // Try background-image containers (some Web K / A grids use div backgrounds)
                var bgNodes = document.querySelectorAll('[style*="background-image"], .grid-item-media, .media-photo, .Media');
                for (var j = 0; j < bgNodes.length; j++) {
                    var bn = bgNodes[j];
                    if (bn.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
                    var bu = normalizeStripUrl(extractBgUrl(bn));
                    if (!bu) continue;
                    if ((wantUrl && bu === wantUrl) || (wantBase && bu === wantBase)) {
                        var r = bn.getBoundingClientRect ? bn.getBoundingClientRect() : { width: 0, height: 0 };
                        return { el: bn, src: bu, w: Math.round(r.width), h: Math.round(r.height), isImg: false };
                    }
                }

                // Fallback: canvas tagged by Kuro selector
                var canvases = document.querySelectorAll('canvas[data-kuro-sel-canvas-key]');
                for (var c = 0; c < canvases.length; c++) {
                    var cv = canvases[c];
                    var ck = cv.getAttribute('data-kuro-sel-canvas-key') || '';
                    if (ck && (ck === wantKey || ck === wantBase)) {
                        return { el: cv, src: '', w: cv.width || 0, h: cv.height || 0, isCanvas: true };
                    }
                }
                return null;
            }

            function findClickableWrapper(el) {
                if (!el) return null;
                var wrapper = el.closest('.grid-item, .media-container, .attachment-container, .album-item, .Media, .media-inner, .bubble-beside-button, [role="button"], a');
                if (wrapper && !wrapper.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) {
                    return wrapper;
                }
                return el;
            }

            function triggerClick(el) {
                if (!el) return;
                try {
                    if (el.scrollIntoView) el.scrollIntoView({ block: 'center', inline: 'center' });
                } catch (_) {}
                try {
                    var r = el.getBoundingClientRect();
                    var cx = Math.max(2, r.left + r.width / 2);
                    var cy = Math.max(2, r.top + r.height / 2);
                    var evOpts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                    el.dispatchEvent(new MouseEvent('pointerdown', evOpts));
                    el.dispatchEvent(new MouseEvent('mousedown', evOpts));
                    el.dispatchEvent(new MouseEvent('pointerup', evOpts));
                    el.dispatchEvent(new MouseEvent('mouseup', evOpts));
                    el.dispatchEvent(new MouseEvent('click', evOpts));
                } catch (_) {
                    try { el.click(); } catch (__) {}
                }
            }

            async function transferBlobToBridge(key, blob, w, h) {
                if (!blob || blob.size <= 256) return '';
                var mime = blob.type || 'image/jpeg';
                var uploadId = BRIDGE.beginPhoto(BATCH_ID, key, mime);
                if (!uploadId) return '';
                try {
                    var ab = await blob.arrayBuffer();
                    var u8 = new Uint8Array(ab);
                    var CHUNK = 524288;
                    for (var off = 0; off < u8.length; off += CHUNK) {
                        var end = Math.min(off + CHUNK, u8.length);
                        var slice = u8.subarray(off, end);
                        var b64 = uint8ToBase64(slice);
                        if (!BRIDGE.appendPhotoChunk(BATCH_ID, uploadId, b64)) {
                            BRIDGE.abortPhoto(BATCH_ID, uploadId);
                            return '';
                        }
                    }
                    return BRIDGE.finishPhoto(BATCH_ID, uploadId, key, w || 0, h || 0) || '';
                } catch (e) {
                    try { BRIDGE.abortPhoto(BATCH_ID, uploadId); } catch (_) {}
                    return '';
                }
            }

            async function captureImageOriginal(key, imgEl, srcUrl, w, h) {
                // Prefer exact untouched bytes via fetch(src) so JPEGs/WebPs keep 100% original quality
                if (srcUrl && (srcUrl.indexOf('blob:') === 0 || srcUrl.indexOf('http') === 0)) {
                    try {
                        var resp = await fetch(srcUrl, { credentials: 'include' });
                        if (resp && resp.ok) {
                            var blob = await resp.blob();
                            if (blob && blob.size > 256) {
                                var uri = await transferBlobToBridge(key, blob, w, h);
                                if (uri) return uri;
                            }
                        }
                    } catch (_) {}
                }
                // Fallback: draw rendered high-res image into canvas as lossless PNG
                if (imgEl && imgEl.naturalWidth > 0 && imgEl.naturalHeight > 0) {
                    try {
                        var cv = document.createElement('canvas');
                        cv.width = imgEl.naturalWidth;
                        cv.height = imgEl.naturalHeight;
                        var ctx = cv.getContext('2d');
                        ctx.drawImage(imgEl, 0, 0);
                        var canvasBlob = await new Promise(function(resolve) {
                            cv.toBlob(function(b) { resolve(b); }, 'image/png');
                        });
                        if (canvasBlob && canvasBlob.size > 256) {
                            return await transferBlobToBridge(key, canvasBlob, imgEl.naturalWidth, imgEl.naturalHeight);
                        }
                    } catch (_) {}
                }
                return '';
            }

            (async function() {
                var targets = [];
                try { targets = JSON.parse(TARGETS_RAW || '[]'); } catch (_) {}
                var total = targets.length;
                var hadViewerInitially = !!getViewerRoot();
                var openedViewerByUs = false;

                try {
                    for (var i = 0; i < total; i++) {
                        var target = targets[i];
                        var key = String(target.key || '');
                        if (!key) {
                            BRIDGE.onProgress(BATCH_ID, i + 1, total);
                            continue;
                        }

                        var found = findTargetElement(target);
                        if (!found) {
                            BRIDGE.onProgress(BATCH_ID, i + 1, total);
                            continue;
                        }

                        var thumbSrc = found.src || '';
                        var thumbArea = (found.w || 0) * (found.h || 0);
                        var alreadyHighRes = found.isImg && !isBlurredOrThumbClass(found.el) && Math.max(found.w || 0, found.h || 0) >= 1280;

                        if (alreadyHighRes) {
                            await captureImageOriginal(key, found.el, thumbSrc, found.w, found.h);
                            BRIDGE.onProgress(BATCH_ID, i + 1, total);
                            continue;
                        }

                        // Skip trying to click pure video thumbnails into MediaViewer
                        var isVidTile = isElementVideoTile(found.el);
                        if (isVidTile) {
                            if (found.src) {
                                await captureImageOriginal(key, found.isImg ? found.el : null, found.src, found.w, found.h);
                            }
                            BRIDGE.onProgress(BATCH_ID, i + 1, total);
                            continue;
                        }

                        // Ensure previous MediaViewer image is closed so we never accidentally capture the previous photo
                        if (getViewerRoot()) {
                            await closeViewerIfOpen();
                            await sleep(80);
                        }

                        var clickEl = findClickableWrapper(found.el);
                        // Also allow clicking the inner image directly if wrapper didn't open viewer
                        triggerClick(clickEl);
                        await sleep(90);
                        if (!getViewerRoot() && clickEl !== found.el) {
                            triggerClick(found.el);
                        }

                        var deadline = Date.now() + 5500;
                        var viewerOpened = false;
                        var bestSeen = null;
                        var bestChangedAt = 0;
                        var videoSeenAt = 0;

                        while (Date.now() < deadline) {
                            var v = getViewerRoot();
                            if (v) {
                                viewerOpened = true;
                                openedViewerByUs = true;
                                var cand = findBestViewerImage(v);
                                if (cand) {
                                    var isNewSrc = !thumbSrc || cand.src !== thumbSrc;
                                    var isBigger = cand.area > thumbArea * 1.45;
                                    var isBigEnough = Math.max(cand.w, cand.h) >= 900 && !cand.thumb;
                                    if (!bestSeen || cand.score > bestSeen.score) {
                                        bestSeen = cand;
                                        bestChangedAt = Date.now();
                                    }
                                    // Stop immediately once a sharp full-res image clearly larger than thumbnail is loaded
                                    if (!cand.thumb && (isBigEnough || (isBigger && isNewSrc))) {
                                        // Give Telegram a tiny moment in case an even larger original swaps right in
                                        if (Math.max(cand.w, cand.h) >= 1200 || Date.now() - bestChangedAt >= 260) {
                                            break;
                                        }
                                    }
                                    if (isNewSrc && !cand.thumb && Date.now() - bestChangedAt >= 850) {
                                        break;
                                    }
                                } else if (viewerHasActiveVideo(v)) {
                                    if (!videoSeenAt) videoSeenAt = Date.now();
                                    if (Date.now() - videoSeenAt >= 550) {
                                        break;
                                    }
                                }
                            }
                            await sleep(75);
                        }

                        if (bestSeen && !bestSeen.thumb && (bestSeen.area >= thumbArea || Math.max(bestSeen.w, bestSeen.h) >= 640)) {
                            await captureImageOriginal(key, bestSeen.el, bestSeen.src, bestSeen.w, bestSeen.h);
                        } else if (found.src) {
                            // Fallback: still save the highest available bytes cleanly rather than losing the item
                            if (bestSeen && bestSeen.area > thumbArea) {
                                await captureImageOriginal(key, bestSeen.el, bestSeen.src, bestSeen.w, bestSeen.h);
                            } else {
                                await captureImageOriginal(key, found.isImg ? found.el : null, found.src, found.w, found.h);
                            }
                        }

                        if (viewerOpened && i < total - 1) {
                            await closeViewerIfOpen();
                        }
                        BRIDGE.onProgress(BATCH_ID, i + 1, total);
                    }
                } finally {
                    if (openedViewerByUs && !hadViewerInitially) {
                        await closeViewerIfOpen();
                    }
                    try { BRIDGE.onBatchDone(BATCH_ID); } catch (_) {}
                }
            })();
        })();
    """.trimIndent()
}
