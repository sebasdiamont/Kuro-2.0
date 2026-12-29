package com.example.data.web

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class InteractiveSelectedVideoItem(
    val key: String,
    val title: String,
    val kind: String, // "stream", "blob", "mse", "activate", "http"
    val downloadUrl: String, // kurotg://... or direct http(s)://...
    val mid: String = "",
    val durationText: String = "",
    val sizeBytes: Long = -1L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "video/mp4",
    val ext: String = "mp4",
    val isHls: Boolean = false,
    val posterUrl: String = "",
    val pageUrl: String = "",
    val cookies: String = "",
    val userAgent: String = "",
    val tabId: String = ""
)

data class InteractiveVideoSelectionState(
    val isActive: Boolean = false,
    val items: List<InteractiveSelectedVideoItem> = emptyList(),
    val detectedOnPageCount: Int = 0,
    val destination: ExternalDownloadDestination = ExternalDownloadDestination.APP_ONLY,
    val isDownloading: Boolean = false,
    val downloadCurrentIndex: Int = 0,
    val downloadTotalCount: Int = 0,
    val downloadCurrentTitle: String = "",
    val downloadStatusText: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val batchTotalCount: Int = 0,
    val batchSucceededCount: Int = 0,
    val batchFailedCount: Int = 0,
    val failedItemKeys: Set<String> = emptySet(),
    val lastBatchError: String? = null
) {
    val selectedCount: Int
        get() = items.size
}

/**
 * Selector visual interactivo de vídeos dentro del WebView activo de Kuro.
 * Dibuja recuadros y etiquetas (#1, #2, duración y peso) directamente sobre cada vídeo o
 * burbuja de chat (Telegram Web K/A grupos y canales privados, t.me/, y cualquier página web
 * con `<video>`), permitiendo elegir con precisión exactamente qué vídeo(s) guardar.
 */
object WebInteractiveVideoSelector {

    const val JS_BRIDGE_NAME = "__kuroVideoSelectBridge"

    fun createInitialState(
        defaultDestination: ExternalDownloadDestination = ExternalDownloadDestination.APP_ONLY
    ): InteractiveVideoSelectionState = InteractiveVideoSelectionState(
        isActive = true,
        destination = defaultDestination
    )

    fun buildSyncStateJson(state: InteractiveVideoSelectionState): String {
        val root = JSONObject()
        val keysArr = JSONArray()
        state.items.forEach { keysArr.put(it.key) }
        root.put("selectedKeys", keysArr)
        return root.toString()
    }

    fun parseSingleItem(
        rawJson: String,
        pageUrl: String,
        cookies: String,
        userAgent: String,
        tabId: String
    ): InteractiveSelectedVideoItem? = runCatching {
        parseItemObject(JSONObject(rawJson), pageUrl, cookies, userAgent, tabId)
    }.getOrNull()

    fun parseItemsArray(
        rawJson: String,
        pageUrl: String,
        cookies: String,
        userAgent: String,
        tabId: String
    ): List<InteractiveSelectedVideoItem> = runCatching {
        val arr = JSONArray(rawJson)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseItemObject(obj, pageUrl, cookies, userAgent, tabId)?.let(::add)
            }
        }
    }.getOrDefault(emptyList())

    private fun parseItemObject(
        obj: JSONObject,
        pageUrl: String,
        cookies: String,
        userAgent: String,
        tabId: String
    ): InteractiveSelectedVideoItem? {
        val key = obj.optString("key").trim()
        val kind = obj.optString("kind").trim().lowercase(Locale.ROOT)
        val rawUrl = obj.optString("url").trim()
        val mid = obj.optString("mid").trim()
        val clientKind = obj.optString("clientKind", "any").trim()
        val peerId = obj.optString("peerId", "").trim()
        val subIdx = obj.optInt("subIdx", 0).coerceAtLeast(0)
        val scrollTop = obj.optInt("scrollTop", -1)
        val distFromBottom = obj.optInt("distFromBottom", -1)
        val shared = obj.optInt("shared", 0)
        if (key.isBlank()) return null

        val title = obj.optString("title").trim().ifBlank { "Vídeo Web" }
        val duration = obj.optString("duration").trim()
        val sizeBytes = obj.optLong("sizeBytes", -1L)
        val width = obj.optInt("width", 0).coerceAtLeast(0)
        val height = obj.optInt("height", 0).coerceAtLeast(0)
        val mimeType = obj.optString("mimeType", "video/mp4").trim().ifBlank { "video/mp4" }
        val poster = obj.optString("poster").trim()
        val isHls = rawUrl.contains(".m3u8", ignoreCase = true) || mimeType.contains("mpegurl", ignoreCase = true)
        val ext = if (isHls) "mp4" else WebPageVideoScanner.inferExtAndMime(rawUrl.ifBlank { title }, mimeType).first

        val downloadUrl = when (kind) {
            "http" -> rawUrl
            "stream" -> TelegramWebVideoEngine.buildKuroTgUri(
                hostMode = "stream",
                params = mapOf(
                    "src" to rawUrl,
                    "mid" to mid,
                    "sub" to subIdx.toString(),
                    "peer" to peerId,
                    "st" to scrollTop.toString(),
                    "db" to distFromBottom.toString(),
                    "sh" to shared.toString(),
                    "size" to sizeBytes.toString(),
                    "mime" to mimeType,
                    "tab" to tabId
                )
            )
            "blob" -> TelegramWebVideoEngine.buildKuroTgUri(
                hostMode = "blob",
                params = mapOf(
                    "blobUrl" to rawUrl,
                    "mid" to mid,
                    "sub" to subIdx.toString(),
                    "peer" to peerId,
                    "st" to scrollTop.toString(),
                    "db" to distFromBottom.toString(),
                    "sh" to shared.toString(),
                    "size" to sizeBytes.toString(),
                    "mime" to mimeType,
                    "tab" to tabId
                )
            )
            "mse" -> TelegramWebVideoEngine.buildKuroTgUri(
                hostMode = "mse",
                params = mapOf(
                    "blobUrl" to rawUrl,
                    "mid" to mid,
                    "sub" to subIdx.toString(),
                    "peer" to peerId,
                    "st" to scrollTop.toString(),
                    "db" to distFromBottom.toString(),
                    "sh" to shared.toString(),
                    "size" to sizeBytes.toString(),
                    "mime" to mimeType,
                    "tab" to tabId
                )
            )
            "activate" -> TelegramWebVideoEngine.buildKuroTgUri(
                hostMode = "activate",
                params = mapOf(
                    "mid" to mid,
                    "kind" to clientKind,
                    "sub" to subIdx.toString(),
                    "peer" to peerId,
                    "st" to scrollTop.toString(),
                    "db" to distFromBottom.toString(),
                    "sh" to shared.toString(),
                    "size" to sizeBytes.toString(),
                    "mime" to mimeType,
                    "tab" to tabId
                )
            )
            else -> ""
        }
        if (downloadUrl.isBlank()) return null

        return InteractiveSelectedVideoItem(
            key = key,
            title = title,
            kind = kind,
            downloadUrl = downloadUrl,
            mid = mid,
            durationText = duration,
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            mimeType = mimeType,
            ext = ext,
            isHls = isHls,
            posterUrl = poster,
            pageUrl = pageUrl,
            cookies = cookies,
            userAgent = userAgent,
            tabId = tabId
        )
    }

    fun toDetectedVideoItems(items: List<InteractiveSelectedVideoItem>): List<DetectedWebVideoItem> {
        return items.mapIndexed { idx, item ->
            val resText = if (item.width > 0 && item.height > 0) "${item.width}x${item.height}" else ""
            val qLabel = when {
                item.height > 0 -> "${item.height}p"
                item.isHls -> "HLS"
                item.kind == "stream" || item.kind == "activate" -> "Telegram"
                item.kind == "mse" -> "MSE"
                item.kind == "blob" -> "Buffer"
                else -> "Original"
            }
            DetectedWebVideoItem(
                id = "vsel_${idx}_${item.key.hashCode()}",
                title = item.title,
                sourcePageUrl = item.pageUrl,
                thumbnailUrl = item.posterUrl,
                durationText = item.durationText,
                options = listOf(
                    VideoQualityOption(
                        id = "vsel_opt_$idx",
                        label = "$qLabel · ${item.ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = item.ext,
                        mimeType = item.mimeType,
                        downloadUrl = item.downloadUrl,
                        referer = item.pageUrl,
                        userAgent = item.userAgent,
                        cookies = item.cookies,
                        fileSizeBytes = item.sizeBytes,
                        isHls = item.isHls
                    )
                )
            )
        }
    }

    val VIDEO_SELECTOR_RUNTIME_JS: String = """
        (function() {
            if (window.__kuroVideoSelectMode) return;

            var BRIDGE = window['$JS_BRIDGE_NAME'];
            var ROOT_ID = '__kuro_vsel_root';
            var STYLE_ID = '__kuro_vsel_style';

            var active = false;
            var suspended = false;
            var selectedKeys = [];
            var selectedOrderMap = Object.create(null);
            var candidates = []; // [{ key, el, kind, url, mid, peerId, subIdx, scrollTop, distFromBottom, shared, title, duration, sizeBytes, width, height, mimeType, poster, clientKind }]
            var boxesByKey = Object.create(null);
            var lastReportedCount = -1;
            var listenersAttached = false;
            var rafId = null;
            var rescanTimer = null;
            var scrollScanTimer = null;
            var lastScrollScanAt = 0;
            var observer = null;
            var touchStartX = 0;
            var touchStartY = 0;
            var touchMoved = false;

            function cleanText(t) {
                return String(t || '').replace(/\s+/g, ' ').trim();
            }

            function absUrl(u) {
                try {
                    if (!u) return '';
                    return new URL(u, location.href).href;
                } catch (_) {
                    return String(u || '');
                }
            }

            function formatDur(sec) {
                var s = Math.floor(Number(sec) || 0);
                if (s <= 0) return '';
                var h = Math.floor(s / 3600);
                var m = Math.floor((s % 3600) / 60);
                var r = s % 60;
                if (h > 0) return h + ':' + (m < 10 ? '0' : '') + m + ':' + (r < 10 ? '0' : '') + r;
                return (m < 10 ? '0' : '') + m + ':' + (r < 10 ? '0' : '') + r;
            }

            function formatShortBytes(b) {
                if (!b || b <= 0) return '';
                if (b >= 1073741824) return (b / 1073741824).toFixed(1) + ' GB';
                if (b >= 1048576) return (b / 1048576).toFixed(1) + ' MB';
                if (b >= 1024) return Math.round(b / 1024) + ' KB';
                return b + ' B';
            }

            function parseSizeText(txt) {
                var m = String(txt || '').match(/(\d+(?:[.,]\d+)?)\s*(KB|MB|GB|KiB|MiB|GiB|B)\b/i);
                if (!m) return -1;
                var val = parseFloat(m[1].replace(',', '.'));
                if (!isFinite(val) || val <= 0) return -1;
                var unit = m[2].toUpperCase();
                if (unit === 'B') return Math.round(val);
                if (unit === 'KB' || unit === 'KIB') return Math.round(val * 1024);
                if (unit === 'MB' || unit === 'MIB') return Math.round(val * 1024 * 1024);
                if (unit === 'GB' || unit === 'GIB') return Math.round(val * 1024 * 1024 * 1024);
                return -1;
            }

            function parseStreamJsonMeta(url) {
                try {
                    var idx = url.indexOf('/stream/');
                    if (idx === -1) return null;
                    var raw = decodeURIComponent(url.slice(idx + 8).split('?')[0].split('#')[0]);
                    if (raw.charAt(0) !== '{') return null;
                    return JSON.parse(raw);
                } catch (_) {
                    return null;
                }
            }

            function parseProgressiveMeta(url) {
                try {
                    var u = new URL(url, location.href);
                    return {
                        fileSize: parseInt(u.searchParams.get('fileSize') || '0', 10) || -1,
                        mimeType: u.searchParams.get('mimeType') || '',
                        fileName: u.searchParams.get('fileName') || ''
                    };
                } catch (_) {
                    return null;
                }
            }

            function getPeerScope() {
                try {
                    var h = String(location.hash || '').split('?')[0];
                    if (h && h.length > 1) return h.replace(/^#/, '');
                } catch (_) {}
                return location.pathname || 'tg';
            }

            function findScrollInfo(el) {
                var cur = el;
                while (cur && cur !== document.body && cur !== document.documentElement) {
                    try {
                        var cs = window.getComputedStyle ? window.getComputedStyle(cur) : null;
                        var oy = (cs && cs.overflowY) || '';
                        if ((oy === 'auto' || oy === 'scroll' || oy === 'overlay') && cur.scrollHeight > cur.clientHeight + 40) {
                            var st = Math.round(cur.scrollTop || 0);
                            var db = Math.max(0, Math.round((cur.scrollHeight - cur.clientHeight) - st));
                            var shared = !!(cur.closest && cur.closest('.search-super, .SharedMedia, .search-super-content-media, .shared-media-tab'));
                            return { st: st, db: db, shared: shared ? 1 : 0 };
                        }
                    } catch (_) {}
                    cur = cur.parentElement;
                }
                return { st: -1, db: -1, shared: 0 };
            }

            function extractMeta(el) {
                var container = el && el.closest
                    ? el.closest('[data-mid], [data-message-id], .grid-item[data-mid], .Media[data-message-id], .bubble, .Message, .tgme_widget_message, .media-viewer-whole, #MediaViewer, .MediaViewer, article, figure')
                    : null;
                var mid = '';
                var peerId = getPeerScope();
                var subIdx = 0;
                var caption = '';
                var sender = '';
                var durBadge = '';
                var sizeBytes = -1;
                var fileName = '';
                var posterHttp = '';
                var scrollInfo = { st: -1, db: -1, shared: 0 };
                if (container) {
                    mid = container.getAttribute('data-mid') || container.getAttribute('data-message-id') || '';
                    if (!mid && container.getAttribute && container.getAttribute('data-post')) {
                        mid = 'post:' + container.getAttribute('data-post');
                    }
                    if (!mid && container.id) {
                        var idMatch = container.id.match(/^(?:message|shared-media)-?(-?\d+)$/i);
                        if (idMatch && idMatch[1]) mid = idMatch[1];
                    }
                    var dp = container.getAttribute('data-peer-id') || (container.closest && container.closest('[data-peer-id]') ? container.closest('[data-peer-id]').getAttribute('data-peer-id') : '');
                    if (dp) peerId = dp;
                    var albumSlot = el && el.closest ? el.closest('.album-item, .grouped-item, .media-container, .Media, .grid-item') : null;
                    if (albumSlot && container !== albumSlot) {
                        var siblings = container.querySelectorAll('.album-item, .grouped-item');
                        for (var si = 0; si < siblings.length; si++) {
                            if (siblings[si] === albumSlot) {
                                subIdx = si;
                                break;
                            }
                        }
                    }
                    scrollInfo = findScrollInfo(container);
                    var capEl = container.querySelector('.translatable-message, .text-content, .tgme_widget_message_text, .media-viewer-caption, .caption, figcaption, h1, h2, h3');
                    if (capEl) caption = cleanText(capEl.innerText || capEl.textContent);
                    var fnEl = container.querySelector('.document-name, .file-title, .audio-title');
                    if (fnEl) fileName = cleanText(fnEl.innerText || fnEl.textContent);
                    var peerEl = container.querySelector('.peer-title, .message-title, .tgme_widget_message_author_name, .media-viewer-name');
                    if (peerEl) sender = cleanText(peerEl.innerText || peerEl.textContent);
                    var timeEl = container.querySelector('.video-time, .video-duration, .tgme_widget_message_video_duration, .message-media-duration, .duration');
                    if (timeEl) durBadge = cleanText(timeEl.innerText || timeEl.textContent);
                    var sizeEl = container.querySelector('.document-size, .file-subtitle, .video-size');
                    if (sizeEl) sizeBytes = parseSizeText(sizeEl.innerText || sizeEl.textContent);
                    if (sizeBytes <= 0 && durBadge) sizeBytes = parseSizeText(durBadge);
                    var imgEl = container.querySelector('img.media-photo, img.full-media, img.thumbnail');
                    if (imgEl && !imgEl.closest('.Avatar, .avatar-photo, .peer-avatar, .Sticker, .sticker, .custom-emoji, .Emoji, .Reaction')) {
                        var imgSrc = imgEl.currentSrc || imgEl.src || '';
                        if (imgSrc.indexOf('http') === 0 || imgSrc.indexOf('blob:') === 0) {
                            posterHttp = imgSrc;
                        }
                    }
                }
                return {
                    mid: mid,
                    peerId: peerId,
                    subIdx: subIdx,
                    scrollTop: scrollInfo.st,
                    distFromBottom: scrollInfo.db,
                    shared: scrollInfo.shared,
                    caption: caption,
                    sender: sender,
                    durBadge: durBadge,
                    sizeBytes: sizeBytes,
                    fileName: fileName,
                    posterHttp: posterHttp
                };
            }

            function ensureStylesAndRoot() {
                if (!document.getElementById(STYLE_ID)) {
                    var st = document.createElement('style');
                    st.id = STYLE_ID;
                    st.textContent =
                        '#' + ROOT_ID + '{position:fixed;inset:0;pointer-events:none;z-index:2147483645;overflow:hidden;font-family:system-ui,-apple-system,sans-serif;}' +
                        '.kuro-vsel-box{position:fixed;box-sizing:border-box;border-radius:10px;border:2.5px dashed rgba(167,139,250,0.88);background:rgba(15,12,28,0.16);pointer-events:auto;cursor:pointer;transition:border-color 120ms ease,background-color 120ms ease;touch-action:manipulation;-webkit-tap-highlight-color:transparent;}' +
                        '.kuro-vsel-box.selected{border:3px solid #7C3AED;background:rgba(124,58,237,0.22);box-shadow:0 0 0 2px rgba(255,255,255,0.65) inset,0 4px 14px rgba(124,58,237,0.45);}' +
                        '.kuro-vsel-badge{position:absolute;top:6px;left:6px;max-width:calc(100% - 12px);display:flex;align-items:center;gap:4px;padding:4px 9px;border-radius:999px;font-size:11px;font-weight:700;line-height:1.2;color:#fff;background:rgba(20,16,36,0.86);border:1px solid rgba(196,181,253,0.65);box-shadow:0 2px 6px rgba(0,0,0,0.38);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;pointer-events:none;}' +
                        '.kuro-vsel-box.selected .kuro-vsel-badge{background:#7C3AED;border-color:#fff;}';
                    (document.head || document.documentElement).appendChild(st);
                }
                var root = document.getElementById(ROOT_ID);
                if (!root) {
                    root = document.createElement('div');
                    root.id = ROOT_ID;
                    document.documentElement.appendChild(root);
                }
                return root;
            }

            function rebuildOrderMap() {
                selectedOrderMap = Object.create(null);
                for (var i = 0; i < selectedKeys.length; i++) {
                    selectedOrderMap[selectedKeys[i]] = i + 1;
                }
            }

            function getRectInTopViewport(el) {
                if (!el || !el.getBoundingClientRect) return null;
                var r = el.getBoundingClientRect();
                var left = r.left;
                var top = r.top;
                var right = r.right;
                var bottom = r.bottom;
                var width = r.width;
                var height = r.height;
                try {
                    var win = el.ownerDocument && el.ownerDocument.defaultView;
                    var hops = 0;
                    while (win && win !== window && hops < 5) {
                        hops++;
                        var fe = win.frameElement;
                        if (!fe || !fe.getBoundingClientRect) break;
                        var fr = fe.getBoundingClientRect();
                        left += fr.left;
                        right += fr.left;
                        top += fr.top;
                        bottom += fr.top;
                        win = fe.ownerDocument && fe.ownerDocument.defaultView;
                    }
                } catch (_) {}
                return { left: left, top: top, right: right, bottom: bottom, width: width, height: height };
            }

            function isElementAlive(el) {
                if (!el) return false;
                try {
                    if (document.contains(el)) return true;
                    if (el.isConnected) {
                        var doc = el.ownerDocument;
                        if (doc === document) return true;
                        var win = doc && doc.defaultView;
                        if (win && win.frameElement) return !!win.frameElement.isConnected;
                    }
                } catch (_) {}
                return false;
            }

            function isDefiniteVideoUrl(u) {
                if (!u || u.indexOf('http') !== 0) return false;
                var low = String(u).toLowerCase();
                if (/\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(\?|$|#|&)/.test(low)) return true;
                if (/\/(videoplayback|get_file|get_video)(\?|$|#|\/|\.)/.test(low)) return true;
                return false;
            }

            function isVisibleBox(el) {
                if (!el || !el.getBoundingClientRect) return false;
                var r = getRectInTopViewport(el);
                if (!r || r.width < 46 || r.height < 40) return false;
                if (r.bottom < -60 || r.top > (window.innerHeight || 900) + 60) return false;
                if (r.right < -20 || r.left > (window.innerWidth || 420) + 20) return false;
                var view = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                var cs = view.getComputedStyle ? view.getComputedStyle(el) : null;
                if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') <= 0.05)) return false;
                return true;
            }

            function isTelegramIgnoredVideoEl(el, isTgSite) {
                if (!el || !isTgSite) return false;
                try {
                    if (el.closest && el.closest(
                        '.Avatar, .avatar-photo, .peer-avatar, .avatar-like, .Sticker, .sticker, .AnimatedSticker, ' +
                        '.media-sticker, .sticker-container, .stickers-padding, .custom-emoji, .Emoji, .Reaction, .reaction, ' +
                        '.emoji-dropdown, .emoticons-menu, .chatlist, .ChatList, .LeftColumn, .chat-info, .ChatInfo, ' +
                        '.reply, .Reply, .embedded-message'
                    )) return true;
                    var cls = (el.className || '').toString().toLowerCase();
                    if (cls.indexOf('avatar') !== -1 || cls.indexOf('sticker') !== -1 || cls.indexOf('emoji') !== -1 || cls.indexOf('reaction') !== -1) {
                        return true;
                    }
                } catch (_) {}
                return false;
            }

            function isNonVideoDocText(txt) {
                var low = String(txt || '').toLowerCase();
                if (!low) return false;
                if (/\.(mp4|mkv|webm|mov|m4v|avi|flv|3gp|ts)\b/.test(low)) return false;
                return /\.(webp|tgs|png|jpe?g|gif|bmp|svg|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|docx?|xlsx?|pptx?|txt|json)\b/.test(low);
            }

            function extractDocId(u, hooksRef) {
                try {
                    if (hooksRef && hooksRef.extractDocId) return hooksRef.extractDocId(u);
                    var sm = parseStreamJsonMeta(u);
                    if (sm && sm.location && sm.location.id) return 'doc:' + String(sm.location.id);
                    var pm = String(u || '').match(/\/progressive\/(?:document|video)?(-?\d+)/i);
                    if (pm && pm[1]) return 'prog:' + pm[1];
                } catch (_) {}
                return '';
            }

            var lastShadowWalkAt = 0;
            var cachedShadowRoots = [];

            function scanCandidates(includeOffscreen) {
                if (!active || suspended) return;
                var found = [];
                var seenKeys = Object.create(null);
                var seenSlots = Object.create(null);
                var seenDocs = Object.create(null);
                var hooks = window.__kuroTgHooks || {};
                if (hooks.syncPerfStreams) hooks.syncPerfStreams();
                var blobMap = hooks.blobMap || {};
                var msByUrl = hooks.msByUrl || {};
                var isTg = (location.hostname || '').indexOf('telegram') !== -1 || (location.hostname || '') === 't.me';
                var clientKind = (location.pathname.indexOf('/a') === 0) ? 'a' : ((location.pathname.indexOf('/k') === 0) ? 'k' : 'any');
                var viewerOpen = !!document.querySelector('.media-viewer-whole, #MediaViewer, .MediaViewer');

                function buildStableKey(meta, absUrlVal) {
                    if (isTg && meta && meta.mid) {
                        return 'tg:' + (meta.peerId || 'tg') + ':' + meta.mid + (meta.subIdx > 0 ? ('#' + meta.subIdx) : '');
                    }
                    return 'url:' + absUrlVal;
                }

                function addCandidate(c) {
                    if (!c || !c.key || seenKeys[c.key]) return;
                    var slotId = c.mid ? ((c.peerId || '') + ':' + c.mid + '#' + (c.subIdx || 0)) : '';
                    var dId = c.url ? extractDocId(c.url, hooks) : '';
                    if (dId && seenDocs[dId]) return;
                    if (slotId && seenSlots[slotId]) return;
                    seenKeys[c.key] = true;
                    if (dId) seenDocs[dId] = true;
                    if (slotId) seenSlots[slotId] = true;
                    found.push(c);
                }

                // 1. All mounted <video> elements (including open shadow DOM and same-origin iframes)
                var vids = [];
                var nowMs = Date.now();
                var refreshShadow = (nowMs - lastShadowWalkAt >= 800) || !cachedShadowRoots.length;
                if (refreshShadow) {
                    lastShadowWalkAt = nowMs;
                    cachedShadowRoots = [];
                }
                var walkVideos = function(root, depth) {
                    if (!root || depth > 3) return;
                    try {
                        var list = root.querySelectorAll('video');
                        for (var i = 0; i < list.length; i++) vids.push(list[i]);
                        var iframes = root.querySelectorAll('iframe');
                        for (var ii = 0; ii < iframes.length; ii++) {
                            try {
                                if (iframes[ii].contentDocument) walkVideos(iframes[ii].contentDocument, depth + 1);
                            } catch (_) {}
                        }
                        if (refreshShadow) {
                            var all = root.querySelectorAll('*');
                            var lim = Math.min(all.length, 2500);
                            for (var j = 0; j < lim; j++) {
                                var node = all[j];
                                if (node.shadowRoot) {
                                    cachedShadowRoots.push(node.shadowRoot);
                                    walkVideos(node.shadowRoot, depth + 1);
                                }
                            }
                        }
                    } catch (_) {}
                };
                walkVideos(document, 0);
                if (!refreshShadow && cachedShadowRoots.length) {
                    for (var sri = 0; sri < cachedShadowRoots.length; sri++) {
                        walkVideos(cachedShadowRoots[sri], 1);
                    }
                }

                for (var vi = 0; vi < vids.length; vi++) {
                    var v = vids[vi];
                    if (isTelegramIgnoredVideoEl(v, isTg)) continue;
                    if (!includeOffscreen && !isVisibleBox(v)) continue;
                    if (isTg) {
                        var vr = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
                        if (vr && vr.width <= 64 && vr.height <= 64) continue;
                        var slideHost = v.closest ? v.closest('.MediaViewerSlide, .media-viewer-mover') : null;
                        if (slideHost && viewerOpen) {
                            var sCls = (slideHost.className || '').toString();
                            if ((sCls.indexOf('MediaViewerSlide') !== -1 && sCls.indexOf('active') === -1) ||
                                (sCls.indexOf('media-viewer-mover') !== -1 && slideHost.style && slideHost.style.display === 'none')) {
                                continue;
                            }
                        }
                    }
                    var src = v.currentSrc || v.src || '';
                    if (!src) {
                        var sn = v.querySelector('source[src], source[data-src]');
                        if (sn) src = sn.getAttribute('src') || sn.getAttribute('data-src') || '';
                    }
                    if (!src && v.getAttribute) {
                        src = v.getAttribute('data-src') ||
                            v.getAttribute('data-video') ||
                            v.getAttribute('data-mp4') ||
                            v.getAttribute('data-hls') ||
                            v.getAttribute('data-stream') || '';
                    }
                    var abs = src ? absUrl(src) : '';
                    var meta = extractMeta(v);
                    var w = Number(v.videoWidth) || 0;
                    var h = Number(v.videoHeight) || 0;
                    var dur = (isFinite(v.duration) && v.duration > 0) ? formatDur(v.duration) : meta.durBadge;
                    var poster = (v.poster && v.poster.indexOf('http') === 0) ? v.poster : meta.posterHttp;
                    var size = meta.sizeBytes;
                    var mime = 'video/mp4';
                    var title = meta.fileName || meta.caption || '';
                    var kind = 'http';

                    if (abs.indexOf('/stream/') !== -1 || abs.indexOf('/progressive/') !== -1) {
                        kind = 'stream';
                        var sm = parseStreamJsonMeta(abs);
                        var pm = (abs.indexOf('/progressive/') !== -1) ? parseProgressiveMeta(abs) : null;
                        if (sm) {
                            var smMime = String(sm.mimeType || '').toLowerCase();
                            if (smMime.indexOf('audio/') === 0 || smMime.indexOf('image/') === 0) continue;
                            if (sm.fileName && isNonVideoDocText(sm.fileName)) continue;
                            if (sm.size > 0) size = Number(sm.size);
                            if (sm.mimeType) mime = String(sm.mimeType);
                            if (!title && sm.fileName) title = String(sm.fileName);
                            if (!w && sm.w) w = Number(sm.w) || 0;
                            if (!h && sm.h) h = Number(sm.h) || 0;
                            if (!dur && sm.duration) dur = formatDur(sm.duration);
                        } else if (pm) {
                            var pmMime = String(pm.mimeType || '').toLowerCase();
                            if (pmMime.indexOf('audio/') === 0 || pmMime.indexOf('image/') === 0) continue;
                            if (pm.fileName && isNonVideoDocText(pm.fileName)) continue;
                            if (pm.fileSize > 0) size = pm.fileSize;
                            if (pm.mimeType) mime = pm.mimeType;
                            if (!title && pm.fileName) title = pm.fileName;
                        }
                    } else if (abs.indexOf('blob:') === 0) {
                        if (blobMap[abs]) {
                            var bMime = String(blobMap[abs].mime || '').toLowerCase();
                            if (bMime.indexOf('audio/') === 0 || bMime.indexOf('image/') === 0) continue;
                            kind = 'blob';
                            size = blobMap[abs].size || size;
                            mime = blobMap[abs].mime || mime;
                        } else if (msByUrl[abs]) {
                            kind = 'mse';
                            size = msByUrl[abs].bytes || size;
                            mime = msByUrl[abs].vMime || mime;
                        } else if (meta.mid) {
                            kind = 'activate';
                        } else {
                            kind = 'blob';
                        }
                    } else if (!abs && meta.mid) {
                        kind = 'activate';
                    } else if (!abs) {
                        continue;
                    }

                    if (!title) {
                        title = meta.sender ? ('Telegram · ' + meta.sender) : cleanText(document.title || 'Vídeo web');
                    }
                    var vKey = buildStableKey(meta, abs);
                    addCandidate({
                        key: vKey,
                        el: v,
                        kind: kind,
                        url: abs,
                        mid: meta.mid,
                        peerId: meta.peerId,
                        subIdx: meta.subIdx,
                        scrollTop: meta.scrollTop,
                        distFromBottom: meta.distFromBottom,
                        shared: meta.shared,
                        title: title.slice(0, 100),
                        duration: dur,
                        sizeBytes: size,
                        width: w,
                        height: h,
                        mimeType: mime,
                        poster: poster,
                        clientKind: clientKind
                    });
                }

                // 2. Telegram / t.me unplayed video bubbles, Shared Media tiles, round videos & GIFs
                if (isTg || document.querySelector('.tgme_widget_message_video_player')) {
                    var bubbles = document.querySelectorAll(
                        '[data-mid] .media-video, [data-mid] .video-player, [data-mid] .media-round, [data-mid] .media-gif, ' +
                        '[data-mid] .attachment, [data-mid] .document-container, .grid-item[data-mid], ' +
                        '.Message[data-message-id] .VideoPlayer, .Message[data-message-id] .RoundVideo, .Message[data-message-id] .AnimatedMedia, ' +
                        '.Message[data-message-id] .media-inner, .Message[data-message-id] .Document, ' +
                        '.Media[data-message-id], .shared-media-item, .tgme_widget_message_video_player'
                    );
                    for (var bi = 0; bi < bubbles.length; bi++) {
                        var bNode = bubbles[bi];
                        if (bNode.closest && bNode.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
                        if (isTelegramIgnoredVideoEl(bNode, isTg)) continue;
                        if (!includeOffscreen && !isVisibleBox(bNode)) continue;
                        var isVidBubble = false;
                        if (bNode.classList.contains('media-video') || bNode.classList.contains('video-player') ||
                            bNode.classList.contains('media-round') || bNode.classList.contains('media-gif') ||
                            bNode.classList.contains('VideoPlayer') || bNode.classList.contains('RoundVideo') ||
                            bNode.classList.contains('AnimatedMedia') || bNode.classList.contains('tgme_widget_message_video_player')) {
                            isVidBubble = true;
                        } else if (bNode.querySelector && bNode.querySelector('.video-time, .video-duration, .video-play, .icon-play, .tgico-play, .tgme_widget_message_video_duration, .message-media-duration, .media-video, .VideoPlayer, video')) {
                            isVidBubble = true;
                        } else if (bNode.classList.contains('document-container') || bNode.classList.contains('Document')) {
                            var dt = cleanText(bNode.innerText || bNode.textContent).toLowerCase();
                            if (/\.(mp4|mkv|webm|mov|m4v|avi|flv|3gp|ts)\b/.test(dt) && !isNonVideoDocText(dt)) isVidBubble = true;
                        }
                        if (!isVidBubble) continue;

                        var bMeta = extractMeta(bNode);
                        var dataVid = bNode.getAttribute ? (bNode.getAttribute('data-video') || '') : '';
                        var bKind = (dataVid && isDefiniteVideoUrl(dataVid)) ? 'http' : 'activate';
                        var bUrl = (bKind === 'http') ? absUrl(dataVid) : '';
                        var bMid = bMeta.mid;
                        if (!bMid && !bUrl) continue;
                        var slotK = bMid ? ((bMeta.peerId || '') + ':' + bMid + '#' + (bMeta.subIdx || 0)) : '';
                        if (slotK && seenSlots[slotK]) continue;

                        var bTitle = bMeta.fileName || bMeta.caption || '';
                        if (!bTitle) {
                            bTitle = bMeta.sender
                                ? ('Vídeo · ' + bMeta.sender + (bMeta.durBadge ? ' (' + bMeta.durBadge + ')' : ''))
                                : ('Vídeo #' + (found.length + 1));
                        }
                        addCandidate({
                            key: buildStableKey(bMeta, bUrl),
                            el: bNode,
                            kind: bKind,
                            url: bUrl,
                            mid: bMid,
                            peerId: bMeta.peerId,
                            subIdx: bMeta.subIdx,
                            scrollTop: bMeta.scrollTop,
                            distFromBottom: bMeta.distFromBottom,
                            shared: bMeta.shared,
                            title: bTitle.slice(0, 100),
                            duration: bMeta.durBadge,
                            sizeBytes: bMeta.sizeBytes,
                            width: 0,
                            height: 0,
                            mimeType: 'video/mp4',
                            poster: bMeta.posterHttp,
                            clientKind: clientKind
                        });
                    }
                }

                candidates = found;
                if (candidates.length !== lastReportedCount) {
                    lastReportedCount = candidates.length;
                    if (BRIDGE && BRIDGE.onDetectedCountChanged) {
                        try { BRIDGE.onDetectedCountChanged(candidates.length); } catch (_) {}
                    }
                }
            }

            function serializeCandidate(c) {
                return {
                    key: c.key,
                    kind: c.kind,
                    url: c.url || '',
                    mid: c.mid || '',
                    peerId: c.peerId || '',
                    subIdx: c.subIdx || 0,
                    scrollTop: typeof c.scrollTop === 'number' ? c.scrollTop : -1,
                    distFromBottom: typeof c.distFromBottom === 'number' ? c.distFromBottom : -1,
                    shared: c.shared ? 1 : 0,
                    title: c.title || '',
                    duration: c.duration || '',
                    sizeBytes: c.sizeBytes || -1,
                    width: c.width || 0,
                    height: c.height || 0,
                    mimeType: c.mimeType || 'video/mp4',
                    poster: c.poster || '',
                    clientKind: c.clientKind || 'any'
                };
            }

            function syncPositionsAndBadges() {
                if (!active || suspended) return;
                var root = ensureStylesAndRoot();
                var alive = Object.create(null);

                for (var i = 0; i < candidates.length; i++) {
                    var c = candidates[i];
                    if (!c.el || !isElementAlive(c.el) || !c.el.getBoundingClientRect) continue;
                    var rect = getRectInTopViewport(c.el);
                    if (!rect || rect.width < 46 || rect.height < 40 || rect.bottom < 0 || rect.top > (window.innerHeight || 900)) {
                        continue;
                    }
                    alive[c.key] = true;
                    var box = boxesByKey[c.key];
                    if (!box) {
                        box = document.createElement('div');
                        box.className = 'kuro-vsel-box';
                        box.setAttribute('data-kuro-vkey', c.key);
                        var badge = document.createElement('div');
                        badge.className = 'kuro-vsel-badge';
                        box.appendChild(badge);
                        (function(cand) {
                            box.addEventListener('touchstart', function(ev) {
                                if (ev.touches && ev.touches[0]) {
                                    touchStartX = ev.touches[0].clientX;
                                    touchStartY = ev.touches[0].clientY;
                                    touchMoved = false;
                                }
                            }, { passive: true });
                            box.addEventListener('touchmove', function(ev) {
                                if (ev.touches && ev.touches[0]) {
                                    if (Math.abs(ev.touches[0].clientX - touchStartX) > 10 ||
                                        Math.abs(ev.touches[0].clientY - touchStartY) > 10) {
                                        touchMoved = true;
                                    }
                                }
                            }, { passive: true });
                            box.addEventListener('touchcancel', function() {
                                touchMoved = false;
                            }, { passive: true });
                            box.addEventListener('click', function(ev) {
                                if (!active || suspended) return;
                                ev.preventDefault();
                                ev.stopPropagation();
                                if (touchMoved) { touchMoved = false; return; }
                                // Optimistic local toggle for immediate badge response across fast scrolling
                                var idxExisting = selectedKeys.indexOf(cand.key);
                                if (idxExisting !== -1) {
                                    selectedKeys.splice(idxExisting, 1);
                                } else {
                                    selectedKeys.push(cand.key);
                                }
                                rebuildOrderMap();
                                syncPositionsAndBadges();
                                if (BRIDGE && BRIDGE.onToggleVideo) {
                                    try { BRIDGE.onToggleVideo(JSON.stringify(serializeCandidate(cand))); } catch (_) {}
                                }
                            }, true);
                        })(c);
                        root.appendChild(box);
                        boxesByKey[c.key] = box;
                    }

                    box.style.left = Math.round(rect.left) + 'px';
                    box.style.top = Math.round(rect.top) + 'px';
                    box.style.width = Math.round(rect.width) + 'px';
                    box.style.height = Math.round(rect.height) + 'px';

                    var order = selectedOrderMap[c.key];
                    var parts = [];
                    if (order) {
                        box.classList.add('selected');
                        parts.push('✓ #' + order);
                    } else {
                        box.classList.remove('selected');
                        parts.push('+ Vídeo');
                    }
                    if (c.height >= 240) {
                        parts.push(c.height + 'p');
                    } else if (c.url && c.url.toLowerCase().indexOf('.m3u8') !== -1) {
                        parts.push('HLS');
                    }
                    if (c.duration) parts.push(c.duration);
                    var szTxt = formatShortBytes(c.sizeBytes);
                    if (szTxt) parts.push(szTxt);
                    box.firstChild.textContent = parts.join(' · ');
                }

                var existingKeys = Object.keys(boxesByKey);
                for (var ek = 0; ek < existingKeys.length; ek++) {
                    var k = existingKeys[ek];
                    if (!alive[k]) {
                        var old = boxesByKey[k];
                        if (old && old.parentNode) old.parentNode.removeChild(old);
                        delete boxesByKey[k];
                    }
                }
            }

            function scheduleSync() {
                if (!active || suspended) return;
                var now = Date.now();
                if (now - lastScrollScanAt >= 120) {
                    lastScrollScanAt = now;
                    if (rafId === null) {
                        rafId = window.requestAnimationFrame(function() {
                            rafId = null;
                            if (!active || suspended) return;
                            scanCandidates();
                            syncPositionsAndBadges();
                        });
                    }
                } else if (rafId === null) {
                    rafId = window.requestAnimationFrame(function() {
                        rafId = null;
                        if (!active || suspended) return;
                        syncPositionsAndBadges();
                    });
                }
                if (scrollScanTimer !== null) clearTimeout(scrollScanTimer);
                scrollScanTimer = setTimeout(function() {
                    scrollScanTimer = null;
                    if (!active || suspended) return;
                    scanCandidates();
                    syncPositionsAndBadges();
                }, 170);
            }

            function scheduleRescan() {
                if (!active || suspended || rescanTimer !== null) return;
                rescanTimer = setTimeout(function() {
                    rescanTimer = null;
                    if (!active || suspended) return;
                    scanCandidates();
                    syncPositionsAndBadges();
                }, 150);
            }

            function attachListeners() {
                if (listenersAttached) return;
                listenersAttached = true;
                window.addEventListener('scroll', scheduleSync, true);
                window.addEventListener('resize', scheduleSync, true);
                if (window.visualViewport && window.visualViewport.addEventListener) {
                    window.visualViewport.addEventListener('resize', scheduleSync);
                    window.visualViewport.addEventListener('scroll', scheduleSync);
                }
                if (typeof MutationObserver !== 'undefined') {
                    observer = new MutationObserver(function() {
                        scheduleRescan();
                    });
                    observer.observe(document.documentElement, {
                        childList: true,
                        subtree: true,
                        attributes: true,
                        attributeFilter: ['data-mid', 'data-message-id', 'src', 'class', 'style']
                    });
                }
            }

            function detachListeners() {
                if (!listenersAttached) return;
                listenersAttached = false;
                window.removeEventListener('scroll', scheduleSync, true);
                window.removeEventListener('resize', scheduleSync, true);
                if (window.visualViewport && window.visualViewport.removeEventListener) {
                    window.visualViewport.removeEventListener('resize', scheduleSync);
                    window.visualViewport.removeEventListener('scroll', scheduleSync);
                }
                if (observer) {
                    try { observer.disconnect(); } catch (_) {}
                    observer = null;
                }
                if (rafId !== null) { window.cancelAnimationFrame(rafId); rafId = null; }
                if (rescanTimer !== null) { clearTimeout(rescanTimer); rescanTimer = null; }
                if (scrollScanTimer !== null) { clearTimeout(scrollScanTimer); scrollScanTimer = null; }
            }

            window.__kuroVideoSelectMode = {
                activate: function(stateJson) {
                    active = true;
                    suspended = false;
                    try {
                        var parsed = typeof stateJson === 'string' ? JSON.parse(stateJson) : stateJson;
                        selectedKeys = (parsed && Array.isArray(parsed.selectedKeys)) ? parsed.selectedKeys : [];
                    } catch (_) {}
                    rebuildOrderMap();
                    attachListeners();
                    var rootEl = document.getElementById(ROOT_ID);
                    if (rootEl) rootEl.style.display = 'block';
                    scanCandidates();
                    syncPositionsAndBadges();
                },
                syncState: function(stateJson) {
                    try {
                        var parsed = typeof stateJson === 'string' ? JSON.parse(stateJson) : stateJson;
                        selectedKeys = (parsed && Array.isArray(parsed.selectedKeys)) ? parsed.selectedKeys : [];
                    } catch (_) {}
                    rebuildOrderMap();
                    if (active && !suspended) {
                        scanCandidates();
                        syncPositionsAndBadges();
                    }
                },
                selectAll: function() {
                    scanCandidates(true);
                    var list = [];
                    var keys = [];
                    for (var i = 0; i < candidates.length; i++) {
                        list.push(serializeCandidate(candidates[i]));
                        keys.push(candidates[i].key);
                    }
                    selectedKeys = keys;
                    rebuildOrderMap();
                    syncPositionsAndBadges();
                    if (BRIDGE && BRIDGE.onSelectAllVideos) {
                        try { BRIDGE.onSelectAllVideos(JSON.stringify(list)); } catch (_) {}
                    }
                },
                deselectAll: function() {
                    selectedKeys = [];
                    rebuildOrderMap();
                    syncPositionsAndBadges();
                    if (BRIDGE && BRIDGE.onDeselectAllVideos) {
                        try { BRIDGE.onDeselectAllVideos(); } catch (_) {}
                    }
                },
                setSuspended: function(val) {
                    suspended = !!val;
                    var root = document.getElementById(ROOT_ID);
                    if (root) root.style.display = suspended ? 'none' : 'block';
                    if (!suspended && active) {
                        scanCandidates();
                        syncPositionsAndBadges();
                    }
                },
                setOverlayVisible: function(visible) {
                    var root = document.getElementById(ROOT_ID);
                    if (root) root.style.display = visible ? 'block' : 'none';
                },
                destroy: function() {
                    active = false;
                    suspended = false;
                    detachListeners();
                    var root = document.getElementById(ROOT_ID);
                    if (root && root.parentNode) root.parentNode.removeChild(root);
                    var st = document.getElementById(STYLE_ID);
                    if (st && st.parentNode) st.parentNode.removeChild(st);
                    candidates = [];
                    boxesByKey = Object.create(null);
                    lastReportedCount = -1;
                    try { delete window.__kuroVideoSelectMode; } catch (_) { window.__kuroVideoSelectMode = null; }
                }
            };
        })();
    """.trimIndent()
}
