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

            function isLikelyThumbToken(u) {
              if (!u) return false;
              var low = ('' + u).toLowerCase();
              if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low)(\/|-|_|\.)/i.test(low)) return true;
              if (/-\d{2,3}x\d{2,3}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
              if (/[?&](w|width|h|height|size|resize)=([1-4]\d\d)(?:&|$)/i.test(low)) return true;
              if (/\/[sw](?:1\d\d|2\d\d|3\d\d|4\d\d)(?:-[^\/]+)?\//i.test(low)) return true;
              return false;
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

            function isInsideNoiseContainer(el) {
              if (!el || !el.closest) return false;
              try {
                return !!el.closest(
                  'header, nav, footer, aside, #sidebar, .sidebar, #comments, .comments, ' +
                  '.comment-list, .related, .related-posts, .recommended, .recommendations, ' +
                  '.similar, .chapter-list, .manga-list, .widget, .ad, .ads, ' +
                  '[class*="sidebar"], [class*="related"], [class*="recommend"], [class*="comment"]'
                );
              } catch (e) {
                return false;
              }
            }

            function isNoiseImage(u, w, h, el) {
              var low = (u || '').toLowerCase();
              if (!low) return true;
              if (low.indexOf('data:image/svg') === 0 || /\.svg(\?|#|$)/i.test(low)) return true;
              if (low.indexOf('data:image/gif;base64,r0lgod') === 0 && low.length < 180) return true;
              if (/\/(favicon|apple-touch-icon|sprite|spacer|blank|pixel|1x1|tracking|beacon|analytics)\b/i.test(low)) return true;
              if (/\/(logo|avatar|banner-ad|ads|badge|emoji|icon|reaction)\b/i.test(low) && (w === 0 || w < 260)) return true;
              if ((w > 0 && w <= 16) || (h > 0 && h <= 16)) return true;
              if (el) {
                var cls = ((el.className || '') + ' ' + (el.id || '') + ' ' + (el.getAttribute('alt') || '')).toLowerCase();
                if (/\b(avatar|emoji|favicon|spinner|loader|ad-banner|advertisement)\b/.test(cls) && w < 260) return true;
                if (/\b(logo|icon)\b/.test(cls) && w > 0 && w < 240 && h > 0 && h < 240) return true;
              }
              return false;
            }

            function addItem(url, highResUrl, viewerPageUrl, w, h, rw, rh, alt, top, left, isCanvas, inNoise, el, baseHref) {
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
                if (rw > existing.rw) existing.rw = Math.round(rw);
                if (rh > existing.rh) existing.rh = Math.round(rh);
                if (!existing.inNoise && inNoise) existing.inNoise = true;
                return;
              }
              var entry = {
                url: u,
                highResUrl: (hr && hr !== u) ? hr : '',
                viewerPageUrl: vp,
                w: Math.round(w || 0),
                h: Math.round(h || 0),
                rw: Math.round(rw || 0),
                rh: Math.round(rh || 0),
                alt: (alt || '').slice(0, 80),
                top: Math.round(top || 0),
                left: Math.round(left || 0),
                domOrder: orderSeq++,
                canvas: !!isCanvas,
                inNoise: !!inNoise
              };
              seen[u] = entry;
              results.push(entry);
            }

            function scanDocument(doc, baseHref, frameTopOffset) {
              var win = doc.defaultView || window;
              var scrollY = win ? (win.scrollY || 0) : 0;
              var scrollX = win ? (win.scrollX || 0) : 0;
              var nodes = doc.querySelectorAll('img, canvas, div, section, figure, a, span, [data-bg], [data-background-image], [data-background]');
              for (var i = 0; i < nodes.length; i++) {
                var el = nodes[i];
                var tag = (el.tagName || '').toUpperCase();
                var rect = el.getBoundingClientRect();
                var top = frameTopOffset + rect.top + scrollY;
                var left = rect.left + scrollX;
                var inNoise = isInsideNoiseContainer(el);

                if (tag === 'IMG') {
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
                  var cleanHiRes = cleanCandidate(hiResCand);
                  if (cleanHiRes && chosen && isLikelyThumbToken(chosen) && !isLikelyThumbToken(cleanHiRes)) {
                    chosen = cleanHiRes;
                  }
                  var anchor = el.closest ? el.closest('a[href]') : null;
                  var aHref = anchor ? absUrl(anchor.getAttribute('href'), baseHref) : '';
                  var viewerUrl = '';
                  var highUrl = absUrl(cleanHiRes, baseHref);
                  if (aHref) {
                    if (isDirectImageHref(aHref)) {
                      highUrl = aHref;
                      if (chosen && isLikelyThumbToken(chosen) && !isLikelyThumbToken(aHref)) {
                        chosen = aHref;
                      }
                    } else if (aHref.indexOf(window.location.origin) === 0 && aHref !== window.location.href) {
                      viewerUrl = aHref;
                    }
                  }
                  var nw = el.naturalWidth || 0;
                  var nh = el.naturalHeight || 0;
                  var attrW = parseInt(el.getAttribute('width') || '0', 10) || 0;
                  var attrH = parseInt(el.getAttribute('height') || '0', 10) || 0;
                  var rw = Math.round(rect.width || 0);
                  var rh = Math.round(rect.height || 0);
                  var w = nw > 0 ? nw : (rw > 0 ? rw : attrW);
                  var h = nh > 0 ? nh : (rh > 0 ? rh : attrH);
                  if (chosen || highUrl) {
                    addItem(chosen || highUrl, highUrl, viewerUrl, w, h, rw, rh, el.alt || el.title || '', top, left, false, inNoise, el, baseHref);
                  }
                  continue;
                }

                if (tag === 'CANVAS') {
                  if (el.width >= 200 && el.height >= 200) {
                    try {
                      var dataUrl = el.toDataURL('image/png');
                      addItem(dataUrl, '', '', el.width, el.height, rect.width, rect.height, 'Canvas page', top, left, true, inNoise, el, baseHref);
                    } catch (err) {}
                  }
                  continue;
                }

                var bgAttr = el.getAttribute('data-bg') || el.getAttribute('data-background-image') || el.getAttribute('data-background') || '';
                if (bgAttr) {
                  addItem(bgAttr, bgAttr, '', Math.max(rect.width, 600), Math.max(rect.height, 800), rect.width, rect.height, '', top, left, false, inNoise, el, baseHref);
                }
                if (rect.width >= 220 && rect.height >= 220) {
                  var bg = win.getComputedStyle(el).backgroundImage;
                  if (bg && bg.indexOf('url(') !== -1) {
                    var m = bg.match(/url\(["']?(.*?)["']?\)/);
                    if (m && m[1]) {
                      addItem(m[1], '', '', rect.width, rect.height, rect.width, rect.height, '', top, left, false, inNoise, el, baseHref);
                    }
                  }
                }
              }

              var domPageLikeCount = 0;
              for (var rIdx = 0; rIdx < results.length; rIdx++) {
                var it = results[rIdx];
                if (it.canvas || it.w >= 460 || it.h >= 560 || (it.w === 0 && it.h === 0)) domPageLikeCount++;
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
                    if (!isNoiseImage(candUrl, 800, 1200, null) && !isLikelyThumbToken(candUrl) && !/cover|avatar|banner|poster/i.test(candUrl)) {
                      addItem(candUrl, candUrl, '', 800, 1200, 0, 0, 'Page ' + (results.length + 1), 1000000 + results.length, 0, false, false, null, baseHref);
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
              if (!aScript && !bScript) {
                var aBox = a.rw >= 80 && a.rh >= 80;
                var bBox = b.rw >= 80 && b.rh >= 80;
                if (aBox && bBox) {
                  if (Math.abs(a.top - b.top) > 18) return a.top - b.top;
                  if (Math.abs(a.left - b.left) > 24) return a.left - b.left;
                }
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

    private val THUMBNAIL_URL_REGEX = Regex(
        """([/_-](?:thumbs?|thumbnails?|small|mini|preview|tiny|low|avatar|icon|badge)(?:[/_.-]|$)|-\d{2,3}x\d{2,3}\.(?:jpe?g|png|webp|avif|gif)|[?&](?:w|width|h|height|size|resize)=(?:[1-4]\d\d)(?:&|$)|/[sw](?:[1-4]\d\d)(?:-[^/]+)?/)""",
        RegexOption.IGNORE_CASE
    )

    internal data class ImageQualityAssessment(
        val isLowQuality: Boolean,
        val reason: String
    )

    internal fun assessImageQuality(
        url: String,
        width: Int,
        height: Int,
        isCanvas: Boolean,
        highResUrl: String?,
        viewerPageUrl: String?,
        inNoiseContainer: Boolean = false
    ): ImageQualityAssessment {
        if (isCanvas) return ImageQualityAssessment(false, "")
        val hasHighResUpgrade = !highResUrl.isNullOrBlank() || !viewerPageUrl.isNullOrBlank()
        val hasThumbUrl = THUMBNAIL_URL_REGEX.containsMatchIn(url)
        val hasKnownDims = width > 0 && height > 0
        if (inNoiseContainer) {
            return ImageQualityAssessment(
                true,
                if (hasKnownDims) "Miniatura fuera del visor (${width}×${height} px)" else "Ubicada fuera del visor principal"
            )
        }
        if (hasKnownDims) {
            val maxDim = maxOf(width, height)
            val minDim = minOf(width, height)
            if ((width < 460 && height < 560) || maxDim < 560 || (minDim < 180 && maxDim < 750)) {
                return ImageQualityAssessment(true, "Baja resolución (${width}×${height} px)")
            }
            if (hasThumbUrl && !hasHighResUpgrade && maxDim < 850) {
                return ImageQualityAssessment(true, "Posible miniatura (${width}×${height} px)")
            }
            return ImageQualityAssessment(false, "")
        }
        if (hasThumbUrl && !hasHighResUpgrade) {
            return ImageQualityAssessment(true, "URL de miniatura o baja resolución")
        }
        return ImageQualityAssessment(false, "")
    }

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
                    val inNoise = item.optBoolean("inNoise", false)
                    val highResUrl = item.optString("highResUrl", "").takeIf { it.isNotBlank() }
                    val viewerPageUrl = item.optString("viewerPageUrl", "").takeIf { it.isNotBlank() }
                    val quality = assessImageQuality(
                        url = imgUrl,
                        width = w,
                        height = h,
                        isCanvas = isCanvas,
                        highResUrl = highResUrl,
                        viewerPageUrl = viewerPageUrl,
                        inNoiseContainer = inNoise
                    )
                    add(
                        ExtractedWebImage(
                            id = "webimg_${i}_${imgUrl.hashCode()}",
                            url = imgUrl,
                            width = w,
                            height = h,
                            alt = item.optString("alt", ""),
                            isCanvasDataUri = isCanvas,
                            selected = !quality.isLowQuality,
                            highResUrl = highResUrl,
                            viewerPageUrl = viewerPageUrl,
                            isLowQuality = quality.isLowQuality,
                            qualityReason = quality.reason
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
