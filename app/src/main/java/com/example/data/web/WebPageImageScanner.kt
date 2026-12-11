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
            var orderSeq = 0;

            function absUrl(u, baseHref) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0 || u.indexOf('about:') === 0) return '';
              if (u.indexOf('data:image/') === 0) return u;
              try { return new URL(u, baseHref || window.location.href).href; } catch (e) { return u; }
            }

            function cleanCandidate(val) {
              if (!val) return '';
              var s = ('' + val).trim();
              if (!s) return '';
              var low = s.toLowerCase();
              if (low.indexOf('data:image/gif;base64,r0lgod') === 0 && s.length < 180) return '';
              if (low.indexOf('data:image/svg') === 0) return '';
              if (low.indexOf('placeholder') !== -1 || low.indexOf('transparent.') !== -1 || low.indexOf('blank.') !== -1) return '';
              if (/\/(spinner|loading|loader)\.(gif|png|webp|svg)/i.test(low)) return '';
              return s;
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
              if (low.indexOf('data:image/svg') === 0 || /\.svg(\?|#|$)/i.test(low)) return true;
              if (low.indexOf('data:image/gif;base64,r0lgod') === 0 && low.length < 180) return true;
              if (/\/(favicon|apple-touch-icon|sprite|spacer|blank|pixel|1x1|tracking|beacon|analytics)\b/i.test(low)) return true;
              if (/\/(logo|avatar|banner-ad|ads|badge|emoji|icon|reaction|thumbs?)\b/i.test(low) && w > 0 && w < 220) return true;
              if ((w > 0 && w <= 8) || (h > 0 && h <= 8)) return true;
              if (el) {
                var cls = ((el.className || '') + ' ' + (el.id || '') + ' ' + (el.getAttribute('alt') || '')).toLowerCase();
                if (/\b(avatar|emoji|favicon|spinner|loader|ad-banner|advertisement)\b/.test(cls) && w < 240) return true;
                if (/\b(logo|icon)\b/.test(cls) && w > 0 && w < 220 && h > 0 && h < 220) return true;
              }
              return false;
            }

            function addItem(url, highResUrl, viewerPageUrl, w, h, alt, top, isCanvas, el, baseHref) {
              var u = absUrl(cleanCandidate(url), baseHref);
              if (!u || isNoiseImage(u, w, h, el)) return;
              var hr = absUrl(cleanCandidate(highResUrl), baseHref);
              var vp = absUrl(viewerPageUrl, baseHref);
              if (seen[u]) {
                var existing = seen[u];
                if (!existing.highResUrl && hr && hr !== u) existing.highResUrl = hr;
                if (!existing.viewerPageUrl && vp) existing.viewerPageUrl = vp;
                if (w > existing.w) existing.w = Math.round(w);
                if (h > existing.h) existing.h = Math.round(h);
                return;
              }
              var entry = {
                url: u,
                highResUrl: (hr && hr !== u) ? hr : '',
                viewerPageUrl: vp,
                w: Math.round(w || 0),
                h: Math.round(h || 0),
                alt: (alt || '').slice(0, 80),
                top: Math.round(top || 0),
                domOrder: orderSeq++,
                canvas: !!isCanvas
              };
              seen[u] = entry;
              results.push(entry);
            }

            function scanDocument(doc, baseHref, frameTopOffset) {
              var imgs = doc.querySelectorAll('img');
              for (var i = 0; i < imgs.length; i++) {
                var el = imgs[i];
                var rect = el.getBoundingClientRect();
                var top = frameTopOffset + rect.top + (doc.defaultView ? doc.defaultView.scrollY : 0);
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
                  el.getAttribute('data-full-url') ||
                  el.getAttribute('data-hires') ||
                  el.getAttribute('data-orig-file') ||
                  el.getAttribute('data-original-src') ||
                  el.getAttribute('data-original') ||
                  el.getAttribute('data-src-original') ||
                  el.getAttribute('data-raw') ||
                  el.getAttribute('data-big') ||
                  el.getAttribute('data-zoom-image') ||
                  el.getAttribute('data-large') ||
                  el.getAttribute('data-highres') ||
                  el.getAttribute('data-fallback-src') ||
                  picSource ||
                  pickFromSrcset(el.getAttribute('data-srcset')) ||
                  pickFromSrcset(el.getAttribute('srcset')) ||
                  '';
                var candidates = [
                  el.getAttribute('data-src'),
                  el.getAttribute('data-original-src'),
                  el.getAttribute('data-original'),
                  el.getAttribute('data-src-original'),
                  el.getAttribute('data-lazy-src'),
                  el.getAttribute('data-lazy-url'),
                  el.getAttribute('data-lazy-load'),
                  el.getAttribute('data-lazy'),
                  el.getAttribute('data-actualsrc'),
                  el.getAttribute('data-image-src'),
                  el.getAttribute('data-img-src'),
                  el.getAttribute('data-src-webp'),
                  el.getAttribute('data-source'),
                  el.getAttribute('data-url'),
                  el.getAttribute('data-img'),
                  el.getAttribute('data-image'),
                  el.getAttribute('data-echo'),
                  el.getAttribute('data-cfsrc'),
                  el.getAttribute('data-wpfc-original-src'),
                  el.getAttribute('data-fallback-src'),
                  hiResCand,
                  el.currentSrc,
                  el.getAttribute('src')
                ];
                var chosen = '';
                for (var c = 0; c < candidates.length; c++) {
                  var cleaned = cleanCandidate(candidates[c]);
                  if (cleaned) {
                    chosen = cleaned;
                    break;
                  }
                }
                var anchor = el.closest ? el.closest('a[href]') : null;
                var aHref = anchor ? absUrl(anchor.getAttribute('href'), baseHref) : '';
                var viewerUrl = '';
                var highUrl = absUrl(cleanCandidate(hiResCand), baseHref);
                if (aHref) {
                  if (isDirectImageHref(aHref)) {
                    highUrl = aHref;
                  } else if (aHref.indexOf(window.location.origin) === 0 && aHref !== window.location.href) {
                    viewerUrl = aHref;
                  }
                }
                var w = el.naturalWidth || rect.width || parseInt(el.getAttribute('width') || '0', 10) || 0;
                var h = el.naturalHeight || rect.height || parseInt(el.getAttribute('height') || '0', 10) || 0;
                if (chosen || highUrl) {
                  addItem(chosen || highUrl, highUrl, viewerUrl, w, h, el.alt || el.title || '', top, false, el, baseHref);
                }
              }

              var canvases = doc.querySelectorAll('canvas');
              for (var k = 0; k < canvases.length; k++) {
                var cv = canvases[k];
                var crect = cv.getBoundingClientRect();
                if (cv.width >= 200 && cv.height >= 200) {
                  try {
                    var dataUrl = cv.toDataURL('image/png');
                    addItem(dataUrl, '', '', cv.width, cv.height, 'Canvas page', frameTopOffset + crect.top + (doc.defaultView ? doc.defaultView.scrollY : 0), true, cv, baseHref);
                  } catch (err) {}
                }
              }

              var styled = doc.querySelectorAll('div, section, figure, a, span, [data-bg], [data-background-image]');
              for (var j = 0; j < styled.length; j++) {
                var node = styled[j];
                var srect = node.getBoundingClientRect();
                var bgAttr = node.getAttribute('data-bg') || node.getAttribute('data-background-image') || node.getAttribute('data-background') || '';
                if (bgAttr) {
                  addItem(bgAttr, bgAttr, '', Math.max(srect.width, 600), Math.max(srect.height, 800), '', frameTopOffset + srect.top + (doc.defaultView ? doc.defaultView.scrollY : 0), false, node, baseHref);
                }
                if (srect.width < 220 || srect.height < 220) continue;
                var bg = (doc.defaultView || window).getComputedStyle(node).backgroundImage;
                if (bg && bg.indexOf('url(') !== -1) {
                  var m = bg.match(/url\(["']?(.*?)["']?\)/);
                  if (m && m[1]) {
                    addItem(m[1], '', '', srect.width, srect.height, '', frameTopOffset + srect.top + (doc.defaultView ? doc.defaultView.scrollY : 0), false, node, baseHref);
                  }
                }
              }

              var domPageLikeCount = 0;
              for (var rIdx = 0; rIdx < results.length; rIdx++) {
                var it = results[rIdx];
                if (it.canvas || it.w >= 260 || it.h >= 260 || (it.w === 0 && it.h === 0)) domPageLikeCount++;
              }

              var scripts = doc.querySelectorAll('script');
              var rawJsonUrlRe = /https?:(?:\\\/\\\/|\/\/)[^\s"'<>]+\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?[^\s"'<>]*)?/gi;
              var readerScriptKeyRe = /(ts_reader|chapterImages|chapter_data|pageList|imageList|image_list|img_list|slides|chapter_pages|__NEXT_DATA__|"images"\s*:|"pages"\s*:)/i;
              for (var si = 0; si < scripts.length && results.length < 260; si++) {
                var txt = scripts[si].textContent || '';
                if (txt.length < 30 || txt.length > 500000) continue;
                if (domPageLikeCount >= 4 && !readerScriptKeyRe.test(txt)) continue;
                var normalizedTxt = txt.replace(/\\u002F/gi, '/').replace(/\\\//g, '/');
                var matched = normalizedTxt.match(rawJsonUrlRe);
                if (matched && matched.length >= 2) {
                  for (var mi = 0; mi < matched.length && results.length < 260; mi++) {
                    var candUrl = matched[mi].replace(/\\+$/, '');
                    if (!isNoiseImage(candUrl, 800, 1200, null)) {
                      addItem(candUrl, candUrl, '', 800, 1200, 'Page ' + (results.length + 1), 1000000 + results.length, false, null, baseHref);
                    }
                  }
                }
              }
            }

            scanDocument(document, window.location.href, 0);

            var iframes = document.querySelectorAll('iframe');
            for (var fi = 0; fi < iframes.length; fi++) {
              try {
                var idoc = iframes[fi].contentDocument || (iframes[fi].contentWindow && iframes[fi].contentWindow.document);
                if (idoc && idoc.body) {
                  var frect = iframes[fi].getBoundingClientRect();
                  scanDocument(idoc, idoc.location ? idoc.location.href : window.location.href, frect.top + window.scrollY);
                }
              } catch (crossOriginErr) {}
            }

            results.sort(function(a, b) {
              var aScript = a.top >= 1000000;
              var bScript = b.top >= 1000000;
              if (aScript !== bScript) return aScript ? 1 : -1;
              if (!aScript && a.top > 0 && b.top > 0 && Math.abs(a.top - b.top) > 4) {
                return a.top - b.top;
              }
              return a.domOrder - b.domOrder;
            });

            return JSON.stringify({
              title: document.title || '',
              url: window.location.href || '',
              ua: navigator.userAgent || '',
              images: results.slice(0, 260)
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
