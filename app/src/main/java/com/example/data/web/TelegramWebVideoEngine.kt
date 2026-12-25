package com.example.data.web

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.data.video.DashMediaMuxer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.lang.ref.WeakReference
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Motor especializado para detectar y descargar vídeos desde Telegram Web
 * (`web.telegram.org/k/`, `web.telegram.org/a/`, grupos/canales privados incluso
 * con restricción de guardado) y enlaces públicos `t.me/`.
 *
 * Opera directamente dentro de la sesión autenticada del WebView activo de Kuro:
 * - Intercepta flujos del Service Worker (`/stream/{json}`, `/progressive/document...`)
 * - Rastrea `Blob` y `MediaSource` (MSE) en memoria con presupuesto acotado
 * - Permite activar burbujas de vídeo aún no reproducidas en el chat en silencio
 * - Transfiere los bytes descifrados en bloques hacia archivo local y multiplexa vídeo+audio MSE si hace falta
 */
object TelegramWebVideoEngine {

    const val JS_BRIDGE_NAME = "__kuroTgBridge"
    const val SCHEME = "kurotg"

    private const val STREAM_CHUNK_BYTES = 1_048_576 // 1 MB raw per IPC bridge call
    private const val INACTIVITY_TIMEOUT_MS = 45_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var activeWebViewRef: WeakReference<WebView>? = null
    private val tabWebViewRefs = ConcurrentHashMap<String, WeakReference<WebView>>()

    fun registerWebView(tabId: String, webView: WebView?) {
        if (webView == null) {
            tabWebViewRefs.remove(tabId)
            return
        }
        val ref = WeakReference(webView)
        tabWebViewRefs[tabId] = ref
        activeWebViewRef = ref
    }

    fun unregisterWebView(webView: WebView?) {
        if (webView == null) return
        if (activeWebViewRef?.get() === webView) {
            activeWebViewRef = null
        }
        tabWebViewRefs.entries.removeIf { it.value.get() === null || it.value.get() === webView }
    }

    fun getLiveTelegramWebView(preferredTabId: String? = null): WebView? {
        if (!preferredTabId.isNullOrBlank()) {
            tabWebViewRefs[preferredTabId]?.get()?.let { return it }
        }
        val primary = activeWebViewRef?.get()
        if (primary != null) return primary
        return tabWebViewRefs.values.firstOrNull { it.get() != null }?.get()
    }

    fun isTelegramHost(rawHost: String?): Boolean {
        val h = rawHost?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        if (h.isBlank()) return false
        return h == "web.telegram.org" ||
            h == "telegram.org" ||
            h.endsWith(".telegram.org") ||
            h == "t.me" ||
            h == "telegram.me" ||
            h.endsWith(".t.me") ||
            h == "telesco.pe" ||
            h.endsWith(".telesco.pe") ||
            h == "cdn-telegram.org" ||
            h.endsWith(".cdn-telegram.org") ||
            h == "telegram-cdn.org" ||
            h.endsWith(".telegram-cdn.org")
    }

    fun isTelegramPageUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isBlank()) return false
        val host = runCatching { Uri.parse(clean).host }.getOrNull()
        return isTelegramHost(host)
    }

    fun isTelegramWebAppUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isBlank()) return false
        val parsed = runCatching { Uri.parse(clean) }.getOrNull() ?: return false
        val host = parsed.host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        if (host == "web.telegram.org" || host.endsWith(".web.telegram.org")) return true
        val path = parsed.path?.lowercase(Locale.ROOT).orEmpty()
        return (host == "telegram.org" || host.endsWith(".telegram.org")) &&
            (path.startsWith("/k") || path.startsWith("/a") || path.startsWith("/z"))
    }

    fun isTelegramSchemeUrl(rawUrl: String?): Boolean =
        rawUrl?.trim()?.startsWith("$SCHEME://", ignoreCase = true) == true

    /**
     * Hook ligero idempotente inyectado en onPageStarted / doUpdateVisitedHistory / onPageFinished
     * cuando el navegador visita Telegram Web para capturar:
     * 1) URLs virtuales de Service Worker (/stream/ de Web K y /progressive/ de Web A)
     * 2) Blobs de vídeo/media antes incluso de que se revoque el objectURL
     * 3) Pistas de vídeo/audio pasadas a MediaSource + SourceBuffer.appendBuffer
     */
    val TELEGRAM_EARLY_HOOK_JS: String = """
        (function() {
            try {
                if (window.__kuroTgHookInstalled) return 'ok';
                window.__kuroTgHookInstalled = true;

                var MAX_STREAMS = 80;
                var MAX_BLOBS = 32;
                var MAX_PHOTO_BLOBS = 220;
                var MAX_MSE = 8;
                var MAX_MSE_TOTAL_BYTES = 220 * 1024 * 1024;

                function getCurrentPeerScope() {
                    try {
                        var h = String(location.hash || '').split('?')[0];
                        if (h && h.length > 1) return h.replace(/^#/, '');
                    } catch (_) {}
                    return location.pathname || 'tg';
                }

                function extractDocIdFromUrl(u) {
                    try {
                        var s = String(u || '');
                        var si = s.indexOf('/stream/');
                        if (si !== -1) {
                            var raw = decodeURIComponent(s.slice(si + 8).split('?')[0].split('#')[0]);
                            if (raw.charAt(0) === '{') {
                                var obj = JSON.parse(raw);
                                if (obj && obj.location && obj.location.id) return 'doc:' + String(obj.location.id);
                                if (obj && obj.id) return 'doc:' + String(obj.id);
                            }
                        }
                        var pi = s.indexOf('/progressive/');
                        if (pi !== -1) {
                            var m = s.match(/\/progressive\/(?:document|video)?(-?\d+)/i);
                            if (m && m[1]) return 'prog:' + m[1];
                        }
                    } catch (_) {}
                    return '';
                }

                function isStreamUrlMediaVideo(u) {
                    try {
                        var s = String(u || '');
                        var si = s.indexOf('/stream/');
                        if (si !== -1) {
                            var raw = decodeURIComponent(s.slice(si + 8).split('?')[0].split('#')[0]);
                            if (raw.charAt(0) === '{') {
                                var obj = JSON.parse(raw);
                                var mt = String((obj && obj.mimeType) || '').toLowerCase();
                                var fn = String((obj && obj.fileName) || '').toLowerCase();
                                if (mt.indexOf('audio/') === 0 || mt.indexOf('image/') === 0) return false;
                                if (/\.(webp|tgs|png|jpe?g|gif|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|txt)$/i.test(fn)) return false;
                                if (obj && obj.size && Number(obj.size) > 0 && Number(obj.size) < 32768) return false;
                                return true;
                            }
                        }
                        if (s.indexOf('/progressive/') !== -1) {
                            var pu = new URL(s, location.href);
                            var pmt = String(pu.searchParams.get('mimeType') || '').toLowerCase();
                            var pfn = String(pu.searchParams.get('fileName') || '').toLowerCase();
                            var pfs = parseInt(pu.searchParams.get('fileSize') || '0', 10) || 0;
                            if (pmt.indexOf('audio/') === 0 || pmt.indexOf('image/') === 0) return false;
                            if (/\.(webp|tgs|png|jpe?g|gif|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|txt)$/i.test(pfn)) return false;
                            if (pfs > 0 && pfs < 32768) return false;
                            return true;
                        }
                    } catch (_) {}
                    return true;
                }

                var state = window.__kuroTgHooks = {
                    streams: [],
                    streamMeta: Object.create(null),
                    lastPerfIdx: 0,
                    lastPeerScope: getCurrentPeerScope(),
                    blobMap: Object.create(null),
                    blobOrder: [],
                    photoBlobMap: Object.create(null),
                    photoBlobOrder: [],
                    revokedDelayed: Object.create(null),
                    msList: [],
                    msByUrl: Object.create(null),
                    msWeak: (typeof WeakMap !== 'undefined') ? new WeakMap() : null,
                    sbWeak: (typeof WeakMap !== 'undefined') ? new WeakMap() : null,
                    totalMseBytes: 0,
                    getPeerScope: getCurrentPeerScope,
                    extractDocId: extractDocIdFromUrl,
                    isStreamUrlVideo: isStreamUrlMediaVideo,
                    evictPhotoBlobIfNeeded: function() {
                        while (state.photoBlobOrder.length > MAX_PHOTO_BLOBS) {
                            var victimIdx = -1;
                            for (var pi = 0; pi < state.photoBlobOrder.length; pi++) {
                                var pk = state.photoBlobOrder[pi];
                                var pe = state.photoBlobMap[pk];
                                if (!pe || pe.size < 45000) {
                                    victimIdx = pi;
                                    break;
                                }
                            }
                            if (victimIdx === -1) victimIdx = 0;
                            var remKey = state.photoBlobOrder.splice(victimIdx, 1)[0];
                            if (remKey) delete state.photoBlobMap[remKey];
                        }
                    },
                    evictMseIfNeeded: function(incomingBytes) {
                        while (state.msList.length > 0 && (state.msList.length > MAX_MSE || (state.totalMseBytes + incomingBytes) > MAX_MSE_TOTAL_BYTES)) {
                            var victim = null;
                            for (var i = 0; i < state.msList.length; i++) {
                                if (!state.msList[i].activeTransfer) {
                                    victim = i;
                                    break;
                                }
                            }
                            if (victim === null) break;
                            var rem = state.msList.splice(victim, 1)[0];
                            state.totalMseBytes = Math.max(0, state.totalMseBytes - (rem.bytes || 0));
                            rem.vChunks = [];
                            rem.aChunks = [];
                            if (rem.url && state.msByUrl[rem.url] === rem) {
                                delete state.msByUrl[rem.url];
                            }
                        }
                    },
                    recordStreamUrl: function(rawUrl, fromPerf) {
                        try {
                            if (!rawUrl || typeof rawUrl !== 'string') return;
                            var abs = rawUrl;
                            try { abs = new URL(rawUrl, location.href).href; } catch (_) {}
                            if (abs.indexOf('/stream/') === -1 && abs.indexOf('/progressive/') === -1) return;
                            if (!isStreamUrlMediaVideo(abs)) return;
                            var curPeer = getCurrentPeerScope();
                            if (state.streams.indexOf(abs) !== -1) {
                                if (state.streamMeta[abs]) {
                                    state.streamMeta[abs].ts = Date.now();
                                    if (!fromPerf) state.streamMeta[abs].peerScope = curPeer;
                                }
                                return;
                            }
                            state.streams.push(abs);
                            state.streamMeta[abs] = {
                                url: abs,
                                docId: extractDocIdFromUrl(abs),
                                peerScope: fromPerf ? state.lastPeerScope : curPeer,
                                ts: Date.now(),
                                fromPerf: !!fromPerf
                            };
                            while (state.streams.length > MAX_STREAMS) {
                                var dropped = state.streams.shift();
                                if (dropped) delete state.streamMeta[dropped];
                            }
                        } catch (_) {}
                    },
                    syncPerfStreams: function() {
                        try {
                            var curPeer = getCurrentPeerScope();
                            if (typeof performance === 'undefined' || !performance.getEntriesByType) {
                                state.lastPeerScope = curPeer;
                                return;
                            }
                            var entries = performance.getEntriesByType('resource');
                            if (!entries || !entries.length) {
                                state.lastPeerScope = curPeer;
                                return;
                            }
                            var startIdx = state.lastPerfIdx;
                            if (startIdx > entries.length) startIdx = 0;
                            for (var i = startIdx; i < entries.length; i++) {
                                var n = entries[i] && entries[i].name;
                                if (n && (n.indexOf('/stream/') !== -1 || n.indexOf('/progressive/') !== -1)) {
                                    state.recordStreamUrl(n, curPeer !== state.lastPeerScope);
                                }
                            }
                            state.lastPerfIdx = entries.length;
                            state.lastPeerScope = curPeer;
                        } catch (_) {}
                    }
                };

                try {
                    window.addEventListener('hashchange', function() {
                        try {
                            state.syncPerfStreams();
                            state.lastPeerScope = getCurrentPeerScope();
                        } catch (_) {}
                    }, true);
                } catch (_) {}

                if (typeof window.fetch === 'function') {
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        try {
                            var u = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                            state.recordStreamUrl(u, false);
                        } catch (_) {}
                        return origFetch.apply(this, arguments);
                    };
                }

                if (typeof XMLHttpRequest !== 'undefined' && XMLHttpRequest.prototype && XMLHttpRequest.prototype.open) {
                    var origOpen = XMLHttpRequest.prototype.open;
                    XMLHttpRequest.prototype.open = function(method, url) {
                        try { state.recordStreamUrl(url, false); } catch (_) {}
                        return origOpen.apply(this, arguments);
                    };
                }

                if (typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
                    var origCreate = URL.createObjectURL;
                    var origRevoke = (typeof URL.revokeObjectURL === 'function') ? URL.revokeObjectURL : null;
                    URL.createObjectURL = function(obj) {
                        var outUrl = origCreate.apply(this, arguments);
                        try {
                            var curPeer = getCurrentPeerScope();
                            if (obj && typeof Blob !== 'undefined' && obj instanceof Blob) {
                                var mime = (obj.type || '').toLowerCase();
                                var size = obj.size || 0;
                                if (mime.indexOf('image/') === 0 && mime !== 'image/svg+xml' && size >= 4096) {
                                    state.photoBlobMap[outUrl] = {
                                        url: outUrl,
                                        blob: obj,
                                        mime: mime,
                                        size: size,
                                        peerScope: curPeer,
                                        ts: Date.now()
                                    };
                                    state.photoBlobOrder.push(outUrl);
                                    state.evictPhotoBlobIfNeeded();
                                } else if (
                                    (mime.indexOf('video/') === 0 && size >= 8192) ||
                                    (mime === 'application/octet-stream' && size >= 131072)
                                ) {
                                    state.blobMap[outUrl] = {
                                        url: outUrl,
                                        blob: obj,
                                        mime: mime || 'video/mp4',
                                        size: size,
                                        peerScope: curPeer,
                                        ts: Date.now()
                                    };
                                    state.blobOrder.push(outUrl);
                                    while (state.blobOrder.length > MAX_BLOBS) {
                                        var oldKey = state.blobOrder.shift();
                                        if (oldKey && oldKey !== outUrl) delete state.blobMap[oldKey];
                                    }
                                }
                            } else if (obj && typeof MediaSource !== 'undefined' && obj instanceof MediaSource && state.msWeak) {
                                var rec = state.msWeak.get(obj);
                                if (!rec) {
                                    rec = {
                                        url: outUrl,
                                        ms: obj,
                                        vMime: '',
                                        aMime: '',
                                        vChunks: [],
                                        aChunks: [],
                                        vBytes: 0,
                                        aBytes: 0,
                                        bytes: 0,
                                        peerScope: curPeer,
                                        lastAppendAt: Date.now(),
                                        ended: false,
                                        activeTransfer: false,
                                        ts: Date.now()
                                    };
                                    state.msWeak.set(obj, rec);
                                    state.msList.push(rec);
                                    state.evictMseIfNeeded(0);
                                } else {
                                    rec.url = outUrl;
                                    rec.peerScope = curPeer;
                                }
                                state.msByUrl[outUrl] = rec;
                            }
                        } catch (_) {}
                        return outUrl;
                    };
                    if (origRevoke) {
                        URL.revokeObjectURL = function(url) {
                            try {
                                if (url && (state.blobMap[url] || state.photoBlobMap[url] || state.msByUrl[url])) {
                                    if (!state.revokedDelayed[url]) {
                                        state.revokedDelayed[url] = setTimeout(function() {
                                            delete state.revokedDelayed[url];
                                            try { origRevoke.call(URL, url); } catch (_) {}
                                        }, 90000);
                                    }
                                    return;
                                }
                            } catch (_) {}
                            return origRevoke.apply(this, arguments);
                        };
                    }
                }

                if (typeof MediaSource !== 'undefined' && MediaSource.prototype) {
                    var origAddSb = MediaSource.prototype.addSourceBuffer;
                    if (typeof origAddSb === 'function') {
                        MediaSource.prototype.addSourceBuffer = function(mimeType) {
                            var sb = origAddSb.apply(this, arguments);
                            try {
                                if (state.msWeak && state.sbWeak) {
                                    var rec = state.msWeak.get(this);
                                    if (!rec) {
                                        rec = {
                                            url: '',
                                            ms: this,
                                            vMime: '',
                                            aMime: '',
                                            vChunks: [],
                                            aChunks: [],
                                            vBytes: 0,
                                            aBytes: 0,
                                            bytes: 0,
                                            lastAppendAt: Date.now(),
                                            ended: false,
                                            activeTransfer: false,
                                            ts: Date.now()
                                        };
                                        state.msWeak.set(this, rec);
                                        state.msList.push(rec);
                                        state.evictMseIfNeeded(0);
                                    }
                                    var m = String(mimeType || '').toLowerCase();
                                    var kind = (m.indexOf('audio') !== -1 && m.indexOf('video') === -1) ? 'audio' : 'video';
                                    if (kind === 'audio' && !rec.aMime) rec.aMime = String(mimeType || 'audio/mp4');
                                    if (kind === 'video' && !rec.vMime) rec.vMime = String(mimeType || 'video/mp4');
                                    state.sbWeak.set(sb, { rec: rec, kind: kind });
                                }
                            } catch (_) {}
                            return sb;
                        };
                    }

                    var origEndOfStream = MediaSource.prototype.endOfStream;
                    if (typeof origEndOfStream === 'function') {
                        MediaSource.prototype.endOfStream = function() {
                            try {
                                if (state.msWeak) {
                                    var rec = state.msWeak.get(this);
                                    if (rec) rec.ended = true;
                                }
                            } catch (_) {}
                            return origEndOfStream.apply(this, arguments);
                        };
                    }
                }

                if (typeof SourceBuffer !== 'undefined' && SourceBuffer.prototype && SourceBuffer.prototype.appendBuffer) {
                    var origAppend = SourceBuffer.prototype.appendBuffer;
                    SourceBuffer.prototype.appendBuffer = function(data) {
                        try {
                            if (state.sbWeak && data) {
                                var meta = state.sbWeak.get(this);
                                if (meta && meta.rec) {
                                    var rec = meta.rec;
                                    var copy = null;
                                    if (data instanceof ArrayBuffer) {
                                        copy = new Uint8Array(data.slice(0));
                                    } else if (ArrayBuffer.isView(data)) {
                                        copy = new Uint8Array(data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength));
                                    }
                                    if (copy && copy.byteLength > 0) {
                                        state.evictMseIfNeeded(copy.byteLength);
                                        if (meta.kind === 'audio') {
                                            rec.aChunks.push(copy);
                                            rec.aBytes += copy.byteLength;
                                        } else {
                                            rec.vChunks.push(copy);
                                            rec.vBytes += copy.byteLength;
                                        }
                                        rec.bytes += copy.byteLength;
                                        state.totalMseBytes += copy.byteLength;
                                        rec.lastAppendAt = Date.now();
                                    }
                                }
                            }
                        } catch (_) {}
                        return origAppend.apply(this, arguments);
                    };
                }
            } catch (_) {}
            return 'ok';
        })();
    """.trimIndent()

    /**
     * Escáner profundo para Telegram Web K, Web A y páginas t.me/.
     * Detecta:
     * 1) Elementos `<video>` montados (incluyendo el visor abierto o burbujas reproduciéndose)
     * 2) Flujos `/stream/` y `/progressive/` capturados por el hook
     * 3) Blobs y streams MediaSource (MSE) activos en memoria
     * 4) Mensajes de vídeo aún sin reproducir en chats/grupos privados (para activación directa al descargar)
     */
    val TELEGRAM_SCANNER_JS: String = """
        (function() {
            var results = [];
            var seenKeys = Object.create(null);
            var seenMids = Object.create(null);

            function absUrl(u) {
                try {
                    if (!u) return '';
                    return new URL(u, location.href).href;
                } catch (_) {
                    return String(u || '');
                }
            }

            function cleanText(t) {
                return String(t || '').replace(/\s+/g, ' ').trim();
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
                    var raw = url.slice(idx + 8).split('?')[0].split('#')[0];
                    if (!raw) return null;
                    var decoded = decodeURIComponent(raw);
                    if (decoded.charAt(0) !== '{') return null;
                    return JSON.parse(decoded);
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
                        var cs = getComputedStyle(cur);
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

            function extractMessageMeta(el) {
                var container = el && el.closest ? el.closest('[data-mid], [data-message-id], .grid-item[data-mid], .Media[data-message-id], .bubble, .Message, .tgme_widget_message, .media-viewer-whole, #MediaViewer, .MediaViewer') : null;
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
                    if (!mid && container.id && container.id.indexOf('message') === 0) {
                        mid = container.id.replace(/^message-?/, '');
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
                    var capEl = container.querySelector('.translatable-message, .text-content, .tgme_widget_message_text, .media-viewer-caption, .caption');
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
                    container: container,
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

            function isIgnoredTgVideoNode(el) {
                if (!el) return true;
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

            function isNonVideoDocumentText(txt) {
                var low = String(txt || '').toLowerCase();
                if (!low) return false;
                if (/\.(mp4|mkv|webm|mov|m4v|avi|flv|3gp|ts)\b/.test(low)) return false;
                return /\.(webp|tgs|png|jpe?g|gif|bmp|svg|mp3|ogg|oga|opus|wav|flac|m4a|pdf|zip|rar|7z|apk|docx?|xlsx?|pptx?|txt|json)\b/.test(low);
            }

            var hooks = window.__kuroTgHooks || {};
            if (hooks.syncPerfStreams) hooks.syncPerfStreams();
            var curPeerScope = getPeerScope();
            var blobMap = hooks.blobMap || {};
            var msByUrl = hooks.msByUrl || {};
            var streamMeta = hooks.streamMeta || {};
            var seenDocIds = Object.create(null);

            function docIdForUrl(u) {
                if (hooks.extractDocId) return hooks.extractDocId(u);
                try {
                    var sm = parseStreamJsonMeta(u);
                    if (sm && sm.location && sm.location.id) return 'doc:' + String(sm.location.id);
                    var pm = String(u || '').match(/\/progressive\/(?:document|video)?(-?\d+)/i);
                    if (pm && pm[1]) return 'prog:' + pm[1];
                } catch (_) {}
                return '';
            }

            function pushVideo(item) {
                var slotId = item.mid ? ((item.peerId || curPeerScope) + ':' + item.mid + '#' + (item.subIdx || 0)) : '';
                var dId = item.docId || (item.url ? docIdForUrl(item.url) : '');
                if (dId && seenDocIds[dId]) return;
                if (slotId && seenMids[slotId]) return;
                var key = item.kind + '|' + (item.url || '') + '|' + slotId;
                if (seenKeys[key]) return;
                seenKeys[key] = true;
                if (dId) seenDocIds[dId] = true;
                if (slotId) seenMids[slotId] = true;
                results.push(item);
            }

            // 1. Scan mounted <video> tags (priority to active MediaViewer slide)
            var allVideos = [];
            var collectVideos = function(root) {
                try {
                    var list = root.querySelectorAll('video');
                    for (var i = 0; i < list.length; i++) allVideos.push(list[i]);
                    var allEls = root.querySelectorAll('*');
                    for (var j = 0; j < allEls.length; j++) {
                        if (allEls[j].shadowRoot) collectVideos(allEls[j].shadowRoot);
                    }
                } catch (_) {}
            };
            collectVideos(document);

            allVideos.sort(function(a, b) {
                var aActiveViewer = a.closest && a.closest('.MediaViewerSlide--active, .media-viewer-mover.active, .media-viewer-whole, #MediaViewer, .MediaViewer') ? 1 : 0;
                var bActiveViewer = b.closest && b.closest('.MediaViewerSlide--active, .media-viewer-mover.active, .media-viewer-whole, #MediaViewer, .MediaViewer') ? 1 : 0;
                return bActiveViewer - aActiveViewer;
            });

            var viewerOpen = !!document.querySelector('.media-viewer-whole, #MediaViewer, .MediaViewer');

            for (var vIdx = 0; vIdx < allVideos.length; vIdx++) {
                var v = allVideos[vIdx];
                if (isIgnoredTgVideoNode(v)) continue;
                var vRect = v.getBoundingClientRect ? v.getBoundingClientRect() : null;
                if (vRect && vRect.width > 0 && vRect.height > 0 && vRect.width <= 64 && vRect.height <= 64) continue;
                // Skip hidden inactive carousel slides inside MediaViewer so we never capture prev/next slide
                var slideHost = v.closest ? v.closest('.MediaViewerSlide, .media-viewer-mover') : null;
                if (slideHost && viewerOpen) {
                    var sCls = (slideHost.className || '').toString();
                    if ((sCls.indexOf('MediaViewerSlide') !== -1 && sCls.indexOf('active') === -1) ||
                        (sCls.indexOf('media-viewer-mover') !== -1 && slideHost.style && slideHost.style.display === 'none')) {
                        continue;
                    }
                }
                var src = v.currentSrc || v.src || '';
                if (!src) {
                    var sNode = v.querySelector('source[src]');
                    if (sNode) src = sNode.getAttribute('src') || '';
                }
                if (!src) continue;
                var abs = absUrl(src);
                var meta = extractMessageMeta(v);
                var w = Number(v.videoWidth) || 0;
                var h = Number(v.videoHeight) || 0;
                var dur = isFinite(v.duration) && v.duration > 0 ? formatDur(v.duration) : meta.durBadge;
                var poster = (v.poster && v.poster.indexOf('http') === 0) ? v.poster : meta.posterHttp;

                var sMeta = parseStreamJsonMeta(abs);
                var pMeta = (abs.indexOf('/progressive/') !== -1) ? parseProgressiveMeta(abs) : null;
                var size = meta.sizeBytes;
                var mime = 'video/mp4';
                var title = meta.fileName || meta.caption || '';

                if (sMeta) {
                    var smMime = String(sMeta.mimeType || '').toLowerCase();
                    if (smMime.indexOf('audio/') === 0 || smMime.indexOf('image/') === 0) continue;
                    if (sMeta.fileName && isNonVideoDocumentText(sMeta.fileName)) continue;
                    if (sMeta.size && Number(sMeta.size) > 0) size = Number(sMeta.size);
                    if (sMeta.mimeType) mime = String(sMeta.mimeType);
                    if (!title && sMeta.fileName) title = String(sMeta.fileName);
                    if (!w && sMeta.w) w = Number(sMeta.w) || 0;
                    if (!h && sMeta.h) h = Number(sMeta.h) || 0;
                    if (!dur && sMeta.duration) dur = formatDur(sMeta.duration);
                } else if (pMeta) {
                    var pmMime = String(pMeta.mimeType || '').toLowerCase();
                    if (pmMime.indexOf('audio/') === 0 || pmMime.indexOf('image/') === 0) continue;
                    if (pMeta.fileName && isNonVideoDocumentText(pMeta.fileName)) continue;
                    if (pMeta.fileSize > 0) size = pMeta.fileSize;
                    if (pMeta.mimeType) mime = pMeta.mimeType;
                    if (!title && pMeta.fileName) title = pMeta.fileName;
                }

                var kind = 'http';
                if (abs.indexOf('/stream/') !== -1 || abs.indexOf('/progressive/') !== -1) {
                    kind = 'stream';
                } else if (abs.indexOf('blob:') === 0) {
                    if (blobMap[abs]) {
                        var bmMime = String(blobMap[abs].mime || '').toLowerCase();
                        if (bmMime.indexOf('audio/') === 0 || bmMime.indexOf('image/') === 0) continue;
                        kind = 'blob';
                        size = blobMap[abs].size || size;
                        mime = blobMap[abs].mime || mime;
                    } else if (msByUrl[abs]) {
                        kind = 'mse';
                        size = msByUrl[abs].bytes || size;
                        mime = msByUrl[abs].vMime || mime;
                    } else {
                        kind = meta.mid ? 'activate' : 'blob';
                    }
                }

                if (!title) {
                    title = meta.sender ? ('Telegram · ' + meta.sender) : cleanText(document.title || 'Vídeo de Telegram');
                }
                if (kind === 'blob' && blobMap[abs] && String(blobMap[abs].mime || '').indexOf('audio/') === 0 && w === 0 && h === 0) {
                    continue;
                }

                pushVideo({
                    kind: kind,
                    url: abs,
                    docId: docIdForUrl(abs),
                    mid: meta.mid,
                    peerId: meta.peerId,
                    subIdx: meta.subIdx,
                    scrollTop: meta.scrollTop,
                    distFromBottom: meta.distFromBottom,
                    shared: meta.shared,
                    title: title.slice(0, 100),
                    duration: dur,
                    width: w,
                    height: h,
                    sizeBytes: size,
                    mimeType: mime,
                    poster: poster
                });
            }

            // 2. Captured /stream/ or /progressive/ URLs ONLY from the CURRENT peer/chat scope (never stale chats)
            if (Array.isArray(hooks.streams)) {
                var addedStreams = 0;
                for (var si = hooks.streams.length - 1; si >= 0 && addedStreams < 12; si--) {
                    var su = hooks.streams[si];
                    var metaRec = streamMeta[su];
                    if (metaRec && metaRec.peerScope && curPeerScope && metaRec.peerScope !== curPeerScope) {
                        continue;
                    }
                    if (hooks.isStreamUrlVideo && !hooks.isStreamUrlVideo(su)) continue;
                    var sm = parseStreamJsonMeta(su);
                    var pm = (su.indexOf('/progressive/') !== -1) ? parseProgressiveMeta(su) : null;
                    var sSize = -1;
                    var sMime = 'video/mp4';
                    var sTitle = '';
                    var sDur = '';
                    var sw = 0, sh = 0;
                    if (sm) {
                        var smM = String(sm.mimeType || '').toLowerCase();
                        if (smM.indexOf('audio/') === 0 || smM.indexOf('image/') === 0) continue;
                        if (sm.fileName && isNonVideoDocumentText(sm.fileName)) continue;
                        if (sm.size) sSize = Number(sm.size) || -1;
                        if (sSize > 0 && sSize < 32768) continue;
                        if (sm.mimeType) sMime = String(sm.mimeType);
                        if (sm.fileName) sTitle = String(sm.fileName);
                        if (sm.w) sw = Number(sm.w) || 0;
                        if (sm.h) sh = Number(sm.h) || 0;
                        if (sm.duration) sDur = formatDur(sm.duration);
                    } else if (pm) {
                        var pmM = String(pm.mimeType || '').toLowerCase();
                        if (pmM.indexOf('audio/') === 0 || pmM.indexOf('image/') === 0) continue;
                        if (pm.fileName && isNonVideoDocumentText(pm.fileName)) continue;
                        if (pm.fileSize > 0 && pm.fileSize < 32768) continue;
                        sSize = pm.fileSize;
                        sMime = pm.mimeType || 'video/mp4';
                        sTitle = pm.fileName || '';
                    }
                    var sDocId = docIdForUrl(su);
                    if (sDocId && seenDocIds[sDocId]) continue;
                    addedStreams++;
                    pushVideo({
                        kind: 'stream',
                        url: su,
                        docId: sDocId,
                        mid: '',
                        peerId: curPeerScope,
                        subIdx: 0,
                        scrollTop: -1,
                        distFromBottom: -1,
                        shared: 0,
                        title: (sTitle || 'Vídeo de Telegram').slice(0, 100),
                        duration: sDur,
                        width: sw,
                        height: sh,
                        sizeBytes: sSize,
                        mimeType: sMime,
                        poster: ''
                    });
                }
            }

            // 3. Recorded MSE streams in memory ONLY for the current peer/chat
            if (Array.isArray(hooks.msList)) {
                for (var mi = hooks.msList.length - 1; mi >= 0; mi--) {
                    var mRec = hooks.msList[mi];
                    if (!mRec || !mRec.url || (mRec.vBytes || 0) < 32768) continue;
                    if (mRec.peerScope && curPeerScope && mRec.peerScope !== curPeerScope) continue;
                    pushVideo({
                        kind: 'mse',
                        url: mRec.url,
                        docId: '',
                        mid: '',
                        peerId: curPeerScope,
                        subIdx: 0,
                        scrollTop: -1,
                        distFromBottom: -1,
                        shared: 0,
                        title: cleanText(document.title || 'Vídeo de Telegram (MSE)').slice(0, 100),
                        duration: '',
                        width: 0,
                        height: 0,
                        sizeBytes: mRec.bytes || -1,
                        mimeType: mRec.vMime || 'video/mp4',
                        poster: ''
                    });
                }
            }

            // 4. Unplayed video bubbles & Shared Media video tiles visible/mounted in active Telegram DOM
            var bubbleCandidates = document.querySelectorAll(
                '[data-mid] .media-video, [data-mid] .video-player, [data-mid] .video-time, [data-mid] .btn-icon.video-play, ' +
                '[data-mid] .media-round, [data-mid] .media-gif, .grid-item[data-mid], ' +
                '.Message[data-message-id] .VideoPlayer, .Message[data-message-id] .video-duration, ' +
                '.Message[data-message-id] .icon-play, .Message[data-message-id] .RoundVideo, .Message[data-message-id] .AnimatedMedia, ' +
                '.Media[data-message-id], .shared-media-item, ' +
                '[data-mid] .document-container, .Message[data-message-id] .Document, ' +
                '.tgme_widget_message_video_player'
            );
            var bubbleIndex = 0;
            for (var bi = 0; bi < bubbleCandidates.length; bi++) {
                var node = bubbleCandidates[bi];
                if (node.closest && node.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
                if (isIgnoredTgVideoNode(node)) continue;
                if (node.classList && (node.classList.contains('grid-item') || node.classList.contains('Media') || node.classList.contains('shared-media-item'))) {
                    if (!node.querySelector('.video-time, .video-play, .video-duration, .icon-play, .tgico-play, .message-media-duration, .media-video, .VideoPlayer, video')) continue;
                }
                if (node.classList && (node.classList.contains('document-container') || node.classList.contains('Document'))) {
                    var docText = cleanText(node.innerText || node.textContent).toLowerCase();
                    if (!/\.(mp4|mkv|webm|mov|m4v|avi|flv|3gp|ts)\b/.test(docText)) continue;
                    if (isNonVideoDocumentText(docText)) continue;
                }

                var msg = node.closest('[data-mid], [data-message-id], .tgme_widget_message');
                if (!msg) continue;
                var bMeta = extractMessageMeta(node);
                var msgMid = bMeta.mid || msg.getAttribute('data-mid') || msg.getAttribute('data-message-id') || '';
                if (!msgMid && msg.getAttribute('data-post')) {
                    msgMid = 'post:' + msg.getAttribute('data-post');
                }
                var slotKey = msgMid ? ((bMeta.peerId || curPeerScope) + ':' + msgMid + '#' + (bMeta.subIdx || 0)) : '';
                if (slotKey && seenMids[slotKey]) continue;

                var dataVid = node.getAttribute ? (node.getAttribute('data-video') || '') : '';
                var bTitle = bMeta.fileName || bMeta.caption || '';
                if (!bTitle) {
                    bTitle = bMeta.sender
                        ? ('Vídeo de ' + bMeta.sender + (bMeta.durBadge ? ' (' + bMeta.durBadge + ')' : ''))
                        : ('Vídeo de Telegram #' + (results.length + 1));
                }

                if (dataVid && dataVid.indexOf('http') === 0) {
                    pushVideo({
                        kind: 'http',
                        url: dataVid,
                        docId: '',
                        mid: msgMid,
                        peerId: bMeta.peerId,
                        subIdx: bMeta.subIdx,
                        scrollTop: bMeta.scrollTop,
                        distFromBottom: bMeta.distFromBottom,
                        shared: bMeta.shared,
                        title: bTitle.slice(0, 100),
                        duration: bMeta.durBadge,
                        width: 0,
                        height: 0,
                        sizeBytes: bMeta.sizeBytes,
                        mimeType: 'video/mp4',
                        poster: bMeta.posterHttp
                    });
                    continue;
                }

                if (!msgMid) continue;
                bubbleIndex++;
                if (bubbleIndex > 32) break;

                var rect = msg.getBoundingClientRect ? msg.getBoundingClientRect() : null;
                var inView = rect ? (rect.bottom >= -400 && rect.top <= (window.innerHeight || 900) + 400) : false;

                pushVideo({
                    kind: 'activate',
                    url: '',
                    docId: '',
                    mid: msgMid,
                    peerId: bMeta.peerId,
                    subIdx: bMeta.subIdx,
                    scrollTop: bMeta.scrollTop,
                    distFromBottom: bMeta.distFromBottom,
                    shared: bMeta.shared,
                    title: bTitle.slice(0, 100),
                    duration: bMeta.durBadge,
                    width: 0,
                    height: 0,
                    sizeBytes: bMeta.sizeBytes,
                    mimeType: 'video/mp4',
                    poster: bMeta.posterHttp,
                    inView: inView ? 1 : 0,
                    clientKind: (location.pathname.indexOf('/a') === 0) ? 'a' : ((location.pathname.indexOf('/k') === 0) ? 'k' : 'any')
                });
            }

            // Sort: active streams & in-view chat bubbles first
            results.sort(function(a, b) {
                var score = function(x) {
                    if (x.kind === 'stream' || x.kind === 'http') return x.mid ? 5 : 4;
                    if (x.kind === 'blob' || x.kind === 'mse') return 3;
                    return x.inView ? 2 : 1;
                };
                return score(b) - score(a);
            });

            return JSON.stringify({ videos: results.slice(0, 32) });
        })();
    """.trimIndent()

    /**
     * Ejecuta hooks + escáner dentro del WebView en la pestaña actual y devuelve los vídeos detectados.
     */
    suspend fun scanLiveWebView(
        webView: WebView,
        pageUrl: String,
        pageTitle: String,
        cookies: String,
        userAgent: String,
        tabId: String = ""
    ): List<DetectedWebVideoItem> = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<String>()
        runCatching {
            webView.evaluateJavascript(TELEGRAM_EARLY_HOOK_JS) {
                webView.evaluateJavascript(TELEGRAM_SCANNER_JS) { raw ->
                    deferred.complete(raw ?: "{}")
                }
            }
        }.onFailure {
            if (!deferred.isCompleted) deferred.complete("{}")
        }
        val rawResult = deferred.await()
        withContext(Dispatchers.Default) {
            parseScannedTelegramJson(
                rawEvalResult = rawResult,
                pageUrl = pageUrl,
                pageTitle = pageTitle,
                cookies = cookies,
                userAgent = userAgent,
                tabId = tabId
            )
        }
    }

    internal fun parseScannedTelegramJson(
        rawEvalResult: String?,
        pageUrl: String,
        pageTitle: String,
        cookies: String,
        userAgent: String,
        tabId: String = ""
    ): List<DetectedWebVideoItem> {
        val jsonStr = decodeEvaluateJavascriptString(rawEvalResult) ?: return emptyList()
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("videos") ?: return emptyList()
        val items = mutableListOf<DetectedWebVideoItem>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val kind = obj.optString("kind", "").trim().lowercase(Locale.ROOT)
            val rawUrl = obj.optString("url", "").trim()
            val mid = obj.optString("mid", "").trim()
            val title = obj.optString("title", "").trim().ifBlank {
                pageTitle.ifBlank { "Vídeo de Telegram" }
            }
            val duration = obj.optString("duration", "").trim()
            val width = obj.optInt("width", 0)
            val height = obj.optInt("height", 0)
            val sizeBytes = obj.optLong("sizeBytes", -1L)
            val mimeType = obj.optString("mimeType", "video/mp4").trim().ifBlank { "video/mp4" }
            val poster = obj.optString("poster", "").trim()
            val clientKind = obj.optString("clientKind", "any").trim()

            val resText = if (width > 0 && height > 0) "${width}x${height}" else ""
            val qualityShort = when {
                height > 0 -> "${height}p"
                kind == "stream" -> "Stream Telegram"
                kind == "mse" -> "MSE Telegram"
                kind == "blob" -> "Blob Telegram"
                kind == "activate" -> "Chat Telegram"
                else -> "MP4"
            }

            val peerId = obj.optString("peerId", "").trim()
            val subIdx = obj.optInt("subIdx", 0).coerceAtLeast(0)
            val scrollTop = obj.optInt("scrollTop", -1)
            val distFromBottom = obj.optInt("distFromBottom", -1)
            val shared = obj.optInt("shared", 0)

            val ext = WebPageVideoScanner.inferExtAndMime(rawUrl.ifBlank { title }, mimeType).first
            val downloadUrl = when (kind) {
                "http" -> rawUrl
                "stream" -> buildKuroTgUri(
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
                "blob" -> buildKuroTgUri(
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
                "mse" -> buildKuroTgUri(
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
                "activate" -> buildKuroTgUri(
                    hostMode = "activate",
                    params = mapOf(
                        "mid" to mid,
                        "kind" to clientKind,
                        "sub" to subIdx.toString(),
                        "peer" to peerId,
                        "st" to scrollTop.toString(),
                        "db" to distFromBottom.toString(),
                        "sh" to shared.toString(),
                        "idx" to i.toString(),
                        "size" to sizeBytes.toString(),
                        "mime" to mimeType,
                        "tab" to tabId
                    )
                )
                else -> ""
            }
            if (downloadUrl.isBlank()) continue

            val modeLabel = when (kind) {
                "stream" -> "Telegram Privado · ${ext.uppercase(Locale.ROOT)}"
                "mse" -> "Telegram MSE · MP4"
                "blob" -> "Telegram Buffer · ${ext.uppercase(Locale.ROOT)}"
                "activate" -> "Extraer vídeo del chat · ${ext.uppercase(Locale.ROOT)}"
                else -> if (height > 0) "${height}p · ${ext.uppercase(Locale.ROOT)}" else "Original · ${ext.uppercase(Locale.ROOT)}"
            }

            items.add(
                DetectedWebVideoItem(
                    id = "tg_vid_${i}_${mid.ifBlank { i.toString() }}",
                    title = title,
                    sourcePageUrl = pageUrl,
                    thumbnailUrl = poster,
                    durationText = duration,
                    options = listOf(
                        VideoQualityOption(
                            id = "tg_opt_$i",
                            label = if (resText.isNotBlank()) "$resText · $modeLabel" else modeLabel,
                            qualityLabel = qualityShort,
                            resolutionText = resText,
                            ext = ext,
                            mimeType = mimeType,
                            downloadUrl = downloadUrl,
                            referer = pageUrl,
                            userAgent = userAgent,
                            cookies = cookies,
                            fileSizeBytes = sizeBytes
                        )
                    )
                )
            )
        }
        return items
    }

    internal fun buildKuroTgUri(hostMode: String, params: Map<String, String>): String {
        val sb = StringBuilder("$SCHEME://$hostMode")
        var sep = '?'
        for ((k, v) in params) {
            if (v.isBlank()) continue
            sb.append(sep)
            sb.append(URLEncoder.encode(k, "UTF-8"))
            sb.append('=')
            sb.append(URLEncoder.encode(v, "UTF-8"))
            sep = '&'
        }
        return sb.toString()
    }

    private fun decodeEvaluateJavascriptString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val trimmed = raw.trim()
        return runCatching {
            if (trimmed.startsWith("\"")) {
                JSONTokener(trimmed).nextValue() as? String
            } else {
                trimmed
            }
        }.getOrNull()
    }

    // -------------------------------------------------------------------------
    // Live In-WebView Transfer & Muxing Engine
    // -------------------------------------------------------------------------

    data class TransferProgress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val statusText: String
    )

    private data class ActiveTransfer(
        val transferId: String,
        val videoFile: File,
        val audioFile: File,
        val writeLock: Any = Any(),
        var videoOut: BufferedOutputStream? = null,
        var videoRaf: RandomAccessFile? = null,
        var audioOut: BufferedOutputStream? = null,
        val videoBytes: AtomicLong = AtomicLong(0L),
        val audioBytes: AtomicLong = AtomicLong(0L),
        val totalBytes: AtomicLong = AtomicLong(-1L),
        val maxWrittenEnd: AtomicLong = AtomicLong(0L),
        val useRandomAccess: AtomicBoolean = AtomicBoolean(false),
        val lastActivityMs: AtomicLong = AtomicLong(System.currentTimeMillis()),
        var currentStatus: String = "Conectando con Telegram Web…",
        var videoMime: String = "video/mp4",
        var audioMime: String = "",
        val finished: AtomicBoolean = AtomicBoolean(false),
        val deferred: CompletableDeferred<Unit> = CompletableDeferred(),
        val isCancelled: () -> Boolean,
        val onProgress: (TransferProgress) -> Unit,
        var lastSpeedSampleMs: Long = System.currentTimeMillis(),
        var lastSpeedSampleBytes: Long = 0L,
        var smoothedSpeedBps: Long = 0L,
        var lastEmitMs: Long = 0L
    ) {
        fun closeStreamsQuietly() {
            synchronized(writeLock) {
                runCatching { videoOut?.flush() }
                runCatching { videoOut?.close() }
                videoOut = null
                runCatching { videoRaf?.close() }
                videoRaf = null
                runCatching { audioOut?.flush() }
                runCatching { audioOut?.close() }
                audioOut = null
            }
        }
    }

    private val activeTransfers = ConcurrentHashMap<String, ActiveTransfer>()

    class KuroTelegramJavascriptBridge {
        @JavascriptInterface
        fun onMeta(transferId: String, totalBytes: Long, videoMime: String, audioMime: String) {
            val t = activeTransfers[transferId] ?: return
            t.lastActivityMs.set(System.currentTimeMillis())
            if (totalBytes > 0L) {
                t.totalBytes.set(totalBytes)
            }
            if (videoMime.isNotBlank()) t.videoMime = videoMime
            if (audioMime.isNotBlank()) t.audioMime = audioMime
        }

        @JavascriptInterface
        fun onHeartbeat(transferId: String) {
            val t = activeTransfers[transferId] ?: return
            t.lastActivityMs.set(System.currentTimeMillis())
        }

        @JavascriptInterface
        fun onStatus(transferId: String, statusText: String) {
            val t = activeTransfers[transferId] ?: return
            t.lastActivityMs.set(System.currentTimeMillis())
            if (statusText.isNotBlank()) {
                t.currentStatus = statusText
                val done = t.videoBytes.get() + t.audioBytes.get()
                t.onProgress(
                    TransferProgress(
                        downloadedBytes = done,
                        totalBytes = t.totalBytes.get(),
                        speedBytesPerSec = t.smoothedSpeedBps,
                        statusText = statusText
                    )
                )
            }
        }

        @JavascriptInterface
        fun onChunk(transferId: String, kind: String, base64Data: String, totalHintBytes: Long) {
            val t = activeTransfers[transferId] ?: return
            if (t.finished.get() || t.isCancelled()) return
            t.lastActivityMs.set(System.currentTimeMillis())
            if (totalHintBytes > 0L) {
                t.totalBytes.set(totalHintBytes)
            }
            val decoded = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
            if (decoded.isEmpty()) return

            var doneNow = 0L
            synchronized(t.writeLock) {
                if (t.finished.get() || t.isCancelled()) return
                if (kind == "audio") {
                    if (t.audioOut == null) {
                        t.audioFile.parentFile?.mkdirs()
                        t.audioOut = BufferedOutputStream(FileOutputStream(t.audioFile, false), 262_144)
                    }
                    t.audioOut?.write(decoded)
                    t.audioBytes.addAndGet(decoded.size.toLong())
                } else {
                    if (t.videoOut == null) {
                        t.videoFile.parentFile?.mkdirs()
                        t.videoOut = BufferedOutputStream(FileOutputStream(t.videoFile, false), 262_144)
                    }
                    t.videoOut?.write(decoded)
                    t.videoBytes.addAndGet(decoded.size.toLong())
                }
                doneNow = t.videoBytes.get() + t.audioBytes.get()
            }

            val now = System.currentTimeMillis()
            val dt = now - t.lastSpeedSampleMs
            if (dt >= 350L) {
                val deltaBytes = (doneNow - t.lastSpeedSampleBytes).coerceAtLeast(0L)
                val instSpeed = (deltaBytes * 1000L) / dt.coerceAtLeast(1L)
                t.smoothedSpeedBps = if (t.smoothedSpeedBps <= 0L) instSpeed else (t.smoothedSpeedBps * 6 + instSpeed * 4) / 10
                t.lastSpeedSampleMs = now
                t.lastSpeedSampleBytes = doneNow
            }
            if (now - t.lastEmitMs >= 140L || (t.totalBytes.get() in 1L..doneNow)) {
                t.lastEmitMs = now
                t.onProgress(
                    TransferProgress(
                        downloadedBytes = doneNow,
                        totalBytes = t.totalBytes.get(),
                        speedBytesPerSec = t.smoothedSpeedBps,
                        statusText = t.currentStatus
                    )
                )
            }
        }

        @JavascriptInterface
        fun onChunkAtOffset(transferId: String, offsetBytes: Long, base64Data: String, totalHintBytes: Long) {
            val t = activeTransfers[transferId] ?: return
            if (t.finished.get() || t.isCancelled()) return
            if (offsetBytes < 0L || offsetBytes > 8L * 1024L * 1024L * 1024L) return
            t.lastActivityMs.set(System.currentTimeMillis())
            if (totalHintBytes > 0L) {
                t.totalBytes.set(totalHintBytes)
            }
            val decoded = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
            if (decoded.isEmpty()) return

            var doneNow = 0L
            synchronized(t.writeLock) {
                if (t.finished.get() || t.isCancelled()) return
                if (t.videoRaf == null) {
                    t.videoFile.parentFile?.mkdirs()
                    t.useRandomAccess.set(true)
                    val raf = RandomAccessFile(t.videoFile, "rw")
                    if (totalHintBytes > 0L && totalHintBytes <= 4L * 1024L * 1024L * 1024L && raf.length() < totalHintBytes) {
                        runCatching { raf.setLength(totalHintBytes) }
                    }
                    t.videoRaf = raf
                }
                val raf = t.videoRaf ?: return
                raf.seek(offsetBytes)
                raf.write(decoded)
                val endPos = offsetBytes + decoded.size.toLong()
                var prevMax = t.maxWrittenEnd.get()
                while (endPos > prevMax && !t.maxWrittenEnd.compareAndSet(prevMax, endPos)) {
                    prevMax = t.maxWrittenEnd.get()
                }
                val totalCap = t.totalBytes.get()
                val nextBytes = t.videoBytes.addAndGet(decoded.size.toLong())
                doneNow = if (totalCap > 0L) nextBytes.coerceAtMost(totalCap) else nextBytes
            }

            val now = System.currentTimeMillis()
            val dt = now - t.lastSpeedSampleMs
            if (dt >= 300L) {
                val deltaBytes = (doneNow - t.lastSpeedSampleBytes).coerceAtLeast(0L)
                val instSpeed = (deltaBytes * 1000L) / dt.coerceAtLeast(1L)
                t.smoothedSpeedBps = if (t.smoothedSpeedBps <= 0L) instSpeed else (t.smoothedSpeedBps * 5 + instSpeed * 5) / 10
                t.lastSpeedSampleMs = now
                t.lastSpeedSampleBytes = doneNow
            }
            if (now - t.lastEmitMs >= 120L || (t.totalBytes.get() in 1L..doneNow)) {
                t.lastEmitMs = now
                t.onProgress(
                    TransferProgress(
                        downloadedBytes = doneNow,
                        totalBytes = t.totalBytes.get(),
                        speedBytesPerSec = t.smoothedSpeedBps,
                        statusText = t.currentStatus
                    )
                )
            }
        }

        @JavascriptInterface
        fun onChunkAtOffset(transferId: String, offsetBytes: Long, base64Data: String, totalHintBytes: Long) {
            val t = activeTransfers[transferId] ?: return
            if (t.finished.get() || t.isCancelled()) return
            if (offsetBytes < 0L || offsetBytes > 8L * 1024L * 1024L * 1024L) return
            t.lastActivityMs.set(System.currentTimeMillis())
            if (totalHintBytes > 0L) {
                t.totalBytes.set(totalHintBytes)
            }
            val decoded = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
            if (decoded.isEmpty()) return

            var doneNow = 0L
            synchronized(t.writeLock) {
                if (t.finished.get() || t.isCancelled()) return
                if (t.videoRaf == null) {
                    t.videoFile.parentFile?.mkdirs()
                    t.useRandomAccess.set(true)
                    val raf = RandomAccessFile(t.videoFile, "rw")
                    if (totalHintBytes > 0L && totalHintBytes <= 4L * 1024L * 1024L * 1024L && raf.length() < totalHintBytes) {
                        runCatching { raf.setLength(totalHintBytes) }
                    }
                    t.videoRaf = raf
                }
                val raf = t.videoRaf ?: return
                raf.seek(offsetBytes)
                raf.write(decoded)
                val endPos = offsetBytes + decoded.size.toLong()
                var prevMax = t.maxWrittenEnd.get()
                while (endPos > prevMax && !t.maxWrittenEnd.compareAndSet(prevMax, endPos)) {
                    prevMax = t.maxWrittenEnd.get()
                }
                val totalCap = t.totalBytes.get()
                val nextBytes = t.videoBytes.addAndGet(decoded.size.toLong())
                doneNow = if (totalCap > 0L) nextBytes.coerceAtMost(totalCap) else nextBytes
            }

            val now = System.currentTimeMillis()
            val dt = now - t.lastSpeedSampleMs
            if (dt >= 300L) {
                val deltaBytes = (doneNow - t.lastSpeedSampleBytes).coerceAtLeast(0L)
                val instSpeed = (deltaBytes * 1000L) / dt.coerceAtLeast(1L)
                t.smoothedSpeedBps = if (t.smoothedSpeedBps <= 0L) instSpeed else (t.smoothedSpeedBps * 5 + instSpeed * 5) / 10
                t.lastSpeedSampleMs = now
                t.lastSpeedSampleBytes = doneNow
            }
            if (now - t.lastEmitMs >= 120L || (t.totalBytes.get() in 1L..doneNow)) {
                t.lastEmitMs = now
                t.onProgress(
                    TransferProgress(
                        downloadedBytes = doneNow,
                        totalBytes = t.totalBytes.get(),
                        speedBytesPerSec = t.smoothedSpeedBps,
                        statusText = t.currentStatus
                    )
                )
            }
        }

        @JavascriptInterface
        fun onComplete(transferId: String) {
            val t = activeTransfers[transferId] ?: return
            if (!t.finished.compareAndSet(false, true)) return
            t.closeStreamsQuietly()
            if (!t.deferred.isCompleted) {
                t.deferred.complete(Unit)
            }
        }

        @JavascriptInterface
        fun onError(transferId: String, message: String) {
            val t = activeTransfers[transferId] ?: return
            if (!t.finished.compareAndSet(false, true)) return
            t.closeStreamsQuietly()
            if (!t.deferred.isCompleted) {
                t.deferred.completeExceptionally(
                    IOException(message.ifBlank { "Error al transferir vídeo desde Telegram Web." })
                )
            }
        }
    }

    fun createJavascriptBridge(): Any = KuroTelegramJavascriptBridge()

    suspend fun downloadFromLiveWebView(
        context: Context,
        kuroTgUrl: String,
        destFile: File,
        isCancelled: () -> Boolean,
        onProgress: (TransferProgress) -> Unit
    ): FastDownloadResult = withContext(Dispatchers.IO) {
        val uri = Uri.parse(kuroTgUrl)
        val tabParam = uri.getQueryParameter("tab").orEmpty()
        val wv = getLiveTelegramWebView(tabParam)
            ?: throw IOException("Abre la pestaña del Navegador Web en Telegram antes de descargar.")

        val mode = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val srcParam = uri.getQueryParameter("src").orEmpty()
        val blobParam = uri.getQueryParameter("blobUrl").orEmpty()
        val midParam = uri.getQueryParameter("mid").orEmpty()
        val clientKindParam = uri.getQueryParameter("kind").orEmpty().ifBlank { "any" }
        val subIdxParam = uri.getQueryParameter("sub")?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val peerParam = uri.getQueryParameter("peer").orEmpty()
        val scrollTopParam = uri.getQueryParameter("st")?.toIntOrNull() ?: -1
        val distFromBottomParam = uri.getQueryParameter("db")?.toIntOrNull() ?: -1
        val sharedParam = uri.getQueryParameter("sh")?.toIntOrNull() ?: 0
        val expectedSize = uri.getQueryParameter("size")?.toLongOrNull() ?: -1L
        val mimeHint = uri.getQueryParameter("mime").orEmpty().ifBlank { "video/mp4" }

        val transferId = "tg_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val stageVideoFile = File(destFile.parentFile, "${destFile.name}.tgv.tmp")
        val stageAudioFile = File(destFile.parentFile, "${destFile.name}.tga.tmp")
        runCatching { stageVideoFile.delete() }
        runCatching { stageAudioFile.delete() }

        val transfer = ActiveTransfer(
            transferId = transferId,
            videoFile = stageVideoFile,
            audioFile = stageAudioFile,
            totalBytes = AtomicLong(expectedSize),
            videoMime = mimeHint,
            isCancelled = isCancelled,
            onProgress = onProgress
        )
        activeTransfers[transferId] = transfer

        val watchdogJob = launch {
            while (!transfer.deferred.isCompleted) {
                delay(250L)
                if (isCancelled()) {
                    mainHandler.post {
                        runCatching {
                            wv.evaluateJavascript("window.__kuroTgAbort && window.__kuroTgAbort(${JSONObject.quote(transferId)});", null)
                        }
                    }
                    if (!transfer.deferred.isCompleted) {
                        transfer.deferred.completeExceptionally(CancellationException("Descarga cancelada"))
                    }
                    break
                }
                val idleMs = System.currentTimeMillis() - transfer.lastActivityMs.get()
                if (idleMs > INACTIVITY_TIMEOUT_MS) {
                    mainHandler.post {
                        runCatching {
                            wv.evaluateJavascript("window.__kuroTgAbort && window.__kuroTgAbort(${JSONObject.quote(transferId)});", null)
                        }
                    }
                    if (!transfer.deferred.isCompleted) {
                        transfer.deferred.completeExceptionally(
                            IOException("Tiempo de espera agotado al recibir el vídeo desde Telegram Web. Prueba reproducirlo unos segundos.")
                        )
                    }
                    break
                }
            }
        }

        try {
            val js = buildTransferJs(
                transferId = transferId,
                mode = mode,
                streamUrl = srcParam,
                blobUrl = blobParam,
                mid = midParam,
                clientKind = clientKindParam,
                subIdx = subIdxParam,
                peerId = peerParam,
                scrollTop = scrollTopParam,
                distFromBottom = distFromBottomParam,
                shared = sharedParam == 1,
                expectedSize = expectedSize
            )
            withContext(Dispatchers.Main) {
                wv.evaluateJavascript(TELEGRAM_EARLY_HOOK_JS) {
                    wv.evaluateJavascript(js, null)
                }
            }

            transfer.deferred.await()
            watchdogJob.cancel()
            transfer.closeStreamsQuietly()

            if (isCancelled()) throw CancellationException("Descarga cancelada")
            if (!stageVideoFile.exists() || stageVideoFile.length() <= 0L) {
                throw IOException("Telegram Web no devolvió datos de vídeo reproducibles. Toca el vídeo para iniciarlo e inténtalo de nuevo.")
            }
            if (transfer.useRandomAccess.get()) {
                val maxEnd = transfer.maxWrittenEnd.get()
                if (maxEnd <= 0L) {
                    throw IOException("Telegram Web no devolvió bytes válidos del vídeo.")
                }
                if (stageVideoFile.length() > maxEnd) {
                    runCatching {
                        RandomAccessFile(stageVideoFile, "rw").use { it.setLength(maxEnd) }
                    }
                }
            }

            val finalFile: File
            val finalMime: String
            if (stageAudioFile.exists() && stageAudioFile.length() > 1024L) {
                onProgress(
                    TransferProgress(
                        downloadedBytes = stageVideoFile.length() + stageAudioFile.length(),
                        totalBytes = stageVideoFile.length() + stageAudioFile.length(),
                        speedBytesPerSec = 0L,
                        statusText = "Combinando vídeo y audio de Telegram en MP4…"
                    )
                )
                finalFile = DashMediaMuxer.muxVideoAndAudioToMp4(
                    context = context,
                    videoFile = stageVideoFile,
                    audioFile = stageAudioFile,
                    outputFile = destFile,
                    isCancelled = isCancelled
                )
                finalMime = if (finalFile.extension.equals("webm", true)) "video/webm" else "video/mp4"
            } else {
                val detectedExt = detectContainerExtension(stageVideoFile, transfer.videoMime)
                val targetOut = if (detectedExt != destFile.extension && detectedExt.isNotBlank()) {
                    File(destFile.parentFile, "${destFile.nameWithoutExtension}.$detectedExt")
                } else destFile
                if (targetOut.exists()) targetOut.delete()
                if (!stageVideoFile.renameTo(targetOut)) {
                    stageVideoFile.copyTo(targetOut, overwrite = true)
                    stageVideoFile.delete()
                }
                finalFile = targetOut
                finalMime = when (finalFile.extension.lowercase(Locale.ROOT)) {
                    "webm" -> "video/webm"
                    "mkv" -> "video/x-matroska"
                    "mov" -> "video/quicktime"
                    else -> "video/mp4"
                }
            }

            FastDownloadResult(
                file = finalFile,
                filename = finalFile.name,
                mimeType = finalMime,
                byteCount = finalFile.length(),
                usedMultiStream = false,
                peakSpeedBytesPerSec = transfer.smoothedSpeedBps
            )
        } finally {
            watchdogJob.cancel()
            transfer.closeStreamsQuietly()
            activeTransfers.remove(transferId)
            runCatching { stageVideoFile.delete() }
            runCatching { stageAudioFile.delete() }
        }
    }

    private fun detectContainerExtension(file: File, mimeHint: String): String {
        val head = ByteArray(16)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        if (n >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()) {
            return if (mimeHint.contains("matroska", true)) "mkv" else "webm"
        }
        if (n >= 12 && head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()) {
            val brand = String(head, 8, 4, Charsets.US_ASCII)
            return if (brand.equals("qt  ", true)) "mov" else "mp4"
        }
        return when {
            mimeHint.contains("webm", true) -> "webm"
            mimeHint.contains("matroska", true) -> "mkv"
            mimeHint.contains("quicktime", true) -> "mov"
            else -> "mp4"
        }
    }

    internal fun buildTransferJs(
        transferId: String,
        mode: String,
        streamUrl: String,
        blobUrl: String,
        mid: String,
        clientKind: String,
        subIdx: Int = 0,
        peerId: String = "",
        scrollTop: Int = -1,
        distFromBottom: Int = -1,
        shared: Boolean = false,
        expectedSize: Long = -1L
    ): String {
        val cfgJson = JSONObject().apply {
            put("transferId", transferId)
            put("mode", mode)
            put("streamUrl", streamUrl)
            put("blobUrl", blobUrl)
            put("mid", mid)
            put("clientKind", clientKind)
            put("subIdx", subIdx)
            put("peerId", peerId)
            put("scrollTop", scrollTop)
            put("distFromBottom", distFromBottom)
            put("shared", shared)
            put("expectedSize", expectedSize)
            put("chunkBytes", STREAM_CHUNK_BYTES)
        }.toString()

        return """
            (function() {
                var cfg = $cfgJson;
                var bridge = window.$JS_BRIDGE_NAME;
                if (!bridge) return;

                window.__kuroTgAborted = window.__kuroTgAborted || Object.create(null);
                window.__kuroTgControllers = window.__kuroTgControllers || Object.create(null);
                window.__kuroTgAbort = function(id) {
                    window.__kuroTgAborted[id] = true;
                    try {
                        var c = window.__kuroTgControllers[id];
                        if (c && typeof c.abort === 'function') c.abort();
                    } catch (_) {}
                };

                function isAborted() {
                    return !!window.__kuroTgAborted[cfg.transferId];
                }

                var B64_CHARS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
                function uint8ToBase64Sync(u8) {
                    var len = u8.length;
                    var out = '';
                    var i = 0;
                    for (; i + 2 < len; i += 3) {
                        var n = (u8[i] << 16) | (u8[i + 1] << 8) | u8[i + 2];
                        out += B64_CHARS[(n >> 18) & 63] +
                               B64_CHARS[(n >> 12) & 63] +
                               B64_CHARS[(n >> 6) & 63] +
                               B64_CHARS[n & 63];
                    }
                    if (i < len) {
                        var rem = u8[i] << 16;
                        if (i + 1 < len) rem |= (u8[i + 1] << 8);
                        out += B64_CHARS[(rem >> 18) & 63] +
                               B64_CHARS[(rem >> 12) & 63] +
                               ((i + 1 < len) ? B64_CHARS[(rem >> 6) & 63] : '=') +
                               '=';
                    }
                    return out;
                }

                function uint8ToBase64Fast(u8) {
                    if (typeof FileReader !== 'function' || typeof Blob !== 'function' || u8.byteLength < 16384) {
                        return Promise.resolve(uint8ToBase64Sync(u8));
                    }
                    return new Promise(function(resolve) {
                        try {
                            var fr = new FileReader();
                            fr.onloadend = function() {
                                var res = fr.result || '';
                                var comma = res.indexOf(',');
                                resolve(comma >= 0 ? res.slice(comma + 1) : uint8ToBase64Sync(u8));
                            };
                            fr.onerror = function() { resolve(uint8ToBase64Sync(u8)); };
                            fr.readAsDataURL(new Blob([u8]));
                        } catch (_) {
                            resolve(uint8ToBase64Sync(u8));
                        }
                    });
                }

                async function sendUint8InPieces(kind, u8, totalHint) {
                    var piece = cfg.chunkBytes || 1048576;
                    for (var off = 0; off < u8.byteLength; off += piece) {
                        if (isAborted()) return false;
                        var end = Math.min(u8.byteLength, off + piece);
                        var sub = u8.subarray(off, end);
                        var b64 = await uint8ToBase64Fast(sub);
                        if (isAborted()) return false;
                        bridge.onChunk(cfg.transferId, kind, b64, totalHint || -1);
                    }
                    return true;
                }

                async function sendUint8AtOffset(offsetBase, u8, totalHint) {
                    var piece = cfg.chunkBytes || 1048576;
                    for (var off = 0; off < u8.byteLength; off += piece) {
                        if (isAborted()) return false;
                        var end = Math.min(u8.byteLength, off + piece);
                        var sub = u8.subarray(off, end);
                        var b64 = await uint8ToBase64Fast(sub);
                        if (isAborted()) return false;
                        if (bridge.onChunkAtOffset) {
                            bridge.onChunkAtOffset(cfg.transferId, offsetBase + off, b64, totalHint || -1);
                        } else {
                            bridge.onChunk(cfg.transferId, 'video', b64, totalHint || -1);
                        }
                    }
                    return true;
                }

                function parseContentRangeTotal(headerVal) {
                    if (!headerVal) return -1;
                    var m = String(headerVal).match(/bytes\s+(\d+)-(\d+)\/(\d+|\*)/i);
                    if (!m) return -1;
                    return (m[3] && m[3] !== '*') ? (parseInt(m[3], 10) || -1) : -1;
                }

                function parseContentRangeEnd(headerVal) {
                    if (!headerVal) return -1;
                    var m = String(headerVal).match(/bytes\s+(\d+)-(\d+)\//i);
                    if (!m) return -1;
                    var e = parseInt(m[2], 10);
                    return isFinite(e) ? e : -1;
                }

                function parseStreamTotalFromUrl(url) {
                    try {
                        var idx = url.indexOf('/stream/');
                        if (idx !== -1) {
                            var raw = decodeURIComponent(url.slice(idx + 8).split('?')[0]);
                            var obj = JSON.parse(raw);
                            if (obj && obj.size) return Number(obj.size) || -1;
                        }
                        var u = new URL(url, location.href);
                        var fs = parseInt(u.searchParams.get('fileSize') || '0', 10);
                        if (fs > 0) return fs;
                    } catch (_) {}
                    return -1;
                }

                async function fetchRangeWithRetry(url, startByte, endByte, sig) {
                    var lastErr = null;
                    for (var attempt = 0; attempt < 4; attempt++) {
                        if (isAborted()) return null;
                        try {
                            if (bridge.onHeartbeat) bridge.onHeartbeat(cfg.transferId);
                            var r = await fetch(url, {
                                credentials: 'include',
                                headers: { 'Range': 'bytes=' + startByte + '-' + endByte },
                                signal: sig
                            });
                            if (r.status === 416) {
                                return { eof: true, bytes: new Uint8Array(0), cr: '', status: 416 };
                            }
                            if (!r.ok && r.status !== 206) {
                                if ((r.status === 429 || r.status >= 500 || r.status === 408) && attempt < 3) {
                                    await new Promise(function(res) { setTimeout(res, 250 * (attempt + 1)); });
                                    continue;
                                }
                                throw new Error('Error de bloque en Telegram (' + r.status + ').');
                            }
                            var bytes = new Uint8Array(await r.arrayBuffer());
                            if (bridge.onHeartbeat) bridge.onHeartbeat(cfg.transferId);
                            return {
                                eof: false,
                                bytes: bytes,
                                cr: r.headers.get('Content-Range') || '',
                                status: r.status
                            };
                        } catch (e) {
                            if (isAborted()) return null;
                            lastErr = e;
                            if (attempt < 3) {
                                await new Promise(function(res) { setTimeout(res, 280 * (attempt + 1)); });
                            }
                        }
                    }
                    throw lastErr || new Error('No se pudo leer bloque de Telegram.');
                }

                async function streamHttpOrServiceWorker(url) {
                    if (!url) throw new Error('URL de flujo vacía.');
                    bridge.onStatus(cfg.transferId, 'Conectando con el flujo descifrado de Telegram…');
                    try {
                        if (navigator.serviceWorker && navigator.serviceWorker.ready) {
                            await Promise.race([
                                navigator.serviceWorker.ready,
                                new Promise(function(r) { setTimeout(r, 2000); })
                            ]);
                        }
                    } catch (_) {}

                    var controller = (typeof AbortController !== 'undefined') ? new AbortController() : null;
                    if (controller) window.__kuroTgControllers[cfg.transferId] = controller;
                    var sig = controller ? controller.signal : undefined;

                    var knownTotal = parseStreamTotalFromUrl(url);
                    if (knownTotal <= 0 && cfg.expectedSize > 0) knownTotal = Number(cfg.expectedSize) || -1;
                    if (knownTotal > 0) bridge.onMeta(cfg.transferId, knownTotal, 'video/mp4', '');

                    var RANGE_STEP = 524288; // 512 KB MTProto-aligned first probe for fast TTFF
                    var firstResp = null;
                    try {
                        firstResp = await fetch(url, {
                            credentials: 'include',
                            headers: { 'Range': 'bytes=0-' + (RANGE_STEP - 1) },
                            signal: sig
                        });
                    } catch (e) {
                        if (isAborted()) return;
                        firstResp = await fetch(url, { credentials: 'include', signal: sig });
                    }

                    if (!firstResp || (!firstResp.ok && firstResp.status !== 206)) {
                        if (firstResp && firstResp.status === 416) {
                            firstResp = await fetch(url, { credentials: 'include', signal: sig });
                        }
                        if (!firstResp || (!firstResp.ok && firstResp.status !== 206)) {
                            throw new Error('Telegram Web rechazó el stream (' + (firstResp ? firstResp.status : 'sin respuesta') + ').');
                        }
                    }

                    var cType = (firstResp.headers && firstResp.headers.get('Content-Type')) || '';
                    if (cType.toLowerCase().indexOf('text/html') !== -1) {
                        throw new Error('El Service Worker de Telegram aún no está activo. Recarga Telegram Web o reproduce 1 segundo del vídeo.');
                    }

                    if (firstResp.status === 206) {
                        var canUseOffset = !!bridge.onChunkAtOffset;
                        var cr = firstResp.headers.get('Content-Range') || '';
                        var crTotal = parseContentRangeTotal(cr);
                        if (crTotal > 0) knownTotal = crTotal;
                        if (knownTotal > 0) bridge.onMeta(cfg.transferId, knownTotal, cType || 'video/mp4', '');
                        bridge.onStatus(cfg.transferId, 'Descarga turbo paralela desde Telegram…');

                        var firstBuf = new Uint8Array(await firstResp.arrayBuffer());
                        if (firstBuf.byteLength === 0) throw new Error('Primer bloque de vídeo vacío.');
                        if (canUseOffset) {
                            if (!(await sendUint8AtOffset(0, firstBuf, knownTotal))) return;
                        } else {
                            if (!(await sendUint8InPieces('video', firstBuf, knownTotal))) return;
                        }

                        var rangeEnd = parseContentRangeEnd(cr);
                        var firstEndOffset = (rangeEnd >= 0) ? (rangeEnd + 1) : firstBuf.byteLength;

                        if (knownTotal > firstEndOffset) {
                            var totalRemaining = knownTotal - firstEndOffset;
                            var isTgSw = (url.indexOf('/stream/') !== -1 || url.indexOf('/progressive/') !== -1);
                            // Use 512 KB for smaller files or when SW caps responses; 1 MB MTProto-aligned for big files (> 6 MB)
                            var blockSize = (totalRemaining > 6 * 1024 * 1024) ? 1048576 : 524288;
                            var ranges = [];
                            for (var off = firstEndOffset; off < knownTotal; off += blockSize) {
                                ranges.push({
                                    start: off,
                                    end: Math.min(knownTotal - 1, off + blockSize - 1)
                                });
                            }
                            var concurrency = isTgSw
                                ? (totalRemaining > 2 * 1024 * 1024 ? 6 : 4)
                                : 8;
                            var nextToFetch = 0;
                            var fatalErr = null;
                            var nextToFlush = 0;
                            var completedSlots = Object.create(null);

                            var flushOrdered = async function() {
                                while (completedSlots[nextToFlush]) {
                                    var entry = completedSlots[nextToFlush];
                                    delete completedSlots[nextToFlush];
                                    nextToFlush++;
                                    if (entry.eof) return true;
                                    if (entry.bytes && entry.bytes.byteLength > 0) {
                                        if (!(await sendUint8InPieces('video', entry.bytes, knownTotal))) {
                                            return false;
                                        }
                                    }
                                }
                                return true;
                            };

                            var fetchFullSlot = async function(rg) {
                                var cursor = rg.start;
                                var pieces = [];
                                var emptyTries = 0;
                                while (cursor <= rg.end && !isAborted()) {
                                    var res = await fetchRangeWithRetry(url, cursor, rg.end, sig);
                                    if (!res || isAborted()) return null;
                                    if (res.eof || res.bytes.byteLength === 0) {
                                        emptyTries++;
                                        if (emptyTries >= 2) break;
                                        continue;
                                    }
                                    emptyTries = 0;
                                    if (canUseOffset) {
                                        if (!(await sendUint8AtOffset(cursor, res.bytes, knownTotal))) return null;
                                    } else {
                                        pieces.push(res.bytes);
                                    }
                                    var subEnd = parseContentRangeEnd(res.cr);
                                    var nextCursor = (subEnd >= cursor) ? (subEnd + 1) : (cursor + res.bytes.byteLength);
                                    if (nextCursor <= cursor) break;
                                    cursor = nextCursor;
                                    if (res.status === 200) break;
                                }
                                if (canUseOffset) return { eof: false, bytes: null };
                                if (pieces.length === 1) return { eof: false, bytes: pieces[0] };
                                var totalLen = 0;
                                for (var pi = 0; pi < pieces.length; pi++) totalLen += pieces[pi].byteLength;
                                var joined = new Uint8Array(totalLen);
                                var jp = 0;
                                for (var pj = 0; pj < pieces.length; pj++) {
                                    joined.set(pieces[pj], jp);
                                    jp += pieces[pj].byteLength;
                                }
                                return { eof: false, bytes: joined };
                            };

                            var worker = async function() {
                                while (!isAborted() && !fatalErr) {
                                    var slot = nextToFetch++;
                                    if (slot >= ranges.length) break;
                                    var rg = ranges[slot];
                                    try {
                                        var slotRes = await fetchFullSlot(rg);
                                        if (!slotRes || isAborted()) break;
                                        if (!canUseOffset) {
                                            completedSlots[slot] = slotRes;
                                            await flushOrdered();
                                        }
                                    } catch (we) {
                                        fatalErr = we;
                                        break;
                                    }
                                }
                            };

                            var workers = [];
                            var spawnCount = Math.min(concurrency, ranges.length);
                            for (var wi = 0; wi < spawnCount; wi++) workers.push(worker());
                            await Promise.all(workers);
                            if (isAborted()) return;
                            if (fatalErr) throw fatalErr;
                            if (!canUseOffset) await flushOrdered();
                        } else if (knownTotal <= 0) {
                            var seqOffset = firstEndOffset;
                            var emptyRetries = 0;
                            while (!isAborted()) {
                                var seqRes = await fetchRangeWithRetry(url, seqOffset, seqOffset + RANGE_STEP - 1, sig);
                                if (!seqRes || isAborted()) return;
                                if (seqRes.eof) break;
                                if (seqRes.bytes.byteLength === 0) {
                                    emptyRetries++;
                                    if (emptyRetries >= 2) break;
                                    continue;
                                }
                                emptyRetries = 0;
                                var subTotal = parseContentRangeTotal(seqRes.cr);
                                if (subTotal > 0) knownTotal = subTotal;
                                if (canUseOffset) {
                                    if (!(await sendUint8AtOffset(seqOffset, seqRes.bytes, knownTotal))) return;
                                } else {
                                    if (!(await sendUint8InPieces('video', seqRes.bytes, knownTotal))) return;
                                }
                                var subEnd = parseContentRangeEnd(seqRes.cr);
                                seqOffset = (subEnd >= seqOffset) ? (subEnd + 1) : (seqOffset + seqRes.bytes.byteLength);
                                if (seqRes.status === 200) break;
                            }
                        }

                        bridge.onComplete(cfg.transferId);
                        return;
                    }

                    // HTTP 200 full stream via ReadableStream
                    var cLen = parseInt((firstResp.headers && firstResp.headers.get('Content-Length')) || '0', 10);
                    if (cLen > 0) knownTotal = cLen;
                    if (knownTotal > 0) bridge.onMeta(cfg.transferId, knownTotal, cType || 'video/mp4', '');
                    bridge.onStatus(cfg.transferId, 'Descargando flujo continuo de Telegram…');

                    if (firstResp.body && typeof firstResp.body.getReader === 'function') {
                        var reader = firstResp.body.getReader();
                        var acc = [];
                        var accLen = 0;
                        var TARGET = cfg.chunkBytes || 1048576;
                        while (true) {
                            if (isAborted()) {
                                try { await reader.cancel(); } catch (_) {}
                                return;
                            }
                            var step = await reader.read();
                            if (step.done) break;
                            if (step.value && step.value.byteLength > 0) {
                                acc.push(step.value);
                                accLen += step.value.byteLength;
                                if (accLen >= TARGET) {
                                    var merged = new Uint8Array(accLen);
                                    var pos = 0;
                                    for (var i = 0; i < acc.length; i++) {
                                        merged.set(acc[i], pos);
                                        pos += acc[i].byteLength;
                                    }
                                    acc = [];
                                    accLen = 0;
                                    if (!(await sendUint8InPieces('video', merged, knownTotal))) return;
                                }
                            }
                        }
                        if (accLen > 0 && !isAborted()) {
                            var tail = new Uint8Array(accLen);
                            var tPos = 0;
                            for (var j = 0; j < acc.length; j++) {
                                tail.set(acc[j], tPos);
                                tPos += acc[j].byteLength;
                            }
                            await sendUint8InPieces('video', tail, knownTotal);
                        }
                        bridge.onComplete(cfg.transferId);
                    } else {
                        var fullBuf = new Uint8Array(await firstResp.arrayBuffer());
                        if (!(await sendUint8InPieces('video', fullBuf, fullBuf.byteLength))) return;
                        bridge.onComplete(cfg.transferId);
                    }
                }

                async function streamBlob(bUrl) {
                    var hooks = window.__kuroTgHooks || {};
                    var entry = hooks.blobMap ? hooks.blobMap[bUrl] : null;
                    var blob = entry ? entry.blob : null;
                    if (!blob) {
                        var resp = await fetch(bUrl);
                        blob = await resp.blob();
                    }
                    if (!blob || blob.size <= 0) throw new Error('El buffer Blob de Telegram está vacío.');
                    bridge.onMeta(cfg.transferId, blob.size, blob.type || 'video/mp4', '');
                    bridge.onStatus(cfg.transferId, 'Extrayendo vídeo desde memoria de Telegram…');
                    var step = 1048576;
                    for (var off = 0; off < blob.size; off += step) {
                        if (isAborted()) return;
                        var sliceBuf = new Uint8Array(await blob.slice(off, Math.min(blob.size, off + step)).arrayBuffer());
                        if (!(await sendUint8InPieces('video', sliceBuf, blob.size))) return;
                    }
                    bridge.onComplete(cfg.transferId);
                }

                async function streamMse(bUrl, activeVideoEl) {
                    var hooks = window.__kuroTgHooks || {};
                    var rec = hooks.msByUrl ? hooks.msByUrl[bUrl] : null;
                    if (!rec) throw new Error('No se encontró el búfer MediaSource en la sesión.');
                    rec.activeTransfer = true;
                    try {
                        bridge.onMeta(cfg.transferId, rec.bytes || -1, rec.vMime || 'video/mp4', rec.aMime || '');
                        bridge.onStatus(cfg.transferId, 'Capturando flujo MediaSource de Telegram…');

                        var sentV = 0;
                        var sentA = 0;
                        var flushNew = async function() {
                            var expected = Math.max(rec.bytes || 0, rec.vBytes + rec.aBytes);
                            while (sentV < rec.vChunks.length) {
                                if (isAborted()) return false;
                                var c = rec.vChunks[sentV++];
                                if (!(await sendUint8InPieces('video', c, expected))) return false;
                            }
                            while (sentA < rec.aChunks.length) {
                                if (isAborted()) return false;
                                var ca = rec.aChunks[sentA++];
                                if (!(await sendUint8InPieces('audio', ca, expected))) return false;
                            }
                            return true;
                        };

                        if (!(await flushNew())) return;

                        var vEl = activeVideoEl;
                        if (!vEl) {
                            var vids = document.querySelectorAll('video');
                            for (var i = 0; i < vids.length; i++) {
                                if (vids[i].currentSrc === bUrl || vids[i].src === bUrl) {
                                    vEl = vids[i];
                                    break;
                                }
                            }
                        }

                        var startAt = Date.now();
                        var lastSeekAt = 0;
                        while (!rec.ended && (Date.now() - startAt) < 90000) {
                            if (isAborted()) return;
                            await new Promise(function(r) { setTimeout(r, 180); });
                            if (!(await flushNew())) return;

                            var idle = Date.now() - (rec.lastAppendAt || 0);
                            var dur = (vEl && isFinite(vEl.duration) && vEl.duration > 0) ? vEl.duration : 0;
                            var bufEnd = 0;
                            if (vEl && vEl.buffered && vEl.buffered.length > 0) {
                                bufEnd = vEl.buffered.end(vEl.buffered.length - 1);
                            }
                            if (dur > 0 && bufEnd >= (dur - 0.6) && idle > 700) break;
                            if (vEl && dur > 0 && bufEnd < (dur - 0.6) && idle > 550 && (Date.now() - lastSeekAt) > 750) {
                                try {
                                    vEl.muted = true;
                                    vEl.currentTime = Math.min(dur - 0.25, bufEnd + 0.5);
                                    if (vEl.paused) vEl.play().catch(function(){});
                                    lastSeekAt = Date.now();
                                } catch (_) {}
                            }
                            if (sentV > 0 && idle > 2600) break;
                        }

                        await flushNew();
                        if (sentV === 0 && rec.vBytes === 0) {
                            throw new Error('Telegram Web todavía no ha cargado segmentos del vídeo. Reproduce unos segundos y reintenta.');
                        }
                        bridge.onComplete(cfg.transferId);
                    } finally {
                        rec.activeTransfer = false;
                    }
                }

                function findMessageNode(mid) {
                    if (!mid) return null;
                    if (mid.indexOf('post:') === 0) {
                        var dp = mid.slice(5);
                        return document.querySelector('[data-post="' + CSS.escape(dp) + '"]');
                    }
                    var matches = document.querySelectorAll(
                        '[data-mid="' + CSS.escape(mid) + '"], ' +
                        '[data-message-id="' + CSS.escape(mid) + '"]'
                    );
                    for (var i = 0; i < matches.length; i++) {
                        if (!matches[i].closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) {
                            return matches[i];
                        }
                    }
                    return document.getElementById('message' + mid) ||
                        document.getElementById('message-' + mid);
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
                        if (el.closest && el.closest('.media-viewer-whole, #MediaViewer, .MediaViewer')) continue;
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
                    return { min: minNum, max: maxNum, ascending: ascending };
                }

                async function scrollUntilMessageMounted(mid) {
                    var existing = findMessageNode(mid);
                    if (existing) return existing;
                    if (cfg.peerId) {
                        var curHash = String(location.hash || '').split('?')[0].replace(/^#/, '');
                        if (cfg.peerId.indexOf('-') === 0 || /^\d+$/.test(cfg.peerId)) {
                            if (curHash && curHash !== cfg.peerId && (location.hash || '').indexOf(cfg.peerId) === -1) {
                                // Only navigate hash if we were still on web.telegram.org
                            }
                        }
                    }
                    var targetNum = parseFloat(mid);
                    var sc = findTelegramScrollContainer(!!cfg.shared);
                    if (!sc) return findMessageNode(mid);

                    bridge.onStatus(cfg.transferId, 'Localizando vídeo en el historial de Telegram…');

                    // Quick approximate jump if we saved a scroll anchor
                    if (cfg.distFromBottom >= 0 && !cfg.shared) {
                        var approxTop = Math.max(0, (sc.scrollHeight - sc.clientHeight) - cfg.distFromBottom);
                        if (Math.abs((sc.scrollTop || 0) - approxTop) > sc.clientHeight) {
                            sc.scrollTop = approxTop;
                            await new Promise(function(r) { setTimeout(r, 140); });
                            var hit1 = findMessageNode(mid);
                            if (hit1) return hit1;
                        }
                    } else if (cfg.scrollTop >= 0) {
                        if (Math.abs((sc.scrollTop || 0) - cfg.scrollTop) > sc.clientHeight) {
                            sc.scrollTop = Math.min(Math.max(0, sc.scrollHeight - sc.clientHeight), cfg.scrollTop);
                            await new Promise(function(r) { setTimeout(r, 140); });
                            var hit2 = findMessageNode(mid);
                            if (hit2) return hit2;
                        }
                    }

                    var lastTop = -1;
                    for (var step = 0; step < 28; step++) {
                        if (isAborted()) return null;
                        if (bridge.onHeartbeat) bridge.onHeartbeat(cfg.transferId);
                        var node = findMessageNode(mid);
                        if (node) return node;

                        var bounds = measureMountedMidBounds(sc);
                        var delta = Math.max(260, Math.round((sc.clientHeight || 600) * 0.78));
                        var dir = 0;
                        if (bounds && isFinite(targetNum)) {
                            if (targetNum < bounds.min) {
                                dir = bounds.ascending ? -1 : 1;
                            } else if (targetNum > bounds.max) {
                                dir = bounds.ascending ? 1 : -1;
                            }
                        }
                        if (dir === 0) {
                            dir = cfg.shared ? 1 : -1;
                        }

                        var maxScroll = Math.max(0, sc.scrollHeight - sc.clientHeight);
                        var curTop = sc.scrollTop || 0;
                        var nextTop = Math.max(0, Math.min(maxScroll, curTop + dir * delta));
                        if (Math.abs(nextTop - curTop) < 4 || nextTop === lastTop) {
                            await new Promise(function(r) { setTimeout(r, 180); });
                            if ((sc.scrollHeight - sc.clientHeight) <= maxScroll && Math.abs((sc.scrollTop || 0) - curTop) < 4) {
                                break;
                            }
                        }
                        lastTop = curTop;
                        sc.scrollTop = nextTop;
                        await new Promise(function(r) { setTimeout(r, 110); });
                    }
                    return findMessageNode(mid);
                }

                function resolveSubMediaTarget(msgEl, subIdx) {
                    if (!msgEl) return null;
                    var list = msgEl.querySelectorAll('.album-item, .grouped-item');
                    var rootEl = (list && list.length > 0) ? (list[Math.min(subIdx || 0, list.length - 1)] || msgEl) : msgEl;
                    return {
                        root: rootEl,
                        primary: rootEl.querySelector('.btn-icon.video-play, .video-play, .media-video, .video-player, .VideoPlayer, .media-round, .media-gif, .media-inner, .tgme_widget_message_video_player, .attachment, .document-container, .Document, .grid-item-media, img.media-photo, img') || rootEl,
                        secondary: rootEl.querySelector('.media-photo, .grid-item-media, .media-container, img.media-photo, img') || rootEl
                    };
                }

                function fullClick(el) {
                    if (!el) return;
                    try {
                        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : { left: 10, top: 10, width: 40, height: 40 };
                        var cx = Math.max(2, r.left + (r.width || 40) / 2);
                        var cy = Math.max(2, r.top + (r.height || 40) / 2);
                        var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                        el.dispatchEvent(new MouseEvent('pointerdown', opts));
                        el.dispatchEvent(new MouseEvent('mousedown', opts));
                        el.dispatchEvent(new MouseEvent('pointerup', opts));
                        el.dispatchEvent(new MouseEvent('mouseup', opts));
                        el.dispatchEvent(new MouseEvent('click', opts));
                    } catch (_) {
                        try { el.click(); } catch (__) {}
                    }
                }

                function getActiveViewerVideoSrc() {
                    var viewer = document.querySelector('.media-viewer-whole, #MediaViewer, .MediaViewer');
                    if (!viewer) return '';
                    var activeSlide = viewer.querySelector('.MediaViewerSlide--active, .media-viewer-mover.active') || viewer;
                    var v = activeSlide.querySelector('video');
                    if (!v) return '';
                    return v.currentSrc || v.src || '';
                }

                async function activateAndResolve(mid) {
                    bridge.onStatus(cfg.transferId, 'Activando vídeo en Telegram Web…');
                    var msgEl = await scrollUntilMessageMounted(mid);
                    if (!msgEl) {
                        throw new Error('No se encontró el vídeo en Telegram. Desplázate cerca del mensaje y reintenta.');
                    }

                    var hooks = window.__kuroTgHooks || {};
                    if (hooks.syncPerfStreams) hooks.syncPerfStreams();
                    var prevStreams = Array.isArray(hooks.streams) ? hooks.streams.slice() : [];
                    var prevBlobKeys = Object.keys(hooks.blobMap || {});
                    var prevMseKeys = Object.keys(hooks.msByUrl || {});
                    var hadViewerBefore = !!document.querySelector('.media-viewer-whole, #MediaViewer, .MediaViewer');
                    var prevViewerSrc = hadViewerBefore ? getActiveViewerVideoSrc() : '';
                    var openedViewerByUs = false;

                    // Temporarily mute any videos created during activation
                    var prevMutedMap = [];
                    var mutePoll = setInterval(function() {
                        try {
                            var vids = document.querySelectorAll('video');
                            for (var i = 0; i < vids.length; i++) {
                                if (!vids[i].__kuroWasMutedSaved) {
                                    vids[i].__kuroWasMutedSaved = true;
                                    prevMutedMap.push({ el: vids[i], muted: vids[i].muted });
                                    vids[i].muted = true;
                                }
                            }
                        } catch (_) {}
                    }, 50);

                    try {
                        try { msgEl.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (_) {}
                        await new Promise(function(r) { setTimeout(r, 50); });

                        var targets = resolveSubMediaTarget(msgEl, cfg.subIdx || 0);
                        fullClick(targets.primary);

                        var detectedKind = '';
                        var detectedUrl = '';
                        var detectedVideoEl = null;

                        for (var step = 0; step < 120; step++) {
                            if (isAborted()) return;
                            await new Promise(function(r) { setTimeout(r, 75); });
                            if (step % 8 === 0 && bridge.onHeartbeat) bridge.onHeartbeat(cfg.transferId);
                            if (hooks.syncPerfStreams) hooks.syncPerfStreams();

                            var viewerNow = document.querySelector('.media-viewer-whole, #MediaViewer, .MediaViewer');
                            if (viewerNow && !hadViewerBefore) openedViewerByUs = true;

                            // Retry secondary click once if viewer didn't open yet and no stream arrived
                            if (step === 7 && !viewerNow && hooks.streams && hooks.streams.length === prevStreams.length) {
                                if (targets.secondary && targets.secondary !== targets.primary) {
                                    fullClick(targets.secondary);
                                } else {
                                    fullClick(targets.root);
                                }
                            }

                            // 1) Prioritize <video> explicitly inside ACTIVE MediaViewer slide or target message (zero false positives!)
                            var vidCandidates = [];
                            if (viewerNow) {
                                var activeSlide = viewerNow.querySelector('.MediaViewerSlide--active, .media-viewer-mover.active') || viewerNow;
                                var vv = activeSlide.querySelectorAll('video');
                                for (var vi = 0; vi < vv.length; vi++) vidCandidates.push({ el: vv[vi], fromViewer: true });
                            }
                            var mv = targets.root.querySelectorAll('video');
                            for (var mvi = 0; mvi < mv.length; mvi++) vidCandidates.push({ el: mv[mvi], fromViewer: false });

                            for (var ci = 0; ci < vidCandidates.length; ci++) {
                                var vc = vidCandidates[ci].el;
                                var fromViewer = vidCandidates[ci].fromViewer;
                                var vSrc = vc.currentSrc || vc.src || '';
                                if (!vSrc) {
                                    var sn = vc.querySelector('source[src]');
                                    if (sn) vSrc = sn.getAttribute('src') || '';
                                }
                                if (!vSrc) continue;
                                // Never recapture the exact stale video from a previously open MediaViewer
                                if (fromViewer && hadViewerBefore && prevViewerSrc && vSrc === prevViewerSrc && step < 18) continue;
                                if (vSrc.indexOf('/stream/') !== -1 || vSrc.indexOf('/progressive/') !== -1) {
                                    if (hooks.isStreamUrlVideo && !hooks.isStreamUrlVideo(vSrc)) continue;
                                    detectedKind = 'stream';
                                    detectedUrl = vSrc;
                                    detectedVideoEl = vc;
                                    break;
                                }
                                if (vSrc.indexOf('blob:') === 0) {
                                    if (hooks.blobMap && hooks.blobMap[vSrc]) {
                                        var bMime = String(hooks.blobMap[vSrc].mime || '').toLowerCase();
                                        if (bMime.indexOf('audio/') === 0 || bMime.indexOf('image/') === 0) continue;
                                        detectedKind = 'blob';
                                        detectedUrl = vSrc;
                                        detectedVideoEl = vc;
                                        break;
                                    }
                                    if (hooks.msByUrl && hooks.msByUrl[vSrc] && hooks.msByUrl[vSrc].bytes > 0) {
                                        detectedKind = 'mse';
                                        detectedUrl = vSrc;
                                        detectedVideoEl = vc;
                                        break;
                                    }
                                }
                                if (vSrc.indexOf('http') === 0) {
                                    detectedKind = 'http';
                                    detectedUrl = vSrc;
                                    detectedVideoEl = vc;
                                    break;
                                }
                            }
                            if (detectedUrl) break;

                            // 2) Only after brief grace period (~750ms) for DOM <video> to attach, accept newly arrived valid video streams
                            if (step >= 10 && Array.isArray(hooks.streams)) {
                                for (var si = hooks.streams.length - 1; si >= 0; si--) {
                                    var su = hooks.streams[si];
                                    if (prevStreams.indexOf(su) === -1 && (!hooks.isStreamUrlVideo || hooks.isStreamUrlVideo(su))) {
                                        detectedKind = 'stream';
                                        detectedUrl = su;
                                        break;
                                    }
                                }
                            }
                            if (detectedUrl) break;

                            // 3) Check strictly-typed new video Blob or MSE entries (never grab image/audio blobs!)
                            if (step >= 12 && hooks.blobMap) {
                                var bKeys = Object.keys(hooks.blobMap);
                                for (var bk = 0; bk < bKeys.length; bk++) {
                                    var entryB = hooks.blobMap[bKeys[bk]];
                                    if (prevBlobKeys.indexOf(bKeys[bk]) === -1 && entryB) {
                                        var mB = String(entryB.mime || '').toLowerCase();
                                        if ((mB.indexOf('video/') === 0 && entryB.size > 16384) ||
                                            (mB === 'application/octet-stream' && entryB.size >= 131072)) {
                                            detectedKind = 'blob';
                                            detectedUrl = bKeys[bk];
                                            break;
                                        }
                                    }
                                }
                            }
                            if (detectedUrl) break;

                            if (step >= 12 && hooks.msByUrl) {
                                var mKeys = Object.keys(hooks.msByUrl);
                                for (var mk = 0; mk < mKeys.length; mk++) {
                                    if (prevMseKeys.indexOf(mKeys[mk]) === -1 && hooks.msByUrl[mKeys[mk]].vBytes > 32768) {
                                        detectedKind = 'mse';
                                        detectedUrl = mKeys[mk];
                                        break;
                                    }
                                }
                            }
                            if (detectedUrl) break;
                        }

                        if (!detectedUrl) {
                            throw new Error('No se pudo capturar el vídeo automáticamente. Tócalo para abrirlo en Telegram y vuelve a seleccionarlo.');
                        }

                        // Pause playback to free MTProto bandwidth for our parallel downloader,
                        // but DO NOT close MediaViewer until transfer finishes (prevents Web K/A aborting the SW stream).
                        if (detectedKind !== 'mse') {
                            try { if (detectedVideoEl && !detectedVideoEl.paused) detectedVideoEl.pause(); } catch (_) {}
                        }

                        if (detectedKind === 'stream' || detectedKind === 'http') {
                            await streamHttpOrServiceWorker(detectedUrl);
                        } else if (detectedKind === 'blob') {
                            await streamBlob(detectedUrl);
                        } else if (detectedKind === 'mse') {
                            await streamMse(detectedUrl, detectedVideoEl);
                        }
                    } finally {
                        clearInterval(mutePoll);
                        for (var pm = 0; pm < prevMutedMap.length; pm++) {
                            try { prevMutedMap[pm].el.muted = prevMutedMap[pm].muted; } catch (_) {}
                        }
                        if (openedViewerByUs && !hadViewerBefore) {
                            try {
                                var closeBtn = document.querySelector('.media-viewer-whole .media-viewer-close, .media-viewer-whole .btn-icon.tgico-close, #MediaViewer button[aria-label="Close"], #MediaViewer .icon-close');
                                if (closeBtn) closeBtn.click();
                            } catch (_) {}
                        }
                    }
                }

                (async function run() {
                    try {
                        if (cfg.mode === 'stream') {
                            try {
                                await streamHttpOrServiceWorker(cfg.streamUrl);
                            } catch (streamErr) {
                                if (cfg.mid && !isAborted()) {
                                    await activateAndResolve(cfg.mid);
                                } else {
                                    throw streamErr;
                                }
                            }
                        } else if (cfg.mode === 'blob') {
                            try {
                                await streamBlob(cfg.blobUrl);
                            } catch (blobErr) {
                                if (cfg.mid && !isAborted()) {
                                    await activateAndResolve(cfg.mid);
                                } else {
                                    throw blobErr;
                                }
                            }
                        } else if (cfg.mode === 'mse') {
                            try {
                                await streamMse(cfg.blobUrl, null);
                            } catch (mseErr) {
                                if (cfg.mid && !isAborted()) {
                                    await activateAndResolve(cfg.mid);
                                } else {
                                    throw mseErr;
                                }
                            }
                        } else if (cfg.mode === 'activate') {
                            await activateAndResolve(cfg.mid);
                        } else {
                            throw new Error('Modo de descarga Telegram desconocido: ' + cfg.mode);
                        }
                    } catch (err) {
                        if (!isAborted()) {
                            bridge.onError(cfg.transferId, (err && err.message) ? String(err.message) : 'Error al descargar el vídeo de Telegram.');
                        }
                    } finally {
                        try { delete window.__kuroTgControllers[cfg.transferId]; } catch (_) {}
                        try { delete window.__kuroTgAborted[cfg.transferId]; } catch (_) {}
                    }
                })();
            })();
        """.trimIndent()
    }

    /**
     * Resuelve enlaces públicos `t.me/<canal>/<id>` o `t.me/s/<canal>/<id>` desde el modo
     * "Descargar vídeo por enlace". Para grupos/canales privados orienta al usuario hacia
     * la sesión autenticada del Navegador Web de Kuro.
     */
    fun resolvePublicPostOrDiagnose(cleanUrl: String): Pair<ResolvedVideoSource?, String?> {
        val lower = cleanUrl.lowercase(Locale.ROOT)
        if (lower.contains("web.telegram.org") ||
            lower.contains("t.me/c/") ||
            lower.contains("t.me/+") ||
            lower.contains("t.me/joinchat/") ||
            lower.contains("telegram.me/c/") ||
            lower.contains("telegram.me/+")
        ) {
            return null to (
                "Este enlace pertenece a un grupo o canal privado de Telegram. " +
                    "Ábrelo dentro del Navegador Web de Kuro (web.telegram.org) con tu sesión iniciada y pulsa 'Descargar vídeo de esta página'."
                )
        }

        val postMatch = Regex(
            """(?:t\.me|telegram\.me)/(?:s/)?([a-zA-Z0-9_]{3,})/(\d+)""",
            RegexOption.IGNORE_CASE
        ).find(cleanUrl) ?: return null to null

        val channel = postMatch.groupValues[1]
        val postId = postMatch.groupValues[2]
        val embedUrl = "https://t.me/$channel/$postId?embed=1&mode=tme"
        val html = runCatching {
            HighSpeedDownloadEngine.fetchTextFast(
                urlStr = embedUrl,
                referer = cleanUrl,
                userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )
        }.getOrNull().orEmpty()

        if (html.isBlank()) return null to null

        val videoMatches = Regex(
            """<video[^>]+src=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).findAll(html).map { it.groupValues[1] }.toList()

        val sourceMatches = Regex(
            """<source[^>]+src=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).findAll(html).map { it.groupValues[1] }.toList()

        val jsonVideoMatches = Regex(
            """data-video=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).findAll(html).map { it.groupValues[1] }.toList()

        val candidates = (videoMatches + sourceMatches + jsonVideoMatches)
            .map { unescapeHtmlAttr(it) }
            .filter { it.startsWith("http", ignoreCase = true) }
            .distinct()

        if (candidates.isEmpty()) {
            val isPrivateOrHidden = html.contains("Post is hidden", true) ||
                html.contains("tgme_widget_message_error", true) ||
                !html.contains("tgme_widget_message", true)
            if (isPrivateOrHidden) {
                return null to (
                    "Esta publicación de Telegram es privada o requiere sesión iniciada. " +
                        "Ábrela en el Navegador Web de Kuro (web.telegram.org) y pulsa 'Descargar vídeo de esta página'."
                    )
            }
            return null to null
        }

        val thumb = Regex(
            """tgme_widget_message_video_thumb[^>]+background-image:\s*url\(['"]?([^'")]+)['"]?\)""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)?.let(::unescapeHtmlAttr).orEmpty()

        val titleMatch = Regex(
            """class=["']tgme_widget_message_owner_name["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.getOrNull(1)?.replace(Regex("<[^>]+>"), "")?.trim().orEmpty()

        val title = if (titleMatch.isNotBlank()) "Telegram · $titleMatch #$postId" else "Telegram · @$channel #$postId"

        val items = candidates.mapIndexed { idx, mediaUrl ->
            val (ext, mime) = WebPageVideoScanner.inferExtAndMime(mediaUrl, "video/mp4")
            DetectedWebVideoItem(
                id = "tg_pub_$idx",
                title = if (candidates.size > 1) "$title (${idx + 1})" else title,
                sourcePageUrl = cleanUrl,
                thumbnailUrl = thumb,
                options = listOf(
                    VideoQualityOption(
                        id = "tg_pub_opt_$idx",
                        label = "Original · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = "Original",
                        ext = ext,
                        mimeType = mime,
                        downloadUrl = mediaUrl,
                        referer = embedUrl,
                        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                    )
                )
            )
        }

        return ResolvedVideoSource(
            pageUrl = cleanUrl,
            title = title,
            platform = "Telegram",
            thumbnailUrl = thumb,
            videos = items,
            serviceUsed = "Extractor Telegram Directo"
        ) to null
    }

    private fun unescapeHtmlAttr(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&#038;", "&")
            .replace("\\/", "/")
            .trim()
}
