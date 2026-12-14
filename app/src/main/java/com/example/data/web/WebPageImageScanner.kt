package com.example.data.web

import com.example.data.model.ExtractedWebImage
import com.example.data.model.WebCaptureDraft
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
            var imgs = document.querySelectorAll('img');
            var pendingLazy = 0;
            for (var i = 0; i < imgs.length; i++) {
              var im = imgs[i];
              try {
                if (im.loading === 'lazy') im.loading = 'eager';
                im.decoding = 'sync';
              } catch (e1) {}
              var cur = im.currentSrc || im.getAttribute('src') || '';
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
                im.getAttribute('data-lazy') ||
                im.getAttribute('data-actualsrc') ||
                im.getAttribute('data-image-src') ||
                im.getAttribute('data-img-src') ||
                im.getAttribute('data-src-webp') ||
                im.getAttribute('data-wpfc-original-src') ||
                im.getAttribute('data-url') ||
                '';
              if (lazyCand && (!cur || cur.indexOf('data:image/gif') === 0 || /blank\.|placeholder|spinner|loading|loader/i.test(cur))) {
                try { im.setAttribute('src', lazyCand); } catch (e2) {}
              }
              var lazySrcset = im.getAttribute('data-srcset');
              if (lazySrcset && !im.getAttribute('srcset')) {
                try { im.setAttribute('srcset', lazySrcset); } catch (e3) {}
              }
              var picParent = im.parentElement && im.parentElement.tagName === 'PICTURE' ? im.parentElement : null;
              if (picParent) {
                var picSources = picParent.querySelectorAll('source[data-srcset]');
                for (var psi = 0; psi < picSources.length; psi++) {
                  var ds = picSources[psi].getAttribute('data-srcset');
                  if (ds && !picSources[psi].getAttribute('srcset')) {
                    try { picSources[psi].setAttribute('srcset', ds); } catch (e3b) {}
                  }
                }
              }
              if (!im.complete || (im.naturalWidth || 0) === 0) {
                pendingLazy++;
              }
            }
            try { window.dispatchEvent(new Event('scroll')); } catch (e4) {}
            try { document.dispatchEvent(new Event('scroll')); } catch (e5) {}
            try { window.dispatchEvent(new Event('resize')); } catch (e6) {}
            var docEl = document.documentElement;
            var body = document.body;
            var maxH = Math.max(body ? body.scrollHeight : 0, docEl ? docEl.scrollHeight : 0, 0);
            return JSON.stringify({
              origX: Math.round(window.scrollX || window.pageXOffset || 0),
              origY: Math.round(window.scrollY || window.pageYOffset || 0),
              maxH: Math.round(maxH),
              vh: Math.round(window.innerHeight || 800),
              pending: pendingLazy
            });
          } catch (e) {
            return JSON.stringify({ origX: 0, origY: 0, maxH: 0, vh: 800, pending: 0 });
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
            for (var j = 0; j < imgs.length; j++) {
              var item = imgs[j];
              if (item.url && item.url.indexOf('blob:') === 0) {
                item.url = await toDataUri(item.url);
              }
              if (item.highResUrl && item.highResUrl.indexOf('blob:') === 0) {
                item.highResUrl = await toDataUri(item.highResUrl);
              }
            }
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

            function isLikelyThumbToken(u) {
              if (!u) return false;
              var low = ('' + u).toLowerCase();
              if (/(\/|-|_)(thumb|thumbnails?|small|mini|preview|tiny|low|sample)(\/|-|_|\.)/i.test(low)) return true;
              if (/-\d{2,3}x\d{2,3}\.(jpe?g|png|webp|avif|gif)/i.test(low)) return true;
              if (/[?&](w|width|h|height|size|resize)=([1-5]\d\d)(?:&|%2c|,|$)/i.test(low)) return true;
              if (/\/[sw](?:1\d\d|2\d\d|3\d\d|4\d\d|5\d\d)(?:-[^\/]+)?\//i.test(low)) return true;
              if (/=(?:s|w|h)(?:1\d\d|2\d\d|3\d\d|4\d\d|5\d\d)(?:-[^?&#]+)?(?:$|[?&#])/i.test(low)) return true;
              if (low.indexOf('/_next/image') !== -1 || low.indexOf('/cdn-cgi/image/') !== -1) return true;
              if (/([?&]name=(?:small|medium|240x240|360x360|thumb)|:(?:small|medium|thumb)$)/i.test(low)) return true;
              if (/\/images\/thumb\/|\/scale-to-width-down\/|preview\.redd\.it\/|encrypted-tbn\d*\.gstatic\.com/i.test(low)) return true;
              return false;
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
                  var nextIsUrl = /^(https?:\/\/|\/\/|data:image\/)/i.test(trimmedPart);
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
                if (!seg[0]) continue;
                var score = 0;
                if (seg[1]) {
                  var desc = seg[1].toLowerCase();
                  var num = parseFloat(desc) || 0;
                  if (desc.indexOf('x') !== -1) {
                    score = num * baseDensityWidth;
                  } else {
                    score = num;
                  }
                }
                if (score >= bestScore) {
                  bestScore = score;
                  bestUrl = seg[0];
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
                    '';

                  var domDirectCandidates = [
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
                    el.getAttribute('data-fallback-src'),
                    el.currentSrc,
                    el.getAttribute('src')
                  ];
                  var domDirectSrc = '';
                  for (var dc = 0; dc < domDirectCandidates.length; dc++) {
                    var cleanedDom = cleanCandidate(domDirectCandidates[dc]);
                    if (cleanedDom) {
                      domDirectSrc = cleanedDom;
                      break;
                    }
                  }

                  var useSrcsetOverDirect = false;
                  if (bestSrcsetObj.url) {
                    if (!domDirectSrc) {
                      useSrcsetOverDirect = true;
                    } else if (isLikelyThumbToken(domDirectSrc) && !isLikelyThumbToken(bestSrcsetObj.url)) {
                      useSrcsetOverDirect = true;
                    } else if (bestSrcsetObj.score > 0 && bestSrcsetObj.score >= Math.max(nw, rw, 1000) && !isLikelyThumbToken(bestSrcsetObj.url)) {
                      useSrcsetOverDirect = true;
                    }
                  }

                  var hiResCand = explicitAttrHiRes || (useSrcsetOverDirect ? bestSrcsetObj.url : '');
                  var chosen = explicitAttrHiRes || (useSrcsetOverDirect ? bestSrcsetObj.url : domDirectSrc) || bestSrcsetObj.url;
                  var fallbackDomSrc = cleanCandidate(el.getAttribute('data-src') || el.currentSrc || el.getAttribute('src'));
                  var cleanHiRes = cleanCandidate(hiResCand);
                  if (cleanHiRes && chosen && isLikelyThumbToken(chosen) && !isLikelyThumbToken(cleanHiRes)) {
                    chosen = cleanHiRes;
                  }
                  var anchor = el.closest ? el.closest('a[href]') : null;
                  var aHref = anchor ? absUrl(anchor.getAttribute('href'), baseHref) : '';
                  var viewerUrl = '';
                  var highUrl = absUrl(cleanHiRes, baseHref);
                  if (aHref) {
                    var wrappedDirect = extractWrappedDirectImg(aHref);
                    if (wrappedDirect) {
                      highUrl = wrappedDirect;
                      if (!chosen || isLikelyThumbToken(chosen)) chosen = wrappedDirect;
                    } else if (isDirectImageHref(aHref)) {
                      highUrl = aHref;
                      if (chosen && isLikelyThumbToken(chosen) && !isLikelyThumbToken(aHref)) {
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
                    addItem(finalUrl, highUrl, viewerUrl, w, h, rw, rh, el.alt || el.title || '', top, left, false, inNoise, el, baseHref);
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
              for (var nsi = 0; nsi < noscripts.length && results.length < 260; nsi++) {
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
                      cleanCandidate(pickFromSrcset(nim.getAttribute('srcset'))) ||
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
                if (it.canvas || it.w >= 460 || it.h >= 560 || (it.w === 0 && it.h === 0)) domPageLikeCount++;
              }

              var scripts = doc.querySelectorAll('script');
              var rawJsonUrlRe = /https?:(?:\\\/\\\/|\/\/)[^\s"'<>]+\.(?:jpe?g|png|webp|avif|gif|bmp)(?:\?[^\s"'<>]*)?/gi;
              var readerScriptKeyRe = /(ts_reader|chapterImages|chapter_data|pageList|imageList|image_list|img_list|slides|chapter_pages|__NEXT_DATA__|"images"\s*:|"pages"\s*:|"high_res"\s*:)/i;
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
        """([/_-](?:thumbs?|thumbnails?|small|mini|preview|tiny|low|avatar|icon|badge)(?:[/_.-]|$)|-\d{2,3}x\d{2,3}\.(?:jpe?g|png|webp|avif|gif)|[?&](?:w|width|h|height|size|resize)=(?:[1-4]\d\d)(?:&|%2c|,|$)|/[sw](?:[1-4]\d\d)(?:-[^/]+)?/|=(?:s|w|h)(?:[1-4]\d\d)(?:-[^/?&#]+)?(?:$|[?&#])|/_next/image\?|/cdn-cgi/image/|/images/thumb/|/scale-to-width-down/)""",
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
        inNoiseContainer: Boolean = false,
        isDirectExtracted: Boolean = false
    ): ImageQualityAssessment {
        if (isCanvas) return ImageQualityAssessment(false, "")
        val hasDirectHighRes = !highResUrl.isNullOrBlank()
        val hasHighResUpgrade = hasDirectHighRes || !viewerPageUrl.isNullOrBlank()
        val hasThumbUrl = THUMBNAIL_URL_REGEX.containsMatchIn(url)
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
            val isTinyIcon = width <= 140 && height <= 140
            if ((width < 320 && height < 420) || maxDim < 360 || (minDim < 180 && maxDim < 750)) {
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
                            cands.take(6).forEach { add(it) }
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
            var poolSize = Math.min(4, Math.max(1, workIndices.length));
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
                    val isTinyIcon = w in 1..140 && h in 1..140
                    val derivedHighRes = if (!isCanvas && !inNoise && !isTinyIcon && rawHighResUrl == null && !imgUrl.startsWith("file:", ignoreCase = true)) {
                        val normalizedImg = WebMangaCreator.normalizeFetchUrl(imgUrl, url)
                        WebMangaCreator.deriveFullResolutionCandidates(normalizedImg, includeSpeculative = false).firstOrNull()
                    } else null
                    val highResUrl = rawHighResUrl ?: derivedHighRes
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
                    add(
                        ExtractedWebImage(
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
