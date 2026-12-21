package com.example.data.web

import com.example.data.model.ExtractedWebImage
import com.example.data.model.WebCaptureDraft
import com.example.data.system.KuroDiagnostics
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Motor compartido de detección de imágenes web para Kuro Library.
 * Reutilizado tanto por la captura manual en WebBrowserScreen («Capturar Imágenes»)
 * como por el crawler automático por capítulos en WebSeriesCrawler.
 */
object WebPageImageScanner {

    val PAGE_LAZY_HYDRATION_JS: String = """
        (function() {
          try {
            function isTinyOrThumbUrl(u) {
              if (!u) return true;
              var low = ('' + u).toLowerCase();
              if (low.indexOf('data:image/gif') === 0 && low.length < 320) return true;
              if (low.indexOf('data:image/svg') === 0) return true;
              if (/blank\.|placeholder|transparent\.|spinner|loading|loader/i.test(low)) return true;
              if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low|sample)(\/|-|_|\.)/i.test(low)) return true;
              if (/[\/_-]\d{2,3}x\d{2,3}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
              if (/[?&](w|width|h|height|size|resize|sz|maxw|maxwidth)=([1-4]\d\d)(?:[&x,%]|$)/i.test(low)) return true;
              return false;
            }
            var imgs = document.querySelectorAll('img');
            var pendingLazy = 0;
            var unhydratedLazy = 0;
            var smallLoaded = 0;
            for (var i = 0; i < imgs.length; i++) {
              var im = imgs[i];
              try {
                if (im.loading === 'lazy') im.loading = 'eager';
                im.decoding = 'sync';
              } catch (e1) {}
              var cur = im.currentSrc || im.getAttribute('src') || '';
              var parentFig = im.closest ? im.closest('figure, .page-break, .wp-manga-chapter-img, [data-full], [data-original], [data-src]') : null;
              var lazyCand =
                im.getAttribute('data-full') ||
                im.getAttribute('data-full-url') ||
                im.getAttribute('data-original') ||
                im.getAttribute('data-original-src') ||
                im.getAttribute('data-orig-file') ||
                im.getAttribute('data-hires') ||
                im.getAttribute('data-hi-res') ||
                im.getAttribute('data-raw-src') ||
                im.getAttribute('data-src') ||
                im.getAttribute('data-lazy-src') ||
                im.getAttribute('data-lazy-url') ||
                im.getAttribute('data-lazy') ||
                im.getAttribute('data-actualsrc') ||
                im.getAttribute('data-image-src') ||
                im.getAttribute('data-img-src') ||
                im.getAttribute('data-src-webp') ||
                im.getAttribute('data-wpfc-original-src') ||
                im.getAttribute('data-url') ||
                (parentFig && parentFig !== im ? (
                  parentFig.getAttribute('data-full') ||
                  parentFig.getAttribute('data-original') ||
                  parentFig.getAttribute('data-src') || ''
                ) : '') ||
                '';
              var nw = im.naturalWidth || 0;
              var isSmallOrThumbCur = isTinyOrThumbUrl(cur) || (im.complete && nw > 0 && nw <= 280);
              if (lazyCand && lazyCand !== cur && (!cur || (isSmallOrThumbCur && !isTinyOrThumbUrl(lazyCand)))) {
                try {
                  if (!im.dataset.kuroPrevSrc && cur) im.dataset.kuroPrevSrc = cur;
                  im.setAttribute('src', lazyCand);
                  unhydratedLazy++;
                } catch (e2) {}
              }
              var lazySrcset = im.getAttribute('data-srcset') || im.getAttribute('data-lazy-srcset');
              var curSrcset = im.getAttribute('srcset') || '';
              if (lazySrcset && (!curSrcset || curSrcset !== lazySrcset)) {
                try {
                  im.setAttribute('srcset', lazySrcset);
                  unhydratedLazy++;
                } catch (e3) {}
              }
              var picParent = im.parentElement && im.parentElement.tagName === 'PICTURE' ? im.parentElement : null;
              if (picParent) {
                var picSources = picParent.querySelectorAll('source[data-srcset]');
                for (var psi = 0; psi < picSources.length; psi++) {
                  var ds = picSources[psi].getAttribute('data-srcset');
                  var cs = picSources[psi].getAttribute('srcset') || '';
                  if (ds && (!cs || cs !== ds)) {
                    try {
                      picSources[psi].setAttribute('srcset', ds);
                      unhydratedLazy++;
                    } catch (e3b) {}
                  }
                }
              }
              var activeSrc = im.currentSrc || im.getAttribute('src') || '';
              var nowNw = im.naturalWidth || 0;
              if (!im.complete || nowNw === 0) {
                pendingLazy++;
              } else if (nowNw > 0 && nowNw <= 280 && (lazyCand || lazySrcset || isTinyOrThumbUrl(activeSrc))) {
                smallLoaded++;
              }
            }
            try { window.dispatchEvent(new Event('scroll')); } catch (e4) {}
            try { document.dispatchEvent(new Event('scroll')); } catch (e5) {}
            try { window.dispatchEvent(new Event('resize')); } catch (e6) {}
            try { window.dispatchEvent(new Event('lazyload')); } catch (e7) {}
            var docEl = document.documentElement;
            var body = document.body;
            var maxH = Math.max(body ? body.scrollHeight : 0, docEl ? docEl.scrollHeight : 0, 0);
            return JSON.stringify({
              origX: Math.round(window.scrollX || window.pageXOffset || 0),
              origY: Math.round(window.scrollY || window.pageYOffset || 0),
              maxH: Math.round(maxH),
              vh: Math.round(window.innerHeight || 800),
              pending: pendingLazy,
              unhydratedLazy: unhydratedLazy,
              smallLoaded: smallLoaded,
              totalImgs: imgs.length
            });
          } catch (e) {
            return JSON.stringify({ origX: 0, origY: 0, maxH: 0, vh: 800, pending: 0, unhydratedLazy: 0, smallLoaded: 0, totalImgs: 0 });
          }
        })();
    """.trimIndent()

    val PAGE_LAZY_PROBE_JS: String = """
        (function() {
          try {
            var imgs = document.querySelectorAll('img');
            var pending = 0;
            var unhydratedLazy = 0;
            var smallLoaded = 0;
            var readyLarge = 0;
            for (var i = 0; i < imgs.length; i++) {
              var im = imgs[i];
              var r = im.getBoundingClientRect ? im.getBoundingClientRect() : { width: 0, height: 0 };
              var cur = im.currentSrc || im.getAttribute('src') || '';
              var lazyCand =
                im.getAttribute('data-full') ||
                im.getAttribute('data-original') ||
                im.getAttribute('data-src') ||
                im.getAttribute('data-lazy-src') ||
                im.getAttribute('data-lazy') ||
                im.getAttribute('data-srcset') ||
                '';
              var nw = im.naturalWidth || 0;
              var nh = im.naturalHeight || 0;
              var inBox = r.width >= 80 || r.height >= 80 || !!lazyCand;
              if (im.getAttribute('loading') === 'lazy' && (!im.complete || nw === 0)) {
                unhydratedLazy++;
              }
              if (lazyCand && lazyCand !== cur && (!cur || cur.indexOf('data:image/') === 0 || nw <= 280)) {
                unhydratedLazy++;
              }
              if (inBox && (!im.complete || nw === 0)) {
                pending++;
              } else if (nw > 0 && nw <= 280 && (r.width >= 160 || r.height >= 160 || !!lazyCand || !!im.getAttribute('srcset'))) {
                smallLoaded++;
              } else if (nw >= 350 || nh >= 350) {
                readyLarge++;
              }
            }
            return JSON.stringify({
              pending: pending,
              unhydratedLazy: unhydratedLazy,
              smallLoaded: smallLoaded,
              readyLarge: readyLarge,
              totalImgs: imgs.length
            });
          } catch (e) {
            return JSON.stringify({ pending: 0, unhydratedLazy: 0, smallLoaded: 0, readyLarge: 0, totalImgs: 0 });
          }
        })();
    """.trimIndent()

    fun buildBlobResolverJs(payloadJson: String, bridgeName: String = "__kuroManualBlobBridge"): String = """
        (async function(payload) {
          var br = window[${Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(bridgeName))}];
          function sendResult(outStr) {
            try {
              if (!br) return;
              if (outStr.length > 180000 && br.resolveStart && br.resolveChunk && br.resolveEnd) {
                var tid = 'mb_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7);
                br.resolveStart(tid);
                var chunkSize = 180000;
                for (var pos = 0; pos < outStr.length; pos += chunkSize) {
                  br.resolveChunk(tid, outStr.slice(pos, pos + chunkSize));
                }
                br.resolveEnd(tid);
              } else if (br.resolveDone) {
                br.resolveDone(outStr);
              }
            } catch (eSend) {
              if (br && br.resolveDone) {
                try { br.resolveDone(JSON.stringify(payload)); } catch (e2) {}
              }
            }
          }
          try {
            function blobToDataUrl(blob) {
              return new Promise(function(resolve) {
                try {
                  var r = new FileReader();
                  r.onloadend = function() { resolve(r.result || ''); };
                  r.onerror = function() { resolve(''); };
                  r.readAsDataURL(blob);
                } catch (e) { resolve(''); }
              });
            }
            async function toDataUri(url) {
              if (!url || url.indexOf('blob:') !== 0) return url;
              try {
                var resp = await fetch(url, { credentials: 'include' });
                var b = await resp.blob();
                var d = await blobToDataUrl(b);
                if (d && d.indexOf('data:image/') === 0) return d;
              } catch (e) {}
              try {
                var imgs = document.querySelectorAll('img');
                for (var i = 0; i < imgs.length; i++) {
                  if ((imgs[i].currentSrc === url || imgs[i].src === url) && imgs[i].naturalWidth > 0) {
                    var cv = document.createElement('canvas');
                    cv.width = imgs[i].naturalWidth;
                    cv.height = imgs[i].naturalHeight;
                    cv.getContext('2d').drawImage(imgs[i], 0, 0);
                    return cv.toDataURL('image/png');
                  }
                }
              } catch (e2) {}
              return url;
            }
            var imgs = payload.images || [];
            var blobCursor = 0;
            async function blobWorker() {
              while (blobCursor < imgs.length) {
                var idx = blobCursor++;
                var item = imgs[idx];
                if (item.url && item.url.indexOf('blob:') === 0) {
                  item.url = await toDataUri(item.url);
                }
                if (item.highResUrl && item.highResUrl.indexOf('blob:') === 0) {
                  item.highResUrl = await toDataUri(item.highResUrl);
                }
              }
            }
            var blobWorkers = [];
            var blobPool = Math.min(12, Math.max(1, imgs.length));
            for (var bw = 0; bw < blobPool; bw++) blobWorkers.push(blobWorker());
            await Promise.all(blobWorkers);
            sendResult(JSON.stringify(payload));
          } catch (err) {
            sendResult(JSON.stringify(payload));
          }
        })($payloadJson);
    """.trimIndent()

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
              if (u.indexOf('data:image/') === 0 || u.indexOf('blob:') === 0) return u;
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
              if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low|sample)(\/|-|_|\.)/i.test(low)) return true;
              if (/\/\d+t\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(low)) return true;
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

            function deriveMangaHighRes(u) {
              if (!u) return '';
              var s = ('' + u).trim();
              if (/cdn\.3hentai\.net\/d\/[^\/]+\/\d+t\.(jpe?g|png|webp|avif)/i.test(s)) {
                return s.replace(/\/(\d+)t\.(jpe?g|png|webp|avif)/i, '/$1.$2');
              }
              if (/t\d*\.nhentai\.net\/galleries\/[^\/]+\/\d+t\.(jpe?g|png|webp|avif|gif)(?:\.(jpe?g|png|webp|avif|gif))?/i.test(s)) {
                return s.replace(/t(\d*)\.nhentai\.net/i, 'i$1.nhentai.net')
                  .replace(/\/(\d+)t\.(jpe?g|png|webp|avif|gif)(?:\.(jpe?g|png|webp|avif|gif))?/i, '/$1.$2');
              }
              if (/\/\d+t\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(s)) {
                return s.replace(/\/(\d+)t\.(jpe?g|png|webp|avif|gif)/i, '/$1.$2');
              }
              return '';
            }

            function pickBestFromSrcset(ss, refWidth) {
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
              var bestUrl = '';
              var bestScore = -1;
              for (var i = 0; i < entries.length; i++) {
                var seg = entries[i].trim().split(/\s+/);
                var candUrl = cleanCandidate(seg[0]);
                if (!candUrl) continue;
                var score = extractUrlWidthHint(candUrl);
                if (seg[1]) {
                  var desc = seg[1].toLowerCase();
                  var num = parseFloat(desc) || 0;
                  if (desc.indexOf('x') !== -1) {
                    score = Math.max(score, num * baseDensityWidth);
                  } else if (num > 0) {
                    score = num;
                  }
                }
                if (isLikelyThumbToken(candUrl) && score <= 0) score = 200;
                if (score >= bestScore) {
                  bestScore = score;
                  bestUrl = candUrl;
                }
              }
              return { url: bestUrl, score: bestScore };
            }

            function pickFromSrcset(ss, refWidth) {
              return pickBestFromSrcset(ss, refWidth).url;
            }

            function isDirectImageHref(h) {
              if (!h) return false;
              return /\.(jpe?g|png|webp|avif|gif|bmp)(\?|#|$)/i.test(h) ||
                /\/(original|raw|full|download)\//i.test(h) ||
                /[?&](?:format|fm|ext|type)=(?:jpe?g|png|webp|avif|gif|bmp)\b/i.test(h) ||
                /=s0(?:$|[?&#])/i.test(h) ||
                /\/s0\//i.test(h) ||
                /pbs\.twimg\.com\/media\/|i\.redd\.it\/|i\.imgur\.com\//i.test(h);
            }

            function extractWrappedDirectImg(aHref) {
              if (!aHref) return '';
              try {
                var u = new URL(aHref, window.location.href);
                var sp = u.searchParams;
                var wrapped = sp.get('imgurl') || sp.get('mediaurl') || sp.get('image') || '';
                if (wrapped && /^https?:\/\//i.test(wrapped)) return wrapped;
              } catch (e) {}
              return '';
            }

            function isInsideNoiseContainer(el) {
              if (!el || !el.closest) return false;
              try {
                if (el.closest('#_imageList, ._images, .viewer_img, #image-container, .reading-content, #readerarea, .container-chapter-reader, #comic-img')) {
                  return false;
                }
                return !!el.closest(
                  'header, nav, footer, aside, #sidebar, .sidebar, #comments, .comments, ' +
                  '.comment-list, .related, .related-posts, #related-container, #related, #more-like-this, .similar-galleries, ' +
                  '.recommended, .recommendations, .similar, .chapter-list, .manga-list, .widget, .ad, .ads, ' +
                  '[id*="related"], [id*="recommend"], [class*="sidebar"], [class*="related"], [class*="recommend"], [class*="comment"], [class*="more-like"]'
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

            function addItem(url, highResUrl, viewerPageUrl, w, h, rw, rh, alt, top, left, isCanvas, inNoise, el, baseHref, extraCandidates) {
              var u = absUrl(cleanCandidate(url), baseHref);
              if (!u || isNoiseImage(u, w, h, el)) return;
              var hr = absUrl(cleanCandidate(highResUrl), baseHref);
              var vp = absUrl(viewerPageUrl, baseHref);
              var normCands = [];
              var candSeen = {};
              function pushCand(c) {
                var ac = absUrl(cleanCandidate(c), baseHref);
                if (ac && !isNoiseImage(ac, w, h, null) && !candSeen[ac]) {
                  candSeen[ac] = true;
                  normCands.push(ac);
                }
              }
              if (hr) pushCand(hr);
              if (extraCandidates && extraCandidates.length) {
                for (var ci = 0; ci < extraCandidates.length; ci++) pushCand(extraCandidates[ci]);
              }
              pushCand(u);

              if (seen[u]) {
                var existing = seen[u];
                if (!existing.highResUrl && hr && hr !== u) existing.highResUrl = hr;
                if (!existing.viewerPageUrl && vp) existing.viewerPageUrl = vp;
                if (w > existing.w) existing.w = Math.round(w);
                if (h > existing.h) existing.h = Math.round(h);
                if (rw > existing.rw) existing.rw = Math.round(rw);
                if (rh > existing.rh) existing.rh = Math.round(rh);
                if (!existing.inNoise && inNoise) existing.inNoise = true;
                if (normCands.length) {
                  var exCands = existing.candidates || [];
                  for (var ei = 0; ei < normCands.length; ei++) {
                    if (exCands.indexOf(normCands[ei]) === -1) exCands.push(normCands[ei]);
                  }
                  existing.candidates = exCands.slice(0, 8);
                }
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
                inNoise: !!inNoise,
                candidates: normCands.slice(0, 8)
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
                  var nw = el.naturalWidth || 0;
                  var nh = el.naturalHeight || 0;
                  var attrW = parseInt(el.getAttribute('width') || '0', 10) || 0;
                  var attrH = parseInt(el.getAttribute('height') || '0', 10) || 0;
                  var rw = Math.round(rect.width || 0);
                  var rh = Math.round(rect.height || 0);
                  var refWidth = Math.max(rw, attrW, nw);

                  var picSourceObj = { url: '', score: -1 };
                  var picParent = el.parentElement && el.parentElement.tagName === 'PICTURE' ? el.parentElement : null;
                  if (picParent) {
                    var sources = picParent.querySelectorAll('source[srcset], source[data-srcset]');
                    for (var s = 0; s < sources.length; s++) {
                      var pickedPic = pickBestFromSrcset(sources[s].getAttribute('data-srcset') || sources[s].getAttribute('srcset'), refWidth);
                      if (pickedPic.url && pickedPic.score >= picSourceObj.score) {
                        picSourceObj = pickedPic;
                      }
                    }
                  }
                  var dataSrcsetObj = pickBestFromSrcset(el.getAttribute('data-srcset'), refWidth);
                  var srcsetObj = pickBestFromSrcset(el.getAttribute('srcset'), refWidth);
                  var bestSrcsetObj = { url: '', score: -1 };
                  var srcsetPool = [picSourceObj, dataSrcsetObj, srcsetObj];
                  for (var sri = 0; sri < srcsetPool.length; sri++) {
                    var sr = srcsetPool[sri];
                    var srUrl = cleanCandidate(sr.url);
                    if (srUrl && sr.score >= bestSrcsetObj.score) {
                      bestSrcsetObj = { url: srUrl, score: sr.score };
                    }
                  }

                  var parentContainer = el.closest ? el.closest('figure, a, .page-break, .wp-manga-chapter-img') : el.parentElement;
                  var containerHiRes = (parentContainer && parentContainer !== el) ? (
                    cleanCandidate(parentContainer.getAttribute('data-full')) ||
                    cleanCandidate(parentContainer.getAttribute('data-full-url')) ||
                    cleanCandidate(parentContainer.getAttribute('data-original')) ||
                    cleanCandidate(parentContainer.getAttribute('data-original-src')) ||
                    cleanCandidate(parentContainer.getAttribute('data-hires')) ||
                    cleanCandidate(parentContainer.getAttribute('data-zoom-image')) ||
                    cleanCandidate(parentContainer.getAttribute('data-zoom')) ||
                    cleanCandidate(parentContainer.getAttribute('data-src-hd')) ||
                    cleanCandidate(parentContainer.getAttribute('data-src')) ||
                    ''
                  ) : '';

                  var explicitAttrHiRes =
                    cleanCandidate(el.getAttribute('data-full')) ||
                    cleanCandidate(el.getAttribute('data-full-url')) ||
                    cleanCandidate(el.getAttribute('data-fullsize')) ||
                    cleanCandidate(el.getAttribute('data-hires')) ||
                    cleanCandidate(el.getAttribute('data-hi-res')) ||
                    cleanCandidate(el.getAttribute('data-highres')) ||
                    cleanCandidate(el.getAttribute('data-high-res')) ||
                    cleanCandidate(el.getAttribute('data-orig-file')) ||
                    cleanCandidate(el.getAttribute('data-original-src')) ||
                    cleanCandidate(el.getAttribute('data-original')) ||
                    cleanCandidate(el.getAttribute('data-orig')) ||
                    cleanCandidate(el.getAttribute('data-src-original')) ||
                    cleanCandidate(el.getAttribute('data-raw')) ||
                    cleanCandidate(el.getAttribute('data-raw-src')) ||
                    cleanCandidate(el.getAttribute('data-big')) ||
                    cleanCandidate(el.getAttribute('data-zoom-image')) ||
                    cleanCandidate(el.getAttribute('data-zoom')) ||
                    cleanCandidate(el.getAttribute('data-large-file')) ||
                    cleanCandidate(el.getAttribute('data-large')) ||
                    cleanCandidate(el.getAttribute('data-hd')) ||
                    cleanCandidate(el.getAttribute('data-hd-src')) ||
                    cleanCandidate(el.getAttribute('data-src-hd')) ||
                    cleanCandidate(el.getAttribute('data-img-hd')) ||
                    cleanCandidate(el.getAttribute('data-max')) ||
                    cleanCandidate(el.getAttribute('data-max-src')) ||
                    cleanCandidate(el.getAttribute('data-download')) ||
                    cleanCandidate(el.getAttribute('data-real-src')) ||
                    cleanCandidate(el.getAttribute('data-unscaled')) ||
                    cleanCandidate(el.getAttribute('data-2x')) ||
                    containerHiRes ||
                    '';

                  var domLazyCandidates = [
                    el.getAttribute('data-src'),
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
                    el.getAttribute('data-fallback-src')
                  ];
                  var domLazySrc = '';
                  for (var lc = 0; lc < domLazyCandidates.length; lc++) {
                    var cl = cleanCandidate(domLazyCandidates[lc]);
                    if (cl) {
                      domLazySrc = cl;
                      break;
                    }
                  }
                  var curRenderedSrc = cleanCandidate(el.currentSrc);
                  var rawAttrSrc = cleanCandidate(el.getAttribute('src'));
                  var domDirectSrc = '';
                  if (curRenderedSrc && !isLikelyThumbToken(curRenderedSrc) && (nw >= 450 || !domLazySrc || isLikelyThumbToken(domLazySrc))) {
                    domDirectSrc = curRenderedSrc;
                  } else if (domLazySrc && (!curRenderedSrc || isLikelyThumbToken(curRenderedSrc) || !isLikelyThumbToken(domLazySrc))) {
                    domDirectSrc = domLazySrc;
                  } else {
                    domDirectSrc = curRenderedSrc || domLazySrc || rawAttrSrc;
                  }

                  var directHint = extractUrlWidthHint(domDirectSrc);
                  var useSrcsetOverDirect = false;
                  if (bestSrcsetObj.url) {
                    if (!domDirectSrc) {
                      useSrcsetOverDirect = true;
                    } else if (isLikelyThumbToken(domDirectSrc) && !isLikelyThumbToken(bestSrcsetObj.url)) {
                      useSrcsetOverDirect = true;
                    } else if (nw > 0 && nw <= 340 && (bestSrcsetObj.score > nw || !isLikelyThumbToken(bestSrcsetObj.url))) {
                      useSrcsetOverDirect = true;
                    } else if (bestSrcsetObj.score > 0 && bestSrcsetObj.score > Math.max(nw, rw, directHint, 0) && !isLikelyThumbToken(bestSrcsetObj.url)) {
                      useSrcsetOverDirect = true;
                    }
                  }

                  var hiResCand = explicitAttrHiRes || (useSrcsetOverDirect ? bestSrcsetObj.url : '') ||
                    (bestSrcsetObj.url && bestSrcsetObj.url !== domDirectSrc && !isLikelyThumbToken(bestSrcsetObj.url) ? bestSrcsetObj.url : '');
                  var chosen = explicitAttrHiRes || (useSrcsetOverDirect ? bestSrcsetObj.url : domDirectSrc) || bestSrcsetObj.url;
                  var fallbackDomSrc = cleanCandidate(domLazySrc || curRenderedSrc || rawAttrSrc);
                  var cleanHiRes = cleanCandidate(hiResCand);
                  if (cleanHiRes && chosen && (isLikelyThumbToken(chosen) || (nw > 0 && nw <= 320)) && !isLikelyThumbToken(cleanHiRes)) {
                    chosen = cleanHiRes;
                  }
                  var anchor = el.closest ? el.closest('a[href]') : null;
                  var aHref = anchor ? absUrl(anchor.getAttribute('href'), baseHref) : '';
                  var viewerUrl = '';
                  var highUrl = absUrl(cleanHiRes, baseHref);
                  var directHrefCand = '';
                  if (aHref) {
                    var wrappedDirect = extractWrappedDirectImg(aHref);
                    if (wrappedDirect) {
                      directHrefCand = wrappedDirect;
                      highUrl = wrappedDirect;
                      if (!chosen || isLikelyThumbToken(chosen) || (nw > 0 && nw <= 360)) chosen = wrappedDirect;
                    } else if (isDirectImageHref(aHref)) {
                      directHrefCand = aHref;
                      highUrl = aHref;
                      if (chosen && (isLikelyThumbToken(chosen) || (nw > 0 && nw <= 360)) && !isLikelyThumbToken(aHref)) {
                        chosen = aHref;
                      }
                    } else if (aHref !== window.location.href && !/\/(login|register|signup|search|tag|tags|category|user|profile|author|comments?)\b/i.test(aHref)) {
                      var anchorTextLen = ((anchor.innerText || '').trim()).length;
                      if (aHref.indexOf(window.location.origin) === 0 || (!inNoise && anchorTextLen < 40)) {
                        viewerUrl = aHref;
                      }
                    }
                  }
                  var w = nw > 0 ? nw : (rw > 0 ? rw : attrW);
                  var h = nh > 0 ? nh : (rh > 0 ? rh : attrH);
                  var finalUrl = chosen || highUrl || fallbackDomSrc;
                  if (finalUrl) {
                    var mangaDerived = deriveMangaHighRes(finalUrl) || deriveMangaHighRes(domDirectSrc) || deriveMangaHighRes(curRenderedSrc);
                    if (mangaDerived) {
                      highUrl = mangaDerived;
                      explicitAttrHiRes = mangaDerived;
                    }
                    var allDomCands = [
                      mangaDerived,
                      explicitAttrHiRes,
                      directHrefCand,
                      bestSrcsetObj.url,
                      curRenderedSrc,
                      domLazySrc,
                      rawAttrSrc
                    ];
                    addItem(finalUrl, highUrl, viewerUrl, w, h, rw, rh, el.alt || el.title || '', top, left, false, inNoise, el, baseHref, allDomCands);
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

              var noscripts = doc.querySelectorAll('noscript');
              for (var nsi = 0; nsi < noscripts.length && results.length < 700; nsi++) {
                var ns = noscripts[nsi];
                if (isInsideNoiseContainer(ns)) continue;
                var nsHtml = ns.textContent || ns.innerHTML || '';
                if (!nsHtml || nsHtml.indexOf('<img') === -1) continue;
                try {
                  var parsedNs = new DOMParser().parseFromString(nsHtml, 'text/html');
                  var nsImgs = parsedNs.querySelectorAll('img');
                  var nsRect = ns.parentElement ? ns.parentElement.getBoundingClientRect() : { top: 0, left: 0 };
                  var nsTop = frameTopOffset + nsRect.top + scrollY;
                  for (var nii = 0; nii < nsImgs.length; nii++) {
                    var nim = nsImgs[nii];
                    var nsCand = cleanCandidate(nim.getAttribute('data-full')) ||
                      cleanCandidate(nim.getAttribute('data-original')) ||
                      cleanCandidate(pickFromSrcset(nim.getAttribute('data-srcset') || nim.getAttribute('srcset'))) ||
                      cleanCandidate(nim.getAttribute('data-src')) ||
                      cleanCandidate(nim.getAttribute('src'));
                    if (nsCand) {
                      var nsw = parseInt(nim.getAttribute('width') || '0', 10) || 0;
                      var nsh = parseInt(nim.getAttribute('height') || '0', 10) || 0;
                      addItem(nsCand, nsCand, '', nsw, nsh, 0, 0, nim.getAttribute('alt') || '', nsTop, nsRect.left + scrollX, false, false, null, baseHref);
                    }
                  }
                } catch (nsErr) {}
              }

              var domPageLikeCount = 0;
              for (var rIdx = 0; rIdx < results.length; rIdx++) {
                var it = results[rIdx];
                if (it.canvas || it.w >= 460 || it.h >= 560) domPageLikeCount++;
              }

              var scripts = doc.querySelectorAll('script');
              var rawJsonUrlRe = /(?:https?:)?(?:\\\/\\\/|\/\/)[^\s"'<>]+\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?[^\s"'<>]*)?/gi;
              var relJsonPathRe = /["'](\/(?!\/)[^\s"'<>]+\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?[^\s"'<>]*)?)["']/gi;
              var readerScriptKeyRe = /(ts_reader|chapterImages|chapter_data|pageList|imageList|image_list|img_list|slides|chapter_pages|__NEXT_DATA__|"images"\s*:|"pages"\s*:|"high_res"\s*:)/i;
              for (var si = 0; si < scripts.length && results.length < 700; si++) {
                var txt = scripts[si].textContent || '';
                if (txt.length < 30 || txt.length > 500000) continue;
                var hasReaderKey = readerScriptKeyRe.test(txt);
                if (domPageLikeCount >= 4 && !hasReaderKey) continue;
                var normalizedTxt = txt.replace(/\\u002F/gi, '/').replace(/\\\//g, '/');
                var matched = normalizedTxt.match(rawJsonUrlRe) || [];
                if (hasReaderKey && matched.length < 2) {
                  var rm;
                  while ((rm = relJsonPathRe.exec(normalizedTxt)) !== null && matched.length < 700) {
                    if (rm[1]) matched.push(rm[1]);
                  }
                }
                if (matched.length >= 2) {
                  for (var mi = 0; mi < matched.length && results.length < 700; mi++) {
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
              images: results.slice(0, 700)
            });
          } catch (e) {
            return JSON.stringify({ title: document.title || '', url: window.location.href || '', ua: '', images: [] });
          }
        })();
    """.trimIndent()

    private val THUMBNAIL_URL_REGEX = Regex(
        """([/_-](?:thumbs?|thumbnails?|small|mini|preview|samples?|tiny|low|avatar|icon|badge)(?:[/_.-]|$)|/\d+[tsm]\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)|/\d+_[tsm]\.(?:jpe?g|png|webp|avif|gif)(?:[?#]|$)|[/_-](?:[1-4]\d\d|5[0-5]\d)x\d{2,4}\.(?:jpe?g|png|webp|avif|gif)|[?&](?:w|width|h|height|size|resize|sz|maxw|maxwidth)=(?:[1-5]\d\d)(?:&|%2c|x|,|$)|/(?:[sw]|w_|width_)(?:[1-5]\d\d)(?:-[^/]+)?/|=(?:s|w|h)(?:[1-5]\d\d)(?:-[^/?&#]+)?(?:$|[?&#])|/images/thumb/|/scale-to-width-down/|preview\.redd\.it/)""",
        RegexOption.IGNORE_CASE
    )
    private val PROXY_RESIZE_WIDTH_REGEX = Regex(
        """(?:[?&](?:w|width)=|/cdn-cgi/image/(?:[^/]*?,)?(?:w|width)=)(\d{2,4})""",
        RegexOption.IGNORE_CASE
    )

    internal fun isLikelyThumbnailUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val low = url.lowercase()
        if (THUMBNAIL_URL_REGEX.containsMatchIn(low)) return true
        if (OriginalQualityOracle.isThumbSubdomainUrl(low)) return true
        if (low.contains("/_next/image") || low.contains("/cdn-cgi/image/")) {
            val w = PROXY_RESIZE_WIDTH_REGEX.find(low)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return w == null || w < 600
        }
        return false
    }

    /**
     * Parses `srcset` / `data-srcset` cleanly in Kotlin, selecting the genuinely highest-resolution URL.
     */
    internal fun pickHighestResolutionFromSrcset(srcsetRaw: String, baseUrl: String = ""): Pair<String, Int>? {
        if (srcsetRaw.isBlank()) return null
        val parts = srcsetRaw.split(',')
        val entries = mutableListOf<String>()
        var buf = ""
        for (part in parts) {
            if (buf.isEmpty()) {
                buf = part
            } else {
                val trimmedPart = part.trim()
                val bufTrimmed = buf.trim()
                val bufHasDesc = Regex("""\s+[0-9]+(?:\.[0-9]+)?[wx]$""", RegexOption.IGNORE_CASE).containsMatchIn(bufTrimmed)
                val nextIsUrl = Regex("""^(https?://|//|/|data:image/)""", RegexOption.IGNORE_CASE).containsMatchIn(trimmedPart)
                if (bufHasDesc || nextIsUrl) {
                    entries.add(bufTrimmed)
                    buf = part
                } else {
                    buf = "$buf,$part"
                }
            }
        }
        if (buf.trim().isNotEmpty()) entries.add(buf.trim())

        var bestUrl: String? = null
        var bestScore = -1
        for (entry in entries) {
            val seg = entry.trim().split(Regex("""\s+"""))
            val rawUrl = seg.getOrNull(0)?.trim().orEmpty()
            if (rawUrl.isBlank() || rawUrl.startsWith("data:image/svg", ignoreCase = true)) continue
            val abs = if (baseUrl.isNotBlank()) WebMangaCreator.normalizeFetchUrl(rawUrl, baseUrl) else rawUrl
            var score = PROXY_RESIZE_WIDTH_REGEX.find(abs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val desc = seg.getOrNull(1)?.lowercase().orEmpty()
            if (desc.isNotBlank()) {
                val num = desc.removeSuffix("w").removeSuffix("x").toFloatOrNull() ?: 0f
                if (desc.endsWith("x")) {
                    score = maxOf(score, (num * 800f).toInt())
                } else if (num > 0f) {
                    score = num.toInt()
                }
            }
            if (isLikelyThumbnailUrl(abs) && score <= 0) score = 200
            if (score >= bestScore) {
                bestScore = score
                bestUrl = abs
            }
        }
        return bestUrl?.let { it to bestScore }
    }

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
        inNoiseContainer: Boolean = false,
        isDirectExtracted: Boolean = false
    ): ImageQualityAssessment {
        if (isCanvas) return ImageQualityAssessment(false, "")
        val hasDirectHighRes = !highResUrl.isNullOrBlank()
        val hasHighResUpgrade = hasDirectHighRes || !viewerPageUrl.isNullOrBlank()
        val hasThumbUrl = isLikelyThumbnailUrl(url)
        val hasKnownDims = width > 0 && height > 0
        if (inNoiseContainer) {
            return ImageQualityAssessment(
                true,
                if (hasKnownDims) "Miniatura fuera del visor (${width}×${height} px)" else "Ubicada fuera del visor principal"
            )
        }
        if (isDirectExtracted && (!hasKnownDims || maxOf(width, height) >= 220)) {
            return ImageQualityAssessment(false, "")
        }
        if (hasKnownDims) {
            val maxDim = maxOf(width, height)
            val minDim = minOf(width, height)
            val isTinyIcon = width <= 96 && height <= 96
            val isWebtoonStripSlice = width >= 440 && height >= 72
            val isTallNarrowPanel = height >= 440 && width >= 160
            if (!isWebtoonStripSlice && !isTallNarrowPanel &&
                ((width < 320 && height < 420) || maxDim < 360 || (minDim < 180 && maxDim < 750))
            ) {
                if (hasDirectHighRes || (hasHighResUpgrade && !isTinyIcon)) {
                    return ImageQualityAssessment(false, "")
                }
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

    private val scannerJson = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonObject.str(key: String, default: String = ""): String =
        (this[key] as? JsonPrimitive)?.contentOrNull ?: default

    private fun JsonObject.intVal(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.boolVal(key: String, default: Boolean = false): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

    fun buildEnrichedExtractorInputJson(
        rawEvalJson: String,
        fallbackPageUrl: String
    ): String {
        if (rawEvalJson.isBlank() || rawEvalJson == "null") return rawEvalJson
        return runCatching {
            val topElement = scannerJson.parseToJsonElement(rawEvalJson)
            val obj = when (topElement) {
                is JsonObject -> topElement
                is JsonPrimitive -> if (topElement.isString) {
                    scannerJson.parseToJsonElement(topElement.content) as? JsonObject
                } else null
                else -> null
            } ?: return rawEvalJson
            val pageUrl = obj.str("url", fallbackPageUrl).ifBlank { fallbackPageUrl }
            val arr = obj["images"] as? JsonArray ?: return obj.toString()

            val enrichedImages = buildJsonArray {
                for (i in 0 until arr.size) {
                    val item = arr[i] as? JsonObject ?: continue
                    val rawUrl = item.str("url").trim()
                    if (rawUrl.isEmpty()) continue
                    val rawHiRes = item.str("highResUrl", "").trim()
                    val viewerUrl = item.str("viewerPageUrl", "").trim()
                    val w = item.intVal("w", 0)
                    val h = item.intVal("h", 0)
                    val isCanvas = item.boolVal("canvas", false)
                    val inNoise = item.boolVal("inNoise", false)

                    val normUrl = WebMangaCreator.normalizeFetchUrl(rawUrl, pageUrl)
                    val normHiRes = rawHiRes.takeIf { it.isNotBlank() }?.let {
                        WebMangaCreator.normalizeFetchUrl(it, pageUrl)
                    }.orEmpty()

                    val cands = linkedSetOf<String>()
                    if (!isCanvas && !inNoise) {
                        if (normHiRes.isNotBlank()) {
                            WebMangaCreator.deriveFullResolutionCandidates(normHiRes, includeSpeculative = false)
                                .forEach { cands.add(it) }
                            cands.add(normHiRes)
                        }
                        val scannedCands = item["candidates"] as? JsonArray
                        if (scannedCands != null) {
                            for (ci in 0 until scannedCands.size) {
                                val rawC = (scannedCands[ci] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                                if (rawC.isNotBlank()) {
                                    val normC = WebMangaCreator.normalizeFetchUrl(rawC, pageUrl)
                                    cands.add(normC)
                                }
                            }
                        }
                        WebMangaCreator.deriveFullResolutionCandidates(normUrl, includeSpeculative = false)
                            .forEach { cands.add(it) }
                    }
                    cands.add(normUrl)

                    add(buildJsonObject {
                        put("url", normUrl)
                        put("highResUrl", normHiRes)
                        put("viewerPageUrl", if (viewerUrl.isNotBlank()) WebMangaCreator.normalizeFetchUrl(viewerUrl, pageUrl) else "")
                        put("w", w)
                        put("h", h)
                        put("rw", item.intVal("rw", 0))
                        put("rh", item.intVal("rh", 0))
                        put("alt", item.str("alt", ""))
                        put("canvas", isCanvas)
                        put("inNoise", inNoise)
                        put("candidates", buildJsonArray {
                            cands.take(10).forEach { add(it) }
                        })
                    })
                }
            }

            buildJsonObject {
                put("title", obj.str("title", ""))
                put("url", pageUrl)
                put("ua", obj.str("ua", ""))
                put("images", enrichedImages)
            }.toString()
        }.getOrDefault(rawEvalJson)
    }

    fun buildDirectImageExtractorJs(
        enrichedPayloadJson: String,
        bridgeName: String = "__kuroManualBlobBridge"
    ): String {
        val quotedBridge = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(bridgeName))
        return """
        (async function(payload) {
          var br = window[$quotedBridge];
          function sendFinal(outStr) {
            try {
              if (!br) return;
              if (outStr.length > 180000 && br.resolveStart && br.resolveChunk && br.resolveEnd) {
                var tid = 'ext_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7);
                br.resolveStart(tid);
                var chunkSize = 180000;
                for (var pos = 0; pos < outStr.length; pos += chunkSize) {
                  br.resolveChunk(tid, outStr.slice(pos, pos + chunkSize));
                }
                br.resolveEnd(tid);
              } else if (br.resolveDone) {
                br.resolveDone(outStr);
              }
            } catch (eSend) {
              if (br && br.resolveDone) {
                try { br.resolveDone(JSON.stringify(payload)); } catch (e2) {}
              }
            }
          }
          function blobToBase64(blob) {
            return new Promise(function(resolve) {
              try {
                var r = new FileReader();
                r.onloadend = function() {
                  var res = r.result || '';
                  var idx = res.indexOf(',');
                  resolve(idx >= 0 ? res.slice(idx + 1) : '');
                };
                r.onerror = function() { resolve(''); };
                r.readAsDataURL(blob);
              } catch (e) { resolve(''); }
            });
          }
          async function streamBlobToDisk(blob, mimeHint) {
            if (!br || !br.extractStart || !br.extractChunk || !br.extractEnd) return '';
            var b64 = await blobToBase64(blob);
            if (!b64 || b64.length < 32) return '';
            var tid = 'im_' + Date.now() + '_' + Math.random().toString(36).slice(2, 8);
            var mime = (blob && blob.type) ? blob.type : (mimeHint || 'image/jpeg');
            br.extractStart(tid, mime);
            var cs = 160000;
            for (var p = 0; p < b64.length; p += cs) {
              br.extractChunk(tid, b64.slice(p, p + cs));
            }
            return br.extractEnd(tid) || '';
          }
          async function streamDataUriToDisk(dataUri) {
            if (!br || !br.extractStart || !br.extractChunk || !br.extractEnd) return '';
            var comma = dataUri.indexOf(',');
            if (comma <= 5) return '';
            var header = dataUri.slice(5, comma).toLowerCase();
            if (header.indexOf(';base64') === -1) return '';
            var mime = header.split(';')[0] || 'image/png';
            var b64 = dataUri.slice(comma + 1);
            if (!b64 || b64.length < 32) return '';
            var tid = 'im_' + Date.now() + '_' + Math.random().toString(36).slice(2, 8);
            br.extractStart(tid, mime);
            var cs = 160000;
            for (var p = 0; p < b64.length; p += cs) {
              br.extractChunk(tid, b64.slice(p, p + cs));
            }
            return br.extractEnd(tid) || '';
          }
          function probeBlobDims(blob) {
            return new Promise(async function(resolve) {
              if (typeof createImageBitmap === 'function') {
                try {
                  var bmp = await createImageBitmap(blob);
                  var res = { w: bmp.width || 0, h: bmp.height || 0 };
                  if (bmp.close) bmp.close();
                  if (res.w > 0 && res.h > 0) { resolve(res); return; }
                } catch (eBmp) {}
              }
              try {
                var objUrl = URL.createObjectURL(blob);
                var im = new Image();
                var done = false;
                var timer = setTimeout(function() {
                  if (!done) { done = true; try { URL.revokeObjectURL(objUrl); } catch (e) {} resolve({ w: 0, h: 0 }); }
                }, 4000);
                im.onload = function() {
                  if (!done) {
                    done = true; clearTimeout(timer);
                    try { URL.revokeObjectURL(objUrl); } catch (e) {}
                    resolve({ w: im.naturalWidth || 0, h: im.naturalHeight || 0 });
                  }
                };
                im.onerror = function() {
                  if (!done) {
                    done = true; clearTimeout(timer);
                    try { URL.revokeObjectURL(objUrl); } catch (e) {}
                    resolve({ w: 0, h: 0 });
                  }
                };
                im.src = objUrl;
              } catch (eObj) {
                resolve({ w: 0, h: 0 });
              }
            });
          }
          function probeImageElement(url, useCors) {
            return new Promise(function(resolve) {
              try {
                var im = new Image();
                var done = false;
                var timer = setTimeout(function() {
                  if (!done) { done = true; resolve({ ok: false, w: 0, h: 0, img: null }); }
                }, 5500);
                if (useCors) im.crossOrigin = 'anonymous';
                im.referrerPolicy = 'no-referrer-when-downgrade';
                im.onload = function() {
                  if (!done) {
                    done = true; clearTimeout(timer);
                    resolve({ ok: (im.naturalWidth || 0) > 0, w: im.naturalWidth || 0, h: im.naturalHeight || 0, img: im });
                  }
                };
                im.onerror = function() {
                  if (!done) { done = true; clearTimeout(timer); resolve({ ok: false, w: 0, h: 0, img: null }); }
                };
                im.src = url;
              } catch (e) {
                resolve({ ok: false, w: 0, h: 0, img: null });
              }
            });
          }
          function canvasToBlobAsync(im) {
            return new Promise(function(resolve) {
              try {
                var cv = document.createElement('canvas');
                cv.width = im.naturalWidth;
                cv.height = im.naturalHeight;
                var ctx = cv.getContext('2d');
                ctx.drawImage(im, 0, 0);
                var big = Math.max(cv.width, cv.height) > 2200;
                cv.toBlob(function(blob) { resolve(blob); }, big ? 'image/webp' : 'image/png', 0.96);
              } catch (e) { resolve(null); }
            });
          }
          function unwrapJsUrl(u) {
            if (!u) return '';
            try {
              var parsed = new URL(u, window.location.href);
              if (parsed.pathname.slice(-12) === '/_next/image' && parsed.searchParams.get('url')) {
                return new URL(parsed.searchParams.get('url'), parsed.origin).href;
              }
              var cfIdx = parsed.pathname.indexOf('/cdn-cgi/image/');
              if (cfIdx >= 0) {
                var rest = parsed.pathname.slice(cfIdx + 15);
                var sl = rest.indexOf('/');
                if (sl > 0) {
                  var tgt = rest.slice(sl + 1);
                  if (/^https?%3A/i.test(tgt)) tgt = decodeURIComponent(tgt);
                  return /^https?:\/\//i.test(tgt) ? tgt : new URL((tgt.charAt(0) === '/' ? tgt : '/' + tgt), parsed.origin).href;
                }
              }
              if (/pbs\.twimg\.com\/media\//i.test(parsed.href)) {
                parsed.searchParams.set('name', 'orig');
                return parsed.href;
              }
            } catch (e) {}
            return u;
          }
          async function resolveViewerInWebView(viewerUrl) {
            try {
              var ctrl = typeof AbortController === 'function' ? new AbortController() : null;
              var t = ctrl ? setTimeout(function() { ctrl.abort(); }, 6000) : null;
              var resp = await fetch(viewerUrl, { credentials: 'include', signal: ctrl ? ctrl.signal : undefined });
              if (t) clearTimeout(t);
              if (!resp.ok) return '';
              var ct = (resp.headers.get('content-type') || '').toLowerCase();
              if (ct.indexOf('image/') === 0) return resp.url || viewerUrl;
              var html = await resp.text();
              if (!html || html.length < 40) return '';
              var doc = new DOMParser().parseFromString(html, 'text/html');
              function abs(v) {
                if (!v) return '';
                try { return new URL(v, viewerUrl).href; } catch (e) { return v; }
              }
              var dlA = doc.querySelector('a[download], a[id*="download" i], a[id*="original" i], a[class*="download" i], a[class*="original" i]');
              if (dlA && dlA.getAttribute('href')) {
                var h1 = abs(dlA.getAttribute('href'));
                if (/\.(jpe?g|png|webp|avif|gif)/i.test(h1) || /\/(download|original|raw|full)\b/i.test(h1)) return unwrapJsUrl(h1);
              }
              var links = doc.querySelectorAll('a[href]');
              for (var li = 0; li < links.length; li++) {
                var lh = abs(links[li].getAttribute('href'));
                var ltxt = (links[li].textContent || '').toLowerCase();
                if (/\.(jpe?g|png|webp|avif)(\?|$)/i.test(lh) && !/(thumb|avatar|icon|small|mini|preview)/i.test(lh)) {
                  if (/original|full|download|raw|hd|descargar/.test(ltxt) || li < 12) return unwrapJsUrl(lh);
                }
              }
              var mainImg = doc.querySelector('img#image, img[id*="main-img" i], img[id*="full" i], img[data-full], img[data-original], img[data-orig-file], img[data-hires]');
              if (mainImg) {
                var mSrc = mainImg.getAttribute('data-full') || mainImg.getAttribute('data-orig-file') || mainImg.getAttribute('data-original') || mainImg.getAttribute('data-hires') || mainImg.getAttribute('data-src') || mainImg.getAttribute('src') || '';
                if (mSrc && mSrc.indexOf('data:image/svg') !== 0) return unwrapJsUrl(abs(mSrc));
              }
              var allImgs = doc.querySelectorAll('img');
              var bestViewerImg = '';
              var bestScore = -1;
              for (var ii = 0; ii < allImgs.length; ii++) {
                var im = allImgs[ii];
                var s = im.getAttribute('data-full') || im.getAttribute('data-original') || im.getAttribute('data-src') || im.getAttribute('src') || '';
                if (!s || s.indexOf('data:image/') === 0 || /(avatar|icon|logo|favicon|spinner|blank)/i.test(s)) continue;
                var iw = parseInt(im.getAttribute('width') || '0', 10) || 0;
                var ih = parseInt(im.getAttribute('height') || '0', 10) || 0;
                var sc = (iw * ih) + (/full|orig|high|large|raw/i.test(s) ? 500000 : 0);
                if (sc > bestScore) { bestScore = sc; bestViewerImg = abs(s); }
              }
              if (bestViewerImg) return unwrapJsUrl(bestViewerImg);
              var linkImg = doc.querySelector('link[rel="image_src"]');
              if (linkImg && linkImg.getAttribute('href')) return unwrapJsUrl(abs(linkImg.getAttribute('href')));
              var og = doc.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
              if (og && og.getAttribute('content')) return unwrapJsUrl(abs(og.getAttribute('content')));
            } catch (e) {}
            return '';
          }
          try {
            var imgs = payload.images || [];
            var workIndices = [];
            for (var i = 0; i < imgs.length; i++) {
              var item = imgs[i];
              var isTinyIcon = item.w > 0 && item.w <= 140 && item.h > 0 && item.h <= 140;
              if (!item.inNoise && (!isTinyIcon || item.highResUrl)) {
                workIndices.push(i);
              }
            }
            var totalWork = workIndices.length;
            var doneWork = 0;
            var cursor = 0;
            async function processItem(idx) {
              var item = imgs[idx];
              try {
                var cands = (item.candidates || []).slice();
                if (item.viewerPageUrl && !item.highResUrl) {
                  var resolvedViewer = await resolveViewerInWebView(item.viewerPageUrl);
                  if (resolvedViewer && cands.indexOf(resolvedViewer) === -1) {
                    cands.unshift(resolvedViewer);
                  }
                }
                if (cands.length === 0 && item.url) cands.push(item.url);

                var bestFileUri = '';
                var bestRemoteUrl = '';
                var bestW = item.w || 0;
                var bestH = item.h || 0;
                var bestArea = -1;

                for (var ci = 0; ci < cands.length; ci++) {
                  var candUrl = cands[ci];
                  if (!candUrl) continue;
                  if (candUrl.indexOf('data:image/') === 0) {
                    var dataProbe = await probeImageElement(candUrl, false);
                    if (dataProbe.ok && dataProbe.w > 16 && dataProbe.h > 16) {
                      var savedDataUri = await streamDataUriToDisk(candUrl);
                      var dArea = dataProbe.w * dataProbe.h;
                      if (dArea > bestArea) {
                        bestArea = dArea;
                        bestW = dataProbe.w;
                        bestH = dataProbe.h;
                        if (savedDataUri) bestFileUri = savedDataUri;
                      }
                      if (Math.max(dataProbe.w, dataProbe.h) >= 600) break;
                    }
                    continue;
                  }

                  var fetchedOk = false;
                  try {
                    var ctrl = typeof AbortController === 'function' ? new AbortController() : null;
                    var timer = ctrl ? setTimeout(function() { ctrl.abort(); }, 6500) : null;
                    var resp = await fetch(candUrl, {
                      credentials: 'include',
                      headers: { 'Accept': 'image/avif,image/webp,image/png,image/jpeg,image/*,*/*;q=0.5' },
                      signal: ctrl ? ctrl.signal : undefined
                    });
                    if (timer) clearTimeout(timer);
                    if (resp && resp.ok) {
                      var blob = await resp.blob();
                      var bType = (blob.type || '').toLowerCase();
                      if (blob.size >= 512 && bType.indexOf('text/') !== 0 && bType.indexOf('html') === -1 && bType.indexOf('json') === -1) {
                        var dims = await probeBlobDims(blob);
                        if (dims.w > 16 && dims.h > 16) {
                          fetchedOk = true;
                          var area = dims.w * dims.h;
                          if (area > bestArea) {
                            var diskUri = await streamBlobToDisk(blob, bType);
                            bestArea = area;
                            bestW = dims.w;
                            bestH = dims.h;
                            bestRemoteUrl = resp.url || candUrl;
                            if (diskUri) bestFileUri = diskUri;
                          }
                          if (Math.max(dims.w, dims.h) >= 1000 && Math.min(dims.w, dims.h) >= 450) break;
                          if (ci === cands.length - 1) break;
                        }
                      }
                    }
                  } catch (fetchErr) {}

                  if (!fetchedOk) {
                    var corsRes = await probeImageElement(candUrl, true);
                    if (corsRes.ok && corsRes.w > 16 && corsRes.h > 16) {
                      var cArea = corsRes.w * corsRes.h;
                      if (cArea > bestArea) {
                        var canvasBlob = await canvasToBlobAsync(corsRes.img);
                        var canvasDiskUri = canvasBlob ? await streamBlobToDisk(canvasBlob, canvasBlob.type || 'image/png') : '';
                        bestArea = cArea;
                        bestW = corsRes.w;
                        bestH = corsRes.h;
                        bestRemoteUrl = candUrl;
                        if (canvasDiskUri) bestFileUri = canvasDiskUri;
                      }
                      if (Math.max(corsRes.w, corsRes.h) >= 1000 && Math.min(corsRes.w, corsRes.h) >= 450) break;
                    } else {
                      var plainRes = await probeImageElement(candUrl, false);
                      if (plainRes.ok && plainRes.w > 16 && plainRes.h > 16) {
                        var pArea = plainRes.w * plainRes.h;
                        if (pArea > bestArea) {
                          bestArea = pArea;
                          bestW = plainRes.w;
                          bestH = plainRes.h;
                          bestRemoteUrl = candUrl;
                        }
                        if (Math.max(plainRes.w, plainRes.h) >= 1000 && Math.min(plainRes.w, plainRes.h) >= 450) break;
                      }
                    }
                  }
                }

                if (bestFileUri) {
                  item.url = bestFileUri;
                  item.highResUrl = bestFileUri;
                  item.canvas = false;
                  item.directExtracted = true;
                  if (bestW > 0) item.w = bestW;
                  if (bestH > 0) item.h = bestH;
                } else if (bestRemoteUrl) {
                  item.url = bestRemoteUrl;
                  item.highResUrl = bestRemoteUrl;
                  item.directExtracted = bestW >= 220;
                  if (bestW > 0) item.w = bestW;
                  if (bestH > 0) item.h = bestH;
                }
              } catch (itemErr) {}
              doneWork++;
              if (br && br.reportProgress) {
                try { br.reportProgress(doneWork, totalWork); } catch (eProg) {}
              }
            }
            async function worker() {
              while (true) {
                var pos = cursor++;
                if (pos >= workIndices.length) break;
                await processItem(workIndices[pos]);
              }
            }
            var workers = [];
            var poolSize = Math.min(16, Math.max(1, workIndices.length));
            for (var wi = 0; wi < poolSize; wi++) {
              workers.push(worker());
            }
            await Promise.all(workers);
            sendFinal(JSON.stringify(payload));
          } catch (err) {
            sendFinal(JSON.stringify(payload));
          }
        })($enrichedPayloadJson);
        """.trimIndent()
    }

    /**
     * Extractor JS ejecutado en una página individual de visor (ej. /g/<id>/1/, /d/<id>/1/)
     * para obtener la URL de la imagen original de mayor resolución y sus dimensiones reales.
     */
    val VIEWER_PAGE_ORIGINAL_IMAGE_JS: String = """
        (function() {
          try {
            var baseHref = window.location.href || '';
            function absUrl(v) {
              if (!v) return '';
              v = ('' + v).trim();
              if (!v || v.indexOf('javascript:') === 0 || v.indexOf('data:image/svg') === 0) return '';
              try { return new URL(v, baseHref).href; } catch (e) { return v; }
            }
            function isThumbOrCover(u) {
              if (!u) return true;
              var low = ('' + u).toLowerCase();
              if (low.indexOf('data:image/gif') === 0 && low.length < 320) return true;
              if (low.indexOf('data:image/svg') === 0) return true;
              if (/blank\.|placeholder|transparent\.|spinner|loading|loader/i.test(low)) return true;
              if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low|sample|avatar|icon|logo|favicon|badge)(\/|-|_|\.)/i.test(low)) return true;
              if (/\/\d+t\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(low)) return true;
              if (/\/cover\.(jpe?g|png|webp|avif)(?:[?#]|$)/i.test(low)) return true;
              if (/[\/_-](?:[1-4]\d\d|5[0-5]\d)x\d{2,4}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
              if (/[?&](w|width|h|height|size|resize|sz|maxw|maxwidth)=([1-5]\d\d)(?:&|%2c|x|,|$)/i.test(low)) return true;
              return false;
            }
            function pickBestSrcset(ss) {
              if (!ss) return '';
              var parts = ('' + ss).split(',');
              var best = '';
              var bestScore = -1;
              for (var i = 0; i < parts.length; i++) {
                var seg = parts[i].trim().split(/\s+/);
                var u = absUrl(seg[0]);
                if (!u || isThumbOrCover(u)) continue;
                var sc = 0;
                if (seg[1]) {
                  var d = seg[1].toLowerCase();
                  var num = parseFloat(d) || 0;
                  sc = d.indexOf('x') !== -1 ? num * 800 : num;
                }
                if (sc >= bestScore) { bestScore = sc; best = u; }
              }
              return best;
            }

            var candidates = [];
            var seenCand = {};
            function addCand(u) {
              var au = absUrl(u);
              if (au && !seenCand[au] && !/\/(favicon|logo|avatar|spinner|blank)\b/i.test(au)) {
                seenCand[au] = true;
                candidates.push(au);
              }
            }

            // 1. Explicit original / download link
            var dlAnchors = document.querySelectorAll('a[download], a[id*="download" i], a[id*="original" i], a[class*="download" i], a[class*="original" i], a[href]');
            for (var ai = 0; ai < dlAnchors.length; ai++) {
              var a = dlAnchors[ai];
              var href = absUrl(a.getAttribute('href'));
              if (!href || isThumbOrCover(href)) continue;
              var isExplicit = a.hasAttribute('download') || /download|original|full|raw|hd/i.test((a.id || '') + ' ' + (a.className || '') + ' ' + (a.textContent || ''));
              if (isExplicit && (/\.(jpe?g|png|webp|avif|bmp|gif)(\?|$)/i.test(href) || /\/(download|original|raw|full)\b/i.test(href))) {
                addCand(href);
              }
            }

            // 2. Score all images & <picture> sources, prioritizing #image-container / reader containers & real naturalWidth
            var scored = [];
            var imgs = document.querySelectorAll('img');
            for (var ii = 0; ii < imgs.length; ii++) {
              var im = imgs[ii];
              var nw = im.naturalWidth || 0;
              var nh = im.naturalHeight || 0;
              var rect = im.getBoundingClientRect ? im.getBoundingClientRect() : { width: 0, height: 0 };
              var attrW = parseInt(im.getAttribute('width') || '0', 10) || 0;
              var attrH = parseInt(im.getAttribute('height') || '0', 10) || 0;

              var picSrc = '';
              if (im.parentElement && im.parentElement.tagName === 'PICTURE') {
                var srcs = im.parentElement.querySelectorAll('source[data-srcset], source[srcset]');
                for (var si = 0; si < srcs.length; si++) {
                  var ps = pickBestSrcset(srcs[si].getAttribute('data-srcset') || srcs[si].getAttribute('srcset'));
                  if (ps) picSrc = ps;
                }
              }

              var imgSrc =
                absUrl(im.getAttribute('data-full-url')) ||
                absUrl(im.getAttribute('data-full')) ||
                absUrl(im.getAttribute('data-orig-file')) ||
                absUrl(im.getAttribute('data-original-src')) ||
                absUrl(im.getAttribute('data-original')) ||
                absUrl(im.getAttribute('data-hires')) ||
                absUrl(im.getAttribute('data-hi-res')) ||
                absUrl(im.getAttribute('data-raw-src')) ||
                picSrc ||
                pickBestSrcset(im.getAttribute('data-srcset') || im.getAttribute('srcset')) ||
                absUrl(im.getAttribute('data-src')) ||
                absUrl(im.currentSrc) ||
                absUrl(im.getAttribute('src'));

              if (!imgSrc) continue;
              if (nw > 0 && nw <= 64 && nh > 0 && nh <= 64) continue;
              if (/\/(favicon|apple-touch-icon|spinner|loading|loader|blank)\b/i.test(imgSrc)) continue;

              var inPrimaryContainer = !!(im.closest && im.closest('#image-container, .image-container, #viewer, .viewer, #reader, .reader-container, .reader-image, #main-image, .reading-content, #readerarea, .container-chapter-reader, #comic-img, .page-img, main'));
              var isPrimaryTag = /^(image|main-img|main-image|viewer-img)$/i.test(im.id || '') || /\b(main-image|reader-image|full-image|viewer-img|fit-horizontal|fit-vertical)\b/i.test(im.className || '');
              var inNoiseOrStrip = !inPrimaryContainer && !isPrimaryTag && !!(im.closest && im.closest('header, nav, footer, aside, #related-container, #related, .related, #thumbnail-container, .thumbnail-container, .thumbs, .gallerythumbs, [id*="related"], [class*="related"], [class*="sidebar"], [class*="recommend"]'));

              var effW = nw > 0 ? nw : (attrW > 0 ? attrW : Math.round(rect.width || 0));
              var effH = nh > 0 ? nh : (attrH > 0 ? attrH : Math.round(rect.height || 0));
              var area = effW * effH;
              var score = area;
              if (inPrimaryContainer) score += 4000000;
              if (isPrimaryTag) score += 2500000;
              if (inNoiseOrStrip) score -= 8000000;
              if (isThumbOrCover(imgSrc)) score -= 5000000;
              if (effW >= 500 || effH >= 500) score += 1000000;
              if (!im.complete && nw === 0 && !inNoiseOrStrip && !isThumbOrCover(imgSrc)) score += 10000;

              scored.push({
                url: imgSrc,
                w: nw > 0 ? nw : attrW,
                h: nh > 0 ? nh : attrH,
                rw: Math.round(rect.width || 0),
                rh: Math.round(rect.height || 0),
                complete: !!im.complete,
                inPrimary: inPrimaryContainer || isPrimaryTag,
                score: score
              });
            }

            scored.sort(function(a, b) { return b.score - a.score; });
            for (var k = 0; k < scored.length && k < 6; k++) addCand(scored[k].url);

            var top = scored.length > 0 ? scored[0] : null;
            var bodyTxt = document.body ? (document.body.innerText || '').toLowerCase() : '';
            var isChallenge = (
              bodyTxt.indexOf('just a moment') !== -1 ||
              bodyTxt.indexOf('checking your browser') !== -1 ||
              bodyTxt.indexOf('verify you are human') !== -1 ||
              !!document.querySelector('#challenge-running, #challenge-form, .cf-turnstile, iframe[src*="challenges.cloudflare.com"]')
            );
            var ready = document.readyState === 'complete';
            var mainPending = !!(top && top.inPrimary && !top.complete && top.w === 0);

            return JSON.stringify({
              imageUrl: top ? top.url : (candidates[0] || ''),
              w: top ? top.w : 0,
              h: top ? top.h : 0,
              rw: top ? top.rw : 0,
              rh: top ? top.rh : 0,
              inPrimary: top ? top.inPrimary : false,
              mainPending: mainPending,
              isChallenge: isChallenge,
              ready: ready,
              candidates: candidates.slice(0, 6)
            });
          } catch (e) {
            return JSON.stringify({ imageUrl: '', w: 0, h: 0, rw: 0, rh: 0, inPrimary: false, mainPending: false, isChallenge: false, ready: false, candidates: [] });
          }
        })();
    """.trimIndent()

    /**
     * Resuelve de forma invisible una lista de enlaces de visor (`viewerPageUrl`) desde dentro del WebView activo
     * usando `fetch(..., { credentials: 'include' })` + análisis DOM + verificación de dimensiones reales (`Image`),
     * marcando como `needsWebViewOpen: true` cualquier enlace protegido por Cloudflare, JS-SPA o que necesite abrirse en WebView oculto.
     */
    fun buildViewerLinksBatchResolverJs(
        viewerUrlsJson: String,
        bridgeName: String = "__kuroManualBlobBridge"
    ): String {
        val quotedBridge = Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(bridgeName))
        return """
        (async function(viewerUrls) {
          var br = window[$quotedBridge];
          function sendFinal(outStr) {
            try {
              if (!br) return;
              if (outStr.length > 180000 && br.resolveStart && br.resolveChunk && br.resolveEnd) {
                var tid = 'vr_' + Date.now() + '_' + Math.random().toString(36).slice(2, 7);
                br.resolveStart(tid);
                var chunkSize = 180000;
                for (var pos = 0; pos < outStr.length; pos += chunkSize) {
                  br.resolveChunk(tid, outStr.slice(pos, pos + chunkSize));
                }
                br.resolveEnd(tid);
              } else if (br.resolveDone) {
                br.resolveDone(outStr);
              }
            } catch (eSend) {
              if (br && br.resolveDone) {
                try { br.resolveDone('{"results":[]}'); } catch (e2) {}
              }
            }
          }
          function isThumbOrCover(u) {
            if (!u) return true;
            var low = ('' + u).toLowerCase();
            if (low.indexOf('data:image/svg') === 0 || (low.indexOf('data:image/gif') === 0 && low.length < 320)) return true;
            if (/blank\.|placeholder|transparent\.|spinner|loading|loader/i.test(low)) return true;
            if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low|sample|avatar|icon|logo|favicon|badge)(\/|-|_|\.)/i.test(low)) return true;
            if (/\/\d+t\.(jpe?g|png|webp|avif|gif)(?:[?#]|$)/i.test(low)) return true;
            if (/\/cover\.(jpe?g|png|webp|avif)(?:[?#]|$)/i.test(low)) return true;
            if (/[\/_-](?:[1-4]\d\d|5[0-5]\d)x\d{2,4}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
            if (/[?&](w|width|h|height|size|resize|sz|maxw|maxwidth)=([1-5]\d\d)(?:&|%2c|x|,|$)/i.test(low)) return true;
            return false;
          }
          function extractBestFromDoc(doc, baseHref) {
            function abs(v) {
              if (!v) return '';
              v = ('' + v).trim();
              if (!v || v.indexOf('javascript:') === 0 || v.indexOf('data:image/svg') === 0) return '';
              try { return new URL(v, baseHref).href; } catch (e) { return v; }
            }
            function pickBestSrcset(ss) {
              if (!ss) return '';
              var parts = ('' + ss).split(',');
              var best = '';
              var bestScore = -1;
              for (var i = 0; i < parts.length; i++) {
                var seg = parts[i].trim().split(/\s+/);
                var u = abs(seg[0]);
                if (!u || isThumbOrCover(u)) continue;
                var sc = 0;
                if (seg[1]) {
                  var d = seg[1].toLowerCase();
                  var num = parseFloat(d) || 0;
                  sc = d.indexOf('x') !== -1 ? num * 800 : num;
                }
                if (sc >= bestScore) { bestScore = sc; best = u; }
              }
              return best;
            }
            var cands = [];
            var seenC = {};
            function pushC(u) {
              var au = abs(u);
              if (au && !seenC[au] && !/\/(favicon|logo|avatar|spinner|blank)\b/i.test(au)) {
                seenC[au] = true;
                cands.push(au);
              }
            }
            var fromDownload = false;
            var dl = doc.querySelector('a[download], a[id*="download" i], a[id*="original" i], a[class*="download" i], a[class*="original" i]');
            if (dl && dl.getAttribute('href')) {
              var dh = abs(dl.getAttribute('href'));
              if (dh && !isThumbOrCover(dh) && (/\.(jpe?g|png|webp|avif|gif|bmp)/i.test(dh) || /\/(download|original|raw|full)\b/i.test(dh))) {
                pushC(dh);
                fromDownload = true;
              }
            }
            var scored = [];
            var imgs = doc.querySelectorAll('img');
            for (var i = 0; i < imgs.length; i++) {
              var im = imgs[i];
              var picSrc = '';
              if (im.parentElement && im.parentElement.tagName === 'PICTURE') {
                var srcs = im.parentElement.querySelectorAll('source[data-srcset], source[srcset]');
                for (var si = 0; si < srcs.length; si++) {
                  var ps = pickBestSrcset(srcs[si].getAttribute('data-srcset') || srcs[si].getAttribute('srcset'));
                  if (ps) picSrc = ps;
                }
              }
              var hiSrc =
                abs(im.getAttribute('data-full-url')) ||
                abs(im.getAttribute('data-full')) ||
                abs(im.getAttribute('data-orig-file')) ||
                abs(im.getAttribute('data-original-src')) ||
                abs(im.getAttribute('data-original')) ||
                abs(im.getAttribute('data-hires')) ||
                abs(im.getAttribute('data-hi-res')) ||
                abs(im.getAttribute('data-raw-src')) ||
                abs(im.getAttribute('data-zoom-image')) ||
                abs(im.getAttribute('data-large-file')) ||
                abs(im.getAttribute('data-large')) ||
                picSrc ||
                pickBestSrcset(im.getAttribute('data-srcset') || im.getAttribute('srcset'));
              var s = hiSrc || abs(im.getAttribute('data-src')) || abs(im.getAttribute('src'));
              if (!s || /\/(favicon|apple-touch-icon|spinner|loading|loader|blank)\b/i.test(s)) continue;
              var inPrimary = !!(im.closest && im.closest('#image-container, .image-container, #viewer, .viewer, #reader, .reader-container, .reader-image, #main-image, #main-content, #image-box, .image-box, #main-img, .main-img, .reader-area, #page-container, .page-container, #comic-page, .comic-page, .reading-content, #readerarea, .container-chapter-reader, #comic-img, .page-img, [id*="image-container"], main'));
              var isPrimaryTag = /^(image|main-img|main-image|viewer-img|full-img)$/i.test(im.id || '') || /\b(main-image|reader-image|full-image|viewer-img|current-img|fit-horizontal|fit-vertical)\b/i.test(im.className || '');
              var inNoise = !inPrimary && !isPrimaryTag && !!(im.closest && im.closest('header, nav, footer, aside, #related-container, #related, .related, #thumbnail-container, .thumbnail-container, .thumbs, .gallerythumbs, [id*="related"], [class*="related"], [class*="sidebar"], [class*="recommend"]'));
              var isGalleryPagePath = /\/(?:galleries|d|comic|manga|reader)\/[^?#]+\/(?:[1-9]\d{0,4}|p?\d{2,5})\.(?:jpe?g|png|webp|avif)(?:[?#]|$)/i.test(s) && !isThumbOrCover(s);
              var iw = parseInt(im.getAttribute('width') || '0', 10) || 0;
              var ih = parseInt(im.getAttribute('height') || '0', 10) || 0;
              if (iw > 0 && iw <= 64 && ih > 0 && ih <= 64 && !hiSrc) continue;
              var sc = (iw * ih) + (hiSrc ? 1500000 : 0) + (inPrimary ? 4000000 : 0) + (isPrimaryTag ? 2500000 : 0) + (isGalleryPagePath ? 2000000 : 0) - (inNoise ? 8000000 : 0) - (isThumbOrCover(s) ? 5000000 : 0);
              scored.push({ url: s, w: iw, h: ih, score: sc, inPrimary: inPrimary || isPrimaryTag || isGalleryPagePath, inNoise: inNoise, hasHi: !!hiSrc });
            }
            scored.sort(function(a, b) { return b.score - a.score; });
            for (var k = 0; k < scored.length && k < 6; k++) pushC(scored[k].url);
            if (cands.length === 0) {
              var linkImg = doc.querySelector('link[rel="image_src"]');
              if (linkImg && linkImg.getAttribute('href')) {
                var lh = abs(linkImg.getAttribute('href'));
                if (lh && !isThumbOrCover(lh)) pushC(lh);
              }
            }
            if (cands.length === 0) {
              var ogImg = doc.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
              if (ogImg && ogImg.getAttribute('content')) {
                var oh = abs(ogImg.getAttribute('content'));
                if (oh && !isThumbOrCover(oh)) pushC(oh);
              }
            }
            return {
              best: scored.length > 0 ? scored[0] : null,
              fromDownload: fromDownload,
              candidates: cands
            };
          }
          try {
            var list = viewerUrls || [];
            var total = list.length;
            var done = 0;
            var cursor = 0;
            var out = new Array(total);
            async function resolveOne(idx) {
              var vUrl = list[idx];
              var resObj = { viewerPageUrl: vUrl, imageUrl: '', w: 0, h: 0, candidates: [], needsWebViewOpen: true };
              try {
                for (var attempt = 0; attempt < 2; attempt++) {
                  var ctrl = typeof AbortController === 'function' ? new AbortController() : null;
                  var timer = ctrl ? setTimeout(function() { ctrl.abort(); }, 6000) : null;
                  var resp = await fetch(vUrl, { credentials: 'include', signal: ctrl ? ctrl.signal : undefined });
                  if (timer) clearTimeout(timer);
                  if (resp && (resp.status === 429 || resp.status === 503) && attempt === 0) {
                    await new Promise(function(r) { setTimeout(r, 750); });
                    continue;
                  }
                  if (resp && resp.ok) {
                    var ct = (resp.headers.get('content-type') || '').toLowerCase();
                    if (ct.indexOf('image/') === 0) {
                      var directUrl = resp.url || vUrl;
                      resObj = {
                        viewerPageUrl: vUrl,
                        imageUrl: directUrl,
                        w: 0,
                        h: 0,
                        candidates: [directUrl],
                        needsWebViewOpen: isThumbOrCover(directUrl)
                      };
                    } else {
                      var html = await resp.text();
                      var lowHtml = (html || '').slice(0, 4000).toLowerCase();
                      var isCf = lowHtml.indexOf('cf-browser-verification') !== -1 ||
                        lowHtml.indexOf('challenge-platform') !== -1 ||
                        lowHtml.indexOf('just a moment') !== -1 ||
                        lowHtml.indexOf('cf-turnstile') !== -1 ||
                        lowHtml.indexOf('checking your browser') !== -1;
                      if (!isCf && html && html.length > 80) {
                        var doc = new DOMParser().parseFromString(html, 'text/html');
                        var ext = extractBestFromDoc(doc, resp.url || vUrl);
                        var topCand = ext.fromDownload ? (ext.candidates[0] || '') : (ext.best ? ext.best.url : (ext.candidates[0] || ''));
                        if (topCand && !isThumbOrCover(topCand)) {
                          var finalW = ext.best ? ext.best.w : 0;
                          var finalH = ext.best ? ext.best.h : 0;
                          var confidentHtml = ext.fromDownload || (ext.best && !ext.best.inNoise && ext.best.score >= 0);
                          resObj = {
                            viewerPageUrl: vUrl,
                            imageUrl: topCand,
                            w: finalW,
                            h: finalH,
                            candidates: ext.candidates,
                            needsWebViewOpen: !confidentHtml
                          };
                        }
                      }
                    }
                  }
                  break;
                }
              } catch (eOne) {}
              out[idx] = resObj;
              done++;
              if (br && br.reportProgress) {
                try { br.reportProgress(done, total); } catch (ep) {}
              }
            }
            async function worker() {
              while (true) {
                var pos = cursor++;
                if (pos >= total) break;
                await resolveOne(pos);
              }
            }
            var workers = [];
            var poolSize = Math.min(10, Math.max(1, total));
            for (var wi = 0; wi < poolSize; wi++) workers.push(worker());
            await Promise.all(workers);
            sendFinal(JSON.stringify({ results: out }));
          } catch (err) {
            sendFinal(JSON.stringify({ results: [] }));
          }
        })($viewerUrlsJson);
        """.trimIndent()
    }

    internal data class ViewerLinkResolution(
        val viewerPageUrl: String,
        val imageUrl: String = "",
        val width: Int = 0,
        val height: Int = 0,
        val candidates: List<String> = emptyList(),
        val needsWebViewOpen: Boolean = true
    )

    internal fun parseViewerLinksResolutionJson(raw: String?, baseUrl: String): List<ViewerLinkResolution> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return runCatching {
            val topElement = scannerJson.parseToJsonElement(raw)
            val obj = when (topElement) {
                is JsonObject -> topElement
                is JsonPrimitive -> if (topElement.isString) {
                    scannerJson.parseToJsonElement(topElement.content) as? JsonObject
                } else null
                else -> null
            } ?: return emptyList()
            val arr = obj["results"] as? JsonArray ?: return emptyList()
            buildList {
                for (i in 0 until arr.size) {
                    val item = arr[i] as? JsonObject ?: continue
                    val vp = item.str("viewerPageUrl").trim()
                    if (vp.isBlank()) continue
                    val imgUrl = item.str("imageUrl").trim()
                        .takeIf { it.isNotBlank() }
                        ?.let { WebMangaCreator.normalizeFetchUrl(it, vp) }
                        .orEmpty()
                    val cands = buildList {
                        val cArr = item["candidates"] as? JsonArray
                        if (cArr != null) {
                            for (ci in 0 until cArr.size) {
                                val c = (cArr[ci] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                                if (c.isNotBlank()) add(WebMangaCreator.normalizeFetchUrl(c, vp))
                            }
                        }
                    }.distinct()
                    add(
                        ViewerLinkResolution(
                            viewerPageUrl = WebMangaCreator.normalizeFetchUrl(vp, baseUrl),
                            imageUrl = imgUrl,
                            width = item.intVal("w", 0),
                            height = item.intVal("h", 0),
                            candidates = cands,
                            needsWebViewOpen = item.boolVal("needsWebViewOpen", imgUrl.isBlank())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Merges resolved high-res viewer-link results back into [draft], upgrading thumbnail URLs/dimensions
     * and deduplicating gallery cover entries that point to the exact same viewer page or high-res image as page 1.
     */
    internal fun applyViewerLinkResolutionsToDraft(
        draft: WebCaptureDraft,
        resolvedByViewerUrl: Map<String, ViewerLinkResolution>
    ): WebCaptureDraft {
        if (resolvedByViewerUrl.isEmpty()) return draft
        val normalizedMap = resolvedByViewerUrl.entries.associate { (k, v) ->
            WebSeriesCrawler.normalizeChapterUrl(k).ifBlank { k } to v
        }
        val coverHintRe = Regex("""(?:^|\b|/)(?:cover|thumb)(?:\.(?:jpe?g|png|webp|avif)|\b)""", RegexOption.IGNORE_CASE)
        val isCoverByIndex = draft.images.map { orig ->
            coverHintRe.containsMatchIn("${orig.id} ${orig.url} ${orig.alt}")
        }
        val updated = draft.images.map { img ->
            val vp = img.viewerPageUrl?.trim().orEmpty()
            if (vp.isBlank()) return@map img
            val key = WebSeriesCrawler.normalizeChapterUrl(vp).ifBlank { vp }
            val res = normalizedMap[key] ?: resolvedByViewerUrl[vp] ?: return@map img
            val resolvedUrl = res.imageUrl.trim()
            if (resolvedUrl.isBlank()) return@map img
            val newW = if (res.width > 0) maxOf(img.width, res.width) else img.width
            val newH = if (res.height > 0) maxOf(img.height, res.height) else img.height
            val mergedCands = (listOf(resolvedUrl) + res.candidates + img.candidateUrls)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(10)
            val quality = assessImageQuality(
                url = resolvedUrl,
                width = newW,
                height = newH,
                isCanvas = img.isCanvasDataUri,
                highResUrl = resolvedUrl,
                viewerPageUrl = vp,
                inNoiseContainer = false,
                isDirectExtracted = newW >= 420 || newH >= 420
            )
            img.copy(
                url = if (isLikelyThumbnailUrl(img.url) || coverHintRe.containsMatchIn(img.url) || img.width in 1..420) resolvedUrl else img.url,
                width = newW,
                height = newH,
                highResUrl = resolvedUrl,
                candidateUrls = mergedCands,
                selected = !quality.isLowQuality,
                isLowQuality = quality.isLowQuality,
                qualityReason = quality.reason
            )
        }

        // Deduplicate gallery #cover item if a thumbnail item resolves to the exact same viewer page / highResUrl
        val resolvedHighUrls = updated.mapIndexedNotNull { idx, img ->
            if (!isCoverByIndex[idx] && !img.highResUrl.isNullOrBlank()) img.highResUrl else null
        }.toHashSet()
        val nonCoverViewerKeys = updated.mapIndexedNotNull { idx, img ->
            val vp = img.viewerPageUrl?.trim().orEmpty()
            if (!isCoverByIndex[idx] && vp.isNotBlank()) WebSeriesCrawler.normalizeChapterUrl(vp).ifBlank { vp } else null
        }.toHashSet()

        val deduped = updated.filterIndexed { idx, img ->
            if (!isCoverByIndex[idx]) return@filterIndexed true
            val vp = img.viewerPageUrl?.trim().orEmpty()
            val vpKey = if (vp.isNotBlank()) WebSeriesCrawler.normalizeChapterUrl(vp).ifBlank { vp } else ""
            val isDuplicateOfPage = (vpKey.isNotBlank() && vpKey in nonCoverViewerKeys) ||
                (!img.highResUrl.isNullOrBlank() && img.highResUrl in resolvedHighUrls)
            !isDuplicateOfPage
        }

        return deduplicateCapturedImages(draft.copy(images = deduped))
    }

    private val AD_OR_TRACKER_HOST_RE = Regex(
        """(^|\.)(doubleclick\.net|googlesyndication\.com|googleadservices\.com|exoclick\.com|juicyads\.com|trafficjunky\.net|popads\.net|adsterra\.com|monetag\.com|chaturbate\.com|stripchat\.com|bongacams\.com|livejasmin\.com|ero-advertising\.com|tsyndicate\.com|realsrv\.com|magsrv\.com|clickadu\.com|propellerads\.com|hilltopads\.net|a-ads\.com|highperformanceformat\.com|adserver\.|adservice\.)""",
        RegexOption.IGNORE_CASE
    )
    private val AD_OR_BANNER_PATH_RE = Regex(
        """(/(?:ads?|adx|adserver|adsystem|popunder|banners?|sponsor(?:ed)?|affiliate|tracking|beacon|analytics|promo-banner)(?:/|_|-|\.|$)|discord-?banner|patreon-?banner|kofi-?banner|728x90|300x250|160x600|970x250)""",
        RegexOption.IGNORE_CASE
    )
    private val AVATAR_OR_UI_PATH_RE = Regex(
        """(/(?:avatars?|userpics?|profile_images?|gravatar|badges?|emojis?|reactions?|stickers?|favicon|apple-touch-icon)(?:/|_|-|\.|$))""",
        RegexOption.IGNORE_CASE
    )
    private val AVATAR_OR_AD_ALT_RE = Regex(
        """\b(avatar|pfp|profile\s*pic|advertisement|sponsored|banner\s*ad|promo|favicon|emoji)\b""",
        RegexOption.IGNORE_CASE
    )
    private val COVER_STEM_RE = Regex(
        """(?:^|[/._-])(cover|poster|thumbnail|thumb)(?:\.(?:jpe?g|png|webp|avif|gif)|[/._-]|$)""",
        RegexOption.IGNORE_CASE
    )
    private val NUMBERED_PAGE_FILE_RE = Regex(
        """^(?:page|pag|p|img|ch)?[-_]?(\d{1,5})t?\.(?:jpe?g|png|webp|avif|gif)$""",
        RegexOption.IGNORE_CASE
    )
    private val GALLERY_ID_PATH_RE = Regex(
        """/(?:d|g|gallery|doujin|album|comic|title|work)/(\d{2,12})(?:/|$)""",
        RegexOption.IGNORE_CASE
    )
    private val MANGA_SLUG_PATH_RE = Regex(
        """/(?:manga|comic|webtoon|series|manhwa|obra)/([a-z0-9][a-z0-9._-]{2,})(?:/|$)""",
        RegexOption.IGNORE_CASE
    )
    private val DIRECT_IMAGE_URL_RE = Regex(
        """\.(?:jpe?g|png|webp|avif|gif|bmp)(?:[?#]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val RECOMMENDED_OR_RELATED_RE = Regex(
        """(/(?:related|recommend(?:ed|ations)?|similar|more-?like|you-?may-?like|popular-?now|trending|sidebar|promo|widget)(?:/|_|-|\.|$)|\b(?:related|recommended|similar\s+galleries|more\s+like\s+this|popular\s+manga)\b)""",
        RegexOption.IGNORE_CASE
    )
    private val COMPACT_GALLERY_MEDIA_ID_RE = Regex(
        """/(?:d|g|galleries)(\d{2,12})(?:/|$)""",
        RegexOption.IGNORE_CASE
    )
    private val CDN_MIRROR_PREFIX_RE = Regex(
        """^(?:t\d*|thumbs?|i\d*|img\d*|cdn\d*|media\d*|static\d*)\.""",
        RegexOption.IGNORE_CASE
    )

    private fun extractUrlHost(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return ""
        return runCatching { java.net.URI(rawUrl.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
    }

    private fun extractGalleryOrSeriesKey(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return runCatching {
            val path = java.net.URI(rawUrl.trim()).rawPath.orEmpty()
            GALLERY_ID_PATH_RE.find(path)?.groupValues?.getOrNull(1)?.let { return@runCatching "id:$it" }
            MANGA_SLUG_PATH_RE.find(path)?.groupValues?.getOrNull(1)?.lowercase()?.let { return@runCatching "slug:$it" }
            null
        }.getOrNull()
    }

    private fun extractMediaGalleryToken(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return runCatching {
            val path = java.net.URI(rawUrl.trim()).rawPath.orEmpty()
            GALLERY_ID_PATH_RE.find(path)?.groupValues?.getOrNull(1)?.let { return@runCatching "id:$it" }
            COMPACT_GALLERY_MEDIA_ID_RE.find(path)?.groupValues?.getOrNull(1)?.let { return@runCatching "id:$it" }
            null
        }.getOrNull()
    }

    private fun extractImageDirClusterKey(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank() || rawUrl.startsWith("data:", true) || rawUrl.startsWith("file:", true)) return null
        return runCatching {
            val u = java.net.URI(rawUrl.trim())
            val host = u.host?.lowercase()?.removePrefix("www.") ?: return@runCatching null
            val canonicalHost = host.replaceFirst(CDN_MIRROR_PREFIX_RE, "cdn.")
            val path = u.rawPath.orEmpty()
            val dir = path.substringBeforeLast('/', "")
            if (dir.isBlank() || dir == "/") canonicalHost else "$canonicalHost$dir"
        }.getOrNull()
    }

    private fun isNumberedChapterPageUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val file = runCatching { java.net.URI(rawUrl.trim()).rawPath.orEmpty().substringAfterLast('/') }
            .getOrDefault(rawUrl.substringBefore('?').substringAfterLast('/'))
        return NUMBERED_PAGE_FILE_RE.matches(file)
    }

    private fun canonicalImageStemKey(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.startsWith("data:", true) || trimmed.startsWith("file:", true)) {
            return trimmed
        }
        return runCatching {
            val u = java.net.URI(trimmed)
            val host = u.host?.lowercase()?.removePrefix("www.").orEmpty()
            val path = u.rawPath.orEmpty()
            val dir = path.substringBeforeLast('/', "")
            val file = path.substringAfterLast('/')
            val m = NUMBERED_PAGE_FILE_RE.find(file)
            if (m != null) {
                val pageDigits = m.groupValues[1].trimStart('0').ifEmpty { "0" }
                val mirrorHost = host.replaceFirst(CDN_MIRROR_PREFIX_RE, "cdn.")
                "$mirrorHost$dir/#page_$pageDigits"
            } else {
                val query = u.rawQuery.orEmpty().split('&')
                    .filter { p ->
                        val k = p.substringBefore('=').lowercase()
                        k.isNotBlank() && k !in setOf("_", "t", "ts", "v", "ver", "cache", "cb") &&
                            !k.startsWith("utm_")
                    }
                    .joinToString("&")
                if (query.isBlank()) "$host$path" else "$host$path?$query"
            }
        }.getOrDefault(trimmed.lowercase())
    }

    private fun classifyExplicitJunkReason(
        img: ExtractedWebImage,
        pageUrl: String,
        pageHost: String,
        pageGalleryKey: String?
    ): String? {
        if (img.isCanvasDataUri || img.url.startsWith("file:", true)) return null
        val effectiveUrl = (img.highResUrl ?: img.url).trim()
        val imgHost = extractUrlHost(effectiveUrl).ifBlank { extractUrlHost(img.url) }
        val viewerUrl = img.viewerPageUrl?.trim().orEmpty()
        val viewerHost = extractUrlHost(viewerUrl)

        if (imgHost.isNotBlank() && (AD_OR_TRACKER_HOST_RE.containsMatchIn(imgHost) || AdGuardDnsBlocker.matchesLocalAdBlocklist(imgHost))) {
            return "Publicidad o rastreador ($imgHost)"
        }
        if (AD_OR_BANNER_PATH_RE.containsMatchIn(effectiveUrl) || AD_OR_BANNER_PATH_RE.containsMatchIn(img.url)) {
            return "Publicidad o banner"
        }
        if (AVATAR_OR_UI_PATH_RE.containsMatchIn(effectiveUrl) || AVATAR_OR_UI_PATH_RE.containsMatchIn(img.url)) {
            return "Avatar o icono"
        }
        if (RECOMMENDED_OR_RELATED_RE.containsMatchIn(effectiveUrl) ||
            RECOMMENDED_OR_RELATED_RE.containsMatchIn(img.url) ||
            RECOMMENDED_OR_RELATED_RE.containsMatchIn(viewerUrl) ||
            (img.alt.isNotBlank() && RECOMMENDED_OR_RELATED_RE.containsMatchIn(img.alt))
        ) {
            return "Recomendación o enlace relacionado"
        }
        if (img.alt.isNotBlank() && AVATAR_OR_AD_ALT_RE.containsMatchIn(img.alt) && maxOf(img.width, img.height) in 0..500) {
            return "Elemento ajeno (${img.alt.take(24)})"
        }
        if (img.width in 1..64 && img.height in 1..64) {
            return "Icono o pixel (${img.width}×${img.height})"
        }
        if (img.width > 0 && img.height > 0) {
            val ratio = img.width.toFloat() / img.height.toFloat()
            // Proteger tiras horizontales legítimas de Webtoon/cómics (ej. 800×180, 720×220),
            // descartando solo banners angostos o barras decorativas finas.
            val looksLikeWebtoonPanelStrip = img.width >= 440 && img.height >= 72
            if (ratio >= 2.65f && img.height <= 280 && (!looksLikeWebtoonPanelStrip || img.height < 72)) {
                return "Banner horizontal (${img.width}×${img.height})"
            }
            if (img.width <= 180 && img.height >= 400 && (img.height.toFloat() / img.width.toFloat()) >= 2.8f) {
                return "Banner vertical (${img.width}×${img.height})"
            }
            if (img.width <= 200 && img.height <= 200 && kotlin.math.abs(img.width - img.height) <= 20 &&
                !isNumberedChapterPageUrl(effectiveUrl) &&
                img.viewerPageUrl.isNullOrBlank()
            ) {
                return "Avatar o miniatura cuadrada (${img.width}×${img.height})"
            }
        }
        if (viewerUrl.isNotBlank() && pageGalleryKey != null && viewerHost.isNotBlank()) {
            val sameSite = pageHost.isBlank() ||
                AdGuardDnsBlocker.registrableBaseDomain(pageHost) == AdGuardDnsBlocker.registrableBaseDomain(viewerHost)
            if (sameSite) {
                val itemGalleryKey = extractGalleryOrSeriesKey(viewerUrl)
                if (itemGalleryKey != null && itemGalleryKey != pageGalleryKey) {
                    return "Otro manga o recomendación"
                }
            } else if (!DIRECT_IMAGE_URL_RE.containsMatchIn(viewerUrl) &&
                !viewerHost.contains("imgur") &&
                !viewerHost.contains("imgchest")
            ) {
                return "Enlace promocional externo ($viewerHost)"
            }
        }
        return null
    }

    private fun deduplicateCapturedImages(draft: WebCaptureDraft): WebCaptureDraft {
        if (draft.images.size <= 1) return draft
        val coverHintRe = Regex("""(?:^|\b|/)(?:cover|thumb)(?:\.(?:jpe?g|png|webp|avif)|\b)""", RegexOption.IGNORE_CASE)
        val dedupedList = mutableListOf<String>()
        val bestByViewer = linkedMapOf<String, Int>()
        val bestByStem = linkedMapOf<String, Int>()
        val kept = mutableListOf<ExtractedWebImage>()

        fun scoreImage(img: ExtractedWebImage): Int {
            var sc = 0
            if (img.selected) sc += 500
            if (!img.isLowQuality) sc += 300
            if (!img.highResUrl.isNullOrBlank()) sc += 200
            if (!isLikelyThumbnailUrl(img.highResUrl ?: img.url)) sc += 150
            if (!coverHintRe.containsMatchIn("${img.id} ${img.url} ${img.alt}")) sc += 100
            if (img.width > 0 && img.height > 0) sc += minOf(img.width * img.height / 1000, 400)
            return sc
        }

        fun mergePair(winner: ExtractedWebImage, other: ExtractedWebImage): ExtractedWebImage {
            val mergedCands = (listOfNotNull(winner.highResUrl) + winner.candidateUrls +
                listOfNotNull(other.highResUrl, other.url) + other.candidateUrls)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(10)
            return winner.copy(
                width = maxOf(winner.width, other.width),
                height = maxOf(winner.height, other.height),
                candidateUrls = mergedCands,
                selected = winner.selected || other.selected
            )
        }

        for (img in draft.images) {
            val viewerKey = img.viewerPageUrl?.trim()?.takeIf { it.isNotBlank() }?.let {
                WebSeriesCrawler.normalizeChapterUrl(it).ifBlank { it }
            }
            val effectiveUrl = (img.highResUrl ?: img.url).trim()
            val stemKey = canonicalImageStemKey(effectiveUrl)
            val rawStemKey = canonicalImageStemKey(img.url.trim())

            val existingIdx = viewerKey?.let { bestByViewer[it] }
                ?: bestByStem[stemKey]
                ?: bestByStem[rawStemKey]

            if (existingIdx != null) {
                val cur = kept[existingIdx]
                val incomingWins = scoreImage(img) > scoreImage(cur)
                val loser = if (incomingWins) cur else img
                val winner = if (incomingWins) mergePair(img, cur) else mergePair(cur, img)
                kept[existingIdx] = winner
                val reason = if (viewerKey != null && bestByViewer[viewerKey] == existingIdx) {
                    "Duplicado de enlace visor"
                } else {
                    "Duplicado de URL/ruta canónica"
                }
                if (dedupedList.size < 12) {
                    dedupedList.add("$reason -> ${KuroDiagnostics.sanitizeUrl((loser.highResUrl ?: loser.url).take(90))}")
                }
            } else {
                val newIdx = kept.size
                kept.add(img)
                if (viewerKey != null) bestByViewer[viewerKey] = newIdx
                if (stemKey.isNotBlank()) bestByStem[stemKey] = newIdx
                if (rawStemKey.isNotBlank()) bestByStem[rawStemKey] = newIdx
            }
        }
        if (dedupedList.isNotEmpty()) {
            KuroDiagnostics.record(
                operation = "image_filter",
                stage = "URL_DEDUP",
                message = "Deduplicadas ${draft.images.size - kept.size} imágenes en ${KuroDiagnostics.sanitizeUrl(draft.pageUrl)}: ${dedupedList.joinToString(" | ")}"
            )
        }
        return if (kept.size == draft.images.size) draft else draft.copy(images = kept)
    }

    /**
     * Post-capture filter applied to parsed manga image drafts to exclude unrelated mangas,
     * recommendations, ads, external covers, avatars, banners, and duplicates,
     * while protecting legitimate smaller chapter pages and Webtoon strips inside the main chapter/gallery cluster.
     */
    fun filterRelevantMangaDraft(draft: WebCaptureDraft): WebCaptureDraft {
        if (draft.images.isEmpty()) return draft
        val pageHost = extractUrlHost(draft.pageUrl)
        val pageGalleryKey = extractGalleryOrSeriesKey(draft.pageUrl)

        val preliminaryKept = mutableListOf<ExtractedWebImage>()
        val nonJunkBackup = mutableListOf<ExtractedWebImage>()
        val discardLog = mutableListOf<String>()

        for (img in draft.images) {
            val reason = img.qualityReason
            val isNoiseContainer = reason.contains("fuera del visor", ignoreCase = true)
            val explicitJunk = classifyExplicitJunkReason(img, draft.pageUrl, pageHost, pageGalleryKey)
            if (explicitJunk != null || isNoiseContainer) {
                val why = explicitJunk ?: reason.ifBlank { "Fuera del visor principal" }
                if (discardLog.size < 15) {
                    discardLog.add("[$why] ${KuroDiagnostics.sanitizeUrl((img.highResUrl ?: img.url).take(90))}")
                }
                continue
            }
            nonJunkBackup.add(img)
            preliminaryKept.add(img)
        }

        if (preliminaryKept.isEmpty()) {
            if (discardLog.isNotEmpty()) {
                KuroDiagnostics.record(
                    operation = "image_filter",
                    stage = "RECOVERED_BACKUP",
                    message = "Todas descartadas preliminarmente en ${KuroDiagnostics.sanitizeUrl(draft.pageUrl)}, conservando respaldo (${draft.images.size}): ${discardLog.take(6).joinToString(" | ")}"
                )
            }
            return deduplicateCapturedImages(draft)
        }

        // Cluster non-junk images by normalized CDN directory path to identify the true chapter/gallery cluster
        val clusterCounts = LinkedHashMap<String, Int>()
        val clusterNumberedCounts = LinkedHashMap<String, Int>()
        val clusterGalleryMatches = LinkedHashMap<String, Int>()
        val clusterNonCoverCounts = LinkedHashMap<String, Int>()
        for (img in preliminaryKept) {
            val eff = (img.highResUrl ?: img.url).trim()
            val ck = extractImageDirClusterKey(eff) ?: extractImageDirClusterKey(img.url) ?: continue
            clusterCounts[ck] = (clusterCounts[ck] ?: 0) + 1
            if (isNumberedChapterPageUrl(eff) || isNumberedChapterPageUrl(img.url)) {
                clusterNumberedCounts[ck] = (clusterNumberedCounts[ck] ?: 0) + 1
            }
            val viewerGallery = extractGalleryOrSeriesKey(img.viewerPageUrl)
            val mediaGallery = extractMediaGalleryToken(eff)
            if (pageGalleryKey != null && (viewerGallery == pageGalleryKey || mediaGallery == pageGalleryKey)) {
                clusterGalleryMatches[ck] = (clusterGalleryMatches[ck] ?: 0) + 1
            }
            val isCoverStem = COVER_STEM_RE.containsMatchIn(eff) || COVER_STEM_RE.containsMatchIn(img.url)
            if (!isCoverStem) {
                clusterNonCoverCounts[ck] = (clusterNonCoverCounts[ck] ?: 0) + 1
            }
        }
        val totalForeignSingletonDirs = clusterCounts.values.count { it == 1 }
        val dominantCluster = clusterCounts.entries
            .filter { (k, count) ->
                count >= 3 ||
                    (clusterNumberedCounts[k] ?: 0) >= 2 ||
                    (clusterGalleryMatches[k] ?: 0) >= 1 && (clusterNonCoverCounts[k] ?: 0) >= 1 ||
                    (count >= 2 && totalForeignSingletonDirs >= 2 && (clusterNonCoverCounts[k] ?: 0) >= 2)
            }
            .maxByOrNull { (k, count) ->
                (clusterGalleryMatches[k] ?: 0) * 100 +
                    (clusterNumberedCounts[k] ?: 0) * 15 +
                    (clusterNonCoverCounts[k] ?: 0) * 4 +
                    count
            }
            ?.key

        val matchingGalleryCount = if (pageGalleryKey != null) {
            preliminaryKept.count {
                extractGalleryOrSeriesKey(it.viewerPageUrl) == pageGalleryKey ||
                    extractMediaGalleryToken(it.highResUrl ?: it.url) == pageGalleryKey
            }
        } else 0

        val filtered = preliminaryKept.mapNotNull { img ->
            val eff = (img.highResUrl ?: img.url).trim()
            val ck = extractImageDirClusterKey(eff) ?: extractImageDirClusterKey(img.url)
            val viewerGalleryKey = extractGalleryOrSeriesKey(img.viewerPageUrl)
            val mediaGalleryToken = extractMediaGalleryToken(eff)
            val inDominantCluster = dominantCluster != null && ck == dominantCluster
            val matchesPageGallery = pageGalleryKey != null &&
                (viewerGalleryKey == pageGalleryKey || (viewerGalleryKey == null && mediaGalleryToken == pageGalleryKey))
            val isCoverOrThumbStem = COVER_STEM_RE.containsMatchIn(eff) || COVER_STEM_RE.containsMatchIn(img.url)
            val isWideWebtoonPanel = img.width >= 440 && img.height >= 72

            if (dominantCluster != null && !inDominantCluster && !matchesPageGallery && !img.isCanvasDataUri && !img.url.startsWith("file:", true)) {
                val itemDirCount = ck?.let { clusterCounts[it] } ?: 0
                val maxDim = maxOf(img.width, img.height)
                val isLargeNumberedPage = isNumberedChapterPageUrl(eff) && !isLikelyThumbnailUrl(eff) && (maxDim == 0 || maxDim >= 550)
                val hasForeignViewer = pageGalleryKey != null && viewerGalleryKey != null && viewerGalleryKey != pageGalleryKey
                val looksLikeForeignCard = hasForeignViewer ||
                    isCoverOrThumbStem ||
                    isLikelyThumbnailUrl(eff) ||
                    (!isLargeNumberedPage && !isWideWebtoonPanel && itemDirCount <= 2) ||
                    (maxDim in 1..520 && !isNumberedChapterPageUrl(eff) && !isWideWebtoonPanel) ||
                    (matchingGalleryCount >= 2 && pageGalleryKey != null && viewerGalleryKey != pageGalleryKey)
                if (looksLikeForeignCard) {
                    if (discardLog.size < 15) {
                        discardLog.add("[Fuera de clúster principal (${img.width}×${img.height})] ${KuroDiagnostics.sanitizeUrl(eff.take(90))}")
                    }
                    return@mapNotNull null
                }
            }

            // Protect legitimate smaller chapter pages that belong to the verified chapter/gallery cluster
            if ((inDominantCluster || matchesPageGallery || isWideWebtoonPanel) && !isCoverOrThumbStem) {
                val minDim = minOf(img.width, img.height)
                val maxDim = maxOf(img.width, img.height)
                val hasKnownTiny = img.width > 0 && img.height > 0 && maxDim < 64 && minDim < 64
                if (!hasKnownTiny && (img.isLowQuality || !img.selected)) {
                    return@mapNotNull img.copy(
                        selected = true,
                        isLowQuality = false,
                        qualityReason = ""
                    )
                }
            }
            img
        }

        if (discardLog.isNotEmpty()) {
            KuroDiagnostics.record(
                operation = "image_filter",
                stage = "DRAFT_FILTER",
                message = "Filtrado en ${KuroDiagnostics.sanitizeUrl(draft.pageUrl)}: conservadas ${filtered.size}/${draft.images.size}. Descartes: ${discardLog.joinToString(" | ")}"
            )
        }

        val finalImages = if (filtered.isNotEmpty()) filtered else nonJunkBackup
        return deduplicateCapturedImages(draft.copy(images = finalImages))
    }

    fun parseScannedImagesJson(
        raw: String?,
        fallbackUrl: String,
        fallbackTitle: String,
        cookies: String
    ): WebCaptureDraft? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val topElement = scannerJson.parseToJsonElement(raw)
            val obj = when (topElement) {
                is JsonObject -> topElement
                is JsonPrimitive -> if (topElement.isString) {
                    scannerJson.parseToJsonElement(topElement.content) as? JsonObject
                } else null
                else -> null
            } ?: return null
            val title = obj.str("title", fallbackTitle).ifBlank { fallbackTitle }
            val url = obj.str("url", fallbackUrl).ifBlank { fallbackUrl }
            val ua = obj.str("ua", "").replace("; wv)", ")").replace("; wv", "").trim()
            val arr = obj["images"] as? JsonArray ?: return null
            val list = buildList {
                for (i in 0 until arr.size) {
                    val item = arr[i] as? JsonObject ?: continue
                    val imgUrl = item.str("url").trim()
                    if (imgUrl.isEmpty()) continue
                    val w = item.intVal("w", 0)
                    val h = item.intVal("h", 0)
                    val isCanvas = item.boolVal("canvas", false)
                    val inNoise = item.boolVal("inNoise", false)
                    val isDirectExtracted = item.boolVal("directExtracted", false) ||
                        imgUrl.startsWith("file:", ignoreCase = true)
                    val rawHighResUrl = item.str("highResUrl", "").takeIf { it.isNotBlank() }
                    val viewerPageUrl = item.str("viewerPageUrl", "").takeIf { it.isNotBlank() }
                    val parsedCandidates = buildList {
                        val cArr = item["candidates"] as? JsonArray
                        if (cArr != null) {
                            for (ci in 0 until cArr.size) {
                                val c = (cArr[ci] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                                if (c.isNotBlank()) add(WebMangaCreator.normalizeFetchUrl(c, url))
                            }
                        }
                    }.distinct()
                    val isTinyIcon = w in 1..140 && h in 1..140
                    val explicitNonThumbHighRes = rawHighResUrl?.takeIf { !isLikelyThumbnailUrl(it) }
                        ?: parsedCandidates.firstOrNull { !it.equals(imgUrl, ignoreCase = true) && !isLikelyThumbnailUrl(it) }
                    val derivedCandidates = if (explicitNonThumbHighRes == null && !isCanvas && !inNoise && !isTinyIcon && !imgUrl.startsWith("file:", ignoreCase = true)) {
                        val normalizedImg = WebMangaCreator.normalizeFetchUrl(imgUrl, url)
                        WebMangaCreator.deriveFullResolutionCandidates(normalizedImg, includeSpeculative = false)
                    } else emptyList()
                    val derivedHighRes = derivedCandidates.firstOrNull { !isLikelyThumbnailUrl(it) }
                    val highResUrl = explicitNonThumbHighRes ?: derivedHighRes
                    val quality = assessImageQuality(
                        url = imgUrl,
                        width = w,
                        height = h,
                        isCanvas = isCanvas,
                        highResUrl = highResUrl,
                        viewerPageUrl = viewerPageUrl,
                        inNoiseContainer = inNoise,
                        isDirectExtracted = isDirectExtracted
                    )
                    val baseImg = ExtractedWebImage(
                        id = "webimg_${i}_${imgUrl.hashCode()}",
                        url = imgUrl,
                        width = w,
                        height = h,
                        alt = item.str("alt", ""),
                        isCanvasDataUri = isCanvas,
                        selected = !quality.isLowQuality,
                        highResUrl = highResUrl,
                        viewerPageUrl = viewerPageUrl,
                        isLowQuality = quality.isLowQuality,
                        qualityReason = quality.reason,
                        candidateUrls = (listOfNotNull(highResUrl) + parsedCandidates + derivedCandidates).distinct()
                    )
                    val junkReason = if (!quality.isLowQuality) {
                        classifyExplicitJunkReason(
                            img = baseImg,
                            pageUrl = url,
                            pageHost = extractUrlHost(url),
                            pageGalleryKey = extractGalleryOrSeriesKey(url)
                        )
                    } else null
                    add(
                        if (junkReason != null) {
                            baseImg.copy(
                                selected = false,
                                isLowQuality = true,
                                qualityReason = junkReason
                            )
                        } else {
                            baseImg
                        }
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
