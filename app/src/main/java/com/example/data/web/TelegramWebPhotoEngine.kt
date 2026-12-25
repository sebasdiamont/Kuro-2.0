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
        val url: String,
        val mid: String = "",
        val subIdx: Int = 0,
        val scrollTop: Int = -1,
        val distFromBottom: Int = -1,
        val shared: Boolean = false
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
        val onPhotoReady: ((key: String, photo: ResolvedTelegramPhoto) -> Unit)? = null,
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
                val resolved = ResolvedTelegramPhoto(
                    fileUri = uriStr,
                    width = outW,
                    height = outH,
                    byteSize = finalFile.length()
                )
                batch.results[photoKey] = resolved
                runCatching { batch.onPhotoReady?.invoke(photoKey, resolved) }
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
        onProgress: (done: Int, total: Int) -> Unit,
        onPhotoReady: ((key: String, photo: ResolvedTelegramPhoto) -> Unit)? = null
    ): Map<String, ResolvedTelegramPhoto> {
        if (targets.isEmpty()) return emptyMap()
        val batchId = UUID.randomUUID().toString().replace("-", "").take(16)
        val batch = ActiveBatch(
            cacheDir = photosCacheDir(context.applicationContext),
            onProgress = onProgress,
            onPhotoReady = onPhotoReady
        )
        activeBatches[batchId] = batch

        val payloadArr = JSONArray()
        targets.forEach { t ->
            payloadArr.put(
                JSONObject()
                    .put("key", t.key)
                    .put("url", t.url)
                    .put("mid", t.mid)
                    .put("subIdx", t.subIdx)
                    .put("scrollTop", t.scrollTop)
                    .put("distFromBottom", t.distFromBottom)
                    .put("shared", if (t.shared) 1 else 0)
            )
        }
        val targetsJsonArg = JSONObject.quote(payloadArr.toString())
        val batchIdArg = JSONObject.quote(batchId)
        val timeoutMs = (24_000L + targets.size.coerceAtMost(250) * 10_000L).coerceAtMost(600_000L)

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
            webView.post {
                runCatching {
                    webView.evaluateJavascript(
                        "window.__kuroTgPhotoAbort && (window.__kuroTgPhotoAbort[$batchIdArg] = true);",
                        null
                    )
                }
            }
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
                    if (cs.display === 'none' || cs.visibility === 'hidden') return false;
                    var quietOn = document.documentElement && document.documentElement.getAttribute('data-kuro-tg-quiet') === '1';
                    var inViewer = quietOn && el.closest && el.closest('.media-viewer-whole, #MediaViewer, .MediaViewer');
                    if (!inViewer && parseFloat(cs.opacity || '1') <= 0.02) return false;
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
                for (var attempt = 0; attempt < 4; attempt++) {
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
                    await sleep(40);
                    if (!getViewerRoot()) return true;
                }
                return !getViewerRoot();
            }

            function enableQuietViewer() {
                try {
                    document.documentElement.setAttribute('data-kuro-tg-quiet', '1');
                    if (!document.getElementById('__kuro_tg_quiet_style')) {
                        var st = document.createElement('style');
                        st.id = '__kuro_tg_quiet_style';
                        st.textContent =
                            'html[data-kuro-tg-quiet="1"] .media-viewer-whole, html[data-kuro-tg-quiet="1"] .media-viewer-whole *, ' +
                            'html[data-kuro-tg-quiet="1"] #MediaViewer, html[data-kuro-tg-quiet="1"] #MediaViewer *, ' +
                            'html[data-kuro-tg-quiet="1"] .MediaViewer, html[data-kuro-tg-quiet="1"] .MediaViewer * ' +
                            '{ transition: none !important; animation: none !important; } ' +
                            'html[data-kuro-tg-quiet="1"] .media-viewer-whole, html[data-kuro-tg-quiet="1"] #MediaViewer, html[data-kuro-tg-quiet="1"] .MediaViewer ' +
                            '{ opacity: 0.01 !important; pointer-events: none !important; }';
                        (document.head || document.documentElement).appendChild(st);
                    }
                } catch (_) {}
            }

            function disableQuietViewer() {
                try {
                    document.documentElement.removeAttribute('data-kuro-tg-quiet');
                    var st = document.getElementById('__kuro_tg_quiet_style');
                    if (st && st.parentNode) st.parentNode.removeChild(st);
                } catch (_) {}
            }

            function isBlurredOrThumbClass(img) {
                if (!img) return true;
                var cls = (img.className || '').toString().toLowerCase();
                if (cls.indexOf('thumbnail') !== -1 || cls.indexOf('blurred') !== -1 || cls.indexOf('thumb') !== -1 || cls.indexOf('blur') !== -1) return true;
                try {
                    var cs = getComputedStyle(img);
                    if (cs.filter && cs.filter.indexOf('blur') !== -1) return true;
                    if (img.parentElement) {
                        var pCls = (img.parentElement.className || '').toString().toLowerCase();
                        if (pCls.indexOf('blurred') !== -1) return true;
                    }
                } catch (_) {}
                var nw = img.naturalWidth || 0;
                var nh = img.naturalHeight || 0;
                if (nw > 0 && nh > 0 && Math.max(nw, nh) <= 96) return true;
                return false;
            }

            function isIgnoredTgPhotoNode(el) {
                if (!el) return true;
                try {
                    if (el.closest && el.closest(
                        '.Avatar, .avatar-photo, .peer-avatar, .avatar-like, .Sticker, .sticker, .AnimatedSticker, ' +
                        '.media-sticker, .sticker-container, .stickers-padding, .custom-emoji, .Emoji, .Reaction, .reaction, ' +
                        '.emoji-dropdown, .emoticons-menu, .reply, .Reply, .embedded-message, .chat-background, .wallpaper'
                    )) return true;
                    var cls = (el.className || '').toString().toLowerCase();
                    if (cls.indexOf('avatar') !== -1 || cls.indexOf('emoji') !== -1 || cls.indexOf('sticker') !== -1 ||
                        cls.indexOf('reaction') !== -1 || cls.indexOf('rlottie') !== -1) return true;
                } catch (_) {}
                return false;
            }

            function isViewerLoading(v) {
                if (!v || !v.root) return false;
                var loaders = v.root.querySelectorAll('.preloader-container, .progress-ring, .Spinner, [class*="preloader"], [class*="progress-circle"]');
                for (var i = 0; i < loaders.length; i++) {
                    var ld = loaders[i];
                    if (ld.classList && ld.classList.contains('hide')) continue;
                    if (isVisible(ld)) return true;
                }
                return false;
            }

            function findBestViewerImage(v) {
                if (!v || !v.root) return null;
                // Strictly inspect ONLY the ACTIVE slide first so carousel prev/next photos are NEVER picked!
                var activeSlide = null;
                if (v.kind === 'k') {
                    activeSlide = v.root.querySelector('.media-viewer-mover.active') ||
                        v.root.querySelector('.media-viewer-aspecter') ||
                        null;
                } else {
                    activeSlide = v.root.querySelector('.MediaViewerSlide--active') ||
                        v.root.querySelector('.MediaViewerContent') ||
                        null;
                }
                var scopeRoot = activeSlide || v.root;
                var preferredSelectors = v.kind === 'k'
                    ? [
                        '.media-viewer-aspecter img.media-photo',
                        'img.media-photo',
                        '.media-viewer-aspecter img',
                        'img'
                    ]
                    : [
                        'img.full-media',
                        'img.MediaViewerContent',
                        '.MediaViewerContent img',
                        'img'
                    ];

                var seen = [];
                var candidates = [];
                for (var s = 0; s < preferredSelectors.length; s++) {
                    var nodes = scopeRoot.querySelectorAll(preferredSelectors[s]);
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        if (seen.indexOf(el) !== -1) continue;
                        seen.push(el);
                        // Double-check element is not inside an inactive carousel slide
                        var slideHost = el.closest ? el.closest('.MediaViewerSlide, .media-viewer-mover') : null;
                        if (slideHost) {
                            var shCls = (slideHost.className || '').toString();
                            if ((shCls.indexOf('MediaViewerSlide') !== -1 && shCls.indexOf('active') === -1) ||
                                (shCls.indexOf('media-viewer-mover') !== -1 && slideHost.classList && !slideHost.classList.contains('active') &&
                                    v.root.querySelector('.media-viewer-mover.active'))) {
                                continue;
                            }
                        }
                        if (!isVisible(el)) continue;
                        var src = el.currentSrc || el.src || '';
                        if (!src || src.indexOf('data:image/svg') === 0) continue;
                        var nw = el.naturalWidth || 0;
                        var nh = el.naturalHeight || 0;
                        if (isIgnoredTgPhotoNode(el)) continue;
                        if (nw > 0 && nh > 0 && el.complete) {
                            var rect = el.getBoundingClientRect();
                            if (rect.width < 80 && rect.height < 80) continue;
                            var thumbFlag = isBlurredOrThumbClass(el);
                            var area = nw * nh;
                            var score = area + (thumbFlag ? -1000000000 : 1000000000);
                            candidates.push({ el: el, src: src, w: nw, h: nh, area: area, thumb: thumbFlag, isCanvas: false, score: score });
                        }
                    }
                }

                // Also consider high-res <canvas> inside ACTIVE viewer slide if Telegram renders onto canvas
                var viewerCanvases = scopeRoot.querySelectorAll('canvas');
                for (var ci = 0; ci < viewerCanvases.length; ci++) {
                    var cv = viewerCanvases[ci];
                    if (!isVisible(cv)) continue;
                    var cw = cv.width || 0;
                    var ch = cv.height || 0;
                    if (cw < 240 || ch < 240) continue;
                    if (isIgnoredTgPhotoNode(cv)) continue;
                    var cThumb = isBlurredOrThumbClass(cv);
                    var cArea = cw * ch;
                    var cScore = cArea + (cThumb ? -1000000000 : 500000000);
                    candidates.push({ el: cv, src: '', w: cw, h: ch, area: cArea, thumb: cThumb, isCanvas: true, score: cScore });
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
                // Check narrowest album/grid slot FIRST so a sibling video in an album never poisons a photo!
                var box = el.closest('.album-item, .grouped-item, .grid-item') ||
                    el.closest('.media-container, .attachment, .Media, .media-inner, .message') ||
                    el.parentElement;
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

            function isIgnoredContainerNode(el) {
                if (!el || !el.closest) return false;
                return !!el.closest('.media-viewer-whole, #MediaViewer, .MediaViewer, .pinned-message, .PinnedMessage, .reply, .Reply, .embedded-message, .chatlist, .dialog-list');
            }

            function findMessageNodeByMid(mid) {
                if (!mid) return null;
                var matches = document.querySelectorAll(
                    '[data-mid="' + CSS.escape(mid) + '"], ' +
                    '[data-message-id="' + CSS.escape(mid) + '"]'
                );
                for (var i = 0; i < matches.length; i++) {
                    if (!isIgnoredContainerNode(matches[i])) {
                        return matches[i];
                    }
                }
                return document.getElementById('message' + mid) ||
                    document.getElementById('message-' + mid) ||
                    document.getElementById('shared-media-' + mid);
            }

            function findTargetElement(target) {
                var wantMid = String(target.mid || '');
                var wantSubIdx = Number(target.subIdx || 0) || 0;

                // 1. Direct lookup by Telegram message ID (+ optional album sub-slot)
                if (wantMid) {
                    var msgNode = findMessageNodeByMid(wantMid);
                    if (msgNode) {
                        var slots = msgNode.querySelectorAll('.album-item, .grouped-item');
                        var scope = (slots && slots.length > 0)
                            ? (slots[Math.min(wantSubIdx, slots.length - 1)] || msgNode)
                            : msgNode;

                        var msgImgs = scope.querySelectorAll('img');
                        var bestMsgImg = null;
                        var bestMsgScore = -1;
                        for (var mi = 0; mi < msgImgs.length; mi++) {
                            var mImg = msgImgs[mi];
                            if (isIgnoredTgPhotoNode(mImg)) continue;
                            if (!isVisible(mImg)) continue;
                            var mSrc = normalizeStripUrl(mImg.currentSrc || mImg.src || '');
                            if (!mSrc || mSrc.indexOf('data:image/svg') === 0) continue;
                            var mCls = (mImg.className || '').toString().toLowerCase();
                            var mThumb = isBlurredOrThumbClass(mImg);
                            var mW = mImg.naturalWidth || 0;
                            var mH = mImg.naturalHeight || 0;
                            var mArea = mW * mH;
                            var mScore = (mThumb ? -1000000 : 1000000) +
                                ((mCls.indexOf('media-photo') !== -1 || mCls.indexOf('full-media') !== -1) ? 500000 : 0) +
                                Math.min(400000, mArea);
                            if (mScore > bestMsgScore) {
                                bestMsgScore = mScore;
                                bestMsgImg = { el: mImg, src: mSrc, w: mW, h: mH, isImg: true, isCanvas: false };
                            }
                        }
                        if (bestMsgImg) return bestMsgImg;

                        var msgBgNodes = scope.querySelectorAll('.grid-item-media, .media-photo, [style*="background-image"]');
                        for (var mbi = 0; mbi < msgBgNodes.length; mbi++) {
                            var mbn = msgBgNodes[mbi];
                            if (isIgnoredTgPhotoNode(mbn)) continue;
                            if (!isVisible(mbn)) continue;
                            var mbu = normalizeStripUrl(extractBgUrl(mbn));
                            if (mbu) {
                                var mbr = mbn.getBoundingClientRect ? mbn.getBoundingClientRect() : { width: 0, height: 0 };
                                return { el: mbn, src: mbu, w: Math.round(mbr.width), h: Math.round(mbr.height), isImg: false, isCanvas: false };
                            }
                        }

                        var msgCv = scope.querySelector('canvas');
                        if (msgCv && !isIgnoredTgPhotoNode(msgCv) && (msgCv.width || 0) >= 60 && (msgCv.height || 0) >= 60) {
                            return { el: msgCv, src: '', w: msgCv.width || 0, h: msgCv.height || 0, isImg: false, isCanvas: true };
                        }

                        if (isVisible(scope)) {
                            var sr = scope.getBoundingClientRect ? scope.getBoundingClientRect() : { width: 0, height: 0 };
                            return { el: scope, src: '', w: Math.round(sr.width), h: Math.round(sr.height), isImg: false, isCanvas: false };
                        }
                    }
                }

                // 2. Fallback URL / background-image / canvas-key lookup
                var wantUrl = normalizeStripUrl(target.url || '');
                var wantKey = String(target.key || '');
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
                            best = { el: img, src: src, w: img.naturalWidth || 0, h: img.naturalHeight || 0, isImg: true, isCanvas: false };
                        }
                    }
                }
                if (best) return best;

                var bgNodes = document.querySelectorAll('[style*="background-image"], .grid-item-media, .media-photo, .Media');
                for (var j = 0; j < bgNodes.length; j++) {
                    var bn = bgNodes[j];
                    if (bn.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
                    var bu = normalizeStripUrl(extractBgUrl(bn));
                    if (!bu) continue;
                    if ((wantUrl && bu === wantUrl) || (wantBase && bu === wantBase)) {
                        var r = bn.getBoundingClientRect ? bn.getBoundingClientRect() : { width: 0, height: 0 };
                        return { el: bn, src: bu, w: Math.round(r.width), h: Math.round(r.height), isImg: false, isCanvas: false };
                    }
                }

                var canvases = document.querySelectorAll('canvas[data-kuro-sel-canvas-key]');
                for (var c = 0; c < canvases.length; c++) {
                    var cv = canvases[c];
                    var ck = cv.getAttribute('data-kuro-sel-canvas-key') || '';
                    if (ck && (ck === wantKey || ck === wantBase)) {
                        return { el: cv, src: '', w: cv.width || 0, h: cv.height || 0, isImg: false, isCanvas: true };
                    }
                }
                return null;
            }

            function findTelegramScrollContainer(preferShared) {
                var selectors = preferShared
                    ? [
                        '.search-super-content-media .scrollable-y',
                        '.search-super .scrollable-y',
                        '.SharedMedia .scrollable-y',
                        '.SharedMedia',
                        '.shared-media-tab .scrollable-y',
                        '.Tab__content .scrollable-y',
                        '.bubbles .scrollable.scrollable-y',
                        '.MessageList'
                    ]
                    : [
                        '.bubbles .scrollable.scrollable-y',
                        '.chat .scrollable.scrollable-y',
                        '.MessageList',
                        '[class*="MessageList"]',
                        '.search-super-content-media .scrollable-y',
                        '.search-super .scrollable-y',
                        '.SharedMedia'
                    ];
                for (var i = 0; i < selectors.length; i++) {
                    var cand = document.querySelector(selectors[i]);
                    if (cand && cand.scrollHeight > cand.clientHeight + 20) {
                        var r = cand.getBoundingClientRect ? cand.getBoundingClientRect() : null;
                        if (r && r.width > 120 && r.height > 120) return cand;
                    }
                }
                var all = document.querySelectorAll('div');
                var best = null;
                var bestScore = 0;
                for (var j = 0; j < all.length; j++) {
                    var el = all[j];
                    if (el.scrollHeight <= el.clientHeight + 40) continue;
                    try {
                        var cs = getComputedStyle(el);
                        var oy = cs && cs.overflowY;
                        if (oy !== 'auto' && oy !== 'scroll' && oy !== 'overlay') continue;
                    } catch (_) { continue; }
                    var count = el.querySelectorAll ? el.querySelectorAll('[data-mid], [data-message-id]').length : 0;
                    if (count > bestScore) {
                        bestScore = count;
                        best = el;
                    }
                }
                return best;
            }

            function measureMountedMidBounds(sc) {
                var root = sc || document;
                var els = root.querySelectorAll('[data-mid], [data-message-id]');
                var list = [];
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (isIgnoredContainerNode(el)) continue;
                    if (sc && sc.contains && !sc.contains(el)) continue;
                    var rawMid = el.getAttribute('data-mid') || el.getAttribute('data-message-id') || '';
                    var num = parseFloat(rawMid);
                    if (!isFinite(num)) continue;
                    var top = el.getBoundingClientRect ? el.getBoundingClientRect().top : 0;
                    list.push({ num: num, top: top });
                }
                if (!list.length) return null;
                list.sort(function(a, b) { return a.top - b.top; });
                var minNum = list[0].num, maxNum = list[0].num;
                for (var j = 1; j < list.length; j++) {
                    if (list[j].num < minNum) minNum = list[j].num;
                    if (list[j].num > maxNum) maxNum = list[j].num;
                }
                var ascending = list.length >= 2 ? (list[list.length - 1].num >= list[0].num) : true;
                return { min: minNum, max: maxNum, ascending: ascending, center: (minNum + maxNum) / 2 };
            }

            async function scrollUntilTargetMounted(target, isRetry) {
                var hit = findTargetElement(target);
                if (hit) return hit;
                var wantMid = String(target.mid || '');
                if (!wantMid) return null;

                var sc = findTelegramScrollContainer(!!target.shared);
                if (!sc) return findTargetElement(target);

                var targetNum = parseFloat(wantMid);
                var bounds0 = measureMountedMidBounds(sc);
                var st = Number(target.scrollTop);
                var db = Number(target.distFromBottom);

                // Only do a one-time rough jump if the target is genuinely far from the current viewport
                var shouldRoughJump = isRetry || !bounds0 || !isFinite(targetNum) ||
                    (targetNum < bounds0.min - 8 || targetNum > bounds0.max + 8);
                if (shouldRoughJump) {
                    if (isFinite(db) && db >= 0 && !target.shared) {
                        var approxTop = Math.max(0, (sc.scrollHeight - sc.clientHeight) - db);
                        if (Math.abs((sc.scrollTop || 0) - approxTop) > sc.clientHeight * 2.5) {
                            sc.scrollTop = approxTop;
                            await sleep(140);
                            hit = findTargetElement(target);
                            if (hit) return hit;
                        }
                    } else if (isFinite(st) && st >= 0) {
                        if (Math.abs((sc.scrollTop || 0) - st) > sc.clientHeight * 2.5) {
                            sc.scrollTop = Math.min(Math.max(0, sc.scrollHeight - sc.clientHeight), st);
                            await sleep(140);
                            hit = findTargetElement(target);
                            if (hit) return hit;
                        }
                    }
                }

                var lastTop = -1;
                var prevDir = 0;
                var flips = 0;
                var stepScale = 1.0;
                var stuckCount = 0;
                var maxSteps = isRetry ? 34 : 28;
                for (var step = 0; step < maxSteps; step++) {
                    hit = findTargetElement(target);
                    if (hit) return hit;

                    var bounds = measureMountedMidBounds(sc);
                    var baseDelta = Math.max(220, Math.round((sc.clientHeight || 600) * 0.72 * stepScale));
                    var dir = 0;
                    if (bounds && isFinite(targetNum)) {
                        if (targetNum < bounds.min) {
                            dir = bounds.ascending ? -1 : 1;
                        } else if (targetNum > bounds.max) {
                            dir = bounds.ascending ? 1 : -1;
                        }
                    }
                    if (dir === 0) {
                        dir = prevDir || (target.shared ? 1 : -1);
                    }
                    // Oscillation damping: if Telegram's virtualizer overshot the target, halve step size
                    if (prevDir !== 0 && dir !== prevDir) {
                        flips++;
                        stepScale = Math.max(0.28, stepScale * 0.5);
                        if (flips >= 3) {
                            await sleep(180);
                            hit = findTargetElement(target);
                            if (hit) return hit;
                            if (flips >= 4) break;
                        }
                    }
                    prevDir = dir;

                    var maxScroll = Math.max(0, sc.scrollHeight - sc.clientHeight);
                    var curTop = sc.scrollTop || 0;
                    var nextTop = Math.max(0, Math.min(maxScroll, curTop + dir * baseDelta));
                    if (Math.abs(nextTop - curTop) < 4 || nextTop === lastTop) {
                        stuckCount++;
                        await sleep(stuckCount === 1 ? 260 : 380);
                        hit = findTargetElement(target);
                        if (hit) return hit;
                        if (stuckCount >= 2 && (sc.scrollHeight - sc.clientHeight) <= maxScroll && Math.abs((sc.scrollTop || 0) - curTop) < 4) {
                            break;
                        }
                    } else {
                        stuckCount = 0;
                    }
                    lastTop = curTop;
                    sc.scrollTop = nextTop;
                    await sleep(95);
                }
                return findTargetElement(target);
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
                    var rc = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                    var vh = window.innerHeight || document.documentElement.clientHeight || 800;
                    if (!rc || rc.top < 12 || rc.bottom > vh - 12) {
                        if (el.scrollIntoView) el.scrollIntoView({ block: 'nearest', inline: 'nearest' });
                    }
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

            function blobToBase64Fast(blob) {
                if (typeof FileReader !== 'function') {
                    return blob.arrayBuffer().then(function(ab) { return uint8ToBase64(new Uint8Array(ab)); });
                }
                return new Promise(function(resolve) {
                    try {
                        var fr = new FileReader();
                        fr.onloadend = function() {
                            var res = fr.result || '';
                            var comma = res.indexOf(',');
                            if (comma >= 0) {
                                resolve(res.slice(comma + 1));
                            } else {
                                blob.arrayBuffer().then(function(ab) { resolve(uint8ToBase64(new Uint8Array(ab))); }).catch(function() { resolve(''); });
                            }
                        };
                        fr.onerror = function() {
                            blob.arrayBuffer().then(function(ab) { resolve(uint8ToBase64(new Uint8Array(ab))); }).catch(function() { resolve(''); });
                        };
                        fr.readAsDataURL(blob);
                    } catch (_) {
                        blob.arrayBuffer().then(function(ab) { resolve(uint8ToBase64(new Uint8Array(ab))); }).catch(function() { resolve(''); });
                    }
                });
            }

            async function transferBlobToBridge(key, blob, w, h) {
                if (!blob || blob.size <= 256) return '';
                var mime = blob.type || 'image/jpeg';
                var uploadId = BRIDGE.beginPhoto(BATCH_ID, key, mime);
                if (!uploadId) return '';
                try {
                    var b64Full = await blobToBase64Fast(blob);
                    if (!b64Full) {
                        BRIDGE.abortPhoto(BATCH_ID, uploadId);
                        return '';
                    }
                    var B64_CHUNK = 1398100; // ~1 MB raw binary equivalent (divisible by 4)
                    for (var off = 0; off < b64Full.length; off += B64_CHUNK) {
                        var slice = b64Full.slice(off, off + B64_CHUNK);
                        if (!BRIDGE.appendPhotoChunk(BATCH_ID, uploadId, slice)) {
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

            function lookupCachedBlob(srcUrl) {
                if (!srcUrl) return null;
                try {
                    var tgH = window.__kuroTgHooks;
                    if (tgH) {
                        if (tgH.photoBlobMap && tgH.photoBlobMap[srcUrl] && tgH.photoBlobMap[srcUrl].blob) {
                            return tgH.photoBlobMap[srcUrl].blob;
                        }
                        if (tgH.blobMap && tgH.blobMap[srcUrl] && tgH.blobMap[srcUrl].blob) {
                            return tgH.blobMap[srcUrl].blob;
                        }
                    }
                    if (window.__kuroBlobMap && window.__kuroBlobMap[srcUrl]) {
                        return window.__kuroBlobMap[srcUrl];
                    }
                } catch (_) {}
                return null;
            }

            async function extractOriginalBlob(el, srcUrl, isCanvas) {
                // 1. Prefer exact untouched bytes from cached Blob or fetch(src) so originals keep 100% quality
                if (!isCanvas && srcUrl) {
                    var cachedBlob = lookupCachedBlob(srcUrl);
                    if (cachedBlob && cachedBlob.size > 256) return cachedBlob;
                    if (srcUrl.indexOf('blob:') === 0 || srcUrl.indexOf('http') === 0) {
                        try {
                            var resp = await fetch(srcUrl, { credentials: 'include' });
                            if (resp && resp.ok) {
                                var blob = await resp.blob();
                                if (blob && blob.size > 256) return blob;
                            }
                        } catch (_) {}
                    }
                }
                // 2. Fallback: render <canvas> as PNG or decoded <img> as high-quality JPEG (5x faster & 8x smaller than PNG)
                if (isCanvas && el && el.toBlob && (el.width || 0) > 0 && (el.height || 0) > 0) {
                    try {
                        var directBlob = await new Promise(function(resolve) {
                            el.toBlob(function(b) { resolve(b); }, 'image/png');
                        });
                        if (directBlob && directBlob.size > 256) return directBlob;
                    } catch (_) {}
                } else if (el && el.naturalWidth > 0 && el.naturalHeight > 0) {
                    try {
                        var cv = document.createElement('canvas');
                        cv.width = el.naturalWidth;
                        cv.height = el.naturalHeight;
                        var ctx = cv.getContext('2d');
                        ctx.drawImage(el, 0, 0);
                        var canvasBlob = await new Promise(function(resolve) {
                            cv.toBlob(function(b) { resolve(b); }, 'image/jpeg', 0.95);
                        });
                        if (canvasBlob && canvasBlob.size > 256) return canvasBlob;
                    } catch (_) {}
                }
                return null;
            }

            async function captureImageOriginal(key, el, srcUrl, w, h, isCanvas) {
                var blob = await extractOriginalBlob(el, srcUrl, isCanvas);
                if (!blob) return '';
                return await transferBlobToBridge(key, blob, w, h);
            }

            (async function() {
                var targets = [];
                try { targets = JSON.parse(TARGETS_RAW || '[]'); } catch (_) {}
                var total = targets.length;
                var hadViewerInitially = !!getViewerRoot();
                var openedViewerByUs = false;
                var lastCapturedViewerSrc = '';
                var lastCapturedMid = '';
                var savedScrolls = [];
                try {
                    var scChat = findTelegramScrollContainer(false);
                    var scShared = findTelegramScrollContainer(true);
                    if (scChat) savedScrolls.push({ el: scChat, top: scChat.scrollTop || 0 });
                    if (scShared && scShared !== scChat) savedScrolls.push({ el: scShared, top: scShared.scrollTop || 0 });
                } catch (_) {}

                var resolvedKeys = Object.create(null);
                var resolvedCount = 0;

                function markResolved(key) {
                    if (!key || resolvedKeys[key]) return;
                    resolvedKeys[key] = true;
                    resolvedCount++;
                    try { BRIDGE.onProgress(BATCH_ID, resolvedCount, total); } catch (_) {}
                }

                async function processOneTarget(target, isRetry) {
                    var key = String(target.key || '');
                    if (!key) return true;
                    if (resolvedKeys[key]) return true;

                    var found = await scrollUntilTargetMounted(target, isRetry);
                    if (!found) return false;

                    var thumbSrc = found.src || '';
                    var thumbW = found.w || 0;
                    var thumbH = found.h || 0;
                    var thumbArea = thumbW * thumbH;
                    var alreadyHighRes = found.isImg && !isBlurredOrThumbClass(found.el) && Math.max(thumbW, thumbH) >= 1200;

                    if (alreadyHighRes) {
                        var directUri = await captureImageOriginal(key, found.el, thumbSrc, thumbW, thumbH, false);
                        if (directUri) {
                            markResolved(key);
                            return true;
                        }
                        // If direct capture failed (e.g. revoked blob / tainted canvas), fall through to MediaViewer!
                    }

                    var isVidTile = isElementVideoTile(found.el);
                    if (isVidTile) {
                        if (found.src || found.isCanvas) {
                            var vidUri = await captureImageOriginal(key, (found.isImg || found.isCanvas) ? found.el : null, found.src, thumbW, thumbH, !!found.isCanvas);
                            if (vidUri) {
                                markResolved(key);
                                return true;
                            }
                        }
                        return false;
                    }

                    if (getViewerRoot()) {
                        await closeViewerIfOpen();
                    }

                    var clickEl = findClickableWrapper(found.el);
                    var clickStartedAt = Date.now();
                    triggerClick(clickEl);
                    await sleep(55);
                    if (!getViewerRoot() && clickEl !== found.el) {
                        triggerClick(found.el);
                    }

                    var deadline = Date.now() + (isRetry ? 8000 : 6500);
                    var viewerOpened = false;
                    var bestSeen = null;
                    var bestChangedAt = 0;
                    var videoSeenAt = 0;
                    var retryClickStage = 0;

                    while (Date.now() < deadline && !isAborted()) {
                        var v = getViewerRoot();
                        var elapsed = Date.now() - clickStartedAt;
                        if (!v && retryClickStage === 0 && elapsed >= 550) {
                            retryClickStage = 1;
                            var altNode = (found.el.querySelector && found.el.querySelector('img.media-photo, img, .grid-item-media, .media-photo')) || found.el;
                            triggerClick(altNode);
                        } else if (!v && retryClickStage === 1 && elapsed >= 1450) {
                            retryClickStage = 2;
                            var freshClick = findTargetElement(target);
                            if (freshClick) triggerClick(findClickableWrapper(freshClick.el));
                        }
                        if (!v && retryClickStage >= 2 && elapsed >= (isRetry ? 3400 : 2800)) {
                            break;
                        }
                        if (v) {
                            viewerOpened = true;
                            openedViewerByUs = true;
                            var loading = isViewerLoading(v);
                            var cand = findBestViewerImage(v);
                            if (cand) {
                                var sameAsPrevSrc = !cand.isCanvas && lastCapturedViewerSrc && cand.src === lastCapturedViewerSrc;
                                var blockSameSrc = sameAsPrevSrc && elapsed < 1400;
                                if (blockSameSrc) {
                                    await sleep(35);
                                    continue;
                                }
                                var isNewSrc = cand.isCanvas || !thumbSrc || cand.src !== thumbSrc;
                                var maxDim = Math.max(cand.w, cand.h);
                                if (!blockSameSrc && (!bestSeen || cand.score > bestSeen.score || (bestSeen.src !== cand.src && cand.area >= bestSeen.area))) {
                                    bestSeen = cand;
                                    bestChangedAt = Date.now();
                                }
                                var settledMs = Date.now() - bestChangedAt;
                                if (!blockSameSrc && !loading && !cand.thumb) {
                                    if (maxDim >= 1200 && settledMs >= 95) break;
                                    if (maxDim >= 720 && maxDim >= Math.max(thumbW, thumbH) && settledMs >= (isNewSrc ? 240 : 320)) break;
                                    if (maxDim >= 480 && maxDim >= Math.max(thumbW, thumbH) && settledMs >= (isRetry ? 420 : 300)) break;
                                }
                            } else if (viewerHasActiveVideo(v)) {
                                if (!videoSeenAt) videoSeenAt = Date.now();
                                if (Date.now() - videoSeenAt >= 360) break;
                            }
                        }
                        await sleep(35);
                    }

                    var grabbedBlob = null;
                    var grabbedW = thumbW;
                    var grabbedH = thumbH;
                    if (bestSeen && !bestSeen.thumb && (bestSeen.area >= thumbArea || Math.max(bestSeen.w, bestSeen.h) >= 480)) {
                        grabbedBlob = await extractOriginalBlob(bestSeen.el, bestSeen.src, !!bestSeen.isCanvas);
                        grabbedW = bestSeen.w;
                        grabbedH = bestSeen.h;
                        if (!bestSeen.isCanvas && bestSeen.src) {
                            lastCapturedViewerSrc = bestSeen.src;
                            lastCapturedMid = String(target.mid || '');
                        }
                    }

                    if (!grabbedBlob) {
                        // Re-query DOM for a fresh non-revoked image URL before giving up
                        var fresh = findTargetElement(target) || found;
                        if (fresh && (fresh.src || fresh.isCanvas)) {
                            if (bestSeen && bestSeen.area > (fresh.w * fresh.h)) {
                                grabbedBlob = await extractOriginalBlob(bestSeen.el, bestSeen.src, !!bestSeen.isCanvas);
                                grabbedW = bestSeen.w;
                                grabbedH = bestSeen.h;
                            }
                            if (!grabbedBlob) {
                                grabbedBlob = await extractOriginalBlob((fresh.isImg || fresh.isCanvas) ? fresh.el : null, fresh.src, !!fresh.isCanvas);
                                grabbedW = fresh.w || grabbedW;
                                grabbedH = fresh.h || grabbedH;
                            }
                        }
                    }

                    if (viewerOpened) {
                        await closeViewerIfOpen();
                    }

                    if (grabbedBlob) {
                        var savedUri = await transferBlobToBridge(key, grabbedBlob, grabbedW, grabbedH);
                        if (savedUri) {
                            markResolved(key);
                            return true;
                        }
                    }
                    return false;
                }

                function sortTargetsMonotonically(list) {
                    var copy = list.slice();
                    var scChat = findTelegramScrollContainer(false);
                    var bounds = measureMountedMidBounds(scChat);
                    var centerMid = bounds ? bounds.center : null;
                    var ascendingDom = bounds ? bounds.ascending : true;

                    // Pick monotonic sweep direction starting from whichever end is closest to the current viewport
                    var minMid = Infinity, maxMid = -Infinity, hasNum = false;
                    for (var i = 0; i < copy.length; i++) {
                        var m = parseFloat(copy[i].mid);
                        if (isFinite(m)) {
                            hasNum = true;
                            if (m < minMid) minMid = m;
                            if (m > maxMid) maxMid = m;
                        }
                    }
                    var sweepAsc = ascendingDom;
                    if (hasNum && centerMid !== null) {
                        sweepAsc = Math.abs(centerMid - minMid) <= Math.abs(maxMid - centerMid);
                    }

                    copy.sort(function(a, b) {
                        var sa = a.shared ? 1 : 0;
                        var sb = b.shared ? 1 : 0;
                        if (sa !== sb) return sa - sb;

                        var ma = parseFloat(a.mid);
                        var mb = parseFloat(b.mid);
                        if (isFinite(ma) && isFinite(mb) && ma !== mb) {
                            return sweepAsc ? (ma - mb) : (mb - ma);
                        }
                        var sta = Number(a.scrollTop);
                        var stb = Number(b.scrollTop);
                        if (isFinite(sta) && isFinite(stb) && sta >= 0 && stb >= 0 && sta !== stb) {
                            return sta - stb;
                        }
                        var dba = Number(a.distFromBottom);
                        var dbb = Number(b.distFromBottom);
                        if (isFinite(dba) && isFinite(dbb) && dba >= 0 && dbb >= 0 && dba !== dbb) {
                            return dbb - dba;
                        }
                        return (Number(a.subIdx || 0) || 0) - (Number(b.subIdx || 0) || 0);
                    });
                    return copy;
                }

                try {
                    if (window.__kuroSelectMode && window.__kuroSelectMode.setSuspended) {
                        try { window.__kuroSelectMode.setSuspended(true); } catch (_) {}
                    }
                    enableQuietViewer();

                    window.__kuroTgPhotoAbort = window.__kuroTgPhotoAbort || Object.create(null);
                    function isAborted() {
                        return !!(window.__kuroTgPhotoAbort && window.__kuroTgPhotoAbort[BATCH_ID]);
                    }

                    // Phase A: Instant grab of already-mounted high-res images (ZERO scroll, ZERO MediaViewer flash!)
                    var pending = [];
                    for (var pa = 0; pa < targets.length; pa++) {
                        if (isAborted()) break;
                        var tA = targets[pa];
                        var kA = String(tA.key || '');
                        if (!kA) continue;
                        var hitNow = findTargetElement(tA);
                        if (hitNow && hitNow.isImg && !isBlurredOrThumbClass(hitNow.el) && Math.max(hitNow.w || 0, hitNow.h || 0) >= 1000 && !isElementVideoTile(hitNow.el)) {
                            var quickUri = await captureImageOriginal(kA, hitNow.el, hitNow.src || '', hitNow.w || 0, hitNow.h || 0, false);
                            if (quickUri) {
                                markResolved(kA);
                                continue;
                            }
                        }
                        pending.push(tA);
                    }

                    // Phase B: Single monotonic sweep (no bouncing up and down!)
                    var ordered = sortTargetsMonotonically(pending);
                    var missed = [];
                    for (var pb = 0; pb < ordered.length; pb++) {
                        if (isAborted()) break;
                        var ok = await processOneTarget(ordered[pb], false);
                        if (!ok && !isAborted()) {
                            missed.push(ordered[pb]);
                        }
                    }

                    // Phase C: One focused retry pass for any missed targets (fresh DOM + longer settle)
                    if (missed.length > 0 && !isAborted()) {
                        await sleep(320);
                        await closeViewerIfOpen();
                        var retryList = sortTargetsMonotonically(missed);
                        for (var pc = 0; pc < retryList.length; pc++) {
                            if (isAborted()) break;
                            await processOneTarget(retryList[pc], true);
                        }
                    }
                    try { BRIDGE.onProgress(BATCH_ID, resolvedCount, total); } catch (_) {}
                } finally {
                    if (openedViewerByUs && !hadViewerInitially) {
                        await closeViewerIfOpen();
                    }
                    disableQuietViewer();
                    // Restore user's original scroll position cleanly
                    for (var si = 0; si < savedScrolls.length; si++) {
                        try { savedScrolls[si].el.scrollTop = savedScrolls[si].top; } catch (_) {}
                    }
                    try {
                        if (window.__kuroTgPhotoAbort) delete window.__kuroTgPhotoAbort[BATCH_ID];
                    } catch (_) {}
                    try { BRIDGE.onBatchDone(BATCH_ID); } catch (_) {}
                }
            })();
        })();
    """.trimIndent()
}
