package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Universal zero-allowlist web page video reader, resolver & verifier.
 *
 * Replaces static single-pass DOM scanning for "Descargar vídeo de esta página":
 *  1. Live `fetch()` / `XMLHttpRequest` / `HTMLMediaElement.src` hook installed on every page load
 *     so extensionless CDN streams, disguised `.txt`/`.bin` HLS manifests (`#EXTM3U`), and
 *     `blob:`-backed SPA players reveal their real media URLs.
 *  2. Upgraded `WebResourceRequest` sniffing inspecting `Sec-Fetch-Dest: video`, `Accept: video/...`,
 *     and `Range: bytes=` headers in addition to media URL patterns.
 *  3. Deep DOM scan across top document, open Shadow DOM roots, accessible same-origin `<iframe>`s,
 *     `performance.getEntriesByType('resource')`, JS player globals (`jwplayer`, `videojs`,
 *     `html5player`, `plyr`, `dp`, `art`, `clappr`), OpenGraph/JSON-LD, `data-*` attributes, and
 *     inline `<script>` blobs (including KVS `function/0/` URLs, escaped JSON, Base64 `atob()`, and
 *     Dean Edwards `eval(function(p,a,c,k,e,d)...)` packed scripts).
 *  4. Recursive cross-origin `<iframe>` / `embedUrl` HTML inspection (depth 2) — never emits raw
 *     HTML embed pages as fake downloadable videos.
 *  5. Silent `HiddenWebViewHost` JS-rendered sniffing fallback (ONLY if fast extraction yields 0
 *     verified streams) that auto-triggers playback to capture dynamically loaded streams.
 *  6. Parallel `HEAD` / `Range: bytes=0-63` verification rejecting HTML/JSON/images and detecting
 *     exact `Content-Type`, `Content-Length`, and `#EXTM3U` HLS playlists even without `.m3u8`,
 *     passing merged live cookies + exact iframe/page `Referer` into `HighSpeedDownloadEngine`
 *     (32-stream mesh / 32-segment HLS).
 */
object UniversalPageVideoEngine {

    private const val MAX_EMBED_DEPTH = 2
    private const val MAX_EMBEDS_TO_FETCH = 8
    private const val MAX_CANDIDATES_TO_VERIFY = 28
    private const val MAX_PACKED_BLOCKS = 8
    private const val HIDDEN_SNIFF_TIMEOUT_MS = 7_500L
    private const val PROBE_TIMEOUT_MS = 4_500L

    private val MEDIA_EXT_RE = Regex(
        """\.(mp4|m4v|webm|mov|mkv|flv|3gp|m3u8|mpd)(?:\?|$|#|&)""",
        RegexOption.IGNORE_CASE
    )
    private val STREAM_HINT_RE = Regex(
        """(?:/(?:hls|dash|stream|videoplayback|get_file|get_video|play_video|manifest|playlist|master|videos/)\b|[?&](?:mime=video|mime_type=video|content_type=video|format=mp4|format=m3u8|m3u8=true|type=video))""",
        RegexOption.IGNORE_CASE
    )
    private val SKIP_URL_RE = Regex(
        """(?:doubleclick|googlesyndication|adsystem|/ads/|/adserver|analytics|pixel\.|telemetry|/beacon|recaptcha|fonts\.googleapis|gstatic\.com/recaptcha|\.(?:png|jpe?g|webp|gif|svg|ico|css|woff2?|ttf|otf|json|vtt|srt|ass)(?:\?|$|#))""",
        RegexOption.IGNORE_CASE
    )
    private val CHUNK_SKIP_RE = Regex(
        """(?:\.ts(?:\?|$|#)|\.m4s(?:\?|$|#)|/init\.mp4|init_\d+\.mp4|segment[-_]?\d+\.(?:m4s|ts|mp4)|googlevideo\.com/.*[?&]range=)""",
        RegexOption.IGNORE_CASE
    )
    private val PREVIEW_URL_RE = Regex(
        """(?:preview|trailer|teaser|thumb|hover|promo|sample|sprite)[._/-]|_(?:preview|thumb|tmb|low_preview)\.""",
        RegexOption.IGNORE_CASE
    )
    private val EMBED_SKIP_RE = Regex(
        """(?:recaptcha|hcaptcha|turnstile|google\.com/maps|accounts\.google|facebook\.com/plugins|platform\.twitter|analytics|doubleclick|adserver|/ads/|banners?|popads|exoclick|juicyads|trafficjunky|syndication|disquscdn|disqus\.com|about:|javascript:|data:)""",
        RegexOption.IGNORE_CASE
    )
    private val EMBED_HINT_RE = Regex(
        """(?:embed|player|iframe|video|watch|stream|play|/e/|/v/|/emb/|/media/)""",
        RegexOption.IGNORE_CASE
    )

    private val ABSOLUTE_MEDIA_RE = Regex(
        """https?(?:://|\\u002[fF]\\u002[fF]|:\\/\\/|%3[aA]%2[fF]%2[fF])[^\s"'<>\\)\]]+?\.(?:mp4|m4v|webm|mov|mkv|m3u8|mpd)(?:(?:\?|\\u0026|&amp;|%3[fF]|&)[^\s"'<>\\)\]]*)?""",
        RegexOption.IGNORE_CASE
    )
    private val RELATIVE_MEDIA_RE = Regex(
        """["'](/(?:[^"'\s<>\\]+\/)*[^"'\s<>\\]+\.(?:mp4|m4v|webm|mov|m3u8|mpd)(?:\?[^"'\s<>\\]*)?)["']""",
        RegexOption.IGNORE_CASE
    )
    private val CONFIG_FIELD_RE = Regex(
        """["']?(?:file|source|src|video_url|video_alt_url\d*|video_url_hd|video_url_sd|mp4|mp4_url|mp4_hd|mp4_sd|hls|hls_url|m3u8|m3u8_url|stream_url|streamUrl|playback_url|playable_url(?:_quality_hd)?|hd_src|sd_src|hdUrl|sdUrl|high_url|low_url|contentUrl|videoUrl|url_high|url_low|url_hls|media_url)["']?\s*[:=]\s*["'](https?:[^"'\s<>]+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val SET_VIDEO_CALL_RE = Regex(
        """setVideo(?:Url(?:High|Low|\d+p?|HD|SD)?|HLS)\s*\(\s*["'](https?:[^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val KVS_FUNC_URL_RE = Regex(
        """function/\d+/(https?://[^"'\s<>]+)""",
        RegexOption.IGNORE_CASE
    )
    private val ATOB_RE = Regex(
        """atob\s*\(\s*["']([A-Za-z0-9+/=]{16,400})["']\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val IFRAME_SRC_RE = Regex(
        """<iframe[^>]+(?:src|data-src|data-lazy-src)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val EMBED_JSON_RE = Regex(
        """["']embedUrl["']\s*:\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_VIDEO_RE = Regex(
        """<meta[^>]+property=["']og:video(?::url|:secure_url)?["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val TITLE_TAG_RE = Regex("""<title[^>]*>([\s\S]{1,160}?)</title>""", RegexOption.IGNORE_CASE)
    private val PACKED_RE = Regex(
        """eval\s*\(\s*function\s*\(\s*p\s*,\s*a\s*,\s*c\s*,\s*k\s*,\s*e\s*,\s*[rd]\s*\)\s*\{[\s\S]*?\}\s*\(\s*'((?:\\'|[^'])*)'\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*'((?:\\'|[^'])*)'\s*\.split\s*\(\s*'\|'\s*\)""",
        RegexOption.IGNORE_CASE
    )

    private val httpClient: OkHttpClient by lazy {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(32, 3, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private data class Candidate(
        val url: String,
        val referer: String,
        val labelHint: String = "",
        val mimeHint: String = "",
        val resHint: String = "",
        val titleHint: String = "",
        val thumbHint: String = "",
        val durHint: String = "",
        val trusted: Boolean = false,
        val priority: Int = 50
    )

    private data class VerifiedStream(
        val url: String,
        val finalUrl: String,
        val referer: String,
        val labelHint: String,
        val mimeType: String,
        val resHint: String,
        val titleHint: String,
        val thumbHint: String,
        val durHint: String,
        val isHls: Boolean,
        val isDash: Boolean,
        val fileSizeBytes: Long,
        val isPreview: Boolean
    )

    /**
     * Fast passive check used from `WebViewClient.shouldInterceptRequest` and `onLoadResource`.
     * Catches extensionless CDN video streams via `Sec-Fetch-Dest: video`, `Accept: video/...`,
     * and `Range: bytes=` headers in addition to URL patterns.
     */
    fun looksLikeVideoRequest(rawUrl: String, headers: Map<String, String>?): Boolean {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val lower = clean.lowercase(Locale.ROOT)
        if (CHUNK_SKIP_RE.containsMatchIn(lower) || SKIP_URL_RE.containsMatchIn(lower)) {
            return false
        }
        if (MEDIA_EXT_RE.containsMatchIn(lower) || STREAM_HINT_RE.containsMatchIn(lower)) {
            return true
        }
        if (headers != null && headers.isNotEmpty()) {
            val fetchDest = headerIgnoreCase(headers, "Sec-Fetch-Dest").lowercase(Locale.ROOT)
            if (fetchDest == "video") return true
            val accept = headerIgnoreCase(headers, "Accept").lowercase(Locale.ROOT)
            if (accept.contains("video/") || accept.contains("mpegurl") || accept.contains("dash+xml")) {
                return true
            }
            val range = headerIgnoreCase(headers, "Range").lowercase(Locale.ROOT)
            if (range.startsWith("bytes=") && fetchDest != "audio" && fetchDest != "image" &&
                fetchDest != "font" && fetchDest != "script" && fetchDest != "style" &&
                !lower.contains(".mp3") && !lower.contains(".m4a") && !lower.contains(".ogg")
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Idempotent live JS hook injected on page start/commit/finish to capture `fetch()`,
     * `XMLHttpRequest`, and `<video>.src` media URLs (including disguised `.txt`/extensionless
     * `#EXTM3U` playlists and `blob:`-backed players).
     */
    val NETWORK_HOOK_JS = """
        (function() {
          try {
            if (window.__kuroVidHookInstalled) return;
            window.__kuroVidHookInstalled = true;
            window.__kuroCapturedStreams = window.__kuroCapturedStreams || [];
            var seen = {};
            function recordStream(rawUrl, mime, label) {
              try {
                if (!rawUrl) return;
                var u = String(rawUrl).trim();
                if (!u || u.indexOf('blob:') === 0 || u.indexOf('data:') === 0) return;
                try { u = new URL(u, location.href).href; } catch (e) {}
                if (u.indexOf('http') !== 0) return;
                var low = u.toLowerCase();
                if (/\.(png|jpe?g|webp|gif|svg|ico|css|woff2?|ttf|vtt|srt)(\?|$|#)/.test(low)) return;
                if (/(\.ts|\.m4s)(\?|$|#)|init\.mp4|doubleclick|googlesyndication|analytics|\/beacon|pixel\./.test(low)) return;
                if (seen[u]) return;
                seen[u] = true;
                var list = window.__kuroCapturedStreams;
                if (list.length >= 80) list.shift();
                list.push({ url: u, mime: String(mime || ''), label: String(label || '') });
              } catch (e) {}
            }
            window.__kuroRecordStream = recordStream;
            function looksMedia(u, ct) {
              var low = String(u || '').toLowerCase();
              var m = String(ct || '').toLowerCase();
              if (m.indexOf('video/') === 0 || m.indexOf('mpegurl') !== -1 || m.indexOf('dash+xml') !== -1) return true;
              if (/\.(mp4|m4v|webm|mov|mkv|flv|m3u8|mpd)(\?|$|#|&)/.test(low)) return true;
              if (/\/(hls|dash|videoplayback|get_file|get_video|manifest|playlist|master)/.test(low)) return true;
              return false;
            }
            var origFetch = window.fetch;
            if (typeof origFetch === 'function') {
              window.fetch = function(input, init) {
                var reqUrl = '';
                try { reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : ''); } catch (e) {}
                if (reqUrl && looksMedia(reqUrl, '')) recordStream(reqUrl, '', 'fetch');
                return origFetch.apply(this, arguments).then(function(resp) {
                  try {
                    var finalUrl = (resp && resp.url) ? resp.url : reqUrl;
                    var ct = (resp && resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '') : '';
                    if (finalUrl && looksMedia(finalUrl, ct)) {
                      recordStream(finalUrl, ct, 'fetch');
                    } else if (finalUrl && resp && resp.clone && ct.indexOf('video/') === -1 && ct.indexOf('image/') === -1 && ct.indexOf('html') === -1 && ct.indexOf('javascript') === -1 && ct.indexOf('css') === -1) {
                      var cl = parseInt((resp.headers && resp.headers.get) ? (resp.headers.get('content-length') || '0') : '0', 10);
                      if ((!cl || cl < 524288) && /(?:m3u|playlist|master|hls|manifest|index|stream|txt|dat|bin)/i.test(finalUrl)) {
                        resp.clone().text().then(function(t) {
                          if (t && t.slice(0, 64).indexOf('#EXTM3U') !== -1) {
                            recordStream(finalUrl, 'application/x-mpegURL', 'hls-hook');
                          }
                        }).catch(function() {});
                      }
                    }
                  } catch (e) {}
                  return resp;
                });
              };
            }
            if (window.XMLHttpRequest && XMLHttpRequest.prototype) {
              var origOpen = XMLHttpRequest.prototype.open;
              var origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.open = function(method, url) {
                try { this.__kuroUrl = String(url || ''); } catch (e) {}
                return origOpen.apply(this, arguments);
              };
              XMLHttpRequest.prototype.send = function() {
                var xhr = this;
                xhr.addEventListener('load', function() {
                  try {
                    var u = xhr.responseURL || xhr.__kuroUrl || '';
                    var ct = '';
                    try { ct = xhr.getResponseHeader('content-type') || ''; } catch (e) {}
                    if (u && looksMedia(u, ct)) {
                      recordStream(u, ct, 'xhr');
                    } else if (u && (!xhr.responseType || xhr.responseType === 'text')) {
                      var txt = String(xhr.responseText || '');
                      if (txt.slice(0, 64).indexOf('#EXTM3U') !== -1) {
                        recordStream(u, 'application/x-mpegURL', 'hls-xhr');
                      }
                    }
                  } catch (e) {}
                });
                return origSend.apply(this, arguments);
              };
            }
            if (window.HTMLMediaElement && HTMLMediaElement.prototype) {
              var desc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
              if (desc && desc.set && desc.configurable) {
                Object.defineProperty(HTMLMediaElement.prototype, 'src', {
                  configurable: true,
                  enumerable: desc.enumerable,
                  get: desc.get,
                  set: function(v) {
                    try { if (v && String(v).indexOf('blob:') !== 0) recordStream(String(v), '', 'media-src'); } catch (e) {}
                    return desc.set.call(this, v);
                  }
                });
              }
            }
          } catch (e) {}
        })();
    """.trimIndent()

    /**
     * Deep universal page reader covering: top DOM, open Shadow DOM, same-origin `<iframe>`s,
     * live hook buffer, `performance.getEntriesByType('resource')`, JS player globals, meta/JSON-LD,
     * inline `<script>` configs, packed scripts, Base64 `atob()`, and cross-origin embed discovery.
     */
    val DEEP_SCAN_JS = """
        (function() {
          try {
            var curUrl = location.href || '';
            var pageTitle = (document.title || '').replace(/\s+/g, ' ').trim();
            var ogTitle = document.querySelector('meta[property="og:title"], meta[name="twitter:title"]');
            if (ogTitle && ogTitle.getAttribute('content')) {
              pageTitle = ogTitle.getAttribute('content').trim() || pageTitle;
            }
            function absUrl(u, base) {
              if (!u) return '';
              u = String(u).trim();
              if (!u || u.indexOf('blob:') === 0 || u.indexOf('data:') === 0 || u.indexOf('javascript:') === 0 || u.indexOf('about:') === 0) return '';
              try { return new URL(u, base || curUrl).href; } catch (e) { return ''; }
            }
            function fmtDur(sec) {
              if (!sec || !isFinite(sec) || sec <= 0) return '';
              var s = Math.floor(sec), h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60;
              var mm = (m < 10 && h > 0 ? '0' : '') + m, rr = (r < 10 ? '0' : '') + r;
              return h > 0 ? (h + ':' + mm + ':' + rr) : (mm + ':' + rr);
            }
            var defaultThumb = '';
            var thMeta = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
            if (thMeta) defaultThumb = absUrl(thMeta.getAttribute('content'), curUrl);

            var candidates = [];
            var embeds = [];
            var packed = [];
            var rawScripts = [];
            var seenCand = {};
            var seenEmbed = {};
            var hasBlobVideo = false;
            var videoElCount = 0;

            function addCand(u, base, lbl, mime, res, title, thumb, dur, trusted) {
              var a = absUrl(u, base);
              if (!a || a.indexOf('http') !== 0) return;
              if (/\.(png|jpe?g|webp|gif|svg|ico|css|woff2?|ttf|vtt|srt)(\?|$|#)/i.test(a)) return;
              if (/doubleclick|googlesyndication|adsystem|\/ads\/|analytics|pixel\.|\/beacon/i.test(a)) return;
              if (seenCand[a]) return;
              seenCand[a] = true;
              candidates.push({
                url: a,
                referer: base || curUrl,
                label: String(lbl || '').slice(0, 32),
                mime: String(mime || ''),
                res: String(res || ''),
                title: String(title || '').slice(0, 120),
                thumb: thumb || defaultThumb,
                dur: dur || '',
                trusted: !!trusted
              });
            }
            function addEmbed(u, base) {
              var a = absUrl(u, base);
              if (!a || a.indexOf('http') !== 0) return;
              if (seenEmbed[a] || a === curUrl) return;
              if (/recaptcha|hcaptcha|turnstile|google\.com\/maps|facebook\.com\/plugins|platform\.twitter|doubleclick|adserver|\/ads\/|analytics|exoclick|juicyads|trafficjunky|popads|disqus/i.test(a)) return;
              seenEmbed[a] = true;
              embeds.push({ url: a, referer: base || curUrl });
            }

            function scanDoc(doc, win, base, depth) {
              if (!doc || depth > 3) return;
              // 1. Live JS hook buffer
              try {
                if (win && win.__kuroCapturedStreams && win.__kuroCapturedStreams.length) {
                  for (var hk = 0; hk < win.__kuroCapturedStreams.length; hk++) {
                    var hs = win.__kuroCapturedStreams[hk];
                    if (hs && hs.url) addCand(hs.url, base, hs.label || '', hs.mime || '', '', pageTitle, defaultThumb, '', true);
                  }
                }
              } catch (e) {}

              // 2. Resource timing API (catches SW/preloaded/hidden video & playlist loads)
              try {
                if (win && win.performance && win.performance.getEntriesByType) {
                  var entries = win.performance.getEntriesByType('resource') || [];
                  for (var pe = Math.max(0, entries.length - 160); pe < entries.length; pe++) {
                    var nm = entries[pe].name || '';
                    if (!nm) continue;
                    if (/\.(mp4|m4v|webm|mov|mkv|m3u8|mpd)(\?|$|#|&)/i.test(nm) ||
                        /\/(hls|dash|videoplayback|get_file|get_video|manifest|playlist|master)/i.test(nm)) {
                      if (!/(\.ts|\.m4s)(\?|$|#)|init\.mp4/i.test(nm)) {
                        addCand(nm, base, 'resource', '', '', pageTitle, defaultThumb, '', true);
                      }
                    }
                  }
                }
              } catch (e) {}

              // 3. Gather roots: document + all open Shadow DOM roots
              var roots = [doc];
              var stack = [doc];
              var visited = 0;
              while (stack.length > 0 && visited < 4000) {
                var node = stack.pop();
                var els = node.querySelectorAll ? node.querySelectorAll('*') : [];
                for (var ei = 0; ei < els.length && visited < 4000; ei++) {
                  visited++;
                  var sr = els[ei].shadowRoot;
                  if (sr) { roots.push(sr); stack.push(sr); }
                }
              }

              for (var ri = 0; ri < roots.length; ri++) {
                var root = roots[ri];
                // <video> & <source>
                var vids = root.querySelectorAll ? root.querySelectorAll('video') : [];
                for (var vi = 0; vi < vids.length; vi++) {
                  videoElCount++;
                  var v = vids[vi];
                  var poster = absUrl(v.getAttribute('poster'), base) || defaultThumb;
                  var dur = fmtDur(v.duration);
                  var resHint = (v.videoWidth > 0 && v.videoHeight > 0) ? (v.videoWidth + 'x' + v.videoHeight) : '';
                  var vt = v.getAttribute('title') || v.getAttribute('aria-label') || '';
                  if (!vt && v.closest) {
                    var card = v.closest('article, figure, .video-card, .post, .player-wrap, main');
                    if (card) {
                      var hd = card.querySelector('h1, h2, h3, figcaption');
                      if (hd) vt = (hd.innerText || hd.textContent || '').replace(/\s+/g, ' ').trim();
                    }
                  }
                  var finalTitle = vt || pageTitle;
                  if (v.currentSrc && String(v.currentSrc).indexOf('blob:') === 0) hasBlobVideo = true;
                  if (v.getAttribute('src') && String(v.getAttribute('src')).indexOf('blob:') === 0) hasBlobVideo = true;

                  var srcs = v.querySelectorAll('source');
                  for (var si = 0; si < srcs.length; si++) {
                    var se = srcs[si];
                    var ql = se.getAttribute('label') || se.getAttribute('data-quality') || se.getAttribute('res') || se.getAttribute('size') || '';
                    if (/^\d{3,4}$/.test(ql)) ql = ql + 'p';
                    addCand(se.getAttribute('src') || se.getAttribute('data-src'), base, ql, se.getAttribute('type'), resHint, finalTitle, poster, dur, true);
                  }
                  addCand(v.currentSrc, base, '', '', resHint, finalTitle, poster, dur, true);
                  addCand(v.getAttribute('src'), base, '', '', resHint, finalTitle, poster, dur, true);
                  addCand(v.getAttribute('data-src') || v.getAttribute('data-video-url') || v.getAttribute('data-mp4') || v.getAttribute('data-hls'), base, '', '', resHint, finalTitle, poster, dur, true);
                  var setupAttr = v.getAttribute('data-setup') || '';
                  if (setupAttr && setupAttr.indexOf('http') !== -1) {
                    rawScripts.push({ base: base, text: setupAttr.slice(0, 8000) });
                  }
                }

                // Download links & data-* attributes
                var dataEls = root.querySelectorAll ? root.querySelectorAll('a[href*=".mp4"], a[href*=".m3u8"], a[href*=".webm"], a[href*=".mov"], [data-video-src], [data-mp4], [data-hls], [data-video], [data-file], [data-source], [data-setup]') : [];
                for (var di = 0; di < dataEls.length && di < 40; di++) {
                  var de = dataEls[di];
                  var du = de.getAttribute('href') || de.getAttribute('data-video-src') || de.getAttribute('data-mp4') || de.getAttribute('data-hls') || de.getAttribute('data-video') || de.getAttribute('data-file') || de.getAttribute('data-source') || '';
                  if (du && du.indexOf('http') === 0 || (du && /\.(mp4|m3u8|webm|mov|mpd)/i.test(du))) {
                    var dt = (de.innerText || de.getAttribute('title') || de.getAttribute('data-quality') || '').replace(/\s+/g, ' ').trim();
                    addCand(du, base, dt, '', '', pageTitle, defaultThumb, '', false);
                  }
                  var ds = de.getAttribute('data-setup') || '';
                  if (ds && ds.indexOf('http') !== -1) rawScripts.push({ base: base, text: ds.slice(0, 8000) });
                }

                // Iframes & embeds (same-origin scanned inline; cross-origin queued for Kotlin fetch)
                var ifs = root.querySelectorAll ? root.querySelectorAll('iframe, embed, object[data]') : [];
                for (var fi = 0; fi < ifs.length && fi < 20; fi++) {
                  var fe = ifs[fi];
                  var fs = fe.getAttribute('src') || fe.getAttribute('data-src') || fe.getAttribute('data-lazy-src') || fe.getAttribute('data') || '';
                  if (/\.(mp4|m3u8|webm|mov|mpd)(\?|$|#)/i.test(fs)) {
                    addCand(fs, base, 'embed', '', '', pageTitle, defaultThumb, '', true);
                    continue;
                  }
                  var sameOrigOk = false;
                  try {
                    if (fe.tagName === 'IFRAME' && fe.contentDocument && fe.contentWindow) {
                      sameOrigOk = true;
                      scanDoc(fe.contentDocument, fe.contentWindow, fe.contentWindow.location.href || absUrl(fs, base) || base, depth + 1);
                    }
                  } catch (e) {}
                  if (!sameOrigOk && fs) addEmbed(fs, base);
                }
              }

              // 4. Meta tags & JSON-LD
              var metas = doc.querySelectorAll('meta[property="og:video"], meta[property="og:video:url"], meta[property="og:video:secure_url"], meta[name="twitter:player:stream"], link[itemprop="contentUrl"]');
              for (var mi = 0; mi < metas.length; mi++) {
                var mv = metas[mi].getAttribute('content') || metas[mi].getAttribute('href') || '';
                var mt = metas[mi].getAttribute('type') || '';
                if (/\.(mp4|m4v|webm|mov|m3u8|mpd)(\?|$|#)/i.test(mv) || /video/i.test(mt)) {
                  addCand(mv, base, 'meta', mt, '', pageTitle, defaultThumb, '', false);
                } else if (mv && /(?:embed|player|video|play)/i.test(mv)) {
                  addEmbed(mv, base);
                }
              }
              var lds = doc.querySelectorAll('script[type="application/ld+json"]');
              for (var li = 0; li < lds.length; li++) {
                var lt = lds[li].textContent || '';
                if (lt.length > 0 && lt.length < 200000) {
                  rawScripts.push({ base: base, text: lt });
                }
              }

              // 5. Known JS player globals
              try {
                if (win && win.jwplayer && typeof win.jwplayer === 'function') {
                  for (var jwi = 0; jwi < 4; jwi++) {
                    var jwp = win.jwplayer(jwi);
                    if (jwp && jwp.getPlaylist) {
                      var pl = jwp.getPlaylist() || [];
                      for (var pli = 0; pli < pl.length; pli++) {
                        var jws = pl[pli].sources || [];
                        for (var jsi = 0; jsi < jws.length; jsi++) {
                          if (jws[jsi].file) addCand(jws[jsi].file, base, jws[jsi].label || '', jws[jsi].type || '', '', pl[pli].title || pageTitle, absUrl(pl[pli].image, base) || defaultThumb, '', true);
                        }
                      }
                    }
                  }
                }
              } catch (e) {}
              try {
                if (win && win.videojs && win.videojs.getAllPlayers) {
                  var vjs = win.videojs.getAllPlayers() || [];
                  for (var vji = 0; vji < vjs.length; vji++) {
                    var vp = vjs[vji];
                    if (vp.currentSrc && vp.currentSrc()) addCand(vp.currentSrc(), base, '', '', '', pageTitle, defaultThumb, '', true);
                    if (vp.currentSources) {
                      var cs = vp.currentSources() || [];
                      for (var csi = 0; csi < cs.length; csi++) {
                        if (cs[csi].src) addCand(cs[csi].src, base, cs[csi].label || '', cs[csi].type || '', '', pageTitle, defaultThumb, '', true);
                      }
                    }
                  }
                }
              } catch (e) {}
              try {
                if (win && win.html5player) {
                  if (win.html5player.url_high) addCand(win.html5player.url_high, base, 'Alta', '', '', pageTitle, defaultThumb, '', true);
                  if (win.html5player.url_low) addCand(win.html5player.url_low, base, 'Estándar', '', '', pageTitle, defaultThumb, '', true);
                  if (win.html5player.url_hls) addCand(win.html5player.url_hls, base, 'HLS', 'application/x-mpegURL', '', pageTitle, defaultThumb, '', true);
                }
              } catch (e) {}

              // 6. Inline <script> texts (bounded for fast transfer; Kotlin handles deep regex/packer/atob/KVS)
              var scs = doc.querySelectorAll('script:not([src]), script[type="application/json"]');
              for (var sci = 0; sci < scs.length && sci < 55 && rawScripts.length < 40; sci++) {
                var st = scs[sci].textContent || '';
                if (!st || st.length > 600000) continue;
                if (st.indexOf('eval(function(p,a,c,k,e,') !== -1 && packed.length < 8) {
                  packed.push({ base: base, text: st.slice(0, 120000) });
                } else if (/mp4|m3u8|webm|mov|mpd|video_url|stream_url|hls_url|playback_url|playable_url|setVideo|contentUrl|embedUrl|atob\(|function\/0\//i.test(st)) {
                  rawScripts.push({ base: base, text: st.slice(0, 180000) });
                }
              }
            }

            scanDoc(document, window, curUrl, 0);

            return JSON.stringify({
              pageUrl: curUrl,
              pageTitle: pageTitle,
              thumbnail: defaultThumb,
              hasBlobVideo: hasBlobVideo,
              videoElCount: videoElCount,
              candidates: candidates,
              embeds: embeds,
              packed: packed,
              scripts: rawScripts
            });
          } catch (err) {
            return JSON.stringify({
              pageUrl: location.href || '',
              pageTitle: document.title || '',
              candidates: [],
              embeds: [],
              packed: [],
              scripts: [],
              error: String(err)
            });
          }
        })();
    """.trimIndent()

    private val AUTO_PLAY_TRIGGER_JS = """
        (function() {
          try {
            var vids = document.querySelectorAll('video');
            for (var i = 0; i < vids.length; i++) {
              try { vids[i].muted = true; var p = vids[i].play(); if (p && p.catch) p.catch(function(){}); } catch (e) {}
            }
            var btns = document.querySelectorAll('.vjs-big-play-button, .jw-icon-display, .plyr__control--overlaid, .play-button, .btn-play, [aria-label*="play" i], [class*="play-btn" i], #play_button, .video-overlay');
            for (var j = 0; j < btns.length && j < 4; j++) {
              try { btns[j].click(); } catch (e) {}
            }
          } catch (e) {}
        })();
    """.trimIndent()

    suspend fun scanAndResolve(
        context: Context,
        rawEvalResult: String?,
        pageUrl: String,
        pageTitle: String,
        sniffedStreams: List<SniffedVideoStream>,
        cookies: String,
        userAgent: String
    ): List<DetectedWebVideoItem> = withContext(Dispatchers.IO) {
        HighSpeedDownloadEngine.configureUnlimitedNetworking()

        val effectiveUa = userAgent.ifBlank { HiddenWebViewHost.resolveBrowserUserAgent(context) }
        val candidates = LinkedHashMap<String, Candidate>()
        val embeds = LinkedHashMap<String, String>() // embedUrl -> referer
        val scannedEmbeds = Collections.synchronizedSet(HashSet<String>())
        var resolvedTitle = pageTitle.trim().ifBlank { "Vídeo web" }
        var defaultThumb = ""
        var hasBlobVideo = false
        var videoElCount = 0

        fun addCandidate(c: Candidate) {
            val cleaned = cleanCandidateUrl(c.url, c.referer.ifBlank { pageUrl }) ?: return
            if (isDisqualifiedUrl(cleaned)) return
            val existing = candidates[cleaned]
            if (existing == null || c.priority > existing.priority || (c.trusted && !existing.trusted)) {
                candidates[cleaned] = c.copy(
                    url = cleaned,
                    referer = c.referer.ifBlank { pageUrl },
                    labelHint = c.labelHint.ifBlank { existing?.labelHint.orEmpty() },
                    mimeHint = c.mimeHint.ifBlank { existing?.mimeHint.orEmpty() },
                    resHint = c.resHint.ifBlank { existing?.resHint.orEmpty() },
                    titleHint = c.titleHint.ifBlank { existing?.titleHint.orEmpty() },
                    thumbHint = c.thumbHint.ifBlank { existing?.thumbHint.orEmpty() },
                    durHint = c.durHint.ifBlank { existing?.durHint.orEmpty() },
                    trusted = c.trusted || existing?.trusted == true,
                    priority = maxOf(c.priority, existing?.priority ?: 0)
                )
            }
        }

        fun addEmbed(rawEmbed: String, referer: String) {
            val abs = cleanCandidateUrl(rawEmbed, referer.ifBlank { pageUrl }) ?: return
            if (EMBED_SKIP_RE.containsMatchIn(abs)) return
            if (abs == pageUrl || abs in scannedEmbeds || embeds.size >= MAX_EMBEDS_TO_FETCH) return
            if (MEDIA_EXT_RE.containsMatchIn(abs)) {
                addCandidate(Candidate(url = abs, referer = referer, trusted = true, priority = 70))
                return
            }
            if (EMBED_HINT_RE.containsMatchIn(abs) || hostOf(abs) != hostOf(pageUrl)) {
                embeds.putIfAbsent(abs, referer.ifBlank { pageUrl })
            }
        }

        fun absorbScriptText(text: String, base: String) {
            if (text.isBlank()) return
            extractCandidatesFromText(text, base, resolvedTitle, defaultThumb).forEach(::addCandidate)
            extractEmbedsFromText(text, base).forEach { addEmbed(it, base) }
            // Unpack Dean Edwards eval(function(p,a,c,k,e,d)...) blocks
            unpackDeanEdwardsBlocks(text).forEach { unpacked ->
                extractCandidatesFromText(unpacked, base, resolvedTitle, defaultThumb).forEach {
                    addCandidate(it.copy(trusted = true, priority = it.priority + 15))
                }
                extractEmbedsFromText(unpacked, base).forEach { addEmbed(it, base) }
            }
        }

        // 1. Absorb live passive network-sniffed streams from WebBrowserScreen
        sniffedStreams.forEach { s ->
            if (!isDisqualifiedUrl(s.url)) {
                addCandidate(
                    Candidate(
                        url = s.url,
                        referer = s.referer.ifBlank { pageUrl },
                        mimeHint = s.mimeHint,
                        titleHint = resolvedTitle,
                        trusted = true,
                        priority = 95
                    )
                )
            }
        }

        // 2. Absorb DEEP_SCAN_JS result
        val jsonText = unwrapEvaluateJsString(rawEvalResult)
        if (!jsonText.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(jsonText)
                val jt = root.optString("pageTitle").trim()
                if (jt.isNotBlank()) resolvedTitle = jt
                defaultThumb = root.optString("thumbnail").trim()
                hasBlobVideo = root.optBoolean("hasBlobVideo", false)
                videoElCount = root.optInt("videoElCount", 0)

                val cArr = root.optJSONArray("candidates") ?: JSONArray()
                for (i in 0 until cArr.length()) {
                    val o = cArr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.isNotBlank()) {
                        addCandidate(
                            Candidate(
                                url = u,
                                referer = o.optString("referer").ifBlank { pageUrl },
                                labelHint = o.optString("label"),
                                mimeHint = o.optString("mime"),
                                resHint = o.optString("res"),
                                titleHint = o.optString("title").ifBlank { resolvedTitle },
                                thumbHint = o.optString("thumb").ifBlank { defaultThumb },
                                durHint = o.optString("dur"),
                                trusted = o.optBoolean("trusted", false),
                                priority = if (o.optBoolean("trusted", false)) 90 else 60
                            )
                        )
                    }
                }

                val eArr = root.optJSONArray("embeds") ?: JSONArray()
                for (i in 0 until eArr.length()) {
                    val o = eArr.optJSONObject(i) ?: continue
                    addEmbed(o.optString("url"), o.optString("referer").ifBlank { pageUrl })
                }

                val pArr = root.optJSONArray("packed") ?: JSONArray()
                for (i in 0 until pArr.length()) {
                    val o = pArr.optJSONObject(i) ?: continue
                    val pBase = o.optString("base").ifBlank { pageUrl }
                    absorbScriptText(o.optString("text"), pBase)
                }

                val sArr = root.optJSONArray("scripts") ?: JSONArray()
                for (i in 0 until sArr.length()) {
                    val o = sArr.optJSONObject(i) ?: continue
                    val sBase = o.optString("base").ifBlank { pageUrl }
                    absorbScriptText(o.optString("text"), sBase)
                }
            }
        }

        // 3. If main page has NO trusted stream yet (or only embeds), fetch page HTML directly too
        if (candidates.values.none { it.trusted && !PREVIEW_URL_RE.containsMatchIn(it.url) } &&
            pageUrl.startsWith("http", ignoreCase = true)
        ) {
            val pageHtml = fetchHtmlFast(pageUrl, pageUrl, effectiveUa, cookies)
            if (!pageHtml.isNullOrBlank()) {
                absorbScriptText(pageHtml, pageUrl)
            }
        }

        // 4. Recursively fetch & inspect cross-origin <iframe> / embedUrl HTML (depth <= 2)
        var depth = 0
        while (depth < MAX_EMBED_DEPTH && embeds.isNotEmpty() && scannedEmbeds.size < MAX_EMBEDS_TO_FETCH) {
            if (!coroutineContextIsActive()) throw CancellationException()
            val batch = embeds.entries.filter { it.key !in scannedEmbeds }.take(4)
            if (batch.isEmpty()) break
            batch.forEach { scannedEmbeds.add(it.key) }

            val fetched = coroutineScope {
                batch.map { (embedUrl, ref) ->
                    async(Dispatchers.IO) {
                        val html = fetchHtmlFast(embedUrl, ref, effectiveUa, mergeCookies(embedUrl, ref, cookies))
                        Triple(embedUrl, ref, html)
                    }
                }.awaitAll()
            }
            for ((embedUrl, _, html) in fetched) {
                if (html.isNullOrBlank()) continue
                if (resolvedTitle.isBlank() || resolvedTitle == "Vídeo web") {
                    TITLE_TAG_RE.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let {
                        resolvedTitle = it
                    }
                }
                absorbScriptText(html, embedUrl)
            }
            depth++
        }

        // 5. Verify top candidates in parallel (HEAD / Range 0-63) so HTML pages NEVER appear as videos!
        var verified = verifyCandidates(
            candidates = candidates.values.sortedByDescending { it.priority }.take(MAX_CANDIDATES_TO_VERIFY),
            pageUrl = pageUrl,
            cookies = cookies,
            userAgent = effectiveUa
        )

        // 6. Stage B fallback: Silent HiddenWebView JS-rendered sniffing ONLY if 0 real videos were verified
        if (verified.isEmpty() && (embeds.isNotEmpty() || hasBlobVideo || videoElCount > 0 || pageUrl.startsWith("http", ignoreCase = true))) {
            val sniffTargets = buildList {
                embeds.keys.take(2).forEach { add(it to (embeds[it] ?: pageUrl)) }
                if (pageUrl.startsWith("http", ignoreCase = true)) add(pageUrl to pageUrl)
            }
            for ((targetUrl, targetRef) in sniffTargets) {
                if (!coroutineContextIsActive()) throw CancellationException()
                val hiddenRes = sniffViaHiddenWebView(
                    context = context,
                    targetUrl = targetUrl,
                    referer = targetRef,
                    userAgent = effectiveUa
                )
                hiddenRes.streams.forEach { addCandidate(it) }
                hiddenRes.scripts.forEach { (base, txt) -> absorbScriptText(txt, base) }
                val newCandidates = candidates.values.sortedByDescending { it.priority }.take(MAX_CANDIDATES_TO_VERIFY)
                if (newCandidates.isNotEmpty()) {
                    verified = verifyCandidates(
                        candidates = newCandidates,
                        pageUrl = pageUrl,
                        cookies = cookies,
                        userAgent = effectiveUa
                    )
                    if (verified.isNotEmpty()) break
                }
            }
        }

        if (verified.isEmpty()) return@withContext emptyList()

        // Prefer full videos over short preview/trailer clips if any full video exists
        val hasFull = verified.any { !it.isPreview }
        val filtered = if (hasFull) verified.filterNot { it.isPreview } else verified

        // Convert into Kuro's DetectedWebVideoItem + VideoQualityOption carrying live headers/cookies/referer
        val optionsByScore = filtered.map { vs ->
            val (qLabel, resText, rank) = WebPageVideoScanner.inferQualityMeta(
                vs.finalUrl,
                vs.labelHint,
                vs.resHint
            )
            val (ext, cleanMime) = WebPageVideoScanner.inferExtAndMime(vs.finalUrl, vs.mimeType)
            val tag = when {
                vs.isHls -> "HLS"
                vs.isDash -> "DASH"
                else -> ext.uppercase(Locale.ROOT)
            }
            val mergedCk = mergeCookies(vs.finalUrl, vs.referer, cookies)
            val opt = VideoQualityOption(
                id = "u_opt_${vs.finalUrl.hashCode()}",
                label = "$qLabel · $tag",
                qualityLabel = qLabel,
                resolutionText = resText,
                ext = ext,
                mimeType = if (vs.isHls) "application/x-mpegURL" else cleanMime,
                downloadUrl = vs.finalUrl,
                referer = vs.referer.ifBlank { pageUrl },
                userAgent = effectiveUa,
                cookies = mergedCk,
                fileSizeBytes = vs.fileSizeBytes,
                isHls = vs.isHls
            )
            val score = (rank * 10L) +
                (if (!vs.isHls && !vs.isDash) 5L else 0L) +
                (if (vs.fileSizeBytes > 0L) 3L else 0L)
            Triple(score, vs, opt)
        }.sortedByDescending { it.first }
            .distinctBy { it.third.downloadUrl }

        // Group direct MP4/WebM variants & separate HLS master streams cleanly
        val hlsItems = optionsByScore.filter { it.third.isHls }
        val directItems = optionsByScore.filterNot { it.third.isHls }
        val rawItems = mutableListOf<DetectedWebVideoItem>()

        if (directItems.isNotEmpty()) {
            val first = directItems.first().second
            rawItems.add(
                DetectedWebVideoItem(
                    id = "univ_direct_0",
                    title = first.titleHint.ifBlank { resolvedTitle },
                    sourcePageUrl = pageUrl,
                    thumbnailUrl = first.thumbHint.ifBlank { defaultThumb },
                    durationText = first.durHint,
                    options = directItems.mapIndexed { idx, t -> t.third.copy(id = "u_dir_$idx") }
                )
            )
        }
        hlsItems.forEachIndexed { idx, t ->
            val vs = t.second
            rawItems.add(
                DetectedWebVideoItem(
                    id = "univ_hls_$idx",
                    title = if (rawItems.isEmpty() && idx == 0) vs.titleHint.ifBlank { resolvedTitle }
                    else "${vs.titleHint.ifBlank { resolvedTitle }} · HLS #${idx + 1}",
                    sourcePageUrl = pageUrl,
                    thumbnailUrl = vs.thumbHint.ifBlank { defaultThumb },
                    durationText = vs.durHint,
                    options = listOf(t.third.copy(id = "u_hls_$idx"))
                )
            )
        }

        // Expand master .m3u8 playlists into real selectable qualities (2160p, 1080p, 720p, 480p, 360p)
        WebPageVideoScanner.expandHlsVariants(
            items = rawItems,
            referer = pageUrl,
            userAgent = effectiveUa,
            cookies = cookies
        )
    }

    private suspend fun verifyCandidates(
        candidates: List<Candidate>,
        pageUrl: String,
        cookies: String,
        userAgent: String
    ): List<VerifiedStream> = coroutineScope {
        val sem = Semaphore(6)
        candidates.map { cand ->
            async(Dispatchers.IO) {
                sem.withPermit { probeCandidate(cand, pageUrl, cookies, userAgent) }
            }
        }.awaitAll().filterNotNull()
    }

    private fun probeCandidate(
        cand: Candidate,
        pageUrl: String,
        baseCookies: String,
        userAgent: String
    ): VerifiedStream? {
        val url = cand.url
        val referer = cand.referer.ifBlank { pageUrl }
        val ck = mergeCookies(url, referer, baseCookies)
        val lowerUrl = url.lowercase(Locale.ROOT)
        val extLooksHls = lowerUrl.contains(".m3u8") || cand.mimeHint.contains("mpegurl", ignoreCase = true)
        val extLooksDash = lowerUrl.contains(".mpd") || cand.mimeHint.contains("dash+xml", ignoreCase = true)
        val extLooksVideo = MEDIA_EXT_RE.containsMatchIn(lowerUrl) || cand.mimeHint.startsWith("video/", ignoreCase = true)
        val isPreview = PREVIEW_URL_RE.containsMatchIn(lowerUrl)

        val probeRes = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .header("Range", "bytes=0-63")
                .apply {
                    if (referer.startsWith("http", ignoreCase = true)) header("Referer", referer)
                    if (ck.isNotBlank()) header("Cookie", ck)
                }
                .get()
                .build()
            httpClient.newBuilder()
                .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build()
                .newCall(req)
                .execute()
                .use { resp ->
                    val code = resp.code
                    val finalUrl = resp.request.url.toString()
                    val ct = resp.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
                    val cr = resp.header("Content-Range").orEmpty()
                    val cl = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val totalSize = parseContentRangeTotal(cr).takeIf { it > 0L } ?: cl
                    val head = ByteArray(64)
                    val readLen = runCatching { resp.body?.byteStream()?.read(head) ?: 0 }.getOrDefault(0)
                    ProbeInfo(code, finalUrl, ct, totalSize, head, readLen)
                }
        }.getOrNull()

        if (probeRes == null) {
            // Network timeout / unreachable: only keep if it was directly observed playing in browser with a video URL
            return if (cand.trusted && (extLooksVideo || extLooksHls)) {
                VerifiedStream(
                    url = url,
                    finalUrl = url,
                    referer = referer,
                    labelHint = cand.labelHint,
                    mimeType = cand.mimeHint.ifBlank { if (extLooksHls) "application/x-mpegURL" else "video/mp4" },
                    resHint = cand.resHint,
                    titleHint = cand.titleHint,
                    thumbHint = cand.thumbHint,
                    durHint = cand.durHint,
                    isHls = extLooksHls,
                    isDash = extLooksDash,
                    fileSizeBytes = -1L,
                    isPreview = isPreview
                )
            } else null
        }

        if (probeRes.code == 404 || probeRes.code == 410 || probeRes.code == 400) return null
        if (probeRes.code == 403 || probeRes.code == 401) {
            // Protected stream that only allows browser cookies/TLS context — keep ONLY trusted media URLs
            return if (cand.trusted && (extLooksVideo || extLooksHls || extLooksDash)) {
                VerifiedStream(
                    url = url,
                    finalUrl = probeRes.finalUrl.ifBlank { url },
                    referer = referer,
                    labelHint = cand.labelHint,
                    mimeType = cand.mimeHint.ifBlank { if (extLooksHls) "application/x-mpegURL" else "video/mp4" },
                    resHint = cand.resHint,
                    titleHint = cand.titleHint,
                    thumbHint = cand.thumbHint,
                    durHint = cand.durHint,
                    isHls = extLooksHls,
                    isDash = extLooksDash,
                    fileSizeBytes = -1L,
                    isPreview = isPreview
                )
            } else null
        }

        val ct = probeRes.contentType
        val headAscii = if (probeRes.headLen > 0) String(probeRes.head, 0, probeRes.headLen, Charsets.ISO_8859_1) else ""
        val headTrim = headAscii.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val isM3u8Body = headTrim.startsWith("#EXTM3U")
        val isMpdBody = headTrim.startsWith("<?xml", ignoreCase = true) && headTrim.contains("<MPD", ignoreCase = true)
        val isMp4Magic = probeRes.headLen >= 8 &&
            probeRes.head[4] == 'f'.code.toByte() &&
            probeRes.head[5] == 't'.code.toByte() &&
            probeRes.head[6] == 'y'.code.toByte() &&
            probeRes.head[7] == 'p'.code.toByte()
        val isWebmMagic = probeRes.headLen >= 4 &&
            (probeRes.head[0].toInt() and 0xFF) == 0x1A &&
            (probeRes.head[1].toInt() and 0xFF) == 0x45 &&
            (probeRes.head[2].toInt() and 0xFF) == 0xDF &&
            (probeRes.head[3].toInt() and 0xFF) == 0xA3
        val isFlvMagic = probeRes.headLen >= 3 &&
            probeRes.head[0] == 'F'.code.toByte() &&
            probeRes.head[1] == 'L'.code.toByte() &&
            probeRes.head[2] == 'V'.code.toByte()

        val isHtmlOrJunk = ct.contains("html") || ct.contains("json") || ct.startsWith("image/") ||
            ct.contains("javascript") || ct.contains("css") ||
            headTrim.startsWith("<!doctype", ignoreCase = true) ||
            headTrim.startsWith("<html", ignoreCase = true) ||
            headTrim.startsWith("{")
        if (isHtmlOrJunk && !isM3u8Body && !isMpdBody) return null

        val verifiedHls = isM3u8Body || ct.contains("mpegurl") || (extLooksHls && probeRes.code in 200..299)
        val verifiedDash = isMpdBody || ct.contains("dash+xml") || (extLooksDash && probeRes.code in 200..299)
        val verifiedVideo = ct.startsWith("video/") || isMp4Magic || isWebmMagic || isFlvMagic ||
            (ct == "application/octet-stream" && extLooksVideo) ||
            (extLooksVideo && probeRes.code in 200..299)

        if (!verifiedHls && !verifiedDash && !verifiedVideo) return null

        val finalMime = when {
            verifiedHls -> "application/x-mpegURL"
            verifiedDash -> "application/dash+xml"
            ct.startsWith("video/") -> ct
            isWebmMagic -> "video/webm"
            else -> cand.mimeHint.ifBlank { "video/mp4" }
        }
        return VerifiedStream(
            url = url,
            finalUrl = probeRes.finalUrl.ifBlank { url },
            referer = referer,
            labelHint = cand.labelHint,
            mimeType = finalMime,
            resHint = cand.resHint,
            titleHint = cand.titleHint,
            thumbHint = cand.thumbHint,
            durHint = cand.durHint,
            isHls = verifiedHls,
            isDash = verifiedDash,
            fileSizeBytes = if (verifiedHls) -1L else probeRes.totalSize,
            isPreview = isPreview
        )
    }

    private data class ProbeInfo(
        val code: Int,
        val finalUrl: String,
        val contentType: String,
        val totalSize: Long,
        val head: ByteArray,
        val headLen: Int
    )

    private data class HiddenSniffResult(
        val streams: List<Candidate>,
        val scripts: List<Pair<String, String>>
    )

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun sniffViaHiddenWebView(
        context: Context,
        targetUrl: String,
        referer: String,
        userAgent: String
    ): HiddenSniffResult {
        val capturedStreams = Collections.synchronizedList(mutableListOf<Candidate>())
        val capturedScripts = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
        val mainHandler = Handler(Looper.getMainLooper())
        var attached: HiddenWebViewHost.AttachedHiddenWebView? = null

        try {
            attached = withContext(Dispatchers.Main) {
                HiddenWebViewHost.createAndAttachWebView(context, allowImages = false).also { holder ->
                    val wv = holder.webView
                    if (userAgent.isNotBlank()) wv.settings.userAgentString = userAgent
                    wv.settings.mediaPlaybackRequiresUserGesture = false
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (reqUrl.isNotBlank() && looksLikeVideoRequest(reqUrl, request?.requestHeaders)) {
                                val reqRef = request?.requestHeaders?.let { headerIgnoreCase(it, "Referer") }.orEmpty().ifBlank { targetUrl }
                                capturedStreams.add(
                                    Candidate(url = reqUrl, referer = reqRef, trusted = true, priority = 96)
                                )
                            }
                            return null
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            runCatching { view?.evaluateJavascript(NETWORK_HOOK_JS, null) }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            runCatching {
                                view?.evaluateJavascript(NETWORK_HOOK_JS, null)
                                view?.evaluateJavascript(AUTO_PLAY_TRIGGER_JS, null)
                            }
                        }
                    }
                    val hdrs = if (referer.startsWith("http", ignoreCase = true) && referer != targetUrl) {
                        mapOf("Referer" to referer)
                    } else emptyMap()
                    if (hdrs.isNotEmpty()) wv.loadUrl(targetUrl, hdrs) else wv.loadUrl(targetUrl)
                }
            }

            val wv = attached.webView
            val deadline = SystemClock.elapsedRealtime() + HIDDEN_SNIFF_TIMEOUT_MS
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!coroutineContextIsActive()) throw CancellationException()
                delay(700L)
                withContext(Dispatchers.Main) {
                    runCatching {
                        wv.evaluateJavascript(NETWORK_HOOK_JS, null)
                        wv.evaluateJavascript(AUTO_PLAY_TRIGGER_JS, null)
                    }
                }
                if (capturedStreams.isNotEmpty()) {
                    delay(450L)
                    break
                }
            }

            val rawScan = withTimeoutOrNull(2_500L) {
                suspendCancellableCoroutine<String?> { cont ->
                    mainHandler.post {
                        runCatching {
                            wv.evaluateJavascript(DEEP_SCAN_JS) { v ->
                                if (cont.isActive) cont.resume(v)
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            }
            val unwrapped = unwrapEvaluateJsString(rawScan)
            if (!unwrapped.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(unwrapped)
                    val cArr = obj.optJSONArray("candidates") ?: JSONArray()
                    for (i in 0 until cArr.length()) {
                        val o = cArr.optJSONObject(i) ?: continue
                        val u = o.optString("url")
                        if (u.isNotBlank()) {
                            capturedStreams.add(
                                Candidate(
                                    url = u,
                                    referer = o.optString("referer").ifBlank { targetUrl },
                                    labelHint = o.optString("label"),
                                    mimeHint = o.optString("mime"),
                                    resHint = o.optString("res"),
                                    trusted = true,
                                    priority = 92
                                )
                            )
                        }
                    }
                    val pArr = obj.optJSONArray("packed") ?: JSONArray()
                    for (i in 0 until pArr.length()) {
                        val o = pArr.optJSONObject(i) ?: continue
                        capturedScripts.add(o.optString("base").ifBlank { targetUrl } to o.optString("text"))
                    }
                    val sArr = obj.optJSONArray("scripts") ?: JSONArray()
                    for (i in 0 until sArr.length()) {
                        val o = sArr.optJSONObject(i) ?: continue
                        capturedScripts.add(o.optString("base").ifBlank { targetUrl } to o.optString("text"))
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
        } finally {
            val cleanup = attached?.cleanup
            if (cleanup != null) {
                withContext(Dispatchers.Main) { runCatching { cleanup() } }
            }
        }
        return HiddenSniffResult(capturedStreams.toList(), capturedScripts.toList())
    }

    private fun fetchHtmlFast(url: String, referer: String, userAgent: String, cookies: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en-US;q=0.8,en;q=0.7")
                .apply {
                    if (referer.startsWith("http", ignoreCase = true)) header("Referer", referer)
                    if (cookies.isNotBlank()) header("Cookie", cookies)
                }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val ct = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (ct.startsWith("video/") || ct.startsWith("image/") || ct.startsWith("audio/")) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.length in 32..2_000_000) body else null
            }
        }.getOrNull()
    }

    private fun extractCandidatesFromText(
        raw: String,
        base: String,
        defaultTitle: String,
        defaultThumb: String
    ): List<Candidate> {
        val out = ArrayList<Candidate>()
        val unescaped = raw
            .replace("""\/""", "/")
            .replace("""\u002F""", "/", ignoreCase = true)
            .replace("""\u0026""", "&", ignoreCase = true)
            .replace("&amp;", "&")

        // 1. KVS kt_player `function/0/https://...` URLs
        KVS_FUNC_URL_RE.findAll(unescaped).take(16).forEach { m ->
            out.add(
                Candidate(
                    url = m.groupValues[1],
                    referer = base,
                    titleHint = defaultTitle,
                    thumbHint = defaultThumb,
                    trusted = true,
                    priority = 84
                )
            )
        }

        // 2. html5player.setVideoUrlHigh(...) / Low / HLS
        SET_VIDEO_CALL_RE.findAll(unescaped).take(12).forEach { m ->
            val call = m.value.lowercase(Locale.ROOT)
            val lbl = when {
                call.contains("hls") -> "HLS"
                call.contains("high") -> "Alta"
                call.contains("low") -> "Baja"
                else -> ""
            }
            out.add(
                Candidate(
                    url = m.groupValues[1],
                    referer = base,
                    labelHint = lbl,
                    titleHint = defaultTitle,
                    thumbHint = defaultThumb,
                    trusted = true,
                    priority = 86
                )
            )
        }

        // 3. Config JSON/JS key-value fields
        CONFIG_FIELD_RE.findAll(unescaped).take(28).forEach { m ->
            val u = m.groupValues[1]
            if (MEDIA_EXT_RE.containsMatchIn(u) || STREAM_HINT_RE.containsMatchIn(u)) {
                out.add(
                    Candidate(
                        url = u,
                        referer = base,
                        titleHint = defaultTitle,
                        thumbHint = defaultThumb,
                        trusted = true,
                        priority = 80
                    )
                )
            }
        }

        // 4. Absolute direct media URLs anywhere in text (including encoded %3A%2F%2F)
        ABSOLUTE_MEDIA_RE.findAll(unescaped).take(32).forEach { m ->
            val rawMatch = m.value
            val decoded = if (rawMatch.contains("%3A%2F%2F", ignoreCase = true)) {
                runCatching { URLDecoder.decode(rawMatch, "UTF-8") }.getOrDefault(rawMatch)
            } else rawMatch
            out.add(
                Candidate(
                    url = decoded,
                    referer = base,
                    titleHint = defaultTitle,
                    thumbHint = defaultThumb,
                    trusted = false,
                    priority = 72
                )
            )
        }

        // 5. Relative media URLs
        RELATIVE_MEDIA_RE.findAll(unescaped).take(12).forEach { m ->
            out.add(
                Candidate(
                    url = m.groupValues[1],
                    referer = base,
                    titleHint = defaultTitle,
                    thumbHint = defaultThumb,
                    trusted = false,
                    priority = 65
                )
            )
        }

        // 6. Base64 atob("...") strings hiding video URLs
        ATOB_RE.findAll(raw).take(10).forEach { m ->
            val decoded = runCatching {
                String(Base64.decode(m.groupValues[1], Base64.DEFAULT), Charsets.UTF_8)
            }.getOrNull().orEmpty()
            if (decoded.startsWith("http", ignoreCase = true) &&
                (MEDIA_EXT_RE.containsMatchIn(decoded) || STREAM_HINT_RE.containsMatchIn(decoded))
            ) {
                out.add(
                    Candidate(
                        url = decoded,
                        referer = base,
                        titleHint = defaultTitle,
                        thumbHint = defaultThumb,
                        trusted = true,
                        priority = 78
                    )
                )
            }
        }

        return out
    }

    private fun extractEmbedsFromText(raw: String, base: String): List<String> {
        val out = ArrayList<String>()
        val unescaped = raw.replace("""\/""", "/").replace("&amp;", "&")
        IFRAME_SRC_RE.findAll(unescaped).take(12).forEach { m ->
            val u = m.groupValues[1].trim()
            if (u.isNotBlank()) out.add(u)
        }
        EMBED_JSON_RE.findAll(unescaped).take(8).forEach { m ->
            val u = m.groupValues[1].trim()
            if (u.isNotBlank()) out.add(u)
        }
        OG_VIDEO_RE.findAll(unescaped).take(6).forEach { m ->
            val u = m.groupValues[1].trim()
            if (u.isNotBlank()) out.add(u)
        }
        return out
    }

    /**
     * Pure-Kotlin Dean Edwards Packer unpacker: `eval(function(p,a,c,k,e,d)...('...',radix,count,'...'.split('|')))`.
     */
    private fun unpackDeanEdwardsBlocks(text: String): List<String> {
        if (!text.contains("eval(function(p,a,c,k,e", ignoreCase = true)) return emptyList()
        val results = ArrayList<String>()
        PACKED_RE.findAll(text).take(MAX_PACKED_BLOCKS).forEach { m ->
            runCatching {
                val payload = m.groupValues[1].replace("\\'", "'").replace("\\\\", "\\")
                val radix = m.groupValues[2].toIntOrNull()?.coerceIn(2, 62) ?: return@forEach
                val count = m.groupValues[3].toIntOrNull()?.coerceIn(0, 5000) ?: return@forEach
                val symtab = m.groupValues[4].split('|')
                val wordRe = Regex("""\b\w+\b""")
                val unpacked = wordRe.replace(payload) { tok ->
                    val idx = decodeBaseN(tok.value, radix)
                    if (idx in 0 until count && idx < symtab.size && symtab[idx].isNotEmpty()) {
                        symtab[idx]
                    } else tok.value
                }
                if (unpacked.isNotBlank()) results.add(unpacked)
            }
        }
        return results
    }

    private fun decodeBaseN(token: String, radix: Int): Int {
        if (token.isEmpty()) return -1
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var value = 0
        for (ch in token) {
            val digit = alphabet.indexOf(ch)
            if (digit < 0 || digit >= radix) return -1
            value = value * radix + digit
        }
        return value
    }

    private fun cleanCandidateUrl(raw: String, base: String): String? {
        var u = raw.trim()
            .trimEnd(',', ';', '"', '\'', ')', ']')
            .replace("""\/""", "/")
            .replace("""\u002F""", "/", ignoreCase = true)
            .replace("""\u0026""", "&", ignoreCase = true)
            .replace("&amp;", "&")
        if (u.isBlank() || u.startsWith("blob:", true) || u.startsWith("data:", true) ||
            u.startsWith("javascript:", true) || u.startsWith("about:", true)
        ) return null
        if (u.startsWith("//")) u = "https:$u"
        return runCatching {
            val abs = if (u.startsWith("http://", true) || u.startsWith("https://", true)) u
            else URL(URL(base), u).toString()
            if (abs.startsWith("http://", true) || abs.startsWith("https://", true)) abs else null
        }.getOrNull()
    }

    private fun isDisqualifiedUrl(url: String): Boolean {
        val low = url.lowercase(Locale.ROOT)
        return SKIP_URL_RE.containsMatchIn(low) || CHUNK_SKIP_RE.containsMatchIn(low)
    }

    private fun mergeCookies(targetUrl: String, referer: String, baseCookies: String): String {
        val parts = LinkedHashSet<String>()
        fun addCookie(c: String) {
            c.split(';').map { it.trim() }.filter { it.contains('=') }.forEach { parts.add(it) }
        }
        addCookie(runCatching { CookieManager.getInstance().getCookie(targetUrl).orEmpty() }.getOrDefault(""))
        if (referer.startsWith("http", true)) {
            addCookie(runCatching { CookieManager.getInstance().getCookie(referer).orEmpty() }.getOrDefault(""))
        }
        addCookie(baseCookies)
        return parts.joinToString("; ")
    }

    private fun parseContentRangeTotal(header: String): Long {
        val slash = header.lastIndexOf('/')
        if (slash < 0) return -1L
        return header.substring(slash + 1).trim().toLongOrNull() ?: -1L
    }

    private fun headerIgnoreCase(headers: Map<String, String>, name: String): String {
        headers[name]?.let { return it }
        for ((k, v) in headers) {
            if (k.equals(name, ignoreCase = true)) return v
        }
        return ""
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase(Locale.ROOT) }.getOrDefault("")

    private fun unwrapEvaluateJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val t = raw.trim()
        return if (t.startsWith("\"") && t.endsWith("\"")) {
            runCatching { JSONArray("[$t]").getString(0) }.getOrNull()
        } else t
    }

    private suspend fun coroutineContextIsActive(): Boolean =
        kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive ?: true
}
