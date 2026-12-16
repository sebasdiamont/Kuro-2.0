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
    val candidateUrls: List<String> = emptyList()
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
        val url = obj.optString("url").trim()
        if (key.isBlank() || url.isBlank()) return null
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
            if (url !in this) add(url)
        }
        val derivedCandidates = if (!isCanvas && !url.startsWith("data:", true) && !url.startsWith("file:", true)) {
            val probeUrl = highRes ?: url
            WebMangaCreator.deriveFullResolutionCandidates(probeUrl, includeSpeculative = false)
        } else emptyList()
        val allCands = (listOfNotNull(highRes) + cands + derivedCandidates).distinct()
        val nonThumbHighRes = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
        val bestUrl = nonThumbHighRes ?: highRes ?: cands.firstOrNull() ?: url
        return InteractiveSelectedImageItem(
            key = key,
            url = bestUrl,
            highResUrl = nonThumbHighRes ?: highRes ?: bestUrl,
            viewerPageUrl = viewer,
            alt = alt,
            width = width,
            height = height,
            isCanvasDataUri = isCanvas,
            pageUrl = pageUrl,
            cookies = cookies,
            userAgent = userAgent,
            candidateUrls = allCands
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
          var rafId = null;
          var touchStartX = 0;
          var touchStartY = 0;
          var touchMoved = false;
          var touchStartTime = 0;
          var lastReportedCount = -1;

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

          function pickBestSrcset(ss) {
            if (!ss) return '';
            var parts = ('' + ss).split(',');
            var best = '';
            var bestScore = -1;
            for (var i = 0; i < parts.length; i++) {
              var seg = parts[i].trim().split(/\s+/);
              var u = absUrl(seg[0]);
              if (!u) continue;
              var sc = 0;
              if (seg[1]) {
                var d = seg[1].toLowerCase();
                var n = parseFloat(d) || 0;
                sc = d.indexOf('x') !== -1 ? n * 800 : n;
              }
              if (sc >= bestScore) { bestScore = sc; best = u; }
            }
            return best;
          }

          function isTrivialPlaceholder(u) {
            if (!u) return true;
            var low = ('' + u).toLowerCase();
            if (low.indexOf('data:image/svg') === 0) return true;
            if (low.indexOf('data:image/gif') === 0 && low.length < 320) return true;
            if (/\/(favicon|apple-touch-icon|blank\.gif|spacer\.gif|1x1\.gif|pixel\.gif)/i.test(low)) return true;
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
            var cs = null;
            try { cs = window.getComputedStyle(el); } catch (e) {}
            if (cs) {
              if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') <= 0.02) {
                return false;
              }
            }
            var okSize = (rect.width >= 44 && rect.height >= 44) ||
              (rect.width >= 180 && rect.height >= 28) ||
              (rect.height >= 180 && rect.width >= 28);
            return okSize;
          }

          function deriveMangaHighRes(u) {
            if (!u) return '';
            var s = ('' + u).trim();
            if (/cdn\.3hentai\.net\/d\/[^\/]+\/\d+t\.(jpe?g|png|webp|avif)/i.test(s)) {
              return s.replace(/\/(\d+)t\.(jpe?g|png|webp|avif)/i, '/$1.$2');
            }
            if (/t\d*\.nhentai\.net\/galleries\/[^\/]+\/\d+t\.(jpe?g|png|webp|avif)/i.test(s)) {
              return s.replace(/t(\d*)\.nhentai\.net/i, 'i$1.nhentai.net').replace(/\/(\d+)t\.(jpe?g|png|webp|avif)/i, '/$1.$2');
            }
            if (/\/\d+t\.(jpe?g|png|webp|avif)(?:[?#]|$)/i.test(s)) {
              return s.replace(/\/(\d+)t\.(jpe?g|png|webp|avif)/i, '/$1.$2');
            }
            if (/-\d+x\d+\.(jpe?g|png|webp|avif)(?:[?#]|$)/i.test(s)) {
              return s.replace(/-\d+x\d+\.(jpe?g|png|webp|avif)/i, '.$1');
            }
            if (/[?&](?:w|width|resize|fit|quality|q)=\d+/i.test(s)) {
              return s.replace(/[?&](?:w|width|resize|fit|quality|q)=\d+[^&#]*/gi, '');
            }
            return '';
          }

          function extractImgBestAttrs(img) {
            var cands = [];
            var seen = {};
            function addC(raw) {
              var u = absUrl(raw);
              if (u && !isTrivialPlaceholder(u) && !seen[u]) {
                seen[u] = true;
                cands.push(u);
              }
            }
            var hiAttrs = [
              'data-full-url', 'data-full', 'data-orig-file', 'data-original-src',
              'data-original', 'data-hires', 'data-hi-res', 'data-raw-src',
              'data-zoom-image', 'data-large-file', 'data-large', 'data-hd-src'
            ];
            for (var i = 0; i < hiAttrs.length; i++) {
              addC(img.getAttribute(hiAttrs[i]));
            }
            if (img.parentElement && img.parentElement.tagName === 'PICTURE') {
              var sources = img.parentElement.querySelectorAll('source[data-srcset], source[srcset]');
              for (var si = 0; si < sources.length; si++) {
                addC(pickBestSrcset(sources[si].getAttribute('data-srcset') || sources[si].getAttribute('srcset')));
              }
            }
            addC(pickBestSrcset(img.getAttribute('data-srcset') || img.getAttribute('srcset')));
            var lazyAttrs = ['data-url', 'data-lazy-src', 'data-src', 'data-echo', 'data-cfsrc'];
            for (var li = 0; li < lazyAttrs.length; li++) {
              addC(img.getAttribute(lazyAttrs[li]));
            }
            addC(img.currentSrc || img.getAttribute('src') || img.src);
            var anchor = img.closest ? img.closest('a[href]') : null;
            var viewerUrl = '';
            if (anchor) {
              var ah = absUrl(anchor.getAttribute('href'));
              if (ah && !isTrivialPlaceholder(ah)) {
                if (/\.(jpe?g|png|webp|avif|gif|bmp)(?:[?#]|$)/i.test(ah)) {
                  if (!seen[ah]) { seen[ah] = true; cands.unshift(ah); }
                } else {
                  viewerUrl = ah;
                }
              }
            }
            var bestHighRes = cands[0] || '';
            for (var ci = 0; ci < cands.length; ci++) {
              var derived = deriveMangaHighRes(cands[ci]);
              if (derived && !seen[derived]) {
                seen[derived] = true;
                cands.unshift(derived);
                bestHighRes = derived;
                break;
              }
            }
            return {
              url: bestHighRes || cands[0] || '',
              highResUrl: bestHighRes || cands[0] || '',
              viewerPageUrl: viewerUrl,
              candidates: cands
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

          function scanCandidates() {
            if (!active) return;
            var nextList = [];
            var nextBySid = {};
            var seenEls = [];

            // 1. <img> elements
            var imgs = document.querySelectorAll('img');
            for (var i = 0; i < imgs.length; i++) {
              var img = imgs[i];
              if (img.closest && img.closest('#' + ROOT_ID)) continue;
              var rect = img.getBoundingClientRect();
              if (!isVisibleRect(img, rect)) continue;
              var nw = img.naturalWidth || 0;
              var nh = img.naturalHeight || 0;
              if (nw > 0 && nh > 0 && nw <= 24 && nh <= 24) continue;
              var info = extractImgBestAttrs(img);
              if (!info.url && !info.highResUrl) continue;
              var primaryUrl = info.highResUrl || info.url;
              if (info.viewerPageUrl && !/\/\d+t\./i.test(primaryUrl) === false) {
                // Keep thumbnail as url fallback while preserving viewerPageUrl for full-res resolution
              }
              var sid = img.getAttribute('data-kuro-sel-id');
              if (!sid) {
                sid = 'ks_' + (nextSid++);
                img.setAttribute('data-kuro-sel-id', sid);
              }
              var key = canonicalKey(info.viewerPageUrl || primaryUrl, sid);
              var cand = {
                sid: sid,
                key: key,
                el: img,
                url: info.url || primaryUrl,
                highResUrl: primaryUrl,
                viewerPageUrl: info.viewerPageUrl || '',
                alt: (img.getAttribute('alt') || '').trim(),
                width: Math.max(nw, Math.round(rect.width)),
                height: Math.max(nh, Math.round(rect.height)),
                isCanvas: false,
                candidates: info.candidates,
                docTop: rect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: rect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(cand);
              nextBySid[sid] = cand;
              seenEls.push(img);
            }

            // 2. <canvas> elements (manga readers that render pages onto canvas)
            var canvases = document.querySelectorAll('canvas');
            for (var ci = 0; ci < canvases.length; ci++) {
              var cv = canvases[ci];
              if (cv.closest && cv.closest('#' + ROOT_ID)) continue;
              if ((cv.width || 0) < 120 || (cv.height || 0) < 120) continue;
              var crect = cv.getBoundingClientRect();
              if (!isVisibleRect(cv, crect)) continue;
              var csid = cv.getAttribute('data-kuro-sel-id');
              if (!csid) {
                csid = 'ksc_' + (nextSid++);
                cv.setAttribute('data-kuro-sel-id', csid);
              }
              var cKey = cv.getAttribute('data-kuro-sel-canvas-key');
              if (!cKey) {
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
                docTop: crect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: crect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(ccand);
              nextBySid[csid] = ccand;
            }

            // 3. Large CSS background-image readers
            var bgNodes = document.querySelectorAll('div, section, figure, span, a');
            var bgCap = Math.min(bgNodes.length, 450);
            for (var bi = 0; bi < bgCap; bi++) {
              var bn = bgNodes[bi];
              if (bn.closest && bn.closest('#' + ROOT_ID)) continue;
              if (bn.querySelector && bn.querySelector('img, canvas')) continue;
              var brect = bn.getBoundingClientRect();
              if (brect.width < 150 || brect.height < 150) continue;
              var bcs = null;
              try { bcs = window.getComputedStyle(bn); } catch (e) {}
              if (!bcs || !bcs.backgroundImage || bcs.backgroundImage === 'none') continue;
              if (bcs.display === 'none' || bcs.visibility === 'hidden' || parseFloat(bcs.opacity || '1') <= 0.02) continue;
              var bm = bcs.backgroundImage.match(/url\(\s*["']?([^"')]+)["']?\s*\)/i);
              if (!bm || !bm[1]) continue;
              var bgUrl = absUrl(bm[1]);
              if (!bgUrl || isTrivialPlaceholder(bgUrl)) continue;
              var bsid = bn.getAttribute('data-kuro-sel-id');
              if (!bsid) {
                bsid = 'ksb_' + (nextSid++);
                bn.setAttribute('data-kuro-sel-id', bsid);
              }
              var bKey = canonicalKey(bgUrl, bsid);
              var bcand = {
                sid: bsid,
                key: bKey,
                el: bn,
                url: bgUrl,
                highResUrl: bgUrl,
                viewerPageUrl: '',
                alt: '',
                width: Math.round(brect.width),
                height: Math.round(brect.height),
                isCanvas: false,
                candidates: [bgUrl],
                docTop: brect.top + (window.scrollY || window.pageYOffset || 0),
                docLeft: brect.left + (window.scrollX || window.pageXOffset || 0)
              };
              nextList.push(bcand);
              nextBySid[bsid] = bcand;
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
              candidates: c.candidates || []
            };
          }

          function syncPositionsAndBadges() {
            if (!active) return;
            ensureStyle();
            var root = ensureRoot();
            if (!root) return;
            var rootRect = root.getBoundingClientRect();

            var validSids = {};
            for (var i = 0; i < candidates.length; i++) {
              var c = candidates[i];
              if (!c.el || !document.contains(c.el)) continue;
              var rect = c.el.getBoundingClientRect();
              if (rect.width <= 1 || rect.height <= 1) continue;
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
            if (!active || rafId !== null) return;
            rafId = window.requestAnimationFrame(function() {
              rafId = null;
              syncPositionsAndBadges();
            });
          }

          function scheduleRescan() {
            if (!active) return;
            if (rescanTimer !== null) clearTimeout(rescanTimer);
            rescanTimer = setTimeout(function() {
              rescanTimer = null;
              scanCandidates();
              syncPositionsAndBadges();
            }, 140);
          }

          function onImgLoad(ev) {
            if (!active) return;
            var t = ev && ev.target;
            if (t && t.tagName === 'IMG') {
              scheduleRescan();
            }
          }

          function onTouchStart(ev) {
            if (!active || !ev.touches || !ev.touches.length) return;
            touchStartX = ev.touches[0].clientX;
            touchStartY = ev.touches[0].clientY;
            touchMoved = false;
            touchStartTime = Date.now();
          }

          function onTouchMove(ev) {
            if (!active || !ev.touches || !ev.touches.length) return;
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
                var r = c.el.getBoundingClientRect();
                if (cx >= r.left && cx <= r.right && cy >= r.top && cy <= r.bottom) {
                  return c;
                }
              }
            }
            return null;
          }

          function onDocClick(e) {
            if (!active) return;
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
                if (!active) return;
                for (var i = 0; i < muts.length; i++) {
                  var m = muts[i];
                  if (m.target && (m.target.id === ROOT_ID || (m.target.closest && m.target.closest('#' + ROOT_ID)))) {
                    continue;
                  }
                  scheduleRescan();
                  break;
                }
              });
              observer.observe(document.documentElement, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['src', 'data-src', 'data-original', 'style', 'class']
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
            var chunkSize = 180000;
            for (var pos = 0; pos < b64.length; pos += chunkSize) {
              BLOB_BRIDGE.extractChunk(tid, b64.slice(pos, pos + chunkSize));
            }
            return BLOB_BRIDGE.extractEnd(tid) || dataUrl;
          }

          function blobUrlToFileUri(blobUrl) {
            return new Promise(function(resolve) {
              try {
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
              try {
                var parsed = typeof stateJson === 'string' ? JSON.parse(stateJson) : stateJson;
                activeChapterId = (parsed && parsed.activeChapterId) || '';
                chapterStates = (parsed && parsed.chapters) || [];
              } catch (e) {}
              rebuildStateMaps();
              attachListeners();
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
              if (active) {
                scanCandidates();
                syncPositionsAndBadges();
              }
            },
            selectAll: function() {
              scanCandidates();
              var items = [];
              var seenKeys = {};
              for (var i = 0; i < candidates.length; i++) {
                var c = candidates[i];
                if (!seenKeys[c.key]) {
                  seenKeys[c.key] = true;
                  items.push(serializeCandidate(c));
                }
              }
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
            destroy: function() {
              active = false;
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
