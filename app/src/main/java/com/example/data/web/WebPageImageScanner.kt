package com.example.data.web

import com.example.data.model.ExtractedWebImage
import com.example.data.model.WebCaptureDraft
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Motor compartido de detección de imágenes web para Kuro Library.
 * Reutilizado tanto por la captura manual en WebBrowserScreen («Capturar Imágenes»)
 * como por el crawler automático por capítulos en WebSeriesCrawler.
 */
object WebPageImageScanner {

    val PAGE_IMAGE_SCANNER_JS: String = """
        (function() {
          try {
            var results = [];
            var seen = {};
            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0) return '';
              if (u.indexOf('data:image/') === 0) return u;
              try { return new URL(u, window.location.href).href; } catch (e) { return u; }
            }
            function pickFromSrcset(ss) {
              if (!ss) return '';
              var parts = ss.split(',');
              var best = '';
              var bestW = -1;
              for (var i = 0; i < parts.length; i++) {
                var seg = parts[i].trim().split(/\s+/);
                if (!seg[0]) continue;
                var w = 0;
                if (seg[1]) w = parseFloat(seg[1]) || 0;
                if (w >= bestW) { bestW = w; best = seg[0]; }
              }
              return best;
            }
            function isDirectImageHref(h) {
              return /\.(jpe?g|png|webp|avif|gif|bmp)(\?|#|$)/i.test(h) || /\/(original|raw|full|download)\//i.test(h);
            }
            function isNoiseImage(u, w, h, el) {
              var low = (u || '').toLowerCase();
              if (!low) return true;
              if (low.indexOf('data:image/svg') === 0 || low.indexOf('.svg') !== -1) return true;
              if (/\/(favicon|apple-touch-icon|logo|avatar|banner-ad|ads|pixel|spacer|blank)\b/.test(low) && w < 180) return true;
              if ((w > 0 && w <= 4) || (h > 0 && h <= 4)) return true;
              if (el) {
                var cls = ((el.className || '') + ' ' + (el.id || '')).toLowerCase();
                if (/avatar|emoji|icon|logo|spinner|loader|ad-banner/.test(cls) && w < 200) return true;
              }
              return false;
            }
            function addItem(url, highResUrl, viewerPageUrl, w, h, alt, top, isCanvas, el) {
              var u = absUrl(url);
              if (!u || seen[u] || isNoiseImage(u, w, h, el)) return;
              var hr = absUrl(highResUrl);
              var vp = absUrl(viewerPageUrl);
              seen[u] = true;
              results.push({
                url: u,
                highResUrl: (hr && hr !== u) ? hr : '',
                viewerPageUrl: vp,
                w: Math.round(w || 0),
                h: Math.round(h || 0),
                alt: (alt || '').slice(0, 80),
                top: Math.round(top || 0),
                canvas: !!isCanvas
              });
            }
            var imgs = document.querySelectorAll('img');
            for (var i = 0; i < imgs.length; i++) {
              var el = imgs[i];
              var rect = el.getBoundingClientRect();
              var top = rect.top + window.scrollY;
              var picSource = '';
              var picParent = el.parentElement && el.parentElement.tagName === 'PICTURE' ? el.parentElement : null;
              if (picParent) {
                var sources = picParent.querySelectorAll('source[srcset], source[data-srcset]');
                for (var s = 0; s < sources.length; s++) {
                  var ssCand = pickFromSrcset(sources[s].getAttribute('data-srcset') || sources[s].getAttribute('srcset'));
                  if (ssCand) { picSource = ssCand; break; }
                }
              }
              var hiResCand =
                el.getAttribute('data-full') ||
                el.getAttribute('data-hires') ||
                el.getAttribute('data-original') ||
                el.getAttribute('data-raw') ||
                el.getAttribute('data-big') ||
                el.getAttribute('data-zoom-image') ||
                el.getAttribute('data-large') ||
                el.getAttribute('data-highres') ||
                picSource ||
                pickFromSrcset(el.getAttribute('data-srcset')) ||
                pickFromSrcset(el.getAttribute('srcset')) ||
                '';
              var candidates = [
                el.getAttribute('data-src'),
                el.getAttribute('data-original'),
                el.getAttribute('data-lazy-src'),
                el.getAttribute('data-lazy'),
                el.getAttribute('data-url'),
                el.getAttribute('data-echo'),
                el.getAttribute('data-cfsrc'),
                hiResCand,
                el.currentSrc,
                el.getAttribute('src')
              ];
              var chosen = '';
              for (var c = 0; c < candidates.length; c++) {
                var val = candidates[c] ? ('' + candidates[c]).trim() : '';
                if (val.length > 0 && val.indexOf('data:image/gif') !== 0 && val.indexOf('placeholder') === -1) {
                  chosen = val;
                  break;
                }
              }
              var anchor = el.closest ? el.closest('a[href]') : null;
              var aHref = anchor ? absUrl(anchor.getAttribute('href')) : '';
              var viewerUrl = '';
              var highUrl = absUrl(hiResCand);
              if (aHref) {
                if (isDirectImageHref(aHref)) {
                  highUrl = aHref;
                } else if (aHref.indexOf(window.location.origin) === 0 && aHref !== window.location.href) {
                  viewerUrl = aHref;
                }
              }
              var w = el.naturalWidth || rect.width || 0;
              var h = el.naturalHeight || rect.height || 0;
              if (chosen || highUrl) {
                addItem(chosen || highUrl, highUrl, viewerUrl, w, h, el.alt || el.title || '', top, false, el);
              }
            }
            var canvases = document.querySelectorAll('canvas');
            for (var k = 0; k < canvases.length; k++) {
              var cv = canvases[k];
              var crect = cv.getBoundingClientRect();
              if (cv.width >= 200 && cv.height >= 200) {
                try {
                  var dataUrl = cv.toDataURL('image/jpeg', 0.92);
                  addItem(dataUrl, '', '', cv.width, cv.height, 'Canvas page', crect.top + window.scrollY, true, cv);
                } catch (err) {}
              }
            }
            var styled = document.querySelectorAll('div, section, figure, a, span');
            for (var j = 0; j < styled.length; j++) {
              var node = styled[j];
              var srect = node.getBoundingClientRect();
              if (srect.width < 220 || srect.height < 220) continue;
              var bg = window.getComputedStyle(node).backgroundImage;
              if (bg && bg.indexOf('url(') !== -1) {
                var m = bg.match(/url\(["']?(.*?)["']?\)/);
                if (m && m[1]) {
                  addItem(m[1], '', '', srect.width, srect.height, '', srect.top + window.scrollY, false, node);
                }
              }
            }
            if (results.length < 3) {
              var scripts = document.querySelectorAll('script');
              var jsonUrlRe = /https?:\/\/[^\s"'\\]+\.(?:jpe?g|png|webp|avif)(?:\?[^\s"'\\]*)?/gi;
              for (var si = 0; si < scripts.length; si++) {
                var txt = scripts[si].textContent || '';
                if (txt.length < 30 || txt.length > 350000) continue;
                var matched = txt.match(jsonUrlRe);
                if (matched && matched.length >= 2) {
                  for (var mi = 0; mi < matched.length && results.length < 220; mi++) {
                    addItem(matched[mi], matched[mi], '', 800, 1200, 'Page ' + (results.length + 1), 90000 + results.length, false, null);
                  }
                }
              }
            }
            results.sort(function(a, b) { return a.top - b.top; });
            return JSON.stringify({
              title: document.title || '',
              url: window.location.href || '',
              ua: navigator.userAgent || '',
              images: results.slice(0, 220)
            });
          } catch (e) {
            return JSON.stringify({ title: document.title || '', url: window.location.href || '', ua: '', images: [] });
          }
        })();
    """.trimIndent()

    fun parseScannedImagesJson(
        raw: String?,
        fallbackUrl: String,
        fallbackTitle: String,
        cookies: String
    ): WebCaptureDraft? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val unwrapped = when (val tok = JSONTokener(raw).nextValue()) {
                is String -> tok
                is JSONObject -> tok.toString()
                else -> raw
            }
            val obj = JSONObject(unwrapped)
            val title = obj.optString("title", fallbackTitle).ifBlank { fallbackTitle }
            val url = obj.optString("url", fallbackUrl).ifBlank { fallbackUrl }
            val ua = obj.optString("ua", "")
            val arr = obj.optJSONArray("images") ?: return null
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val imgUrl = item.optString("url").trim()
                    if (imgUrl.isEmpty()) continue
                    val w = item.optInt("w", 0)
                    val h = item.optInt("h", 0)
                    val isCanvas = item.optBoolean("canvas", false)
                    val highResUrl = item.optString("highResUrl", "").takeIf { it.isNotBlank() }
                    val viewerPageUrl = item.optString("viewerPageUrl", "").takeIf { it.isNotBlank() }
                    val looksLikePage = isCanvas || w >= 220 || h >= 220 || (w == 0 && h == 0) || highResUrl != null || viewerPageUrl != null
                    add(
                        ExtractedWebImage(
                            id = "webimg_${i}_${imgUrl.hashCode()}",
                            url = imgUrl,
                            width = w,
                            height = h,
                            alt = item.optString("alt", ""),
                            isCanvasDataUri = isCanvas,
                            selected = looksLikePage,
                            highResUrl = highResUrl,
                            viewerPageUrl = viewerPageUrl
                        )
                    )
                }
            }
            WebCaptureDraft(
                pageUrl = url,
                pageTitle = title,
                userAgent = ua,
                cookies = cookies,
                images = list
            )
        }.getOrNull()
    }
}
