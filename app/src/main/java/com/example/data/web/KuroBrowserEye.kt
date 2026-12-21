package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * "Ojos Reales" de Kuro Library.
 *
 * Inspirado en técnicas probadas de lectores/extractores open-source (WebToEpub, lncrawl,
 * QuickNovel y FanFicFare), pero ejecutándose dentro de un navegador Chromium real con:
 *  1) Hook en `window.fetch` y `XMLHttpRequest` para capturar índices JSON cargados dinámicamente.
 *  2) Interacción visual automática sobre el DOM: cierra overlays/cookies/age-gates, pulsa pestañas
 *     de "Catalog / Table of Contents / Chapters / Show All", desplaza listas virtualizadas y lee Shadow DOM.
 *  3) Llamadas `fetch(..., { credentials: 'include' })` autenticadas desde el origen del navegador
 *     (compartiendo `cf_clearance`, huella TLS, cookies de sesión y `_csrfToken`).
 *  4) Promoción a vista interactiva cuando hay Cloudflare Turnstile / CAPTCHA / login humano,
 *     auto-reanudándose en cuanto los capítulos aparecen en pantalla.
 */
object KuroBrowserEye {

    data class InteractiveEyeChallenge(
        val id: Long,
        val url: String,
        val siteName: String,
        val reason: String,
        val webView: WebView,
        val detectedChaptersCount: Int = 0,
        val onConfirmSolved: () -> Unit,
        val onCancel: () -> Unit
    )

    private val challengeIdGen = AtomicLong(1L)
    private val _activeChallenge = MutableStateFlow<InteractiveEyeChallenge?>(null)
    val activeChallenge: StateFlow<InteractiveEyeChallenge?> = _activeChallenge.asStateFlow()

    fun dismissActiveChallenge() {
        val cur = _activeChallenge.value
        _activeChallenge.value = null
        cur?.onCancel?.invoke()
    }

    // JS injected onPageStarted / onPageFinished to intercept XHR & fetch responses for TOC JSONs
    private val XHR_FETCH_HOOK_JS = """
        (function() {
          if (window.__kuroEyeHookInstalled) return;
          window.__kuroEyeHookInstalled = true;
          window.__kuroCapturedPayloads = window.__kuroCapturedPayloads || [];
          function capture(url, text) {
            try {
              if (!text || text.length < 20 || text.length > 2500000) return;
              var u = (url || '').toLowerCase();
              var t = text.trim();
              if (t[0] !== '{' && t[0] !== '[' && u.indexOf('chapter') === -1 && u.indexOf('catalog') === -1 && u.indexOf('ajax') === -1) return;
              if (t.indexOf('chapter') !== -1 || t.indexOf('parts') !== -1 || t.indexOf('episode') !== -1 || t.indexOf('volumeItems') !== -1 || u.indexOf('get-chapter-list') !== -1 || u.indexOf('chapter') !== -1) {
                if (window.__kuroCapturedPayloads.length > 24) window.__kuroCapturedPayloads.shift();
                window.__kuroCapturedPayloads.push({ url: '' + url, body: text });
              }
            } catch (e) {}
          }
          try {
            var origFetch = window.fetch;
            if (origFetch) {
              window.fetch = function() {
                var args = arguments;
                var reqUrl = (typeof args[0] === 'string') ? args[0] : (args[0] && args[0].url ? args[0].url : '');
                return origFetch.apply(this, args).then(function(resp) {
                  try {
                    resp.clone().text().then(function(txt) { capture(reqUrl, txt); }).catch(function(){});
                  } catch (e2) {}
                  return resp;
                });
              };
            }
          } catch (ef) {}
          try {
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
              this.__kuroUrl = url;
              return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              var self = this;
              try {
                self.addEventListener('load', function() {
                  try {
                    if (self.responseType === '' || self.responseType === 'text') {
                      capture(self.__kuroUrl || self.responseURL || '', self.responseText);
                    }
                  } catch (ex) {}
                });
              } catch (ex2) {}
              return origSend.apply(this, arguments);
            };
          } catch (exhr) {}
        })();
    """.trimIndent()

    // Step 1 inside page: dismiss overlays/consent/age-gates and click TOC/Catalog/Expand tabs
    private val INTERACT_OVERLAYS_AND_TABS_JS = """
        (function() {
          var clickedSomething = false;
          function isVisible(el) {
            if (!el) return false;
            try {
              var st = window.getComputedStyle(el);
              if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') === 0) return false;
              var r = el.getBoundingClientRect();
              return r.width > 6 && r.height > 6;
            } catch (e) { return false; }
          }
          // 1. Dismiss cookie consent / age gate / modal close overlays (never submit login forms)
          var overlayBtns = document.querySelectorAll(
            'button, a[role="button"], .fc-cta-consent, [id*="accept" i], [class*="accept" i], ' +
            'a[href*="view_adult=true"], .modal-close, [aria-label="Close" i], [aria-label="Accept" i], ' +
            '.consent-agree, .age-gate-submit, #age-gate-yes'
          );
          for (var i = 0; i < overlayBtns.length && i < 60; i++) {
            var b = overlayBtns[i];
            if (!isVisible(b)) continue;
            var txt = ((b.innerText || b.textContent || '') + ' ' + (b.getAttribute('aria-label') || '')).replace(/\s+/g, ' ').trim();
            if (/^(accept( all)?|i accept|agree|i agree|got it|continue|yes, continue|proceed|i am over 18|enter|aceptar( todo)?|estoy de acuerdo|continuar|cerrar|close|×|x)$/i.test(txt)) {
              try { b.click(); clickedSomething = true; } catch (e1) {}
            }
          }

          // 2. Click Table of Contents / Catalog / Show All Chapters tabs (without leaving page if SPA)
          var tabSelectors = [
            '[data-tab*="chapter" i]', '[data-tab*="catalog" i]', '[data-target*="chapter" i]',
            '[href="#tab-chapters"]', '[href="#chapters"]', '[href="#catalog"]',
            '.det-tab-nav a', '.det-tab-nav li', '.nav-tabs a', '.nav-tabs button',
            'button, [role="tab"], a'
          ];
          var tabClicked = false;
          for (var s = 0; s < tabSelectors.length && !tabClicked; s++) {
            var els = document.querySelectorAll(tabSelectors[s]);
            for (var j = 0; j < els.length && j < 120; j++) {
              var el = els[j];
              if (!isVisible(el)) continue;
              var label = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
              if (/^(table of contents|catalog|contents|chapters?|episodes?|all chapters|show all chapters|expand all|load more chapters|tabla de contenido|cat[aá]logo|cap[ií]tulos?|ver todos|mostrar todos|ver m[aá]s)$/i.test(label) ||
                  /chapter-readmore|show-more-chapters|btn-showmore|_btnShowAll/i.test((el.className || '') + ' ' + (el.id || ''))) {
                var href = (el.getAttribute('href') || '').trim();
                var isNavAway = href && href.indexOf('#') !== 0 && href.indexOf('javascript:') !== 0 && !/\/catalog\/?$|\/chapters\/?$/i.test(href);
                if (!isNavAway) {
                  try { el.click(); clickedSomething = true; tabClicked = true; break; } catch (e2) {}
                }
              }
            }
          }

          // 3. Expand collapsed volume accordions (e.g. WuxiaWorld / WebNovel / NovelFire)
          var accordions = document.querySelectorAll('[aria-expanded="false"], .volume-title, .accordion-button.collapsed');
          for (var a = 0; a < accordions.length && a < 15; a++) {
            var acc = accordions[a];
            if (isVisible(acc)) {
              var at = (acc.innerText || '').trim();
              if (/vol|volume|arc|book|parte|tomo|chapter|cap/i.test(at)) {
                try { acc.click(); clickedSomething = true; } catch (e3) {}
              }
            }
          }
          try { window.scrollBy(0, 600); } catch (es) {}
          return clickedSomething ? 'INTERACTED' : 'IDLE';
        })();
    """.trimIndent()

    // Step 2: Deep visual + ShadowDOM + in-browser APIs + intercepted XHR extraction
    private val DEEP_EYE_COLLECT_JS = """
        (async function() {
          try {
            var curUrl = window.location.href || '';
            var curPath = (window.location.pathname || '/').replace(/\/+$/, '');
            var curOrigin = window.location.origin || '';
            var host = (window.location.hostname || '').toLowerCase();
            var siteName = host.replace(/^www\./, '');
            var title = '';
            var author = '';
            var summary = '';
            var coverUrl = '';
            var nextPageUrl = '';
            var catalogSubUrl = '';
            var warning = '';
            var items = [];
            var seenUrl = {};

            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0 || u.indexOf('#') === 0) return '';
              try { return new URL(u, curUrl).href.split('#')[0]; } catch (e) { return ''; }
            }
            function sameNoSlash(a, b) {
              return (a || '').split('#')[0].replace(/\/+$/, '') === (b || '').split('#')[0].replace(/\/+$/, '');
            }
            function textOf(sel) {
              var el = document.querySelector(sel);
              return el ? (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim() : '';
            }
            function metaOf(prop) {
              var m = document.querySelector('meta[property="' + prop + '"], meta[name="' + prop + '"]');
              return m ? (m.getAttribute('content') || '').trim() : '';
            }
            function getCookieVal(name) {
              var parts = (document.cookie || '').split(';');
              for (var i = 0; i < parts.length; i++) {
                var p = parts[i].trim();
                if (p.indexOf(name + '=') === 0) return decodeURIComponent(p.substring(name.length + 1));
              }
              return '';
            }
            function addChapter(cTitle, cUrl, locked, lockReason) {
              var u = absUrl(cUrl);
              if (!u || seenUrl[u] || sameNoSlash(u, curUrl)) return;
              seenUrl[u] = true;
              items.push({
                title: (cTitle || '').replace(/\s+/g, ' ').trim().slice(0, 120) || ('Capítulo ' + (items.length + 1)),
                url: u,
                locked: !!locked,
                lockReason: lockReason || ''
              });
            }

            // Detect Cloudflare / Turnstile / Login Gate
            var bodyTxt = (document.body ? (document.body.innerText || '') : '');
            var docHtmlHead = (document.documentElement ? document.documentElement.innerHTML : '').slice(0, 8000).toLowerCase();
            var lowerTxt = bodyTxt.toLowerCase();
            var isChallenge = (
              lowerTxt.indexOf('just a moment') !== -1 ||
              lowerTxt.indexOf('checking your browser') !== -1 ||
              lowerTxt.indexOf('verify you are human') !== -1 ||
              lowerTxt.indexOf('performing security verification') !== -1 ||
              docHtmlHead.indexOf('cf-browser-verification') !== -1 ||
              docHtmlHead.indexOf('challenge-platform') !== -1 ||
              !!document.querySelector('#cf-challenge-running, .cf-turnstile, iframe[src*="challenges.cloudflare.com"], iframe[src*="turnstile"], iframe[src*="hcaptcha"], iframe[src*="recaptcha"]')
            );
            var looksLoginGate = (
              !!document.querySelector('input[type="password"]') ||
              lowerTxt.indexOf('restricted work') !== -1 ||
              lowerTxt.indexOf('log in to continue') !== -1 ||
              lowerTxt.indexOf('sign in to read') !== -1
            );

            title = textOf('h1.pt4, .det-info h2, .novel-title, .story-info__title, .post-title h1, h1.entry-title, h1') || metaOf('og:title') || (document.title || '').trim();
            author = textOf('.author-content a, [rel="author"], a[href*="/profile/"], .author-info__username a, .author a') || metaOf('author') || '';
            summary = textOf('.summary__content, .description-summary, .description-text, .summary .content, [itemprop="description"]') || metaOf('og:description') || metaOf('description') || '';
            var coverEl = document.querySelector('.story-cover img, .cover img, .g_thumb img, .det-hd img, .summary_image img, .fic-header img.thumbnail, .novel-cover img, .book-cover img, .cover-wrap img');
            if (coverEl) {
              coverUrl = absUrl(coverEl.getAttribute('data-src') || coverEl.getAttribute('data-original') || coverEl.getAttribute('src') || '');
            }
            if (!coverUrl) coverUrl = absUrl(metaOf('og:image'));

            function collectAnchorsDeep(root, out) {
              if (!root) return;
              var as = root.querySelectorAll('a[href]');
              for (var i = 0; i < as.length; i++) out.push(as[i]);
              var all = root.querySelectorAll('*');
              for (var j = 0; j < all.length && j < 4000; j++) {
                if (all[j].shadowRoot) collectAnchorsDeep(all[j].shadowRoot, out);
              }
            }

            var isWebNovelHost = host.indexOf('webnovel.com') !== -1;

            // A. Platform-specific authenticated in-browser APIs (inherits cf_clearance + TLS + cookies!)
            if (isWebNovelHost) {
              siteName = 'WebNovel';
              var canonHref = '';
              var canonEl = document.querySelector('link[rel="canonical"]');
              if (canonEl) canonHref = canonEl.getAttribute('href') || '';
              var urlPool = curUrl + ' ' + metaOf('og:url') + ' ' + canonHref;
              var bMatch = urlPool.match(/\/book\/(?:([^/?#\s]+)_)?(\d+)/i);
              var bookSlug = bMatch && bMatch[1] ? bMatch[1] : '';
              var bookId = bMatch && bMatch[2] ? bMatch[2] : '';

              function pushWnNode(node, bId, bSlug) {
                if (!node || !bId) return 0;
                var addedHere = 0;
                if (node.bookInfo) {
                  if (node.bookInfo.bookName) title = node.bookInfo.bookName;
                  if (node.bookInfo.authorName) author = node.bookInfo.authorName;
                  if (node.bookInfo.description) summary = node.bookInfo.description;
                }
                var catObj = node.catalog || node;
                var vols = (catObj && catObj.volumeItems && catObj.volumeItems.length)
                  ? catObj.volumeItems
                  : (catObj && catObj.chapterItems ? [{ chapterItems: catObj.chapterItems }] : []);
                var slugPart = bSlug ? (bSlug + '_' + bId) : bId;
                for (var vi = 0; vi < vols.length; vi++) {
                  var chs = (vols[vi] && vols[vi].chapterItems) || [];
                  for (var ci = 0; ci < chs.length; ci++) {
                    var c = chs[ci];
                    var cid = c && (c.chapterId || c.id);
                    if (!cid) continue;
                    var lk = ((c.chapterLevel || 0) > 0 || (c.vipStatus || 0) > 0) && c.isAuth !== 1;
                    var before = items.length;
                    addChapter(c.chapterName || c.name || ('Chapter ' + (items.length + 1)), 'https://www.webnovel.com/book/' + slugPart + '/' + cid, lk, lk ? 'Capítulo VIP en WebNovel' : '');
                    if (items.length > before) addedHere++;
                  }
                }
                return addedHere;
              }

              function findAndPushWnJson(root, bId, bSlug, depth) {
                if (!root || typeof root !== 'object' || depth > 5) return 0;
                var total = 0;
                if (root.volumeItems || root.chapterItems || root.bookInfo) {
                  total += pushWnNode(root, bId, bSlug);
                }
                if (total > 0) return total;
                var keys = Object.keys(root);
                for (var ki = 0; ki < keys.length && ki < 40; ki++) {
                  var v = root[keys[ki]];
                  if (v && typeof v === 'object') {
                    total += findAndPushWnJson(v, bId, bSlug, depth + 1);
                    if (total > 0) return total;
                  }
                }
                return total;
              }

              if (bookId) {
                // 1. Check live Next.js / g_data hydration on current DOM
                try {
                  var nextScript = document.getElementById('__NEXT_DATA__');
                  if (nextScript && nextScript.textContent) {
                    findAndPushWnJson(JSON.parse(nextScript.textContent), bookId, bookSlug, 0);
                  }
                  if (items.length < 2 && window.__NEXT_DATA__) {
                    findAndPushWnJson(window.__NEXT_DATA__, bookId, bookSlug, 0);
                  }
                  if (items.length < 2 && window.g_data) {
                    findAndPushWnJson(window.g_data, bookId, bookSlug, 0);
                  }
                } catch (eWnHyd) {}

                // 2. Check intercepted XHR/fetch payloads captured while WebNovel SPA loaded
                if (items.length < 2 && window.__kuroCapturedPayloads && window.__kuroCapturedPayloads.length > 0) {
                  for (var wk = 0; wk < window.__kuroCapturedPayloads.length; wk++) {
                    try {
                      var wCap = JSON.parse(window.__kuroCapturedPayloads[wk].body);
                      findAndPushWnJson(wCap, bookId, bookSlug, 0);
                    } catch (eWnCap) {}
                  }
                }

                // 3. Authenticated PCM chapter-list API fetch
                if (items.length < 2) {
                  var csrf = getCookieVal('_csrfToken') || getCookieVal('csrfToken') || metaOf('csrf-token');
                  if (!csrf) {
                    var mCsrf = (document.documentElement.innerHTML || '').match(/(?:_csrfToken|csrfToken)["']?\s*[:=]\s*["']([a-zA-Z0-9_-]{8,})["']/);
                    if (mCsrf) csrf = mCsrf[1];
                  }
                  var slugPartApi = bookSlug ? (bookSlug + '_' + bookId) : bookId;
                  // If CSRF is missing and we're on /book/..., fetch /catalog first so WebNovel sets _csrfToken cookie or exposes SSR chapters
                  if (!csrf && curPath.indexOf('/catalog') === -1) {
                    try {
                      var catRes = await fetch('/book/' + slugPartApi + '/catalog', { credentials: 'include' });
                      if (catRes && catRes.ok) {
                        var catTxt = await catRes.text();
                        csrf = getCookieVal('_csrfToken') || getCookieVal('csrfToken');
                        if (!csrf) {
                          var mCsrf2 = catTxt.match(/(?:_csrfToken|csrfToken)["']?\s*[:=]\s*["']([a-zA-Z0-9_-]{8,})["']/);
                          if (mCsrf2) csrf = mCsrf2[1];
                        }
                        var ndCatMatch = catTxt.match(/<script[^>]*id=["']__NEXT_DATA__["'][^>]*>([\s\S]*?)<\/script>/i);
                        if (ndCatMatch && ndCatMatch[1]) {
                          findAndPushWnJson(JSON.parse(ndCatMatch[1]), bookId, bookSlug, 0);
                        }
                      }
                    } catch (eCatFetch) {}
                  }
                  if (items.length < 2) {
                    var wnEndpoints = ['chapter/get-chapter-list', 'book/get-chapter-list'];
                    for (var ei = 0; ei < wnEndpoints.length && items.length < 2; ei++) {
                      try {
                        for (var pIdx = 0; pIdx < 30; pIdx++) {
                          var apiUrl = '/go/pcm/' + wnEndpoints[ei] + '?_csrfToken=' + encodeURIComponent(csrf || '') + '&bookId=' + encodeURIComponent(bookId) + '&pageIndex=' + pIdx;
                          var res = await fetch(apiUrl, { credentials: 'include', headers: { 'X-Requested-With': 'XMLHttpRequest', 'Accept': 'application/json' } });
                          if (!res || !res.ok) break;
                          var j = await res.json();
                          var d = j && (j.data || j);
                          var addedPage = pushWnNode(d, bookId, bookSlug);
                          if (addedPage === 0 || (d && d.volumeItems && d.volumeItems.length > 0 && pIdx === 0)) break;
                        }
                      } catch (eWnApi) {}
                    }
                  }
                }

                // 4. Strictly book-scoped DOM + Shadow DOM chapter links (NEVER scrapes recommended books!)
                if (items.length < 2) {
                  var wnAllAnchors = [];
                  collectAnchorsDeep(document, wnAllAnchors);
                  var wnChapterRe = new RegExp('/book/(?:[^/?#]+_)?' + bookId + '/(?:[^/?#]+_)?(\\d+)(?:[/?#]|$)', 'i');
                  for (var wai = 0; wai < wnAllAnchors.length; wai++) {
                    var waEl = wnAllAnchors[wai];
                    if (waEl.closest && waEl.closest('[class*="recommend" i], [data-report-l1*="recommend" i], [class*="similar" i], [class*="also" i]')) continue;
                    var wHref = absUrl(waEl.getAttribute('href'));
                    if (!wHref || !wnChapterRe.test(wHref)) continue;
                    var wLbl = (waEl.innerText || waEl.textContent || '').replace(/\s+/g, ' ').trim();
                    var wLk = !!waEl.querySelector('[class*="lock"], svg[class*="lock"], .g_lock, ._lock') || /lock|vip|premium|coin/i.test((waEl.className || '') + ' ' + (waEl.parentElement ? waEl.parentElement.className : ''));
                    addChapter(wLbl || ('Chapter ' + (items.length + 1)), wHref, wLk, wLk ? 'Capítulo VIP en WebNovel' : '');
                  }
                  if (items.length < 2) {
                    var cidEls = document.querySelectorAll('[data-cid], [data-chapter-id]');
                    var slugCid = bookSlug ? (bookSlug + '_' + bookId) : bookId;
                    for (var cdi = 0; cdi < cidEls.length; cdi++) {
                      var cEl = cidEls[cdi];
                      if (cEl.closest && cEl.closest('[class*="recommend" i], [data-report-l1*="recommend" i], [class*="similar" i]')) continue;
                      var cidVal = (cEl.getAttribute('data-cid') || cEl.getAttribute('data-chapter-id') || '').trim();
                      if (!/^\d{5,}$/.test(cidVal)) continue;
                      var cLbl = (cEl.innerText || cEl.textContent || '').replace(/\s+/g, ' ').trim();
                      var cLk = !!cEl.querySelector('[class*="lock"], svg[class*="lock"], .g_lock, ._lock') || /lock|vip|premium|coin/i.test(cEl.className || '');
                      addChapter(cLbl || ('Chapter ' + (items.length + 1)), 'https://www.webnovel.com/book/' + slugCid + '/' + cidVal, cLk, cLk ? 'Capítulo VIP en WebNovel' : '');
                    }
                  }
                }

                // 5. Handoff to /catalog when on book summary page with <= 1 chapter link (e.g. just "Read Chapter 1")
                if (items.length <= 1) {
                  var slugPartCat = bookSlug ? (bookSlug + '_' + bookId) : bookId;
                  if (curPath.indexOf('/catalog') === -1) {
                    catalogSubUrl = 'https://www.webnovel.com/book/' + slugPartCat + '/catalog';
                  }
                }
              }
            } else if (host.indexOf('wattpad.com') !== -1) {
              siteName = 'Wattpad';
              var stMatch = curUrl.match(/\/story\/(\d+)/i);
              var stId = stMatch ? stMatch[1] : '';
              if (!stId) {
                var gMatch = (document.documentElement.innerHTML || '').match(/"groupId"\s*:\s*"?(\d{4,})"?/);
                if (gMatch) stId = gMatch[1];
              }
              if (stId) {
                try {
                  var wpRes = await fetch('/api/v3/stories/' + stId + '?fields=id,title,cover,description,user(name,username),parts(id,title,url,isPaywalled)', {
                    credentials: 'include',
                    headers: { 'Accept': 'application/json' }
                  });
                  if (wpRes && wpRes.ok) {
                    var wj = await wpRes.json();
                    if (wj.title) title = wj.title;
                    if (wj.description) summary = wj.description;
                    if (wj.cover) coverUrl = wj.cover;
                    if (wj.user && (wj.user.name || wj.user.username)) author = wj.user.name || wj.user.username;
                    var parts = wj.parts || [];
                    for (var pi = 0; pi < parts.length; pi++) {
                      var pt = parts[pi];
                      var pu = pt.url || ('https://www.wattpad.com/' + pt.id);
                      addChapter(pt.title || ('Parte ' + (pi + 1)), pu, !!pt.isPaywalled, pt.isPaywalled ? 'Capítulo de pago en Wattpad' : '');
                    }
                  }
                } catch (eWp) {}
              }
            } else if (host.indexOf('scribblehub.com') !== -1) {
              siteName = 'ScribbleHub';
              var shMatch = curUrl.match(/\/series\/(\d+)/i);
              if (shMatch) {
                try {
                  var shRes = await fetch('/wp-admin/admin-ajax.php', {
                    method: 'POST',
                    credentials: 'include',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8', 'X-Requested-With': 'XMLHttpRequest' },
                    body: 'action=wi_getreleases_pagination&pagenum=-1&mypostid=' + shMatch[1]
                  });
                  if (shRes && shRes.ok) {
                    var shHtml = await shRes.text();
                    var tmp = document.createElement('div');
                    tmp.innerHTML = shHtml;
                    var shLinks = tmp.querySelectorAll('a[href]');
                    for (var si = 0; si < shLinks.length; si++) {
                      addChapter(shLinks[si].innerText || shLinks[si].textContent, shLinks[si].getAttribute('href'), false, '');
                    }
                  }
                } catch (eSh) {}
              }
            } else if (host.indexOf('lightnovelpub') !== -1 || host.indexOf('lightnovelworld') !== -1 || host.indexOf('novelpub') !== -1 || host.indexOf('novelfire') !== -1) {
              var chTab = document.querySelector('a[href$="/chapters"], .chapter-latest-container a[href*="/chapters"], a.grdbtn[href*="/chapters"]');
              if (chTab && !/\/chapters/i.test(curPath)) {
                catalogSubUrl = absUrl(chTab.getAttribute('href'));
              }
            }

            // B. Check intercepted XHR/fetch payloads captured while page rendered (non-WebNovel)
            if (!isWebNovelHost && items.length < 2 && window.__kuroCapturedPayloads && window.__kuroCapturedPayloads.length > 0) {
              for (var k = 0; k < window.__kuroCapturedPayloads.length; k++) {
                var cap = window.__kuroCapturedPayloads[k];
                try {
                  var cj = JSON.parse(cap.body);
                  var arr = (cj && cj.data && cj.data.chapterItems) || (cj && cj.chapters) || (cj && cj.parts) || (Array.isArray(cj) ? cj : null);
                  if (Array.isArray(arr) && arr.length >= 2) {
                    for (var ai = 0; ai < arr.length; ai++) {
                      var obj = arr[ai];
                      if (obj && (obj.url || obj.slug || obj.chapterId || obj.id)) {
                        var uCand = obj.url || (obj.slug ? (curOrigin + '/' + obj.slug.replace(/^\/+/, '')) : '');
                        if (uCand) addChapter(obj.title || obj.chapterName || obj.name || ('Capítulo ' + (ai + 1)), uCand, !!(obj.isLocked || obj.isPaywalled), '');
                      }
                    }
                  }
                } catch (ecap) {}
              }
            }

            // C. Deep Visual DOM + Shadow DOM Scanner (non-WebNovel generic sites)
            if (!isWebNovelHost && items.length < 2) {
              var priorityLinks = document.querySelectorAll(
                '.chapter-list a[href], .chapters-list a[href], .list-chapter a[href], #list-chapter a[href], ' +
                '#chapter-list a[href], #chapterlist a[href], .wp-manga-chapter a[href], .listing-chapters_wrap a[href], ' +
                '.ul-list5 a[href], #idData a[href], .eplister a[href], ul.toc_ol a[href], ' +
                '#chapters a[href], table#chapters tbody tr a[href], .p-eplist a[href], .index_box a[href], ' +
                '.table-of-contents a[href], .story-parts a[href]'
              );
              for (var pl = 0; pl < priorityLinks.length; pl++) {
                var aEl = priorityLinks[pl];
                var href = aEl.getAttribute('href');
                var lbl = (aEl.innerText || aEl.textContent || '').replace(/\s+/g, ' ').trim();
                if (!href || !lbl || /^(siguiente|anterior|next|prev|previous|first|last)$/i.test(lbl)) continue;
                var lk = !!aEl.querySelector('[class*="lock"], svg[class*="lock"]') || /lock|vip|premium|coin/i.test(aEl.className + ' ' + (aEl.parentElement ? aEl.parentElement.className : ''));
                addChapter(lbl, href, lk, lk ? 'Bloqueado/VIP' : '');
              }
            }

            if (!isWebNovelHost && items.length < 2) {
              var allAnchors = [];
              collectAnchorsDeep(document, allAnchors);
              var chapRe = /(chapter|capitulo|cap[-_\/]?|ch[-_\/]?|ep[-_\/]?|episode|parte|part|tomo|vol|read|leer)/i;
              var junkRe = /\/(genre|genres|tag|tags|author|login|register|signup|search|user|profile|privacy|dmca|comment|comments|terms|about)(\/|$|\?)/i;
              var cleanCand = [];
              var chromeCand = [];
              var normBaseHost = host.replace(/^www\./, '');
              for (var idx = 0; idx < allAnchors.length; idx++) {
                var anc = allAnchors[idx];
                var uAbs = absUrl(anc.getAttribute('href'));
                if (!uAbs || sameNoSlash(uAbs, curUrl)) continue;
                var lPath = '';
                var lHost = '';
                try {
                  var parsedU = new URL(uAbs);
                  lPath = parsedU.pathname;
                  lHost = (parsedU.hostname || '').toLowerCase().replace(/^www\./, '');
                } catch (ep) { continue; }
                if (lHost !== normBaseHost) continue;
                if (junkRe.test(lPath)) continue;
                var text = (anc.innerText || anc.textContent || '').replace(/\s+/g, ' ').trim();
                if (!text || text.length > 120) continue;
                if (chapRe.test(uAbs) || /^(cap|ch|ep|#|capitulo|chapter|parte|tomo|\d+[\s.:-])/i.test(text)) {
                  var isChrome = anc.closest && !!anc.closest('header, nav, footer, aside, .sidebar, .related, .recommended, .popular, .navbar');
                  var locked = !!anc.querySelector('[class*="lock"], svg[class*="lock"]') || /lock|vip|premium/i.test(anc.className || '');
                  var entry = { t: text, u: uAbs, l: locked };
                  if (isChrome) chromeCand.push(entry); else cleanCand.push(entry);
                }
              }
              var picked = cleanCand.length >= 2 ? cleanCand : (cleanCand.length + chromeCand.length >= 2 ? cleanCand.concat(chromeCand) : []);
              for (var pk = 0; pk < picked.length; pk++) {
                addChapter(picked[pk].t, picked[pk].u, picked[pk].l, picked[pk].l ? 'Bloqueado' : '');
              }
            }

            // Descending order check (e.g. Ch 100 -> Ch 1)
            if (items.length >= 2) {
              var nums = [];
              var step = Math.max(1, Math.floor(items.length / 10));
              for (var ni = 0; ni < items.length; ni += step) {
                var nm = items[ni].title.match(/(?:cap[ií]tulo|chapter|cap\.?|ch\.?|ep\.?|#)?\s*(\d+(?:\.\d+)?)/i) || items[ni].url.match(/(\d+(?:\.\d+)?)\/?$/);
                if (nm) nums.push(parseFloat(nm[1]));
              }
              if (nums.length >= 2) {
                var desc = 0, asc = 0;
                for (var p2 = 1; p2 < nums.length; p2++) {
                  if (nums[p2] < nums[p2 - 1]) desc++; else if (nums[p2] > nums[p2 - 1]) asc++;
                }
                if (desc > asc && desc >= 1) items.reverse();
              }
            }

            // Pagination link for TOC
            var nextEl = document.querySelector('a[rel="next"], link[rel="next"], .pagination a.next, li.PagedList-skipToNext > a, a.next_page, li.next > a, a[aria-label*="Next" i]');
            if (nextEl) {
              var cand = absUrl(nextEl.getAttribute('href'));
              if (cand && !sameNoSlash(cand, curUrl)) nextPageUrl = cand;
            }

            // Single readable page fallback (never treat WebNovel book info / catalog page as a readable chapter)
            if (items.length === 0 && !isChallenge && (!isWebNovelHost || /\/book\/(?:[^/?#]+_)?\d+\/(?:[^/?#]+_)?\d+/i.test(curPath))) {
              var art = document.querySelector('#chapter-content, .cha-words, .chapter-content, .reading-content, #chp_raw, .userstuff, .entry-content, article, main');
              var words = ((art ? art.innerText : bodyTxt) || '').trim().split(/\s+/).filter(Boolean).length;
              if (words >= 45) {
                addChapter(title || 'Capítulo 1', curUrl, false, '');
              }
            }

            return JSON.stringify({
              url: curUrl,
              siteName: siteName,
              title: title.slice(0, 140),
              author: author.slice(0, 90),
              summary: summary.slice(0, 450),
              coverUrl: coverUrl,
              isChallenge: isChallenge || (items.length === 0 && looksLoginGate),
              catalogSubUrl: catalogSubUrl,
              nextPageUrl: nextPageUrl,
              items: items
            });
          } catch (err) {
            return JSON.stringify({ url: window.location.href || '', siteName: 'Web', title: '', author: '', summary: '', coverUrl: '', isChallenge: false, catalogSubUrl: '', nextPageUrl: '', items: [], err: '' + err });
          }
        })();
    """.trimIndent()

    internal data class EyeDiscoveryResult(
        val draft: WebSeriesCrawlDraft?,
        val catalogSubUrl: String? = null,
        val wasChallenge: Boolean = false,
        val errorMessage: String? = null
    )

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    suspend fun discoverChaptersWithVisualEye(
        context: Context,
        startUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): WebSeriesCrawlDraft? {
        val visitedSub = hashSetOf<String>()
        var currentUrl = startUrl
        var bestDraft: WebSeriesCrawlDraft? = null

        repeat(4) { hop ->
            val canon = WebSeriesCrawler.normalizeChapterUrl(currentUrl)
            if (!visitedSub.add(canon)) return bestDraft
            val res = runVisualEyeSinglePage(
                context = context,
                targetUrl = currentUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )
            if (res.draft != null && res.draft.chapters.size > (bestDraft?.chapters?.size ?: 0)) {
                bestDraft = res.draft
            }
            if (!res.catalogSubUrl.isNullOrBlank() && (bestDraft == null || bestDraft!!.chapters.size <= 1)) {
                onStatus("Abriendo pestaña de capítulos completa…")
                currentUrl = res.catalogSubUrl
            } else {
                // Paginate TOC if multi-page index found
                val draftNow = bestDraft
                if (draftNow != null && !draftNow.nextPageUrl.isNullOrBlank() && draftNow.chapters.size >= 2) {
                    return paginateDraftWithVisualEye(
                        context = context,
                        initial = draftNow,
                        adGuardEnabled = adGuardEnabled,
                        onStatus = onStatus
                    )
                }
                return draftNow
            }
        }
        return bestDraft
    }

    private suspend fun paginateDraftWithVisualEye(
        context: Context,
        initial: WebSeriesCrawlDraft,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): WebSeriesCrawlDraft {
        val accumulated = initial.chapters.toMutableList()
        val seen = accumulated.map { it.canonicalUrl }.toMutableSet()
        val visited = hashSetOf(WebSeriesCrawler.normalizeChapterUrl(initial.sourceUrl))
        var nextUrl = initial.nextPageUrl
        var page = 2
        while (!nextUrl.isNullOrBlank() && page <= 80) {
            val canon = WebSeriesCrawler.normalizeChapterUrl(nextUrl)
            if (!visited.add(canon)) break
            onStatus("Leyendo índice página $page (${accumulated.size} cap.)…")
            val res = runVisualEyeSinglePage(context, nextUrl, adGuardEnabled, onStatus)
            val nextDraft = res.draft ?: break
            var added = 0
            nextDraft.chapters.forEach { ch ->
                if (seen.add(ch.canonicalUrl)) {
                    val ord = accumulated.size + 1
                    accumulated.add(ch.copy(index = ord, discoveryOrder = ord))
                    added++
                }
            }
            if (added == 0) break
            nextUrl = nextDraft.nextPageUrl
            page++
        }
        return initial.copy(chapters = accumulated, nextPageUrl = null)
    }

    private class EyeBridge(
        private val onResult: (String) -> Unit
    ) {
        @JavascriptInterface
        fun onEyeScanComplete(json: String) {
            onResult(json)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private suspend fun runVisualEyeSinglePage(
        context: Context,
        targetUrl: String,
        adGuardEnabled: Boolean,
        onStatus: (String) -> Unit
    ): EyeDiscoveryResult {
        var result: EyeDiscoveryResult? = null
        withTimeoutOrNull(120_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(context, allowImages = true)
                    val webView = attached.webView
                    var destroyed = false
                    var finished = false
                    var generation = 0
                    var interactivePromptShown = false
                    var pollRunnable: Runnable? = null

                    fun cleanup() {
                        if (destroyed) return
                        destroyed = true
                        pollRunnable?.let { webView.removeCallbacks(it) }
                        pollRunnable = null
                        _activeChallenge.value = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }

                    fun finish(out: EyeDiscoveryResult) {
                        if (finished) return
                        finished = true
                        result = out
                        cleanup()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    cont.invokeOnCancellation {
                        webView.post { cleanup() }
                    }

                    var latestScanResult: EyeDiscoveryResult? = null
                    webView.addJavascriptInterface(
                        EyeBridge { json ->
                            val parsed = parseEyeScanJson(json, targetUrl)
                            latestScanResult = parsed
                            webView.post {
                                if (finished || destroyed) return@post
                                val capCount = parsed.draft?.chapters?.size ?: 0
                                if (interactivePromptShown) {
                                    // Update detected count on interactive banner; auto-resume as soon as >=2 chapters or solved
                                    val cur = _activeChallenge.value
                                    if (cur != null && cur.webView === webView) {
                                        _activeChallenge.value = cur.copy(detectedChaptersCount = capCount)
                                    }
                                    if (!parsed.wasChallenge && (capCount >= 2 || (!parsed.catalogSubUrl.isNullOrBlank() && capCount == 0))) {
                                        onStatus("¡Protección superada! Leyendo $capCount capítulos…")
                                        finish(parsed)
                                    }
                                }
                            }
                        },
                        "__kuroEyeBridge"
                    )

                    val wrapperCallJs = """
                        (async function() {
                          var res = await ($DEEP_EYE_COLLECT_JS);
                          window.__kuroEyeBridge && window.__kuroEyeBridge.onEyeScanComplete(res);
                        })();
                    """.trimIndent()

                    fun runEyeStep(activeGen: Int, attempt: Int) {
                        if (finished || destroyed || activeGen != generation) return

                        // Trigger overlay dismissal + tab clicking on early attempts
                        if (attempt == 0 || attempt == 2) {
                            webView.evaluateJavascript(INTERACT_OVERLAYS_AND_TABS_JS, null)
                            val delayMs = if (attempt == 0) 650L else 550L
                            val nextRun = Runnable { runEyeStep(activeGen, attempt + 1) }
                            pollRunnable = nextRun
                            webView.postDelayed(nextRun, delayMs)
                            return
                        }

                        webView.evaluateJavascript(wrapperCallJs) {
                            // Wait slightly for async JS promise to post back via __kuroEyeBridge
                            val evalCheck = Runnable {
                                if (finished || destroyed || activeGen != generation) return@Runnable
                                val snap = latestScanResult
                                val count = snap?.draft?.chapters?.size ?: 0
                                val isChal = snap?.wasChallenge == true
                                val subCatalog = snap?.catalogSubUrl

                                if (!isChal && count >= 2) {
                                    finish(snap!!)
                                    return@Runnable
                                }
                                if (!isChal && !subCatalog.isNullOrBlank() && attempt >= 3) {
                                    finish(snap!!)
                                    return@Runnable
                                }

                                // If Cloudflare / Turnstile / Login Gate detected and hidden window can't auto-pass quickly:
                                // Promote WebView to the Interactive Visual Eye sheet so the user sees & unlocks it!
                                if (isChal && !interactivePromptShown && attempt >= 4 && attached.isAttachedToWindow) {
                                    interactivePromptShown = true
                                    val hostLabel = KuroNovelParsers.detectPlatform(targetUrl).displayName
                                    onStatus("Se detectó protección humana en $hostLabel. Resuélvela en pantalla para continuar.")
                                    _activeChallenge.value = InteractiveEyeChallenge(
                                        id = challengeIdGen.incrementAndGet(),
                                        url = webView.url ?: targetUrl,
                                        siteName = hostLabel,
                                        reason = "Esta página oculta el índice tras una verificación o inicio de sesión. Completa el paso para que Kuro lea los capítulos automáticamente.",
                                        webView = webView,
                                        detectedChaptersCount = count,
                                        onConfirmSolved = {
                                            webView.post {
                                                latestScanResult = null
                                                webView.evaluateJavascript(INTERACT_OVERLAYS_AND_TABS_JS, null)
                                                webView.postDelayed({
                                                    webView.evaluateJavascript(wrapperCallJs) {
                                                        webView.postDelayed({
                                                            val latest = latestScanResult ?: EyeDiscoveryResult(null)
                                                            finish(latest)
                                                        }, 700L)
                                                    }
                                                }, 450L)
                                            }
                                        },
                                        onCancel = {
                                            webView.post {
                                                finish(EyeDiscoveryResult(null, wasChallenge = true, errorMessage = "Verificación cancelada por el usuario."))
                                            }
                                        }
                                    )
                                    // Keep watching live every 900ms so it auto-closes as soon as user passes
                                    val watchRun = Runnable { runEyeStep(activeGen, attempt + 1) }
                                    pollRunnable = watchRun
                                    webView.postDelayed(watchRun, 900L)
                                    return@Runnable
                                }

                                if (interactivePromptShown) {
                                    if (attempt < 90) {
                                        val watchRun = Runnable { runEyeStep(activeGen, attempt + 1) }
                                        pollRunnable = watchRun
                                        webView.postDelayed(watchRun, 900L)
                                    } else {
                                        finish(snap ?: EyeDiscoveryResult(null, wasChallenge = true, errorMessage = WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR))
                                    }
                                    return@Runnable
                                }

                                if (attempt < 7) {
                                    webView.evaluateJavascript("try{window.scrollBy(0,700);}catch(e){}", null)
                                    val retryRun = Runnable { runEyeStep(activeGen, attempt + 1) }
                                    pollRunnable = retryRun
                                    webView.postDelayed(retryRun, 650L)
                                } else {
                                    finish(snap ?: EyeDiscoveryResult(null, wasChallenge = isChal))
                                }
                            }
                            pollRunnable = evalCheck
                            webView.postDelayed(evalCheck, 550L)
                        }
                    }

                    webView.webChromeClient = WebChromeClient()
                    webView.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) return true
                            val host = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                            if (adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)) return true
                            return false
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            view?.evaluateJavascript(XHR_FETCH_HOOK_JS, null)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (finished || destroyed) return
                            view?.evaluateJavascript(XHR_FETCH_HOOK_JS, null)
                            generation++
                            val activeGen = generation
                            pollRunnable?.let { view?.removeCallbacks(it) }
                            val r = Runnable { runEyeStep(activeGen, 0) }
                            pollRunnable = r
                            view?.postDelayed(r, 450L)
                        }
                    }
                    webView.loadUrl(targetUrl)
                }
            }
        }
        return result ?: EyeDiscoveryResult(null, errorMessage = "Tiempo de espera agotado analizando la página.")
    }

    internal fun parseEyeScanJson(rawJson: String?, fallbackUrl: String): EyeDiscoveryResult {
        if (rawJson.isNullOrBlank() || rawJson == "null") return EyeDiscoveryResult(null)
        return runCatching {
            val obj = KuroNovelParsers.jsonParser.parseToJsonElement(rawJson) as? JsonObject
                ?: return EyeDiscoveryResult(null)
            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallbackUrl
            val siteName = obj["siteName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Web"
            val title = KuroNovelParsers.decodeEntities(obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()).ifBlank { "Novela Web" }
            val author = KuroNovelParsers.decodeEntities(obj["author"]?.jsonPrimitive?.contentOrNull.orEmpty()).ifBlank { siteName }
            val summary = KuroNovelParsers.decodeEntities(obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val coverUrl = obj["coverUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isChallenge = obj["isChallenge"]?.jsonPrimitive?.booleanOrNull ?: false
            val catalogSubUrl = obj["catalogSubUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val nextPageUrl = obj["nextPageUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

            val itemsArr = obj["items"] as? JsonArray
            val isWebNovel = KuroNovelParsers.detectPlatform(url) == KuroNovelPlatform.WEBNOVEL ||
                KuroNovelParsers.detectPlatform(fallbackUrl) == KuroNovelPlatform.WEBNOVEL
            val wnBookId = if (isWebNovel) {
                KuroNovelParsers.extractWebNovelBookId(url)
                    ?: KuroNovelParsers.extractWebNovelBookId(fallbackUrl)
            } else null
            val chapters = mutableListOf<DiscoveredChapterLink>()
            val seen = linkedSetOf<String>()
            if (itemsArr != null) {
                for (el in itemsArr) {
                    val item = el as? JsonObject ?: continue
                    val u = item["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (u.isBlank()) continue
                    if (isWebNovel && !wnBookId.isNullOrBlank() && !KuroNovelParsers.isWebNovelChapterUrlForBook(u, wnBookId)) {
                        continue
                    }
                    val canon = WebSeriesCrawler.normalizeChapterUrl(u)
                    if (!seen.add(canon)) continue
                    val locked = item["locked"]?.jsonPrimitive?.booleanOrNull ?: false
                    val lockReason = item["lockReason"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val ord = chapters.size + 1
                    val cTitle = KuroNovelParsers.decodeEntities(item["title"]?.jsonPrimitive?.contentOrNull.orEmpty())
                        .ifBlank { "Capítulo $ord" }
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = cTitle.take(120),
                            url = u,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            isLocked = locked,
                            lockReason = lockReason,
                            selected = !locked,
                            status = if (locked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
            val draft = if (chapters.isNotEmpty() || isChallenge) {
                WebSeriesCrawlDraft(
                    sourceUrl = url,
                    siteName = siteName,
                    seriesTitle = title.take(120),
                    author = author.take(80),
                    summary = summary.take(450),
                    coverUrl = coverUrl,
                    nextPageUrl = nextPageUrl,
                    suggestedType = CrawlTargetType.NOVEL,
                    chapters = chapters,
                    warningMessage = if (isChallenge && chapters.isEmpty()) WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR else null
                )
            } else null
            EyeDiscoveryResult(draft = draft, catalogSubUrl = catalogSubUrl, wasChallenge = isChallenge)
        }.getOrElse { EyeDiscoveryResult(null) }
    }

    // =========================================================================
    // TURBO IN-BROWSER SESSION BATCH EXTRACTOR ("que no dure mucho")
    // =========================================================================

    private class BatchChapterBridge(
        private val onItem: (index: Int, finalUrl: String, status: Int, htmlOrJson: String, isWebNovelApi: Boolean) -> Unit,
        private val onDone: () -> Unit
    ) {
        @JavascriptInterface
        fun onChapterPayload(index: Int, finalUrl: String, status: Int, body: String, isWebNovelApi: Boolean) {
            onItem(index, finalUrl, status, body, isWebNovelApi)
        }

        @JavascriptInterface
        fun onBatchComplete() {
            onDone()
        }
    }

    /**
     * Descarga y extrae decenas/cientos de capítulos usando UNA ÚNICA sesión Chromium autenticada
     * en el origen del libro mediante un pool concurrente de `fetch(..., { credentials: 'include' })`.
     * Hereda automáticamente `cf_clearance`, huella TLS, cookies de usuario y `_csrfToken`.
     * Devuelve los capítulos parseados por índice; los que requieran render JS completo quedan ausentes
     * para fallback puntual sin frenar al resto.
     */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    suspend fun batchExtractChaptersInBrowserSession(
        context: Context,
        originPageUrl: String,
        chapters: List<DiscoveredChapterLink>,
        adGuardEnabled: Boolean,
        concurrency: Int = 8,
        onChapterReady: (completed: Int, total: Int, latestTitle: String) -> Unit
    ): Map<Int, WebSeriesCrawler.CrawledChapterNovelResult> {
        if (chapters.isEmpty()) return emptyMap()
        val platform = KuroNovelParsers.detectPlatform(originPageUrl)
        val effectiveConc = when (platform) {
            KuroNovelPlatform.AO3, KuroNovelPlatform.FANFICTION, KuroNovelPlatform.FICTIONPRESS -> concurrency.coerceIn(2, 4)
            else -> concurrency.coerceIn(3, 24)
        }.coerceAtMost(chapters.size)

        val outMap = ConcurrentHashMap<Int, WebSeriesCrawler.CrawledChapterNovelResult>()
        val doneCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val total = chapters.size
        val webNovelBookId = if (platform == KuroNovelPlatform.WEBNOVEL) {
            KuroNovelParsers.extractWebNovelBookId(originPageUrl).orEmpty()
        } else ""

        // Total timeout scales smoothly: min 90s, up to ~2.5s per chapter for very large books
        val timeoutMs = maxOf(90_000L, (total.toLong() * 2_200L).coerceAtMost(600_000L))

        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(context, allowImages = false)
                    val webView = attached.webView
                    var destroyed = false
                    var finished = false
                    var started = false
                    var generation = 0
                    var pollRunnable: Runnable? = null

                    fun cleanup() {
                        if (destroyed) return
                        destroyed = true
                        pollRunnable?.let { webView.removeCallbacks(it) }
                        pollRunnable = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }

                    fun finishBatch() {
                        if (finished) return
                        finished = true
                        cleanup()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    cont.invokeOnCancellation {
                        webView.post { cleanup() }
                    }

                    webView.addJavascriptInterface(
                        BatchChapterBridge(
                            onItem = { idx, finalUrl, status, body, isWebNovelApi ->
                                val link = chapters.getOrNull(idx)
                                if (link != null && status in 200..299 && body.isNotBlank() && !WebSeriesCrawler.isCloudflareChallengeText(body)) {
                                    val parsed = parseFetchedPayloadToChapter(
                                        link = link,
                                        finalUrl = finalUrl.ifBlank { link.url },
                                        body = body,
                                        isWebNovelApi = isWebNovelApi
                                    )
                                    if (parsed != null) {
                                        outMap[idx] = parsed
                                    }
                                }
                                val done = doneCounter.incrementAndGet()
                                onChapterReady(done, total, link?.title.orEmpty())
                            },
                            onDone = {
                                webView.post { finishBatch() }
                            }
                        ),
                        "__kuroBatchBridge"
                    )

                    val reqsJson = JSONArray().apply {
                        chapters.forEachIndexed { idx, ch ->
                            put(
                                JSONObject().apply {
                                    put("idx", idx)
                                    put("url", ch.url)
                                    put("wnChId", KuroNovelParsers.extractWebNovelChapterId(ch.url).orEmpty())
                                    put("wpPartId", KuroNovelParsers.extractWattpadPartId(ch.url).orEmpty())
                                }
                            )
                        }
                    }.toString()

                    fun launchInPagePool() {
                        if (started || destroyed || finished) return
                        started = true
                        val jsPool = """
                            (async function(items, conc, wnBookId, isWattpad) {
                              function getCookie(n) {
                                var ps = (document.cookie || '').split(';');
                                for (var i = 0; i < ps.length; i++) {
                                  var p = ps[i].trim();
                                  if (p.indexOf(n + '=') === 0) return decodeURIComponent(p.substring(n.length + 1));
                                }
                                return '';
                              }
                              var csrf = wnBookId ? (getCookie('_csrfToken') || getCookie('csrfToken')) : '';
                              if (wnBookId && !csrf) {
                                var mCs = (document.documentElement.innerHTML || '').match(/(?:_csrfToken|csrfToken)["']?\s*[:=]\s*["']([a-zA-Z0-9_-]{8,})["']/);
                                if (mCs) csrf = mCs[1];
                              }
                              var cursor = 0;
                              async function fetchTextSafe(u, extraHdrs) {
                                try {
                                  var r = await fetch(u, { credentials: 'include', headers: extraHdrs || {} });
                                  var txt = await r.text();
                                  return { ok: r.ok, status: r.status, url: r.url || u, text: txt, nextPage: r.headers.get('x-next-page') || '' };
                                } catch (e) {
                                  return { ok: false, status: 0, url: u, text: '', nextPage: '' };
                                }
                              }
                              async function processOne(it) {
                                // 1. WebNovel PCM getChapterContent API inside authenticated session
                                if (wnBookId && it.wnChId && csrf) {
                                  var apiU = '/go/pcm/chapter/getChapterContent?_csrfToken=' + encodeURIComponent(csrf) + '&bookId=' + encodeURIComponent(wnBookId) + '&chapterId=' + encodeURIComponent(it.wnChId);
                                  var apiRes = await fetchTextSafe(apiU, { 'X-Requested-With': 'XMLHttpRequest', 'Accept': 'application/json' });
                                  if (apiRes.ok && apiRes.text && apiRes.text.indexOf('chapterInfo') !== -1) {
                                    window.__kuroBatchBridge && window.__kuroBatchBridge.onChapterPayload(it.idx, it.url, apiRes.status, apiRes.text, true);
                                    return;
                                  }
                                }
                                // 2. Wattpad multi-page storytext API inside authenticated session
                                if (isWattpad && it.wpPartId) {
                                  var combined = '';
                                  for (var pg = 1; pg <= 10; pg++) {
                                    var wpU = '/apiv2/storytext?id=' + encodeURIComponent(it.wpPartId) + (pg > 1 ? '&page=' + pg : '');
                                    var wRes = await fetchTextSafe(wpU, {});
                                    if (!wRes.ok || !wRes.text) break;
                                    combined += wRes.text + '\n';
                                    if (!wRes.nextPage || wRes.nextPage === '0') break;
                                  }
                                  if (combined.length > 20) {
                                    window.__kuroBatchBridge && window.__kuroBatchBridge.onChapterPayload(it.idx, it.url, 200, combined, false);
                                    return;
                                  }
                                }
                                // 3. Standard authenticated same-origin HTML fetch (handles 429 gentle backoff)
                                var res = await fetchTextSafe(it.url, {});
                                if (res.status === 429) {
                                  await new Promise(function(r) { setTimeout(r, 1500); });
                                  res = await fetchTextSafe(it.url, {});
                                }
                                window.__kuroBatchBridge && window.__kuroBatchBridge.onChapterPayload(it.idx, res.url, res.status, res.text, false);
                              }
                              async function worker() {
                                while (cursor < items.length) {
                                  var nextIdx = cursor++;
                                  await processOne(items[nextIdx]);
                                }
                              }
                              var workers = [];
                              for (var w = 0; w < Math.min(conc, items.length); w++) workers.push(worker());
                              await Promise.all(workers);
                              window.__kuroBatchBridge && window.__kuroBatchBridge.onBatchComplete();
                            })($reqsJson, $effectiveConc, ${JSONObject.quote(webNovelBookId)}, ${platform == KuroNovelPlatform.WATTPAD});
                        """.trimIndent()
                        webView.evaluateJavascript(jsPool, null)
                    }

                    val probeJs = """
                        (function() {
                          var t = document.body ? (document.body.innerText || '').toLowerCase() : '';
                          if (t.indexOf('just a moment') !== -1 || t.indexOf('checking your browser') !== -1) return 'CHALLENGE';
                          return document.readyState === 'complete' ? 'READY' : 'WAIT';
                        })();
                    """.trimIndent()

                    fun pollReady(activeGen: Int, attempt: Int) {
                        if (destroyed || finished || started || activeGen != generation) return
                        webView.evaluateJavascript(probeJs) { status ->
                            if (destroyed || finished || started || activeGen != generation) return@evaluateJavascript
                            if (status?.contains("CHALLENGE") == true && attempt < 24) {
                                val nextR = Runnable { pollReady(activeGen, attempt + 1) }
                                pollRunnable = nextR
                                webView.postDelayed(nextR, 350L)
                            } else if (status?.contains("READY") == true || attempt >= 18) {
                                launchInPagePool()
                            } else {
                                val nextR = Runnable { pollReady(activeGen, attempt + 1) }
                                pollRunnable = nextR
                                webView.postDelayed(nextR, 200L)
                            }
                        }
                    }

                    webView.webChromeClient = WebChromeClient()
                    webView.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(
                view: android.webkit.WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                runCatching {
                    view?.stopLoading()
                    (view?.parent as? android.view.ViewGroup)?.removeView(view)
                    view?.destroy()
                }
                return true
            }
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase(Locale.ROOT) ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (destroyed || finished) return
                            generation++
                            val activeGen = generation
                            pollRunnable?.let { view?.removeCallbacks(it) }
                            val r = Runnable { pollReady(activeGen, 0) }
                            pollRunnable = r
                            view?.postDelayed(r, 150L)
                        }
                    }
                    webView.loadUrl(originPageUrl)
                }
            }
        }
        return outMap
    }

    internal fun parseFetchedPayloadToChapter(
        link: DiscoveredChapterLink,
        finalUrl: String,
        body: String,
        isWebNovelApi: Boolean
    ): WebSeriesCrawler.CrawledChapterNovelResult? {
        if (isWebNovelApi) {
            return KuroNovelParsers.parseWebNovelChapterContentApiJson(body, link.index, link.title)
        }
        val platform = KuroNovelParsers.detectPlatform(finalUrl)
        if (platform == KuroNovelPlatform.WEBNOVEL) {
            KuroNovelParsers.parseWebNovelChapterHtmlOrNextData(body, link.index, link.title, finalUrl)?.let { return it }
            val lowerWn = body.lowercase(Locale.ROOT)
            if (lowerWn.contains("j_locked") || lowerWn.contains("lock-tip") || lowerWn.contains("cha-pay")) {
                return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP bloqueado en WebNovel.")
            }
            return null
        }
        if (platform == KuroNovelPlatform.WATTPAD) {
            val lower = body.lowercase(Locale.ROOT)
            if (lower.contains("coin-wall") || lower.contains("paid-story-badge") || lower.contains("part-locked")) {
                return WebSeriesCrawler.CrawledChapterNovelResult(null, "LOCKED:Capítulo de pago en Wattpad.")
            }
            if (!body.contains("<html", ignoreCase = true) && !body.contains("<body", ignoreCase = true)) {
                val wpCh = KuroNovelParsers.buildChapterFromRawHtmlFragment(
                    fragmentHtml = body,
                    chapterIndex = link.index,
                    chapterTitle = link.title,
                    minWords = 12,
                    baseUrl = finalUrl
                )
                if (wpCh != null) return WebSeriesCrawler.CrawledChapterNovelResult(chapter = wpCh)
            }
        }
        val pageTitle = KuroNovelParsers.extractRegexText(body, """<h[12][^>]*>(.*?)</h[12]>""")
            .ifBlank { KuroNovelParsers.extractTitleTag(body) }
        val frag = KuroNovelParsers.extractReadableNovelFragment(body) ?: return null
        val ch = KuroNovelParsers.buildChapterFromRawHtmlFragment(
            fragmentHtml = frag,
            chapterIndex = link.index,
            chapterTitle = link.title.ifBlank { pageTitle.ifBlank { "Capítulo ${link.index}" } },
            minWords = if (platform == KuroNovelPlatform.AO3) 5 else 20,
            baseUrl = finalUrl
        ) ?: return null
        return WebSeriesCrawler.CrawledChapterNovelResult(chapter = ch)
    }
}
