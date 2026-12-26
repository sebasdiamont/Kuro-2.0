package com.example.data.web

import com.example.data.model.ExtractedWebImage
import com.example.data.model.StagedWebChapter
import org.json.JSONArray
import org.json.JSONObject

data class InteractiveSelectedImageItem(
    val key: String,
    val url: String,
    val highResUrl: String? = null,
    val viewerPageUrl: String? = null,
    val alt: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val isCanvasDataUri: Boolean = false,
    val pageUrl: String = "",
    val cookies: String = "",
    val userAgent: String = "",
    val candidateUrls: List<String> = emptyList(),
    val tgMid: String = "",
    val tgPeerId: String = "",
    val tgSubIdx: Int = 0,
    val tgScrollTop: Int = -1,
    val tgDistFromBottom: Int = -1,
    val tgShared: Boolean = false
)

data class InteractiveSelectionChapter(
    val id: String,
    val title: String,
    val items: List<InteractiveSelectedImageItem> = emptyList()
)

data class InteractiveImageSelectionState(
    val isActive: Boolean = false,
    val mangaTitle: String = "",
    val chapters: List<InteractiveSelectionChapter> = emptyList(),
    val activeChapterId: String = "",
    val detectedOnPageCount: Int = 0,
    val isPreparingDownload: Boolean = false,
    val prepareStatusText: String? = null
) {
    val activeChapter: InteractiveSelectionChapter?
        get() = chapters.firstOrNull { it.id == activeChapterId } ?: chapters.firstOrNull()

    val activeChapterCount: Int
        get() = activeChapter?.items?.size ?: 0

    val totalSelectedCount: Int
        get() = chapters.sumOf { it.items.size }

    val nonEmptyChaptersCount: Int
        get() = chapters.count { it.items.isNotEmpty() }
}

object WebInteractiveImageSelector {

    const val JS_BRIDGE_NAME = "__kuroSelectBridge"

    fun createInitialState(pageTitle: String): InteractiveImageSelectionState {
        val defaultChId = "sel_ch_${System.currentTimeMillis()}_1"
        val cleanTitle = cleanSeriesTitle(pageTitle)
        return InteractiveImageSelectionState(
            isActive = true,
            mangaTitle = cleanTitle,
            chapters = listOf(InteractiveSelectionChapter(id = defaultChId, title = "Capítulo 1")),
            activeChapterId = defaultChId,
            detectedOnPageCount = 0
        )
    }

    fun cleanSeriesTitle(rawTitle: String): String {
        val trimmed = rawTitle.trim()
        if (trimmed.isBlank()) return "Manga Web"
        val stripped = trimmed
            .replace(Regex("""\s*[-–|•:]\s*(Leer|Read|Manga|Webtoon|Online|Gratis|Free|3Hentai|NHentai|TMO|MangaDex).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[-–|:]\s*(Cap[íi]tulo|Chapter|Ch\.?|Ep\.?)\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        return stripped.ifBlank { trimmed }.take(90)
    }

    fun buildSyncStateJson(state: InteractiveImageSelectionState): String {
        val root = JSONObject()
        root.put("activeChapterId", state.activeChapterId)
        val chArr = JSONArray()
        state.chapters.forEachIndexed { idx, ch ->
            val obj = JSONObject()
            obj.put("id", ch.id)
            obj.put("index", idx + 1)
            obj.put("title", ch.title)
            val keysArr = JSONArray()
            ch.items.forEach { keysArr.put(it.key) }
            obj.put("keys", keysArr)
            chArr.put(obj)
        }
        root.put("chapters", chArr)
        return root.toString()
    }

    fun parseSingleItem(
        rawJson: String,
        pageUrl: String,
        cookies: String,
        userAgent: String
    ): InteractiveSelectedImageItem? {
        return runCatching {
            val obj = JSONObject(rawJson)
            parseItemObject(obj, pageUrl, cookies, userAgent)
        }.getOrNull()
    }

    fun parseItemsArray(
        rawJson: String,
        pageUrl: String,
        cookies: String,
        userAgent: String
    ): List<InteractiveSelectedImageItem> {
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val item = parseItemObject(obj, pageUrl, cookies, userAgent) ?: continue
                    add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseItemObject(
        obj: JSONObject,
        pageUrl: String,
        cookies: String,
        userAgent: String
    ): InteractiveSelectedImageItem? {
        val key = obj.optString("key").trim()
        val rawUrl = obj.optString("url").trim()
        if (key.isBlank() || rawUrl.isBlank()) return null
        val highRes = obj.optString("highResUrl").trim().takeIf { it.isNotBlank() }
        val viewer = obj.optString("viewerPageUrl").trim().takeIf { it.isNotBlank() }
        val alt = obj.optString("alt").trim()
        val width = obj.optInt("width", 0).coerceAtLeast(0)
        val height = obj.optInt("height", 0).coerceAtLeast(0)
        val isCanvas = obj.optBoolean("isCanvas", false)
        val cands = buildList {
            val cArr = obj.optJSONArray("candidates")
            if (cArr != null) {
                for (i in 0 until cArr.length()) {
                    val cu = cArr.optString(i).trim()
                    if (cu.isNotBlank() && cu !in this) add(cu)
                }
            }
            if (!highRes.isNullOrBlank() && highRes !in this) add(0, highRes)
            if (rawUrl !in this) add(rawUrl)
        }
        val canDerive = !isCanvas && !rawUrl.startsWith("data:", true) && !rawUrl.startsWith("file:", true)
        val derivedFromRaw = if (canDerive) {
            WebMangaCreator.deriveFullResolutionCandidates(rawUrl, includeSpeculative = false)
        } else emptyList()
        val derivedFromHigh = if (canDerive && !highRes.isNullOrBlank() && !highRes.equals(rawUrl, ignoreCase = true)) {
            WebMangaCreator.deriveFullResolutionCandidates(highRes, includeSpeculative = false)
        } else emptyList()
        val learnedFromRaw = if (canDerive) {
            OriginalQualityOracle.predictCandidates(rawUrl)
        } else emptyList()
        val learnedFromHigh = if (canDerive && !highRes.isNullOrBlank() && !highRes.equals(rawUrl, ignoreCase = true)) {
            OriginalQualityOracle.predictCandidates(highRes)
        } else emptyList()
        val allCands = (learnedFromHigh + learnedFromRaw + listOfNotNull(highRes) + derivedFromHigh + derivedFromRaw + cands + listOf(rawUrl))
            .distinct()
            .take(18)
        val nonThumbHighRes = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
        val resolvedHighRes = nonThumbHighRes ?: highRes ?: allCands.firstOrNull() ?: rawUrl
        val tgMid = obj.optString("mid").trim()
        val tgPeerId = obj.optString("peerId").trim()
        val tgSubIdx = obj.optInt("subIdx", 0).coerceAtLeast(0)
        val tgScrollTop = obj.optInt("scrollTop", -1)
        val tgDistFromBottom = obj.optInt("distFromBottom", -1)
        val tgShared = obj.optInt("shared", 0) == 1
        return InteractiveSelectedImageItem(
            key = key,
            url = rawUrl,
            highResUrl = resolvedHighRes,
            viewerPageUrl = viewer,
            alt = alt,
            width = width,
            height = height,
            isCanvasDataUri = isCanvas,
            pageUrl = pageUrl,
            cookies = cookies,
            userAgent = userAgent,
            candidateUrls = allCands,
            tgMid = tgMid,
            tgPeerId = tgPeerId,
            tgSubIdx = tgSubIdx,
            tgScrollTop = tgScrollTop,
            tgDistFromBottom = tgDistFromBottom,
            tgShared = tgShared
        )
    }

    fun buildStagedChapters(
        chapters: List<InteractiveSelectionChapter>,
        fallbackPageUrl: String,
        fallbackUa: String,
        fallbackCookies: String
    ): List<StagedWebChapter> {
        val nonEmpty = chapters.filter { it.items.isNotEmpty() }
        return nonEmpty.mapIndexed { chIdx, ch ->
            val first = ch.items.firstOrNull()
            val seenKeys = LinkedHashSet<String>()
            val seenResolvedUrls = LinkedHashSet<String>()
            val uniqueImages = mutableListOf<ExtractedWebImage>()
            ch.items.forEachIndexed { imgIdx, item ->
                val dedupKey = item.key.trim()
                val effectiveUrl = (item.highResUrl ?: item.url).trim()
                val canonicalUrlKey = if (effectiveUrl.startsWith("data:", true) || effectiveUrl.startsWith("file:", true)) {
                    dedupKey
                } else {
                    effectiveUrl.lowercase()
                }
                if (seenKeys.add(dedupKey) && seenResolvedUrls.add(canonicalUrlKey)) {
                    uniqueImages.add(
                        ExtractedWebImage(
                            id = "${ch.id}_img_$imgIdx",
                            url = item.url,
                            width = item.width,
                            height = item.height,
                            alt = item.alt,
                            isCanvasDataUri = item.isCanvasDataUri || item.url.startsWith("data:image", true),
                            selected = true,
                            highResUrl = item.highResUrl ?: item.url,
                            viewerPageUrl = item.viewerPageUrl,
                            candidateUrls = item.candidateUrls
                        )
                    )
                }
            }
            StagedWebChapter(
                id = ch.id,
                chapterNumber = chIdx + 1,
                title = ch.title.trim().ifBlank { "Capítulo ${chIdx + 1}" },
                pageUrl = first?.pageUrl?.ifBlank { fallbackPageUrl } ?: fallbackPageUrl,
                userAgent = first?.userAgent?.ifBlank { fallbackUa } ?: fallbackUa,
                cookies = first?.cookies?.ifBlank { fallbackCookies } ?: fallbackCookies,
                images = uniqueImages
            )
        }
    }

    val SELECTOR_RUNTIME_JS: String = """
        (function() {
          if (window.__kuroSelectMode) {
            return;
          }
          var BRIDGE = window['__kuroSelectBridge'];
          var BLOB_BRIDGE = window['__kuroManualBlobBridge'];
          var ROOT_ID = '__kuro_sel_root';
          var STYLE_ID = '__kuro_sel_style';

          var active = false;
          var suspended = false;
          var activeChapterId = '';
          var chapterStates = []; // [{ id, index, title, keys: [] }]
          var activeKeyMap = {};  // key -> 1-based order
          var otherKeyMap = {};   // key -> 'Cap. N'
          var candidates = [];    // [{ sid, key, el, url, highResUrl, viewerPageUrl, alt, width, height, isCanvas, candidates }]
          var bySid = {};
          var boxesBySid = {};    // sid -> { box, badge, tag, lastL, lastT, lastW, lastH, lastState }
          var nextSid = 1;
          var listenersAttached = false;
          var observer = null;
          var rescanTimer = null;
          var scrollScanTimer = null;
          var lastScrollScanAt = 0;
          var lastShadowWalkAt = 0;
          var cachedImgShadowRoots = [];
          var rafId = null;
          var touchStartX = 0;
          var touchStartY = 0;
          var touchMoved = false;
          var touchStartTime = 0;
          var lastReportedCount = -1;

          function isTelegramWebApp() {
            var h = (location.hostname || '').toLowerCase();
            if (h === 'web.telegram.org' || h.slice(-17) === '.web.telegram.org') return true;
            if ((h === 'telegram.org' || h.slice(-13) === '.telegram.org') && /^\/[kaz]\b/i.test(location.pathname || '')) return true;
            return false;
          }

          function getTgPeerScope() {
            try {
              var h = String(location.hash || '').split('?')[0];
              if (h && h.length > 1) return h.replace(/^#/, '');
            } catch (e) {}
            return location.pathname || 'tg';
          }

          function findTgScrollInfo(el) {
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
              } catch (e) {}
              cur = cur.parentElement;
            }
            return { st: -1, db: -1, shared: 0 };
          }

          function isTelegramIgnoredUiImg(el) {
            if (!el || !isTelegramWebApp()) return false;
            try {
              if (el.closest && el.closest(
                '.media-viewer-whole, #MediaViewer, .MediaViewer, ' +
                '.Avatar, .avatar-photo, .peer-avatar, .avatar-like, ' +
                '.chatlist, .ChatList, .LeftColumn, .folders-tabs, .sidebar-header, .ChatInfo, .chat-info, ' +
                '.chat-background, .chat-background-item, .wallpaper, .MiddleColumn__bg, ' +
                '.emoji-dropdown, .emoticons-menu, .stickers-padding, .sticker-container, .stickers-container, ' +
                '.Sticker, .sticker, .media-sticker, .AnimatedSticker, [data-sticker-set-id], ' +
                '.Emoji, .custom-emoji, .Reaction, .reaction, ' +
                '.reply, .Reply, .embedded-message, .btn-icon, .menu-item, .ContextMenu'
              )) return true;
              var cls = (el.className || '').toString().toLowerCase();
              if (cls.indexOf('avatar') !== -1 || cls.indexOf('emoji') !== -1 ||
                  cls.indexOf('sticker') !== -1 || cls.indexOf('reaction') !== -1 ||
                  cls.indexOf('wallpaper') !== -1 || cls.indexOf('rlottie') !== -1) return true;
              if (el.tagName === 'IMG' || el.tagName === 'CANVAS') {
                if (cls.indexOf('blurred') !== -1 || cls.indexOf('blur') !== -1) return true;
                try {
                  var csTg = window.getComputedStyle ? window.getComputedStyle(el) : null;
                  if (csTg && csTg.filter && csTg.filter.indexOf('blur(') !== -1) {
                    var hostBox = el.closest ? el.closest('.media-container, .attachment, .album-item, .grouped-item, .Media, .grid-item') : null;
                    if (hostBox && hostBox.querySelector('img.media-photo:not(.thumbnail):not(.blurred), img.full-media')) {
                      return true;
                    }
                  }
                } catch (eCs) {}
              }
            } catch (e) {}
            return false;
          }

          function extractTelegramMediaMeta(el) {
            if (!el || !isTelegramWebApp()) return null;
            var container = el.closest ? el.closest('[data-mid], [data-message-id], .grid-item[data-mid], .Media[data-message-id], .bubble, .Message') : null;
            if (!container) return null;
            var mid = container.getAttribute('data-mid') || container.getAttribute('data-message-id') || '';
            if (!mid && container.id) {
              var idMatch = container.id.match(/^(?:message|shared-media)-?(-?\d+)$/i);
              if (idMatch && idMatch[1]) mid = idMatch[1];
            }
            if (!mid) return null;
            var peerId = container.getAttribute('data-peer-id') || (container.closest && container.closest('[data-peer-id]') ? container.closest('[data-peer-id]').getAttribute('data-peer-id') : '') || getTgPeerScope();
            var subIdx = 0;
            var albumSlot = el.closest ? el.closest('.album-item, .grouped-item, .media-container, .Media, .grid-item') : null;
            if (albumSlot && container !== albumSlot) {
              var siblings = container.querySelectorAll('.album-item, .grouped-item');
              for (var si = 0; si < siblings.length; si++) {
                if (siblings[si] === albumSlot) {
                  subIdx = si;
                  break;
                }
              }
            }
            var scrollInfo = findTgScrollInfo(container);
            return {
              mid: mid,
              peerId: peerId,
              subIdx: subIdx,
              scrollTop: scrollInfo.st,
              distFromBottom: scrollInfo.db,
              shared: scrollInfo.shared
            };
          }

          function ensureStyle() {
            if (document.getElementById(STYLE_ID)) return;
            var st = document.createElement('style');
            st.id = STYLE_ID;
            st.type = 'text/css';
            st.textContent =
              '#' + ROOT_ID + '{position:absolute;top:0;left:0;width:0;height:0;overflow:visible;pointer-events:none;z-index:2147483646;margin:0;padding:0;border:0;transform:none;}' +
              '.kuro-sel-box{position:absolute;box-sizing:border-box;pointer-events:none;border-radius:6px;transition:border-color 120ms ease,background-color 120ms ease;margin:0;padding:0;}' +
              '.kuro-sel-box.kuro-idle{border:2px solid rgba(255,255,255,0.68);background:rgba(15,15,24,0.06);box-shadow:inset 0 0 0 1px rgba(0,0,0,0.35);}' +
              '.kuro-sel-box.kuro-picked{border:3px solid #8B5CF6;background:rgba(139,92,246,0.18);box-shadow:inset 0 0 0 1px rgba(255,255,255,0.45);}' +
              '.kuro-sel-box.kuro-other{border:2px dashed #10B981;background:rgba(16,185,129,0.10);}' +
              '.kuro-sel-badge{position:absolute;top:6px;right:6px;min-width:28px;height:28px;padding:0 6px;box-sizing:border-box;border-radius:14px;display:flex;align-items:center;justify-content:center;font-family:sans-serif;font-size:13px;font-weight:700;line-height:1;pointer-events:auto;cursor:pointer;user-select:none;-webkit-user-select:none;box-shadow:0 2px 8px rgba(0,0,0,0.48);}' +
              '.kuro-sel-badge.kuro-idle{background:rgba(18,18,28,0.82);color:#FFFFFF;border:1.5px solid rgba(255,255,255,0.85);}' +
              '.kuro-sel-badge.kuro-picked{background:#8B5CF6;color:#FFFFFF;border:2px solid #FFFFFF;}' +
              '.kuro-sel-badge.kuro-other{background:rgba(16,185,129,0.92);color:#FFFFFF;border:1.5px solid #FFFFFF;font-size:11px;}' +
              '.kuro-sel-chip{position:absolute;top:6px;left:6px;padding:2px 6px;border-radius:8px;background:rgba(16,185,129,0.90);color:#FFFFFF;font-family:sans-serif;font-size:10px;font-weight:700;line-height:1.2;pointer-events:none;box-shadow:0 1px 4px rgba(0,0,0,0.4);}';
            var target = document.head || document.documentElement || document.body;
            if (target) target.appendChild(st);
          }

          function ensureRoot() {
            var root = document.getElementById(ROOT_ID);
            if (!root) {
              root = document.createElement('div');
              root.id = ROOT_ID;
              var host = document.documentElement || document.body;
              if (host) host.appendChild(root);
            }
            return root;
          }

          function absUrl(raw) {
            if (!raw) return '';
            var v = ('' + raw).trim();
            if (!v || v.indexOf('javascript:') === 0 || v === '#' || v.indexOf('about:') === 0) return '';
            if (v.indexOf('data:') === 0 || v.indexOf('blob:') === 0) return v;
            try { return new URL(v, window.location.href).href; } catch (e) { return v; }
          }

          function extractUrlWidthHint(u) {
            if (!u) return 0;
            var low = ('' + u).toLowerCase();
            var mQuery = low.match(/[?&](?:w|width|maxw|maxwidth|size|sz)=(\d{2,4})(?:&|$)/);
            if (mQuery && mQuery[1]) return parseInt(mQuery[1], 10) || 0;
            var mCf = low.match(/\/cdn-cgi\/image\/(?:[^/]*?,)?(?:w|width)=(\d{2,4})/);
            if (mCf && mCf[1]) return parseInt(mCf[1], 10) || 0;
            var mDim = low.match(/[\/_-](\d{2,4})x(\d{2,4})(?:\.|\/|\?|$)/);
            if (mDim && mDim[1]) return parseInt(mDim[1], 10) || 0;
            var mGoogle = low.match(/(?:\/|=)(?:s|w)(\d{2,4})(?:-[^/?&#]+)?(?:$|[?&#/])/);
            if (mGoogle && mGoogle[1]) {
              var gv = parseInt(mGoogle[1], 10) || 0;
              return gv === 0 ? 4000 : gv;
            }
            return 0;
          }

          function isLikelyThumbToken(u) {
            if (!u) return false;
            var low = ('' + u).toLowerCase();
            if (/^https?:\/\/(?:t\d*|thumbs?\d*|preview\d*|small\d*|mini\d*)\./i.test(low)) return true;
            if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|samples?|tiny|low)(\/|-|_|\.)/i.test(low)) return true;
            if (/\/\d+[tsm]\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(low)) return true;
            if (/\/\d+_[tsm]\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(low)) return true;
            if (/[\/_-](?:[1-4]\d\d|5[0-5]\d)x\d{2,4}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
            if (/[?&](w|width|h|height|size|resize|sz|maxw|maxwidth)=([1-5]\d\d)(?:&|%2c|x|,|$)/i.test(low)) return true;
            if (/\/(?:[sw]|w_|width_)([1-5]\d\d)(?:-[^\/]+)?\//i.test(low)) return true;
            if (/=(?:s|w|h)(?:1\d\d|2\d\d|3\d\d|4\d\d|5\d\d)(?:-[^?&#]+)?(?:$|[?&#])/i.test(low)) return true;
            if (low.indexOf('/_next/image') !== -1 || low.indexOf('/cdn-cgi/image/') !== -1) {
              var proxyW = extractUrlWidthHint(low);
              if (proxyW > 0 && proxyW < 600) return true;
              if (proxyW >= 600) return false;
              return true;
            }
            if (/([?&]name=(?:small|medium|240x240|360x360|thumb)|:(?:small|medium|thumb)$)/i.test(low)) return true;
            if (/\/images\/thumb\/|\/scale-to-width-down\/|preview\.redd\.it\/|encrypted-tbn\d*\.gstatic\.com/i.test(low)) return true;
            return false;
          }

          function pickBestSrcsetObj(ss, refWidth) {
            if (!ss) return { url: '', score: -1 };
            var rawParts = ('' + ss).split(',');
            var entries = [];
            var buf = '';
            for (var p = 0; p < rawParts.length; p++) {
              var part = rawParts[p];
              if (!buf) {
                buf = part;
              } else {
                var trimmedPart = part.trim();
                var bufTrimmed = buf.trim();
                var bufHasDesc = /\s+[0-9]+(?:\.[0-9]+)?[wx]$/i.test(bufTrimmed);
                var nextIsUrl = /^(https?:\/\/|\/\/|\/|data:image\/)/i.test(trimmedPart);
                if (bufHasDesc || nextIsUrl) {
                  entries.push(bufTrimmed);
                  buf = part;
                } else {
                  buf = buf + ',' + part;
                }
              }
            }
            if (buf && buf.trim()) entries.push(buf.trim());

            var baseDensityWidth = Math.max(refWidth || 0, 600);
            var best = '';
            var bestScore = -1;
            for (var i = 0; i < entries.length; i++) {
              var seg = entries[i].trim().split(/\s+/);
              var u = absUrl(seg[0]);
              if (!u || isTrivialPlaceholder(u)) continue;
              var sc = extractUrlWidthHint(u);
              if (seg[1]) {
                var d = seg[1].toLowerCase();
                var n = parseFloat(d) || 0;
                if (d.indexOf('x') !== -1) sc = Math.max(sc, n * baseDensityWidth);
                else if (n > 0) sc = n;
              }
              if (isLikelyThumbToken(u) && sc <= 0) sc = 200;
              if (sc >= bestScore) { bestScore = sc; best = u; }
            }
            return { url: best, score: bestScore };
          }

          function isTrivialPlaceholder(u) {
            if (!u) return true;
            var low = ('' + u).toLowerCase();
            if (low.indexOf('data:image/svg') === 0) return true;
            if (low.indexOf('data:image/gif') === 0 && low.length < 320) return true;
            if (/\/(favicon|apple-touch-icon|blank\.gif|spacer\.gif|1x1\.gif|pixel\.gif|spinner|loading|loader)\b/i.test(low)) return true;
            if (low.indexOf('placeholder') !== -1 || low.indexOf('transparent.') !== -1 || low.indexOf('blank.') !== -1) return true;
            return false;
          }

          function canonicalKey(rawUrl, fallbackId) {
            if (!rawUrl) return fallbackId;
            if (rawUrl.indexOf('canvas://') === 0 || rawUrl.indexOf('blob:') === 0 || rawUrl.indexOf('data:') === 0) {
              return rawUrl;
            }
            try {
              var u = new URL(rawUrl, window.location.href);
              var params = new URLSearchParams(u.search);
              var kept = [];
              params.forEach(function(val, k) {
                var lk = k.toLowerCase();
                if (lk !== '_' && lk !== 't' && lk !== 'ts' && lk !== 'cb' && lk.indexOf('utm_') !== 0) {
                  kept.push(k + '=' + val);
                }
              });
              kept.sort();
              return u.origin.toLowerCase() + u.pathname + (kept.length ? '?' + kept.join('&') : '');
            } catch (e) {
              return ('' + rawUrl).trim();
            }
          }

          function isVisibleRect(el, rect) {
            if (!rect || rect.width <= 0 || rect.height <= 0) return false;
            var okSize = (rect.width >= 44 && rect.height >= 44) ||
              (rect.width >= 180 && rect.height >= 28) ||
              (rect.height >= 180 && rect.width >= 28);
            if (!okSize) return false;
            if (el.style) {
              if (el.style.display === 'none' || el.style.visibility === 'hidden' || el.style.opacity === '0') {
                return false;
              }
            }
            if (el.offsetParent === null && (!el.style || el.style.position !== 'fixed')) {
              var cs = null;
              try {
                var elWin = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                cs = elWin.getComputedStyle(el);
              } catch (e) {}
              if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') <= 0.02)) {
                return false;
              }
            }
            return true;
          }

          function deriveMangaHighResList(u) {
            var out = [];
            var seenD = {};
            function pushD(val) {
              if (!val) return;
              var v = ('' + val).trim();
              if (v && v !== u && !seenD[v]) {
                seenD[v] = true;
                out.push(v);
              }
            }
            if (!u || u.indexOf('data:') === 0 || u.indexOf('blob:') === 0) return out;
            try {
              var parsed = new URL(u, window.location.href);
              var host = (parsed.hostname || '').toLowerCase();
              var path = parsed.pathname || '';
              var origin = parsed.origin || '';
              var q = parsed.search || '';

              // 3hentai: t.3hentai.net/d{id}/{page}t.ext OR cdn.3hentai.net/d/{id}/{page}t.ext -> cdn.3hentai.net/d/... & /data/...
              if (host.indexOf('3hentai.net') !== -1) {
                var m3 = path.match(/^(\/(?:d|data)(?:\/\d+|\d+))\/(\d+)(t?)\.(jpe?g|png|webp|avif)$/i);
                if (m3) {
                  var rawDir = m3[1];
                  var pNum = m3[2];
                  var hasT = !!m3[3];
                  var ext = m3[4].toLowerCase();
                  if (hasT || rawDir.indexOf('/d') === 0 || /^t\d*\./i.test(host)) {
                    var cdnOrigin = /^t\d*\./i.test(host) ? (parsed.protocol + '//cdn.3hentai.net') : origin;
                    var dDir = rawDir.replace(/^\/data(\/|\d)/i, '/d$1');
                    var dataDir = rawDir.replace(/^\/d(\/|\d)/i, '/data$1');
                    pushD(cdnOrigin + dDir + '/' + pNum + '.' + ext);
                    pushD(cdnOrigin + dataDir + '/' + pNum + '.' + ext);
                    pushD(cdnOrigin + dDir + '/' + pNum + '.jpg');
                    pushD(cdnOrigin + dDir + '/' + pNum + '.png');
                    pushD(cdnOrigin + dDir + '/' + pNum + '.webp');
                    pushD(cdnOrigin + dataDir + '/' + pNum + '.jpg');
                    pushD(cdnOrigin + dataDir + '/' + pNum + '.png');
                    pushD(cdnOrigin + dataDir + '/' + pNum + '.webp');
                  }
                }
              }

              // nhentai: t*.nhentai.net/galleries/{id}/{page}t.{ext}(.{ext2})? -> i*.nhentai.net/galleries/{id}/{page}.{ext}
              if (host.indexOf('nhentai.net') !== -1 && path.indexOf('/galleries/') !== -1) {
                var mn = path.match(/^(.*)\/(\d+)t\.(jpe?g|png|webp|avif|gif)(?:\.(jpe?g|png|webp|avif|gif))?$/i);
                if (mn) {
                  var nBase = mn[1];
                  var nPage = mn[2];
                  var nExt = mn[3].toLowerCase();
                  var nExt2 = mn[4] ? mn[4].toLowerCase() : '';
                  var iHost = host.charAt(0) === 't' ? ('i' + host.slice(1)) : 'i.nhentai.net';
                  var nHosts = [iHost];
                  if (nHosts.indexOf('i.nhentai.net') === -1) nHosts.push('i.nhentai.net');
                  ['i1.nhentai.net', 'i2.nhentai.net', 'i3.nhentai.net', 'i4.nhentai.net'].forEach(function(mh) {
                    if (nHosts.indexOf(mh) === -1) nHosts.push(mh);
                  });
                  var nExts = [nExt];
                  if (nExt2 && nExts.indexOf(nExt2) === -1) nExts.push(nExt2);
                  ['webp', 'jpg', 'png', 'gif'].forEach(function(ex) {
                    if (nExts.indexOf(ex) === -1 && !(nExt === 'jpeg' && ex === 'jpg')) nExts.push(ex);
                  });
                  nExts.forEach(function(ex) {
                    pushD('https://' + iHost + nBase + '/' + nPage + '.' + ex);
                  });
                  nHosts.slice(1, 4).forEach(function(nh) {
                    pushD('https://' + nh + nBase + '/' + nPage + '.' + nExt);
                    if (nExt2 && nExt2 !== nExt) pushD('https://' + nh + nBase + '/' + nPage + '.' + nExt2);
                  });
                }
              }

              // Generic /{page}t.{ext} -> /{page}.{ext}
              if (/\/\d+t\.(jpe?g|png|webp|avif)$/i.test(path)) {
                var upPath = path.replace(/\/(\d+)t\.(jpe?g|png|webp|avif)$/i, '/$1.$2');
                pushD(origin + upPath + q);
              }

              // Next.js /_next/image?url=...
              if (/\/_next\/image$/i.test(path) && parsed.searchParams.get('url')) {
                var nextInner = absUrl(parsed.searchParams.get('url'));
                if (nextInner) pushD(nextInner);
              }

              // Cloudflare /cdn-cgi/image/<opts>/<target>
              var cfIdx = path.indexOf('/cdn-cgi/image/');
              if (cfIdx >= 0) {
                var afterCf = path.slice(cfIdx + 15);
                var sl = afterCf.indexOf('/');
                if (sl > 0 && sl + 1 < afterCf.length) {
                  var tgt = afterCf.slice(sl + 1);
                  if (/^https?%3A/i.test(tgt)) {
                    try { tgt = decodeURIComponent(tgt); } catch (eDec) {}
                  }
                  var cfBuilt = /^https?:\/\//i.test(tgt) ? tgt : (origin + (tgt.charAt(0) === '/' ? tgt : '/' + tgt));
                  pushD(cfBuilt + (cfBuilt.indexOf('?') === -1 ? q : ''));
                }
              }

              // wsrv.nl / weserv.nl
              if (host === 'wsrv.nl' || host.slice(-8) === '.wsrv.nl' || host.indexOf('weserv.nl') !== -1) {
                var wParam = parsed.searchParams.get('url') || parsed.searchParams.get('src');
                if (wParam) pushD(/^https?:\/\//i.test(wParam) ? wParam : ('https://' + wParam.replace(/^\/+/, '')));
              }

              // Reddit preview -> i.redd.it
              if (host === 'preview.redd.it' && path.length > 1) {
                pushD('https://i.redd.it' + path);
              }

              // WordPress Jetpack i0..i3.wp.com
              if (/^i[0-3]\.wp\.com$/i.test(host) && path.split('/').length >= 3) {
                pushD('https:/' + path);
              }

              // Twitter / X media
              if (host.indexOf('twimg.com') !== -1 && path.indexOf('/media/') !== -1) {
                var tw = new URL(parsed.href);
                tw.searchParams.set('name', 'orig');
                pushD(tw.href);
              }

              // Google / Blogger /s400/ or =s400 -> s0
              var signedAuth = false;
              parsed.searchParams.forEach(function(val, k) {
                var lk = k.toLowerCase();
                if (lk === 'sig' || lk === 'signature' || lk === 'token' || lk === 'auth' ||
                    lk === 'expires' || lk === 'exp' || lk === 'hmac' || lk === 'policy' ||
                    lk === 'key-pair-id' || lk === 'hdnea' || lk === 'st' || lk === 'hash' ||
                    lk.indexOf('x-amz-') === 0 || lk.indexOf('x-goog-') === 0) {
                  signedAuth = true;
                }
              });

              if (!signedAuth) {
                if (/\/(?:s|w|h)\d{2,4}(?:-[a-z0-9_-]+)?\//i.test(parsed.href) && parsed.href.indexOf('/s0/') === -1) {
                  pushD(parsed.href.replace(/\/(?:s|w|h)\d{2,4}(?:-[a-z0-9_-]+)?\//i, '/s0/'));
                }
                if (/=(?:s|w|h)\d{2,4}(?:-[^/?&#]+)?(?=$|[?&#])/i.test(parsed.href) && parsed.href.indexOf('=s0') === -1) {
                  pushD(parsed.href.replace(/=(?:s|w|h)\d{2,4}(?:-[^/?&#]+)?(?=$|[?&#])/i, '=s0'));
                }
                // Strip sizing/quality params cleanly via URLSearchParams (never creating '&token=...')
                var hasResizeParam = false;
                var stripKeys = { w: 1, width: 1, h: 1, height: 1, resize: 1, fit: 1, quality: 1, q: 1, thumb: 1, crop: 1, dpr: 1, maxwidth: 1, maxheight: 1, size: 1, sz: 1, maxw: 1 };
                parsed.searchParams.forEach(function(val, k) {
                  var lk = k.toLowerCase();
                  if (stripKeys[lk]) {
                    var numV = parseInt(val, 10);
                    if (isNaN(numV) || numV < 1200) hasResizeParam = true;
                  }
                });
                if (hasResizeParam) {
                  var cleanU = new URL(parsed.href);
                  Object.keys(stripKeys).forEach(function(sk) { cleanU.searchParams.delete(sk); });
                  pushD(cleanU.href);
                }
              }

              // WordPress -WxH.ext, -scaled.ext, Shopify _medium/_400x
              if (/(-\d{2,4}x\d{2,4}|-scaled)\.(jpe?g|png|webp|avif)$/i.test(path)) {
                pushD(origin + path.replace(/(-\d{2,4}x\d{2,4}|-scaled)\.(jpe?g|png|webp|avif)$/i, '.$2') + q);
              }
              if (/(_(?:pico|icon|thumb|small|compact|medium|large|grande)|_\d{2,4}x(?:\d{2,4})?)\.(jpe?g|png|webp|avif)$/i.test(path)) {
                pushD(origin + path.replace(/(_(?:pico|icon|thumb|small|compact|medium|large|grande)|_\d{2,4}x(?:\d{2,4})?)\.(jpe?g|png|webp|avif)$/i, '.$2') + q);
              }
            } catch (e) {}
            return out;
          }

          function isJunkViewerHref(ah) {
            if (!ah) return true;
            var low = ('' + ah).toLowerCase();
            if (low.indexOf('javascript:') === 0 || low.indexOf('mailto:') === 0 || low.indexOf('tel:') === 0) return true;
            try {
              var u = new URL(ah, window.location.href);
              var cur = new URL(window.location.href);
              if (u.origin === cur.origin && u.pathname === cur.pathname && u.search === cur.search) return true;
              var p = (u.pathname || '').toLowerCase();
              if (/\/(tags?|author|artist|parody|character|group|category|genre|search|login|register|signup|user|account|privacy|terms|dmca|ads?)(\/|$)/i.test(p)) {
                return true;
              }
            } catch (e) {}
            return false;
          }

          function extractImgBestAttrs(img, rect) {
            var cands = [];
            var seen = {};
            function addC(raw) {
              var u = absUrl(raw);
              if (u && !isTrivialPlaceholder(u) && !seen[u]) {
                seen[u] = true;
                cands.push(u);
              }
            }
            var nw = img.naturalWidth || 0;
            var nh = img.naturalHeight || 0;
            var rw = rect ? Math.round(rect.width || 0) : 0;
            var attrW = parseInt(img.getAttribute('width') || '0', 10) || 0;
            var refW = Math.max(rw, attrW, nw);

            var hiAttrs = [
              'data-full-url', 'data-full-img', 'data-image-full', 'data-full', 'data-fullsize', 'data-hires', 'data-hi-res',
              'data-highres', 'data-high-res', 'data-orig-file', 'data-original-src',
              'data-original', 'data-orig', 'data-src-original', 'data-raw', 'data-raw-src',
              'data-big', 'data-zoom-image', 'data-zoom-url', 'data-zoom', 'data-large-file', 'data-large',
              'data-hd', 'data-hd-src', 'data-src-hd', 'data-img-hd', 'data-max',
              'data-max-src', 'data-download', 'data-real-src', 'data-file', 'data-unscaled', 'data-2x'
            ];
            var explicitHiRes = '';
            for (var i = 0; i < hiAttrs.length; i++) {
              var hv = absUrl(img.getAttribute(hiAttrs[i]));
              if (hv && !isTrivialPlaceholder(hv)) {
                addC(hv);
                if (!explicitHiRes) explicitHiRes = hv;
              }
            }
            var parentContainer = img.closest ? img.closest('figure, a, .page-break, .wp-manga-chapter-img') : img.parentElement;
            if (parentContainer && parentContainer !== img) {
              var pAttrs = ['data-full', 'data-full-url', 'data-original', 'data-original-src', 'data-hires', 'data-zoom-image', 'data-zoom', 'data-src-hd', 'data-src'];
              for (var pi = 0; pi < pAttrs.length; pi++) {
                var pv = absUrl(parentContainer.getAttribute(pAttrs[pi]));
                if (pv && !isTrivialPlaceholder(pv)) {
                  addC(pv);
                  if (!explicitHiRes) explicitHiRes = pv;
                }
              }
            }

            var bestSrcset = { url: '', score: -1 };
            if (img.parentElement && img.parentElement.tagName === 'PICTURE') {
              var sources = img.parentElement.querySelectorAll('source[data-srcset], source[srcset]');
              for (var si = 0; si < sources.length; si++) {
                var ps = pickBestSrcsetObj(sources[si].getAttribute('data-srcset') || sources[si].getAttribute('srcset'), refW);
                if (ps.url && ps.score >= bestSrcset.score) bestSrcset = ps;
              }
            }
            var s1 = pickBestSrcsetObj(img.getAttribute('data-srcset'), refW);
            var s2 = pickBestSrcsetObj(img.getAttribute('data-lazy-srcset'), refW);
            var s3 = pickBestSrcsetObj(img.getAttribute('srcset'), refW);
            var sPool = [s1, s2, s3];
            for (var spIdx = 0; spIdx < sPool.length; spIdx++) {
              if (sPool[spIdx].url && sPool[spIdx].score >= bestSrcset.score) {
                bestSrcset = sPool[spIdx];
              }
            }
            if (bestSrcset.url) addC(bestSrcset.url);

            var lazyAttrs = [
              'data-src', 'data-lazy-src', 'data-lazy-url', 'data-lazy-load', 'data-lazy',
              'data-actualsrc', 'data-image-src', 'data-img-src', 'data-src-webp', 'data-source',
              'data-url', 'data-img', 'data-image', 'data-echo', 'data-cfsrc',
              'data-wpfc-original-src', 'data-fallback-src'
            ];
            var firstLazy = '';
            for (var li = 0; li < lazyAttrs.length; li++) {
              var lv = absUrl(img.getAttribute(lazyAttrs[li]));
              if (lv && !isTrivialPlaceholder(lv)) {
                addC(lv);
                if (!firstLazy) firstLazy = lv;
              }
            }
            var renderedSrc = absUrl(img.currentSrc || img.getAttribute('src') || img.src);
            if (renderedSrc && !isTrivialPlaceholder(renderedSrc)) addC(renderedSrc);

            var anchor = img.closest ? img.closest('a[href]') : null;
            var viewerUrl = '';
            if (anchor) {
              var ah = absUrl(anchor.getAttribute('href'));
              if (ah && !isTrivialPlaceholder(ah)) {
                if (/\.(jpe?g|png|webp|avif|gif|bmp)(?:[?#]|$)/i.test(ah)) {
                  if (!seen[ah]) { seen[ah] = true; cands.unshift(ah); }
                  if (!explicitHiRes) explicitHiRes = ah;
                } else if (!isJunkViewerHref(ah)) {
                  viewerUrl = ah;
                }
              }
            }

            // Pick raw DOM URL (preserving original src as fallback) and derived high-res list
            var domDirect = '';
            if (renderedSrc && !isTrivialPlaceholder(renderedSrc) && !isLikelyThumbToken(renderedSrc) && (nw >= 450 || !firstLazy || isLikelyThumbToken(firstLazy))) {
              domDirect = renderedSrc;
            } else if (firstLazy && (!renderedSrc || isTrivialPlaceholder(renderedSrc) || isLikelyThumbToken(renderedSrc) || !isLikelyThumbToken(firstLazy))) {
              domDirect = firstLazy;
            } else {
              domDirect = renderedSrc || firstLazy || cands[0] || '';
            }

            var orderedCands = [];
            var seenO = {};
            function pushO(v) {
              if (v && !seenO[v]) { seenO[v] = true; orderedCands.push(v); }
            }
            if (explicitHiRes) pushO(explicitHiRes);
            if (bestSrcset.url && (!domDirect || isLikelyThumbToken(domDirect) || !isLikelyThumbToken(bestSrcset.url))) {
              pushO(bestSrcset.url);
            }
            for (var ci = 0; ci < cands.length; ci++) {
              var dList = deriveMangaHighResList(cands[ci]);
              for (var di = 0; di < dList.length; di++) {
                pushO(dList[di]);
              }
            }
            for (var cj = 0; cj < cands.length; cj++) {
              pushO(cands[cj]);
            }
            if (domDirect) pushO(domDirect);

            var bestHighRes = '';
            for (var ok = 0; ok < orderedCands.length; ok++) {
              if (!isLikelyThumbToken(orderedCands[ok])) {
                bestHighRes = orderedCands[ok];
                break;
              }
            }
            if (!bestHighRes) bestHighRes = explicitHiRes || bestSrcset.url || orderedCands[0] || domDirect;

            // Only drop viewerPageUrl when image is genuinely full-size (>=1000px natural) and non-thumbnail.
            // Mid-size previews (500-999px) MUST retain viewerPageUrl so the oracle can verify true originals.
            if (viewerUrl && (nw >= 1000 || nh >= 1000) && bestHighRes && !isLikelyThumbToken(bestHighRes)) {
              viewerUrl = '';
            }

            return {
              url: domDirect || orderedCands[0] || '',
              highResUrl: bestHighRes || domDirect || orderedCands[0] || '',
              viewerPageUrl: viewerUrl,
              candidates: orderedCands.slice(0, 14)
            };
          }

          function rebuildStateMaps() {
            activeKeyMap = {};
            otherKeyMap = {};
            for (var i = 0; i < chapterStates.length; i++) {
              var ch = chapterStates[i];
              var keys = ch.keys || [];
              if (ch.id === activeChapterId) {
                for (var k = 0; k < keys.length; k++) {
                  activeKeyMap[keys[k]] = k + 1;
                }
              } else {
                var tag = 'Cap. ' + (ch.index || (i + 1));
                for (var j = 0; j < keys.length; j++) {
                  if (!otherKeyMap[keys[j]]) otherKeyMap[keys[j]] = tag;
                }
              }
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

          function scanCandidates() {
            if (!active || suspended) return;
            var tgSite = isTelegramWebApp();
            var nextList = [];
            var nextBySid = {};

            // 1. <img> elements (including open shadow DOM and same-origin iframes)
            var imgs = [];
            var nowMs = Date.now();
            var refreshShadow = (nowMs - lastShadowWalkAt >= 800) || !cachedImgShadowRoots.length;
            if (refreshShadow) {
              lastShadowWalkAt = nowMs;
              cachedImgShadowRoots = [];
            }
            function walkImgs(root, depth) {
              if (!root || depth > 3) return;
              try {
                var foundImgs = root.querySelectorAll('img');
                for (var fi = 0; fi < foundImgs.length; fi++) imgs.push(foundImgs[fi]);
                var iframes = root.querySelectorAll('iframe');
                for (var ii = 0; ii < iframes.length; ii++) {
                  try {
                    if (iframes[ii].contentDocument) walkImgs(iframes[ii].contentDocument, depth + 1);
                  } catch (_) {}
                }
                if (refreshShadow) {
                  var allNodes = root.querySelectorAll('*');
                  var lim = Math.min(allNodes.length, 2000);
                  for (var ni = 0; ni < lim; ni++) {
                    var n = allNodes[ni];
                    if (n.shadowRoot) {
                      cachedImgShadowRoots.push(n.shadowRoot);
                      walkImgs(n.shadowRoot, depth + 1);
                    }
                  }
                }
              } catch (_) {}
            }
            walkImgs(document, 0);
            if (!refreshShadow && cachedImgShadowRoots.length) {
              for (var sri = 0; sri < cachedImgShadowRoots.length; sri++) {
                walkImgs(cachedImgShadowRoots[sri], 1);
              }
            }
            for (var i = 0; i < imgs.length; i++) {
              var img = imgs[i];
              if (img.closest && img.closest('#' + ROOT_ID)) continue;
              if (tgSite && isTelegramIgnoredUiImg(img)) continue;
              var rect = getRectInTopViewport(img);
              if (!rect || !isVisibleRect(img, rect)) continue;
              var info = extractImgBestAttrs(img, rect);
              if (!info.url && !info.highResUrl) continue;
              var nw = img.naturalWidth || 0;
              var nh = img.naturalHeight || 0;
              var attrW = parseInt(img.getAttribute('width') || '0', 10) || 0;
              var attrH = parseInt(img.getAttribute('height') || '0', 10) || 0;
              // Skip tiny real icons only if there are no lazy/high-res upgrades available
              if (nw > 0 && nh > 0 && nw <= 24 && nh <= 24 && info.highResUrl === info.url && rect.width < 64 && rect.height < 64) {
                continue;
              }
              var primaryUrl = info.highResUrl || info.url;
              var sid = img.getAttribute('data-kuro-sel-id');
              if (!sid) {
                sid = 'ks_' + (nextSid++);
                img.setAttribute('data-kuro-sel-id', sid);
              }
              var tgMeta = tgSite ? extractTelegramMediaMeta(img) : null;
              var key = (tgMeta && tgMeta.mid)
                ? ('tg:' + tgMeta.peerId + ':' + tgMeta.mid + (tgMeta.subIdx > 0 ? ('#' + tgMeta.subIdx) : ''))
                : canonicalKey(info.viewerPageUrl || primaryUrl, sid);
              var cand = {
                sid: sid,
                key: key,
                el: img,
                url: info.url || primaryUrl,
                highResUrl: primaryUrl,
                viewerPageUrl: info.viewerPageUrl || '',
                alt: (img.getAttribute('alt') || '').trim(),
                // Report TRUE intrinsic dimensions when decoded so CSS-stretched thumbnails never masquerade as HD originals
                width: (nw > 0 && nh > 0) ? nw : Math.max(attrW, Math.round(rect.width)),
                height: (nw > 0 && nh > 0) ? nh : Math.max(attrH, Math.round(rect.height)),
                isCanvas: false,
                candidates: info.candidates,
                mid: tgMeta ? tgMeta.mid : '',
                peerId: tgMeta ? tgMeta.peerId : '',
                subIdx: tgMeta ? tgMeta.subIdx : 0,
                scrollTop: tgMeta ? tgMeta.scrollTop : -1,
                distFromBottom: tgMeta ? tgMeta.distFromBottom : -1,
                shared: tgMeta ? tgMeta.shared : 0,
                docTop: rect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: rect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(cand);
              nextBySid[sid] = cand;
            }

            // 2. <canvas> elements (manga readers that render pages onto canvas)
            var canvases = document.querySelectorAll('canvas');
            for (var ci = 0; ci < canvases.length; ci++) {
              var cv = canvases[ci];
              if (cv.closest && cv.closest('#' + ROOT_ID)) continue;
              if (tgSite && isTelegramIgnoredUiImg(cv)) continue;
              if ((cv.width || 0) < 120 || (cv.height || 0) < 120) continue;
              var crect = cv.getBoundingClientRect();
              if (!isVisibleRect(cv, crect)) continue;
              var csid = cv.getAttribute('data-kuro-sel-id');
              if (!csid) {
                csid = 'ksc_' + (nextSid++);
                cv.setAttribute('data-kuro-sel-id', csid);
              }
              var tgCvMeta = tgSite ? extractTelegramMediaMeta(cv) : null;
              var cKey = cv.getAttribute('data-kuro-sel-canvas-key');
              if (tgCvMeta && tgCvMeta.mid) {
                cKey = 'tg:' + tgCvMeta.peerId + ':' + tgCvMeta.mid + (tgCvMeta.subIdx > 0 ? ('#' + tgCvMeta.subIdx) : '');
                cv.setAttribute('data-kuro-sel-canvas-key', cKey);
              } else if (!cKey) {
                cKey = 'canvas://' + (window.location.pathname || '/') + '#' + csid + '_' + cv.width + 'x' + cv.height;
                cv.setAttribute('data-kuro-sel-canvas-key', cKey);
              }
              var ccand = {
                sid: csid,
                key: cKey,
                el: cv,
                url: cKey,
                highResUrl: cKey,
                viewerPageUrl: '',
                alt: 'Canvas ' + cv.width + 'x' + cv.height,
                width: Math.max(cv.width || 0, Math.round(crect.width)),
                height: Math.max(cv.height || 0, Math.round(crect.height)),
                isCanvas: true,
                candidates: [cKey],
                mid: tgCvMeta ? tgCvMeta.mid : '',
                peerId: tgCvMeta ? tgCvMeta.peerId : '',
                subIdx: tgCvMeta ? tgCvMeta.subIdx : 0,
                scrollTop: tgCvMeta ? tgCvMeta.scrollTop : -1,
                distFromBottom: tgCvMeta ? tgCvMeta.distFromBottom : -1,
                shared: tgCvMeta ? tgCvMeta.shared : 0,
                docTop: crect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: crect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(ccand);
              nextBySid[csid] = ccand;
            }

            // 3. Large CSS background-image / data-bg readers (and Telegram Shared Media background-image tiles)
            var bgNodes = document.querySelectorAll(
              tgSite
                ? '[data-mid] .grid-item-media, [data-mid] .media-photo, [data-message-id] .media-photo, .grid-item[data-mid] [style*="background-image"], .Media[data-message-id] [style*="background-image"], [data-mid] [style*="background-image"], [data-message-id] [style*="background-image"]'
                : '[data-bg], [data-background-image], [data-background], [style*="background-image"], [style*="background:"]'
            );
            var bgCap = Math.min(bgNodes.length, tgSite ? 220 : 120);
            var minBgDim = tgSite ? 64 : 150;
            for (var bi = 0; bi < bgCap; bi++) {
              var bn = bgNodes[bi];
              if (bn.closest && bn.closest('#' + ROOT_ID)) continue;
              if (tgSite && isTelegramIgnoredUiImg(bn)) continue;
              if (bn.querySelector && bn.querySelector('img, canvas')) continue;
              var brect = bn.getBoundingClientRect();
              if (brect.width < minBgDim || brect.height < minBgDim) continue;
              var bcs = null;
              try { bcs = window.getComputedStyle(bn); } catch (e) {}
              if (bcs && (bcs.display === 'none' || bcs.visibility === 'hidden' || parseFloat(bcs.opacity || '1') <= 0.02)) continue;
              var rawBg = bn.getAttribute('data-bg') || bn.getAttribute('data-background-image') || bn.getAttribute('data-background') || '';
              var bgUrl = absUrl(rawBg);
              if ((!bgUrl || isTrivialPlaceholder(bgUrl)) && bcs && bcs.backgroundImage && bcs.backgroundImage !== 'none') {
                var bm = bcs.backgroundImage.match(/url\(\s*["']?([^"')]+)["']?\s*\)/i);
                if (bm && bm[1]) bgUrl = absUrl(bm[1]);
              }
              if (!bgUrl || isTrivialPlaceholder(bgUrl)) continue;
              var bgDerived = deriveMangaHighResList(bgUrl);
              var bgCands = bgDerived.concat([bgUrl]);
              var bgBest = bgDerived[0] || bgUrl;
              var bsid = bn.getAttribute('data-kuro-sel-id');
              if (!bsid) {
                bsid = 'ksb_' + (nextSid++);
                bn.setAttribute('data-kuro-sel-id', bsid);
              }
              var tgBgMeta = tgSite ? extractTelegramMediaMeta(bn) : null;
              var bKey = (tgBgMeta && tgBgMeta.mid)
                ? ('tg:' + tgBgMeta.peerId + ':' + tgBgMeta.mid + (tgBgMeta.subIdx > 0 ? ('#' + tgBgMeta.subIdx) : ''))
                : canonicalKey(bgBest, bsid);
              var bcand = {
                sid: bsid,
                key: bKey,
                el: bn,
                url: bgUrl,
                highResUrl: bgBest,
                viewerPageUrl: '',
                alt: '',
                width: Math.round(brect.width),
                height: Math.round(brect.height),
                isCanvas: false,
                candidates: bgCands,
                mid: tgBgMeta ? tgBgMeta.mid : '',
                peerId: tgBgMeta ? tgBgMeta.peerId : '',
                subIdx: tgBgMeta ? tgBgMeta.subIdx : 0,
                scrollTop: tgBgMeta ? tgBgMeta.scrollTop : -1,
                distFromBottom: tgBgMeta ? tgBgMeta.distFromBottom : -1,
                shared: tgBgMeta ? tgBgMeta.shared : 0,
                docTop: brect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: brect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(bcand);
              nextBySid[bsid] = bcand;
            }

            // On Telegram, deduplicate overlapping blurred/canvas/bg elements sharing the exact same tg:peer:mid#subIdx slot
            if (tgSite && nextList.length > 1) {
              var tgBestByKey = {};
              var dedupList = [];
              var tgRank = function(c) {
                var r = 0;
                if (c.el && c.el.tagName === 'IMG') r += 300;
                else if (c.isCanvas) r += 150;
                else r += 50;
                if (c.el && c.el.className) {
                  var ec = (c.el.className || '').toString().toLowerCase();
                  if (ec.indexOf('media-photo') !== -1 || ec.indexOf('full-media') !== -1) r += 80;
                  if (ec.indexOf('thumbnail') !== -1 || ec.indexOf('thumb') !== -1) r -= 120;
                }
                r += Math.min(50, Math.floor(((c.width || 0) * (c.height || 0)) / 50000));
                return r;
              };
              for (var ti = 0; ti < nextList.length; ti++) {
                var tc = nextList[ti];
                if (tc.key && tc.key.indexOf('tg:') === 0) {
                  var prevTc = tgBestByKey[tc.key];
                  if (!prevTc) {
                    tgBestByKey[tc.key] = tc;
                  } else if (tgRank(tc) > tgRank(prevTc)) {
                    delete nextBySid[prevTc.sid];
                    tgBestByKey[tc.key] = tc;
                  } else {
                    delete nextBySid[tc.sid];
                  }
                } else {
                  dedupList.push(tc);
                }
              }
              for (var tk in tgBestByKey) {
                if (Object.prototype.hasOwnProperty.call(tgBestByKey, tk)) {
                  dedupList.push(tgBestByKey[tk]);
                }
              }
              nextList = dedupList;
            }

            // Reading order: top-to-bottom, left-to-right
            nextList.sort(function(a, b) {
              var dy = a.docTop - b.docTop;
              if (Math.abs(dy) > 12) return dy;
              return a.docLeft - b.docLeft;
            });

            candidates = nextList;
            bySid = nextBySid;

            if (BRIDGE && BRIDGE.onDetectedCountChanged && nextList.length !== lastReportedCount) {
              lastReportedCount = nextList.length;
              try { BRIDGE.onDetectedCountChanged(nextList.length); } catch (e) {}
            }
          }

          function serializeCandidate(c) {
            return {
              key: c.key,
              url: c.url,
              highResUrl: c.highResUrl,
              viewerPageUrl: c.viewerPageUrl,
              alt: c.alt,
              width: c.width,
              height: c.height,
              isCanvas: !!c.isCanvas,
              candidates: c.candidates || [],
              mid: c.mid || '',
              peerId: c.peerId || '',
              subIdx: c.subIdx || 0,
              scrollTop: typeof c.scrollTop === 'number' ? c.scrollTop : -1,
              distFromBottom: typeof c.distFromBottom === 'number' ? c.distFromBottom : -1,
              shared: c.shared ? 1 : 0
            };
          }

          function syncPositionsAndBadges() {
            if (!active || suspended) return;
            ensureStyle();
            var root = ensureRoot();
            if (!root) return;
            var rootRect = root.getBoundingClientRect();

            var validSids = {};
            for (var i = 0; i < candidates.length; i++) {
              var c = candidates[i];
              if (!c.el || !isElementAlive(c.el)) continue;
              var rect = getRectInTopViewport(c.el);
              if (!rect || rect.width <= 1 || rect.height <= 1) continue;
              validSids[c.sid] = true;

              var entry = boxesBySid[c.sid];
              if (!entry) {
                var box = document.createElement('div');
                box.className = 'kuro-sel-box kuro-idle';
                box.setAttribute('data-kuro-sel-box-for', c.sid);
                var badge = document.createElement('div');
                badge.className = 'kuro-sel-badge kuro-idle';
                badge.setAttribute('data-kuro-sel-badge-for', c.sid);
                badge.textContent = '+';
                box.appendChild(badge);
                var chip = document.createElement('div');
                chip.className = 'kuro-sel-chip';
                chip.style.display = 'none';
                box.appendChild(chip);
                root.appendChild(box);
                entry = {
                  box: box,
                  badge: badge,
                  chip: chip,
                  lastL: -999999,
                  lastT: -999999,
                  lastW: -1,
                  lastH: -1,
                  lastVisual: ''
                };
                boxesBySid[c.sid] = entry;
              }

              var left = Math.round(rect.left - rootRect.left);
              var top = Math.round(rect.top - rootRect.top);
              var w = Math.round(rect.width);
              var h = Math.round(rect.height);

              if (entry.lastL !== left) { entry.box.style.left = left + 'px'; entry.lastL = left; }
              if (entry.lastT !== top) { entry.box.style.top = top + 'px'; entry.lastT = top; }
              if (entry.lastW !== w) { entry.box.style.width = w + 'px'; entry.lastW = w; }
              if (entry.lastH !== h) { entry.box.style.height = h + 'px'; entry.lastH = h; }

              var orderNum = activeKeyMap[c.key] || 0;
              var otherTag = otherKeyMap[c.key] || '';
              var visualState = orderNum > 0 ? ('p:' + orderNum + ':' + otherTag) : ('i:' + otherTag);
              if (entry.lastVisual !== visualState) {
                entry.lastVisual = visualState;
                if (orderNum > 0) {
                  entry.box.className = 'kuro-sel-box kuro-picked';
                  entry.badge.className = 'kuro-sel-badge kuro-picked';
                  entry.badge.textContent = '' + orderNum;
                } else if (otherTag) {
                  entry.box.className = 'kuro-sel-box kuro-other';
                  entry.badge.className = 'kuro-sel-badge kuro-other';
                  entry.badge.textContent = '+';
                } else {
                  entry.box.className = 'kuro-sel-box kuro-idle';
                  entry.badge.className = 'kuro-sel-badge kuro-idle';
                  entry.badge.textContent = '+';
                }
                if (otherTag) {
                  entry.chip.textContent = otherTag;
                  entry.chip.style.display = 'block';
                } else {
                  entry.chip.style.display = 'none';
                }
              }
            }

            for (var existingSid in boxesBySid) {
              if (Object.prototype.hasOwnProperty.call(boxesBySid, existingSid) && !validSids[existingSid]) {
                var stale = boxesBySid[existingSid];
                if (stale && stale.box && stale.box.parentNode) {
                  stale.box.parentNode.removeChild(stale.box);
                }
                delete boxesBySid[existingSid];
              }
            }
          }

          function schedulePositionSync() {
            if (!active || suspended) return;
            if (isTelegramWebApp()) {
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
              return;
            }
            if (rafId !== null) return;
            rafId = window.requestAnimationFrame(function() {
              rafId = null;
              if (!active || suspended) return;
              syncPositionsAndBadges();
            });
          }

          function scheduleRescan() {
            if (!active || suspended || rescanTimer !== null) return;
            rescanTimer = setTimeout(function() {
              rescanTimer = null;
              if (!active || suspended) return;
              scanCandidates();
              syncPositionsAndBadges();
            }, isTelegramWebApp() ? 150 : 350);
          }

          function onImgLoad(ev) {
            if (!active || suspended) return;
            var t = ev && ev.target;
            if (t && t.tagName === 'IMG') {
              scheduleRescan();
            }
          }

          function onTouchStart(ev) {
            if (!active || suspended || !ev.touches || !ev.touches.length) return;
            touchStartX = ev.touches[0].clientX;
            touchStartY = ev.touches[0].clientY;
            touchMoved = false;
            touchStartTime = Date.now();
          }

          function onTouchMove(ev) {
            if (!active || suspended || !ev.touches || !ev.touches.length) return;
            var dx = Math.abs(ev.touches[0].clientX - touchStartX);
            var dy = Math.abs(ev.touches[0].clientY - touchStartY);
            if (dx > 10 || dy > 10) touchMoved = true;
          }

          function findHitCandidate(e) {
            var t = e.target;
            if (t && t.closest) {
              var badge = t.closest('[data-kuro-sel-badge-for]');
              if (badge) {
                var bSid = badge.getAttribute('data-kuro-sel-badge-for');
                if (bSid && bySid[bSid]) return bySid[bSid];
              }
            }
            var cx = typeof e.clientX === 'number' ? e.clientX : -1;
            var cy = typeof e.clientY === 'number' ? e.clientY : -1;
            if (cx >= 0 && cy >= 0 && document.elementsFromPoint) {
              var els = document.elementsFromPoint(cx, cy);
              for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!el || (el.closest && el.closest('#' + ROOT_ID))) continue;
                var sid = el.getAttribute && el.getAttribute('data-kuro-sel-id');
                if (sid && bySid[sid]) return bySid[sid];
              }
            }
            if (cx >= 0 && cy >= 0) {
              for (var j = 0; j < candidates.length; j++) {
                var c = candidates[j];
                if (!c.el) continue;
                var r = getRectInTopViewport(c.el);
                if (r && cx >= r.left && cx <= r.right && cy >= r.top && cy <= r.bottom) {
                  return c;
                }
              }
            }
            return null;
          }

          function onDocClick(e) {
            if (!active || suspended) return;
            if (touchMoved && (Date.now() - touchStartTime) < 600) return;
            var hit = findHitCandidate(e);
            if (!hit) return;

            e.preventDefault();
            e.stopPropagation();
            if (e.stopImmediatePropagation) e.stopImmediatePropagation();

            // Optimistic local toggle for immediate badge response
            var curOrder = activeKeyMap[hit.key] || 0;
            for (var i = 0; i < chapterStates.length; i++) {
              if (chapterStates[i].id === activeChapterId) {
                var keys = chapterStates[i].keys || [];
                if (curOrder > 0) {
                  chapterStates[i].keys = keys.filter(function(k) { return k !== hit.key; });
                } else {
                  keys.push(hit.key);
                  chapterStates[i].keys = keys;
                }
                break;
              }
            }
            rebuildStateMaps();
            syncPositionsAndBadges();

            if (BRIDGE && BRIDGE.onToggleImage) {
              try {
                BRIDGE.onToggleImage(JSON.stringify(serializeCandidate(hit)));
              } catch (err) {}
            }
            return false;
          }

          function attachListeners() {
            if (listenersAttached) return;
            listenersAttached = true;
            window.addEventListener('scroll', schedulePositionSync, true);
            window.addEventListener('resize', schedulePositionSync, true);
            if (window.visualViewport) {
              window.visualViewport.addEventListener('resize', schedulePositionSync);
              window.visualViewport.addEventListener('scroll', schedulePositionSync);
            }
            document.addEventListener('load', onImgLoad, true);
            document.addEventListener('touchstart', onTouchStart, true);
            document.addEventListener('touchmove', onTouchMove, true);
            document.addEventListener('click', onDocClick, true);
            if (typeof MutationObserver === 'function' && document.documentElement) {
              observer = new MutationObserver(function(muts) {
                if (!active || suspended) return;
                for (var i = 0; i < muts.length; i++) {
                  var m = muts[i];
                  if (m.target && (m.target.id === ROOT_ID || (m.target.closest && m.target.closest('#' + ROOT_ID)))) {
                    continue;
                  }
                  if (m.type === 'childList') {
                    var relevant = false;
                    for (var an = 0; an < m.addedNodes.length; an++) {
                      var nd = m.addedNodes[an];
                      if (nd && nd.nodeType === 1 && (nd.tagName === 'IMG' || nd.tagName === 'CANVAS' || (nd.querySelector && nd.querySelector('img, canvas, [data-bg], .grid-item-media, .media-photo')))) {
                        relevant = true;
                        break;
                      }
                    }
                    if (!relevant) continue;
                  }
                  scheduleRescan();
                  break;
                }
              });
              observer.observe(document.documentElement, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['src', 'srcset', 'data-src', 'data-srcset', 'data-original', 'data-full', 'data-lazy-src', 'data-mid', 'data-message-id', 'style']
              });
            }
          }

          function detachListeners() {
            if (!listenersAttached) return;
            listenersAttached = false;
            window.removeEventListener('scroll', schedulePositionSync, true);
            window.removeEventListener('resize', schedulePositionSync, true);
            if (window.visualViewport && window.visualViewport.removeEventListener) {
              window.visualViewport.removeEventListener('resize', schedulePositionSync);
              window.visualViewport.removeEventListener('scroll', schedulePositionSync);
            }
            document.removeEventListener('load', onImgLoad, true);
            document.removeEventListener('touchstart', onTouchStart, true);
            document.removeEventListener('touchmove', onTouchMove, true);
            document.removeEventListener('click', onDocClick, true);
            if (observer) {
              try { observer.disconnect(); } catch (e) {}
              observer = null;
            }
            if (rescanTimer !== null) { clearTimeout(rescanTimer); rescanTimer = null; }
            if (scrollScanTimer !== null) { clearTimeout(scrollScanTimer); scrollScanTimer = null; }
            if (rafId !== null) { window.cancelAnimationFrame(rafId); rafId = null; }
          }

          function sendDataUriViaBridge(dataUrl) {
            if (!dataUrl || dataUrl.indexOf('data:') !== 0 || !BLOB_BRIDGE || !BLOB_BRIDGE.extractStart) {
              return dataUrl;
            }
            var comma = dataUrl.indexOf(',');
            if (comma < 0) return dataUrl;
            var meta = dataUrl.slice(0, comma);
            var b64 = dataUrl.slice(comma + 1);
            var mime = 'image/png';
            if (meta.indexOf('image/jpeg') !== -1) mime = 'image/jpeg';
            else if (meta.indexOf('image/webp') !== -1) mime = 'image/webp';
            var tid = 'sel_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7);
            BLOB_BRIDGE.extractStart(tid, mime);
            var chunkSize = 524288;
            for (var pos = 0; pos < b64.length; pos += chunkSize) {
              BLOB_BRIDGE.extractChunk(tid, b64.slice(pos, pos + chunkSize));
            }
            return BLOB_BRIDGE.extractEnd(tid) || dataUrl;
          }

          function lookupCachedBlobObject(blobUrl) {
            if (!blobUrl) return null;
            try {
              var tgH = window.__kuroTgHooks;
              if (tgH) {
                if (tgH.photoBlobMap && tgH.photoBlobMap[blobUrl] && tgH.photoBlobMap[blobUrl].blob) {
                  return tgH.photoBlobMap[blobUrl].blob;
                }
                if (tgH.blobMap && tgH.blobMap[blobUrl] && tgH.blobMap[blobUrl].blob) {
                  return tgH.blobMap[blobUrl].blob;
                }
              }
              if (window.__kuroBlobMap && window.__kuroBlobMap[blobUrl]) {
                return window.__kuroBlobMap[blobUrl];
              }
            } catch (e) {}
            return null;
          }

          function blobUrlToFileUri(blobUrl) {
            return new Promise(function(resolve) {
              try {
                var cached = lookupCachedBlobObject(blobUrl);
                if (cached) {
                  var frCached = new FileReader();
                  frCached.onloadend = function() {
                    resolve(sendDataUriViaBridge(frCached.result || ''));
                  };
                  frCached.onerror = function() { resolve(''); };
                  frCached.readAsDataURL(cached);
                  return;
                }
                fetch(blobUrl).then(function(r) { return r.blob(); }).then(function(blob) {
                  var fr = new FileReader();
                  fr.onloadend = function() {
                    resolve(sendDataUriViaBridge(fr.result || ''));
                  };
                  fr.onerror = function() { resolve(''); };
                  fr.readAsDataURL(blob);
                }).catch(function() { resolve(''); });
              } catch (e) {
                resolve('');
              }
            });
          }

          window.__kuroSelectMode = {
            activate: function(stateJson) {
              active = true;
              suspended = false;
              try {
                var parsed = typeof stateJson === 'string' ? JSON.parse(stateJson) : stateJson;
                activeChapterId = (parsed && parsed.activeChapterId) || '';
                chapterStates = (parsed && parsed.chapters) || [];
              } catch (e) {}
              rebuildStateMaps();
              attachListeners();
              var rootEl = document.getElementById(ROOT_ID);
              if (rootEl) rootEl.style.display = 'block';
              scanCandidates();
              syncPositionsAndBadges();
            },
            syncState: function(stateJson) {
              try {
                var parsed = typeof stateJson === 'string' ? JSON.parse(stateJson) : stateJson;
                activeChapterId = (parsed && parsed.activeChapterId) || '';
                chapterStates = (parsed && parsed.chapters) || [];
              } catch (e) {}
              rebuildStateMaps();
              if (active && !suspended) {
                scanCandidates();
                syncPositionsAndBadges();
              }
            },
            selectAll: function() {
              scanCandidates();
              var items = [];
              var keys = [];
              var seenKeys = {};
              for (var i = 0; i < candidates.length; i++) {
                var c = candidates[i];
                if (!seenKeys[c.key]) {
                  seenKeys[c.key] = true;
                  keys.push(c.key);
                  items.push(serializeCandidate(c));
                }
              }
              for (var ci = 0; ci < chapterStates.length; ci++) {
                if (chapterStates[ci].id === activeChapterId) {
                  chapterStates[ci].keys = keys;
                  break;
                }
              }
              rebuildStateMaps();
              syncPositionsAndBadges();
              if (BRIDGE && BRIDGE.onSelectAll) {
                try { BRIDGE.onSelectAll(JSON.stringify(items)); } catch (e) {}
              }
            },
            deselectAll: function() {
              for (var i = 0; i < chapterStates.length; i++) {
                if (chapterStates[i].id === activeChapterId) {
                  chapterStates[i].keys = [];
                  break;
                }
              }
              rebuildStateMaps();
              syncPositionsAndBadges();
              if (BRIDGE && BRIDGE.onDeselectAll) {
                try { BRIDGE.onDeselectAll(); } catch (e) {}
              }
            },
            prepareAssets: function(keysJson) {
              (async function() {
                var resolved = {};
                try {
                  var keys = typeof keysJson === 'string' ? JSON.parse(keysJson) : (keysJson || []);
                  var candByKey = {};
                  for (var i = 0; i < candidates.length; i++) {
                    candByKey[candidates[i].key] = candidates[i];
                  }
                  for (var k = 0; k < keys.length; k++) {
                    var key = keys[k];
                    var c = candByKey[key];
                    if (c && c.isCanvas && c.el && c.el.toDataURL) {
                      try {
                        var du = c.el.toDataURL('image/png');
                        var fileUri = sendDataUriViaBridge(du);
                        if (fileUri) resolved[key] = fileUri;
                      } catch (eCv) {}
                    } else if (key.indexOf('blob:') === 0 || (c && c.url && c.url.indexOf('blob:') === 0)) {
                      var bUrl = (c && c.url && c.url.indexOf('blob:') === 0) ? c.url : key;
                      var fUri = await blobUrlToFileUri(bUrl);
                      if (fUri) resolved[key] = fUri;
                    }
                  }
                } catch (e) {}
                if (BRIDGE && BRIDGE.onAssetsPrepared) {
                  try { BRIDGE.onAssetsPrepared(JSON.stringify(resolved)); } catch (e2) {}
                }
              })();
            },
            refreshSelected: function(keysJson) {
              try {
                scanCandidates();
                var keys = typeof keysJson === 'string' ? JSON.parse(keysJson) : (keysJson || []);
                var candByKey = {};
                for (var i = 0; i < candidates.length; i++) {
                  candByKey[candidates[i].key] = candidates[i];
                }
                var out = [];
                for (var k = 0; k < keys.length; k++) {
                  var key = keys[k];
                  var c = candByKey[key];
                  if (c) out.push(serializeCandidate(c));
                }
                return JSON.stringify(out);
              } catch (e) {
                return '[]';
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
              var tagged = document.querySelectorAll('[data-kuro-sel-id]');
              for (var i = 0; i < tagged.length; i++) {
                tagged[i].removeAttribute('data-kuro-sel-id');
                tagged[i].removeAttribute('data-kuro-sel-canvas-key');
              }
              candidates = [];
              bySid = {};
              boxesBySid = {};
              lastReportedCount = -1;
              try { delete window.__kuroSelectMode; } catch (e) { window.__kuroSelectMode = null; }
            }
          };
        })();
    """.trimIndent()
}
