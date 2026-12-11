package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.text.Html
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.DiscoveredChapterStatus
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.ExtractedWebImage
import com.example.data.model.StagedWebChapter
import com.example.data.model.WebSeriesCrawlDraft
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.zip.GZIPInputStream
import kotlin.coroutines.resume

object WebSeriesCrawler {

    fun normalizeChapterUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().substringBefore('#')
        if (trimmed.isBlank()) return ""
        return runCatching {
            val uri = URI(trimmed)
            val scheme = (uri.scheme ?: "https").lowercase()
            val host = (uri.host ?: "").lowercase()
            val port = if ((scheme == "http" && uri.port == 80) || (scheme == "https" && uri.port == 443) || uri.port == -1) "" else ":${uri.port}"
            val rawPath = uri.rawPath.orEmpty()
            val normPath = when {
                rawPath.isBlank() -> "/"
                rawPath.length > 1 && rawPath.endsWith("/") -> rawPath.dropLast(1)
                else -> rawPath
            }
            val cleanQuery = uri.rawQuery?.split('&')
                ?.filter { param ->
                    val k = param.substringBefore('=').lowercase()
                    k.isNotBlank() && !k.startsWith("utm_") && k != "fbclid" && k != "gclid"
                }
                ?.joinToString("&")
                ?.takeIf { it.isNotBlank() }
            if (host.isBlank()) trimmed else buildString {
                append(scheme).append("://").append(host).append(port).append(normPath)
                if (cleanQuery != null) append('?').append(cleanQuery)
            }
        }.getOrElse {
            trimmed.trimEnd('/')
        }
    }

    val CHAPTER_DISCOVERY_JS = """
        (function() {
          try {
            var curUrl = window.location.href || '';
            var host = (window.location.hostname || '').toLowerCase();
            var siteName = host.replace(/^www\./, '');
            var title = (document.title || '').trim();
            var author = '';
            var summary = '';
            var ao3WorkId = '';
            var suggestedType = 'NOVEL';
            var warning = '';
            var items = [];
            var seenUrl = {};

            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0 || u.indexOf('#') === 0) return '';
              try { return new URL(u, curUrl).href.split('#')[0]; } catch (e) { return ''; }
            }

            function textOf(sel) {
              var el = document.querySelector(sel);
              return el ? (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim() : '';
            }

            function addChapter(cTitle, cUrl, locked, lockReason) {
              var u = absUrl(cUrl);
              if (!u || seenUrl[u]) return;
              seenUrl[u] = true;
              items.push({
                title: (cTitle || '').replace(/\s+/g, ' ').trim().slice(0, 120),
                url: u,
                locked: !!locked,
                lockReason: lockReason || ''
              });
            }

            // 1. AO3 detection
            if (host.indexOf('archiveofourown.org') !== -1) {
              siteName = 'AO3';
              suggestedType = 'NOVEL';
              var wm = curUrl.match(/\/works\/(\d+)/);
              if (wm) ao3WorkId = wm[1];
              title = textOf('.preface h2.title') || textOf('h2.title') || title;
              author = textOf('.preface h3.byline a[rel="author"]') || textOf('.byline a') || 'AO3';
              summary = textOf('.summary .userstuff') || '';
              var selOpts = document.querySelectorAll('#chapter_index select option, select#selected_id option');
              if (selOpts.length > 0 && ao3WorkId) {
                for (var i = 0; i < selOpts.length; i++) {
                  var opt = selOpts[i];
                  var cid = (opt.value || '').trim();
                  if (/^\d+$/.test(cid)) {
                    addChapter(opt.textContent || ('Capítulo ' + (i + 1)), 'https://archiveofourown.org/works/' + ao3WorkId + '/chapters/' + cid, false, '');
                  }
                }
              }
              if (items.length === 0) {
                var navOpts = document.querySelectorAll('a[href*="/works/"][href*="/chapters/"]');
                for (var j = 0; j < navOpts.length; j++) {
                  var href = navOpts[j].getAttribute('href');
                  if (href && /\/works\/\d+\/chapters\/\d+/.test(href)) {
                    addChapter(navOpts[j].textContent || ('Capítulo ' + (items.length + 1)), href, false, '');
                  }
                }
              }
            }
            // 2. Wattpad detection
            else if (host.indexOf('wattpad.com') !== -1) {
              siteName = 'Wattpad';
              suggestedType = 'NOVEL';
              title = textOf('.story-info__title, .story-title h1, h1') || title;
              author = textOf('.author-info__username a, a[href*="/user/"]') || 'Wattpad';
              summary = textOf('.description-text, pre.description') || '';
              var isPaidStory = !!document.querySelector('.paid-story-badge, [data-testid="paid-story"]');
              var wpLinks = document.querySelectorAll('.table-of-contents a[href], .story-parts a[href], ul.table-of-contents li a[href], a[href*="wattpad.com/"]');
              for (var w = 0; w < wpLinks.length; w++) {
                var a = wpLinks[w];
                var h = absUrl(a.getAttribute('href'));
                if (!h) continue;
                // Wattpad part URLs have numeric part ID right after domain: wattpad.com/123456789-slug
                if (/wattpad\.com\/\d{5,}/.test(h)) {
                  var locked = isPaidStory || !!a.querySelector('.icon-lock, .paid-icon, [data-testid="lock-icon"]') || a.className.indexOf('locked') !== -1;
                  addChapter(a.innerText || a.textContent || ('Parte ' + (items.length + 1)), h, locked, locked ? 'Capítulo de pago en Wattpad' : '');
                }
              }
              if (items.length === 0) {
                var wpDropdown = document.querySelectorAll('.part-navigation-list a[href], #parts-container-new a[href]');
                for (var wd = 0; wd < wpDropdown.length; wd++) {
                  var wh = absUrl(wpDropdown[wd].getAttribute('href'));
                  if (/wattpad\.com\/\d{5,}/.test(wh)) {
                    addChapter(wpDropdown[wd].innerText || ('Parte ' + (items.length + 1)), wh, isPaidStory, isPaidStory ? 'De pago' : '');
                  }
                }
              }
            }
            // 3. Webnovel detection
            else if (host.indexOf('webnovel.com') !== -1) {
              siteName = 'Webnovel';
              suggestedType = 'NOVEL';
              title = textOf('h1.pt4, .det-info h2, h1') || title;
              author = textOf('a[href*="/profile/"]') || 'Webnovel';
              var wnLinks = document.querySelectorAll('a[href*="/book/"]');
              for (var n = 0; n < wnLinks.length; n++) {
                var wa = wnLinks[n];
                var wh2 = absUrl(wa.getAttribute('href'));
                if (!wh2) continue;
                var segs = new URL(wh2).pathname.split('/').filter(Boolean);
                if (segs.length >= 3 && segs[0] === 'book') {
                  var wLocked = !!wa.querySelector('svg[class*="lock"], .icon-lock, .g_lock, ._lock') || /vip|lock|coin/i.test(wa.className + ' ' + (wa.parentElement ? wa.parentElement.className : ''));
                  addChapter(wa.innerText || wa.textContent || ('Capítulo ' + (items.length + 1)), wh2, wLocked, wLocked ? 'Capítulo VIP / bloqueado' : '');
                }
              }
            }

            // 4. Generic chapter <select> or chapter link cluster (Works for Novels & Manga readers!)
            if (items.length < 2) {
              var bigImgs = 0;
              var allImgs = document.querySelectorAll('img');
              for (var ig = 0; ig < allImgs.length; ig++) {
                var r = allImgs[ig].getBoundingClientRect();
                if (r.width >= 300 || r.height >= 300) bigImgs++;
              }
              if (/manga|comic|webtoon|manhwa|manhua|scan|lectormanga|mangadex|webtoons/i.test(host + ' ' + curUrl) || bigImgs >= 3) {
                suggestedType = 'MANGA';
              }

              // Check <select> chapter dropdowns
              var selects = document.querySelectorAll('select');
              for (var s = 0; s < selects.length; s++) {
                var selEl = selects[s];
                var opts = selEl.querySelectorAll('option');
                if (opts.length < 2) continue;
                var selectCandidates = [];
                for (var o = 0; o < opts.length; o++) {
                  var op = opts[o];
                  var val = (op.value || '').trim();
                  var dUrl = op.getAttribute('data-url') || op.getAttribute('data-href') || '';
                  var target = dUrl || (val.indexOf('http') === 0 || val.indexOf('/') === 0 ? val : '');
                  if (target) {
                    selectCandidates.push({ t: op.textContent || ('Cap. ' + (o + 1)), u: absUrl(target) });
                  }
                }
                if (selectCandidates.length >= 2) {
                  for (var sc = 0; sc < selectCandidates.length; sc++) {
                    addChapter(selectCandidates[sc].t, selectCandidates[sc].u, false, '');
                  }
                  break;
                }
              }
            }

            if (items.length < 2) {
              // Cluster same-origin <a> links that look like chapter lists
              var curOrigin = window.location.origin;
              var anchors = document.querySelectorAll('a[href]');
              var chapPattern = /(chapter|capitulo|cap[-_\/]?|ch[-_\/]?|ep[-_\/]?|episode|parte|part|tomo|vol|reader|read)/i;
              var candidates = [];
              var candSeen = {};
              for (var aIdx = 0; aIdx < anchors.length; aIdx++) {
                var anc = anchors[aIdx];
                var href2 = absUrl(anc.getAttribute('href'));
                if (!href2 || candSeen[href2]) continue;
                if (href2.indexOf(curOrigin) !== 0) continue;
                var label = (anc.innerText || anc.textContent || '').replace(/\s+/g, ' ').trim();
                if (!label || label.length > 100) continue;
                if (chapPattern.test(href2) || /^(cap|ch|ep|#|capitulo|chapter|parte|\d+)/i.test(label)) {
                  candSeen[href2] = true;
                  var isLk = !!anc.querySelector('[class*="lock"], svg[class*="lock"]') || /lock|vip|premium/i.test(anc.className);
                  candidates.push({ title: label, url: href2, locked: isLk });
                }
              }
              if (candidates.length >= 2) {
                for (var ci = 0; ci < candidates.length; ci++) {
                  addChapter(candidates[ci].title, candidates[ci].url, candidates[ci].locked, candidates[ci].locked ? 'Bloqueado' : '');
                }
              }
            }

            // Detect if list appears to be newest-first (descending chapter numbers) and preserve or let user toggle
            if (items.length >= 2) {
              var firstNumMatch = items[0].title.match(/(\d+)/);
              var lastNumMatch = items[items.length - 1].title.match(/(\d+)/);
              if (firstNumMatch && lastNumMatch) {
                var n1 = parseInt(firstNumMatch[1], 10);
                var n2 = parseInt(lastNumMatch[1], 10);
                if (n1 > n2 && n1 - n2 >= 1) {
                  items.reverse();
                }
              }
            }

            // 5. Detect next TOC pagination link if index spans multiple pages
            var nextPageUrl = '';
            var nextSelectors = 'a[rel="next"], link[rel="next"], .pagination a.next, a.next_page, li.next > a, a[aria-label*="Next" i], a[aria-label*="Siguiente" i]';
            var nextEl = document.querySelector(nextSelectors);
            if (nextEl) {
              var candNext = absUrl(nextEl.getAttribute('href'));
              if (candNext && candNext !== curUrl) nextPageUrl = candNext;
            }
            if (!nextPageUrl) {
              var allNextLinks = document.querySelectorAll('.pagination a[href], .pager a[href], nav a[href]');
              for (var nl = 0; nl < allNextLinks.length; nl++) {
                var nt = (allNextLinks[nl].innerText || allNextLinks[nl].textContent || '').replace(/\s+/g, ' ').trim();
                if (/^(next|siguiente|›|»|>|siguiente página|next page)$/i.test(nt)) {
                  var nu = absUrl(allNextLinks[nl].getAttribute('href'));
                  if (nu && nu !== curUrl) { nextPageUrl = nu; break; }
                }
              }
            }

            if (items.length === 0) {
              warning = 'No se detectó un índice de capítulos en esta URL. Navega a la ficha/índice de la obra o a una página con selector de capítulos.';
            }

            return JSON.stringify({
              sourceUrl: curUrl,
              siteName: siteName,
              seriesTitle: title.slice(0, 120),
              author: author.slice(0, 80),
              summary: summary.slice(0, 400),
              ao3WorkId: ao3WorkId,
              suggestedType: suggestedType,
              warning: warning,
              nextPageUrl: nextPageUrl,
              chapters: items
            });
          } catch (e) {
            return JSON.stringify({
              sourceUrl: window.location.href || '',
              siteName: 'Web',
              seriesTitle: document.title || '',
              author: '',
              summary: '',
              ao3WorkId: '',
              suggestedType: 'NOVEL',
              warning: 'No se pudo analizar la estructura de capítulos de esta página.',
              nextPageUrl: '',
              chapters: []
            });
          }
        })();
    """.trimIndent()

    fun parseDiscoveredChaptersJson(
        raw: String?,
        fallbackUrl: String,
        fallbackTitle: String
    ): WebSeriesCrawlDraft? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return runCatching {
            val unwrapped = when (val tok = JSONTokener(raw).nextValue()) {
                is String -> tok
                is JSONObject -> tok.toString()
                else -> raw
            }
            val obj = JSONObject(unwrapped)
            val sourceUrl = obj.optString("sourceUrl", fallbackUrl).ifBlank { fallbackUrl }
            val siteName = obj.optString("siteName", "Web")
            val seriesTitle = obj.optString("seriesTitle", fallbackTitle).ifBlank { fallbackTitle.ifBlank { "Obra Web" } }
            val author = obj.optString("author", siteName).ifBlank { siteName }
            val summary = obj.optString("summary", "")
            val ao3WorkId = obj.optString("ao3WorkId", "").takeIf { it.isNotBlank() }
            val typeStr = obj.optString("suggestedType", "NOVEL")
            val suggestedType = if (typeStr.equals("MANGA", true)) CrawlTargetType.MANGA else CrawlTargetType.NOVEL
            val warning = obj.optString("warning", "").takeIf { it.isNotBlank() }
            val nextPageUrl = obj.optString("nextPageUrl", "").takeIf { it.isNotBlank() }

            val arr = obj.optJSONArray("chapters")
            val seenCanonical = linkedSetOf<String>()
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val url = item.optString("url").trim()
                        if (url.isBlank()) continue
                        val canonical = normalizeChapterUrl(url).ifBlank { url }
                        if (!seenCanonical.add(canonical)) continue
                        val isLocked = item.optBoolean("locked", false)
                        val order = size + 1
                        add(
                            DiscoveredChapterLink(
                                id = canonical,
                                index = order,
                                title = item.optString("title", "Capítulo $order").ifBlank { "Capítulo $order" },
                                url = url,
                                canonicalUrl = canonical,
                                discoveryOrder = order,
                                isLocked = isLocked,
                                lockReason = item.optString("lockReason", ""),
                                selected = !isLocked,
                                status = if (isLocked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                            )
                        )
                    }
                }
            }

            WebSeriesCrawlDraft(
                sourceUrl = sourceUrl,
                siteName = siteName,
                seriesTitle = seriesTitle,
                author = author,
                summary = summary,
                ao3WorkId = ao3WorkId,
                suggestedType = suggestedType,
                warningMessage = warning,
                chapters = list,
                nextPageUrl = nextPageUrl
            )
        }.getOrNull()
    }

    data class CrawledChapterNovelResult(
        val chapter: ExtractedNovelChapter?,
        val skippedReason: String? = null
    )

    data class CrawledChapterMangaResult(
        val stagedChapter: StagedWebChapter?,
        val skippedReason: String? = null
    )

    suspend fun discoverChaptersFromUrlOffscreen(
        context: Context,
        url: String,
        adGuardEnabled: Boolean
    ): WebSeriesCrawlDraft? {
        val raw = runOffscreenScriptWithRetry(
            context = context,
            targetUrl = url,
            script = CHAPTER_DISCOVERY_JS,
            adGuardEnabled = adGuardEnabled
        ) ?: return null
        return parseDiscoveredChaptersJson(raw, url, "")
    }

    /**
     * HTTP/API-first fast extractor for Wattpad, AO3, and clean HTML novel chapters.
     * Falls back to offscreen WebView only when JS rendering or challenge solving is required.
     */
    suspend fun extractSingleNovelChapterFast(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean
    ): CrawledChapterNovelResult {
        if (chapterLink.isLocked) {
            return CrawledChapterNovelResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }

        val fastAttempt = withContext(Dispatchers.IO) {
            runCatching { tryExtractNovelViaHttp(chapterLink) }.getOrNull()
        }
        if (fastAttempt != null) {
            // If fast path produced valid content OR confirmed a paywall/VIP lock, return immediately
            if (fastAttempt.chapter != null || fastAttempt.skippedReason?.startsWith("LOCKED:") == true) {
                val cleanReason = fastAttempt.skippedReason?.removePrefix("LOCKED:")
                return fastAttempt.copy(skippedReason = cleanReason)
            }
        }

        KuroDiagnostics.record(
            operation = "novel_extract",
            stage = "WEBVIEW_FALLBACK",
            message = "Usando fallback WebView para ${KuroDiagnostics.sanitizeUrl(chapterLink.url)}"
        )
        return extractSingleNovelChapterOffscreen(context, chapterLink, adGuardEnabled)
    }

    private fun tryExtractNovelViaHttp(chapterLink: DiscoveredChapterLink): CrawledChapterNovelResult? {
        val url = chapterLink.url.trim()
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")

        // 1. Wattpad API fast path (wattpad.com/<partId>-... or /story/.../part/<partId>)
        if (host.contains("wattpad.com")) {
            val partMatch = Regex("""wattpad\.com/(?:story/\d+/part/)?(\d{5,})""", RegexOption.IGNORE_CASE).find(url)
            val partId = partMatch?.groupValues?.getOrNull(1)
            if (!partId.isNullOrBlank()) {
                // Quick check part metadata if available to confirm paywall status cleanly
                val metaJson = httpGetText(
                    "https://www.wattpad.com/api/v3/parts/$partId?fields=id,title,isPaywalled,text_url",
                    cookies = cookies,
                    referer = url
                )
                var resolvedTitle = chapterLink.title
                if (!metaJson.isNullOrBlank()) {
                    val metaObj = runCatching { JSONObject(metaJson) }.getOrNull()
                    if (metaObj != null) {
                        if (metaObj.optBoolean("isPaywalled", false)) {
                            return CrawledChapterNovelResult(null, "LOCKED:Este capítulo de Wattpad es de pago o requiere autorización de cuenta.")
                        }
                        val apiTitle = metaObj.optString("title", "").trim()
                        if (apiTitle.isNotBlank() && (resolvedTitle.isBlank() || resolvedTitle.startsWith("Parte"))) {
                            resolvedTitle = apiTitle
                        }
                    }
                }
                val storyHtml = httpGetText(
                    "https://www.wattpad.com/apiv2/storytext?id=$partId",
                    cookies = cookies,
                    referer = url
                )
                if (!storyHtml.isNullOrBlank()) {
                    val lower = storyHtml.lowercase()
                    if (lower.contains("coin-wall") || lower.contains("paid-story-badge") || lower.contains("part-locked")) {
                        return CrawledChapterNovelResult(null, "LOCKED:Capítulo de pago bloqueado en Wattpad.")
                    }
                    val parsed = buildChapterFromRawHtmlFragment(
                        fragmentHtml = storyHtml,
                        chapterIndex = chapterLink.index,
                        chapterTitle = resolvedTitle.ifBlank { "Parte ${chapterLink.index}" },
                        minWords = 12
                    )
                    if (parsed != null) {
                        return CrawledChapterNovelResult(chapter = parsed)
                    }
                }
            }
        }

        // 2. Direct HTML fast path (AO3 & clean SSR novel sites)
        val extraCookie = if (host.contains("archiveofourown.org") && !cookies.contains("view_adult=true")) {
            listOf(cookies, "view_adult=true").filter { it.isNotBlank() }.joinToString("; ")
        } else cookies

        val html = httpGetText(url, cookies = extraCookie, referer = url) ?: return null
        val lower = html.lowercase()
        if (lower.contains("cf-browser-verification") || lower.contains("checking your browser") ||
            lower.contains("just a moment...") || lower.contains("__cf_chl_")
        ) {
            return null // Fallback to interactive/offscreen WebView
        }
        if ((host.contains("webnovel.com") && (lower.contains("j_locked") || lower.contains("chapter-lock") || lower.contains("pay-box"))) ||
            (host.contains("wattpad.com") && (lower.contains("paid-story-badge") || lower.contains("coin-wall")))
        ) {
            return CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP o de pago en el sitio de origen.")
        }

        val pageTitle = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
            .orEmpty()

        val extractedFragment = when {
            host.contains("archiveofourown.org") -> extractAo3ChapterHtmlFragment(html)
            host.contains("wattpad.com") -> extractBalancedBlockByMarker(html, listOf("panel-reading", "part-content"))
            host.contains("webnovel.com") -> extractBalancedBlockByMarker(html, listOf("cha-words", "cha-content"))
            else -> extractGenericArticleHtmlFragment(html)
        } ?: return null

        val chapter = buildChapterFromRawHtmlFragment(
            fragmentHtml = extractedFragment,
            chapterIndex = chapterLink.index,
            chapterTitle = chapterLink.title.ifBlank { pageTitle.ifBlank { "Capítulo ${chapterLink.index}" } },
            minWords = 25
        ) ?: return null

        return CrawledChapterNovelResult(chapter = chapter)
    }

    private fun httpGetText(targetUrl: String, cookies: String, referer: String): String? {
        var current = targetUrl
        repeat(4) {
            val urlObj = URL(current)
            val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 12_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", settingsUserAgentFallback(null))
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Encoding", "gzip")
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    current = URL(urlObj, loc).toString()
                    return@repeat
                }
                if (code !in 200..299) return null
                val rawStream = conn.inputStream
                val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                    GZIPInputStream(rawStream)
                } else rawStream
                return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun extractAo3ChapterHtmlFragment(html: String): String? {
        val chaptersStart = html.indexOf("id=\"chapters\"", ignoreCase = true)
            .takeIf { it >= 0 } ?: html.indexOf("id='chapters'", ignoreCase = true)
        val scope = if (chaptersStart >= 0) html.substring(chaptersStart) else html
        return extractBalancedBlockByMarker(scope, listOf("userstuff module", "userstuff"))
    }

    private fun extractGenericArticleHtmlFragment(html: String): String? {
        extractBalancedBlockByMarker(
            html,
            listOf("chapter-content", "entry-content", "post-content", "story-text", "reading-content")
        )?.let { return it }

        val articleMatch = Regex("""<article\b[^>]*>(.*?)</article>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
        if (!articleMatch.isNullOrBlank() && articleMatch.length > 180) return articleMatch

        val mainMatch = Regex("""<main\b[^>]*>(.*?)</main>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
        if (!mainMatch.isNullOrBlank() && mainMatch.length > 180) return mainMatch

        // Fallback: concatenate <p> tags with meaningful length
        val pMatches = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { it.value }
            .filter { it.length > 35 }
            .toList()
        return if (pMatches.size >= 4) pMatches.joinToString("\n") else null
    }

    private fun extractBalancedBlockByMarker(html: String, markers: List<String>): String? {
        for (marker in markers) {
            val idx = html.indexOf(marker, ignoreCase = true)
            if (idx < 0) continue
            val tagOpen = html.lastIndexOf('<', idx)
            if (tagOpen < 0) continue
            val gt = html.indexOf('>', tagOpen)
            if (gt < 0) continue
            val tagName = html.substring(tagOpen + 1, gt).trim().substringBefore(' ').lowercase()
            if (tagName.isBlank() || tagName.startsWith("/")) continue
            val openTag = "<$tagName"
            val closeTag = "</$tagName>"
            var depth = 1
            var cursor = gt + 1
            while (depth > 0 && cursor < html.length) {
                val nextOpen = html.indexOf(openTag, cursor, ignoreCase = true)
                val nextClose = html.indexOf(closeTag, cursor, ignoreCase = true)
                if (nextClose < 0) break
                if (nextOpen in 0 until nextClose) {
                    depth++
                    cursor = nextOpen + openTag.length
                } else {
                    depth--
                    if (depth == 0) {
                        return html.substring(gt + 1, nextClose)
                    }
                    cursor = nextClose + closeTag.length
                }
            }
        }
        return null
    }

    private fun buildChapterFromRawHtmlFragment(
        fragmentHtml: String,
        chapterIndex: Int,
        chapterTitle: String,
        minWords: Int
    ): ExtractedNovelChapter? {
        if (fragmentHtml.isBlank()) return null
        val cleaned = fragmentHtml
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<noscript\b[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<(button|svg|iframe)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<span[^>]*class=["'][^"']*(comment|badge|num-comment|comment-marker)[^"']*["'][^>]*>.*?</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<h3[^>]*class=["']landmark[^"']*["'][^>]*>.*?</h3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")

        val plain = WebTextStorage.htmlToEditablePlainText(cleaned)
        val paragraphs = plain
            .split(Regex("\\n\\s*\\n+"))
            .map { it.trim() }
            .filter { it.isNotBlank() && !Regex("""^\d{1,4}$""").matches(it) }

        val joinedPlain = paragraphs.joinToString("\n\n")
        val words = joinedPlain.split(Regex("\\s+")).count { it.isNotBlank() }
        if (words < minWords) return null

        val cleanHtml = WebTextStorage.plainTextToHtmlBody(joinedPlain)
        return ExtractedNovelChapter(
            id = "crawl_fast_${chapterIndex}_${System.currentTimeMillis()}",
            chapterNumber = chapterIndex,
            title = chapterTitle.ifBlank { "Capítulo $chapterIndex" },
            htmlBody = cleanHtml,
            plainPreview = joinedPlain.take(260),
            wordCount = words,
            selected = true
        )
    }

    suspend fun extractSingleNovelChapterOffscreen(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean
    ): CrawledChapterNovelResult {
        if (chapterLink.isLocked) {
            return CrawledChapterNovelResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }
        val raw = runOffscreenScriptWithRetry(
            context = context,
            targetUrl = chapterLink.url,
            script = WebNovelExtractor.NOVEL_PAGE_SCANNER_JS,
            adGuardEnabled = adGuardEnabled
        ) ?: return CrawledChapterNovelResult(null, "Tiempo de espera agotado o error de carga")

        val draft = WebNovelExtractor.parseScannedNovelJson(raw, chapterLink.url, chapterLink.title)
            ?: return CrawledChapterNovelResult(null, "No se pudo leer el contenido HTML")

        if (draft.isProtectedOrLocked) {
            return CrawledChapterNovelResult(null, draft.protectionReason ?: "Contenido protegido/bloqueado")
        }

        val ch = draft.chapters.firstOrNull()
            ?: return CrawledChapterNovelResult(null, "Sin texto legible en este capítulo")

        return CrawledChapterNovelResult(
            chapter = ch.copy(
                id = "crawl_n_${chapterLink.index}_${System.currentTimeMillis()}",
                chapterNumber = chapterLink.index,
                title = chapterLink.title.ifBlank { ch.title }
            )
        )
    }

    private val offscreenWebViewSemaphore = kotlinx.coroutines.sync.Semaphore(3)

    /**
     * Ejecuta exactamente el mismo motor de captura que «Capturar Imágenes (Manga)»
     * en WebBrowserScreen (`WebPageImageScanner.PAGE_IMAGE_SCANNER_JS` + `parseScannedImagesJson`),
     * cargando cada enlace de capítulo en un WebView con JavaScript, cookies, AdGuard DNS y desplazamiento progresivo.
     */
    suspend fun extractSingleMangaChapterFast(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean
    ): CrawledChapterMangaResult {
        if (chapterLink.isLocked) {
            return CrawledChapterMangaResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }

        val t0 = android.os.SystemClock.elapsedRealtime()
        val result = offscreenWebViewSemaphore.let { sem ->
            var acquired = false
            try {
                sem.acquire()
                acquired = true
                extractSingleMangaChapterOffscreen(context, chapterLink, adGuardEnabled)
            } finally {
                if (acquired) sem.release()
            }
        }
        val elapsed = (android.os.SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
        com.example.data.system.AdaptiveResourceManager.recordNetworkOutcome(
            durationMs = elapsed,
            isRateLimited = result.skippedReason?.contains("429") == true ||
                result.skippedReason?.contains("límite", ignoreCase = true) == true,
            isSuccess = result.stagedChapter != null
        )
        return result
    }

    suspend fun extractSingleMangaChapterOffscreen(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean
    ): CrawledChapterMangaResult {
        if (chapterLink.isLocked) {
            return CrawledChapterMangaResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }
        KuroDiagnostics.record(
            operation = "manga_extract",
            stage = "WEBVIEW_UNIFIED_SCAN",
            message = "Escaneando capítulo ${chapterLink.index} con motor WebPageImageScanner: ${KuroDiagnostics.sanitizeUrl(chapterLink.url)}"
        )
        val raw = runOffscreenScriptWithRetry(
            context = context,
            targetUrl = chapterLink.url,
            script = WebPageImageScanner.PAGE_IMAGE_SCANNER_JS,
            adGuardEnabled = adGuardEnabled,
            allowImagesAndLazyScroll = true
        ) ?: return CrawledChapterMangaResult(null, "Tiempo de espera agotado o error de carga")

        val cookies = runCatching {
            CookieManager.getInstance().getCookie(chapterLink.url).orEmpty()
        }.getOrDefault("")

        val draft = WebPageImageScanner.parseScannedImagesJson(
            raw = raw,
            fallbackUrl = chapterLink.url,
            fallbackTitle = chapterLink.title,
            cookies = cookies
        )
        val capturedImages = draft?.images
            ?.filter { it.selected }
            ?.ifEmpty { draft.images }
            ?.mapIndexed { idx, img ->
                img.copy(
                    id = "cimg_${chapterLink.index}_$idx",
                    selected = true
                )
            }
            .orEmpty()

        if (draft == null || capturedImages.isEmpty()) {
            return CrawledChapterMangaResult(null, "No se detectaron imágenes válidas en el capítulo")
        }

        return CrawledChapterMangaResult(
            stagedChapter = StagedWebChapter(
                id = "crawl_m_${chapterLink.index}_${System.currentTimeMillis()}",
                chapterNumber = chapterLink.index,
                title = chapterLink.title.ifBlank { draft.pageTitle.ifBlank { "Capítulo ${chapterLink.index}" } },
                pageUrl = draft.pageUrl.ifBlank { chapterLink.url },
                userAgent = draft.userAgent.ifBlank { settingsUserAgentFallback(null) },
                cookies = cookies,
                images = capturedImages
            )
        )
    }

    private suspend fun runOffscreenScriptWithRetry(
        context: Context,
        targetUrl: String,
        script: String,
        adGuardEnabled: Boolean,
        allowImagesAndLazyScroll: Boolean = false
    ): String? {
        for (attempt in 0..1) {
            val res = runOffscreenScript(
                context = context,
                targetUrl = targetUrl,
                script = script,
                adGuardEnabled = adGuardEnabled,
                allowImagesAndLazyScroll = allowImagesAndLazyScroll
            )
            if (!res.isNullOrBlank() && res != "null") return res
        }
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun runOffscreenScript(
        context: Context,
        targetUrl: String,
        script: String,
        adGuardEnabled: Boolean,
        allowImagesAndLazyScroll: Boolean = false
    ): String? = withTimeoutOrNull(26_000L) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont: CancellableContinuation<String?> ->
                val webView = WebView(context)
                var finished = false
                var destroyed = false
                fun cleanup() {
                    if (destroyed) return
                    destroyed = true
                    runCatching {
                        webView.stopLoading()
                        webView.destroy()
                    }
                }

                cont.invokeOnCancellation {
                    webView.post { cleanup() }
                }

                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.setAcceptCookie(true)
                    cm.setAcceptThirdPartyCookies(webView, true)
                }

                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = allowImagesAndLazyScroll
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    userAgentString = settingsUserAgentFallback(this.userAgentString)
                }

                val readinessProbeJs = """
                    (function() {
                      var ready = document.readyState === 'complete';
                      var txtLen = document.body ? (document.body.innerText || '').trim().length : 0;
                      var imgLen = document.images ? document.images.length : 0;
                      var pLen = document.querySelectorAll('p, article, main, a[href]').length;
                      return (ready && (txtLen >= 90 || imgLen >= 2 || pLen >= 5)) ? 'READY' : 'WAIT';
                    })();
                """.trimIndent()

                val scrollNudgeJs = """
                    (function() {
                      try {
                        var sh = document.body ? document.body.scrollHeight : 0;
                        if (sh > 400) {
                          window.scrollTo(0, Math.round(sh * 0.4));
                          window.scrollTo(0, Math.round(sh * 0.8));
                          window.scrollTo(0, 0);
                        }
                      } catch (e) {}
                    })();
                """.trimIndent()

                fun pollReadinessAndExtract(attempt: Int) {
                    if (!cont.isActive || destroyed) {
                        cleanup()
                        return
                    }
                    webView.evaluateJavascript(readinessProbeJs) { probeResult ->
                        if (!cont.isActive || destroyed) {
                            cleanup()
                            return@evaluateJavascript
                        }
                        val isReady = probeResult?.contains("READY") == true
                        if (isReady || attempt >= 18) {
                            if (allowImagesAndLazyScroll) {
                                webView.evaluateJavascript(scrollNudgeJs, null)
                            }
                            val extractDelay = if (allowImagesAndLazyScroll) 520L else 180L
                            webView.postDelayed({
                                if (!cont.isActive || destroyed) {
                                    cleanup()
                                    return@postDelayed
                                }
                                webView.evaluateJavascript(script) { value ->
                                    cleanup()
                                    if (cont.isActive) cont.resume(value)
                                }
                            }, extractDelay)
                        } else {
                            webView.postDelayed({ pollReadinessAndExtract(attempt + 1) }, 240L)
                        }
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        if (!adGuardEnabled) return null
                        val host = request?.url?.host?.lowercase() ?: return null
                        return if (AdGuardDnsBlocker.isHostBlocked(host, true)) {
                            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        } else null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (finished) return
                        finished = true
                        view?.postDelayed({ pollReadinessAndExtract(0) }, 350L)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: android.webkit.WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !finished) {
                            finished = true
                            cleanup()
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                webView.loadUrl(targetUrl)
            }
        }
    }

    private fun settingsUserAgentFallback(current: String?): String =
        current?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
