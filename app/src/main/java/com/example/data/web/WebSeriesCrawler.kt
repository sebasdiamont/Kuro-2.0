package com.example.data.web

import android.annotation.SuppressLint
import android.content.Context
import android.text.Html
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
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
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.sync.withPermit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import kotlin.coroutines.resume

object WebSeriesCrawler {

    const val OFFSCREEN_SCRIPT_TIMEOUT_MS = 90_000L
    const val OFFSCREEN_BATCH_TIMEOUT_MS = 85_000L
    const val BLOB_RESOLUTION_TIMEOUT_MS = 20_000L
    const val CLOUDFLARE_ACTIONABLE_ERROR =
        "Protección anti-bot (Cloudflare) detectada. Abre esta URL primero en el navegador interno de Kuro, espera a que cargue completamente, y luego vuelve a intentar la descarga automática."

    private val semaphoreSwapLock = Any()

    @Volatile
    var configuredMaxConcurrency: Int = 4
        private set

    private var offscreenWebViewSemaphore = kotlinx.coroutines.sync.Semaphore(4)

    fun configureOffscreenConcurrency(maxConcurrent: Int) {
        val clamped = maxConcurrent.coerceIn(1, 6)
        synchronized(semaphoreSwapLock) {
            if (configuredMaxConcurrency != clamped) {
                configuredMaxConcurrency = clamped
                offscreenWebViewSemaphore = kotlinx.coroutines.sync.Semaphore(clamped)
            }
        }
    }

    private suspend inline fun <T> withOffscreenWebViewPermit(block: () -> T): T {
        val sem = synchronized(semaphoreSwapLock) { offscreenWebViewSemaphore }
        var acquired = false
        try {
            sem.acquire()
            acquired = true
            return block()
        } finally {
            if (acquired) sem.release()
        }
    }

    fun isCloudflareChallengeText(rawText: String?): Boolean {
        if (rawText.isNullOrBlank()) return false
        val lower = rawText.lowercase(java.util.Locale.ROOT)
        return lower.contains("cf-browser-verification") ||
            lower.contains("just a moment") ||
            lower.contains("__cf_chl_") ||
            lower.contains("checking your browser") ||
            lower.contains("challenge-platform") ||
            lower.contains("cf-challenge") ||
            lower.contains("enable javascript and cookies to continue") ||
            lower.contains("verify you are human") ||
            lower.contains("attention required! | cloudflare")
    }

    init {
        runCatching {
            System.setProperty("http.keepAlive", "true")
            System.setProperty("http.maxConnections", "256")
        }
    }

    private val crawlerHttpDispatcher = Dispatcher().apply {
        maxRequests = 256
        maxRequestsPerHost = 128
    }

    private val crawlerHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(crawlerHttpDispatcher)
            .connectionPool(ConnectionPool(96, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val hostCookieCache = ConcurrentHashMap<String, Pair<Long, String>>()

    private fun getCachedCookiesForUrl(urlStr: String): String {
        val hostKey = runCatching {
            val u = URI(urlStr)
            "${u.scheme ?: "https"}://${u.host.orEmpty()}".lowercase()
        }.getOrDefault(urlStr)
        val now = System.nanoTime() / 1_000_000L
        val cached = hostCookieCache[hostKey]
        if (cached != null && now - cached.first < 45_000L) {
            return cached.second
        }
        val fresh = HiddenWebViewHost.getCookiesForUrl(urlStr)
        hostCookieCache[hostKey] = now to fresh
        if (hostCookieCache.size > 64) {
            hostCookieCache.entries.removeIf { now - it.value.first > 45_000L }
        }
        return fresh
    }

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

    /**
     * Utilidades puras para ordenar capítulos manualmente, editar o elegir URLs
     * y conservar exactamente el orden decidido por el usuario antes de descargar.
     */
    fun moveChapterOrderUp(
        chapters: List<DiscoveredChapterLink>,
        canonicalUrl: String
    ): List<DiscoveredChapterLink> {
        val idx = chapters.indexOfFirst { it.canonicalUrl == canonicalUrl }
        if (idx <= 0) return chapters
        val mutable = chapters.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(idx - 1, item)
        return mutable
    }

    fun moveChapterOrderDown(
        chapters: List<DiscoveredChapterLink>,
        canonicalUrl: String
    ): List<DiscoveredChapterLink> {
        val idx = chapters.indexOfFirst { it.canonicalUrl == canonicalUrl }
        if (idx < 0 || idx >= chapters.lastIndex) return chapters
        val mutable = chapters.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(idx + 1, item)
        return mutable
    }

    fun updateChapterUrlInOrder(
        chapters: List<DiscoveredChapterLink>,
        selectedKeys: Set<String>,
        oldCanonicalUrl: String,
        newRawUrl: String
    ): Pair<List<DiscoveredChapterLink>, Set<String>> {
        val trimmed = newRawUrl.trim()
        if (trimmed.isBlank()) return chapters to selectedKeys
        val normalized = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val newCanonical = normalizeChapterUrl(normalized).ifBlank { normalized }
        if (newCanonical != oldCanonicalUrl && chapters.any { it.canonicalUrl == newCanonical }) {
            return chapters to selectedKeys
        }
        val updatedChapters = chapters.map { ch ->
            if (ch.canonicalUrl == oldCanonicalUrl) {
                ch.copy(
                    id = newCanonical,
                    url = normalized,
                    canonicalUrl = newCanonical
                )
            } else {
                ch
            }
        }
        val updatedSelection = if (oldCanonicalUrl in selectedKeys) {
            (selectedKeys - oldCanonicalUrl) + newCanonical
        } else {
            selectedKeys
        }
        return updatedChapters to updatedSelection
    }

    fun buildOrderedDownloadQueue(
        orderedChapters: List<DiscoveredChapterLink>,
        selectedKeys: Set<String>
    ): List<DiscoveredChapterLink> =
        orderedChapters
            .filter { !it.isLocked && it.canonicalUrl in selectedKeys && it.url.isNotBlank() }
            .mapIndexed { idx, ch -> ch.copy(index = idx + 1) }

    private val CHAPTER_NUM_TITLE_RE = Regex(
        """(?:cap[ií]tulo|chapter|chap\.?|cap\.?|ch\.?|ep\.?|episode|parte|part|#)\s*(\d+(?:[.,]\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val CHAPTER_VOL_NUM_RE = Regex(
        """(?:vol(?:ume)?|tomo|t\.?)\s*(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val CHAPTER_LEADING_NUM_RE = Regex("""^\s*(\d+(?:[.,]\d+)?)(?:\b|[-:.])""")
    private val CHAPTER_URL_NUM_RE = Regex(
        """(?:cap(?:itulo)?|chapter|chap|ch|ep|episode|parte|part)?[-_/]*(\d+(?:[._-]\d+)?)/?(?:\?.*)?$""",
        RegexOption.IGNORE_CASE
    )

    internal fun extractNaturalChapterSortKey(title: String, url: String): Pair<Double, Double>? {
        val vol = CHAPTER_VOL_NUM_RE.find(title)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val titleNumRaw = CHAPTER_NUM_TITLE_RE.find(title)?.groupValues?.getOrNull(1)
            ?: CHAPTER_LEADING_NUM_RE.find(title)?.groupValues?.getOrNull(1)
        val titleNum = titleNumRaw?.replace(',', '.')?.toDoubleOrNull()
        if (titleNum != null) return vol to titleNum

        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault(url)
        val urlMatch = CHAPTER_URL_NUM_RE.find(path)?.groupValues?.getOrNull(1)
        val urlNum = urlMatch?.replace('_', '.')?.replace('-', '.')?.toDoubleOrNull()
        return urlNum?.let { vol to it }
    }

    /**
     * Ordena capítulos numéricamente (1, 2, ..., 10 en lugar de 1, 10, 2 o descendente N..1)
     * cuando la lista contiene numeración reconocible y está desordenada o invertida.
     */
    fun sortChaptersNaturally(chapters: List<DiscoveredChapterLink>): List<DiscoveredChapterLink> {
        if (chapters.size < 2) return chapters
        val keyed = chapters.mapIndexed { idx, ch ->
            Triple(ch, extractNaturalChapterSortKey(ch.title, ch.url), idx)
        }
        val numericCount = keyed.count { it.second != null }
        if (numericCount < 2 || numericCount * 10 < chapters.size * 5) {
            return chapters
        }
        val alreadyAsc = keyed.mapNotNull { it.second }.zipWithNext().all { (a, b) ->
            a.first < b.first || (a.first == b.first && a.second <= b.second)
        }
        if (alreadyAsc) return chapters

        val sorted = keyed.sortedWith { a, b ->
            val ka = a.second
            val kb = b.second
            when {
                ka != null && kb != null -> {
                    val cmpVol = ka.first.compareTo(kb.first)
                    if (cmpVol != 0) cmpVol else {
                        val cmpCh = ka.second.compareTo(kb.second)
                        if (cmpCh != 0) cmpCh else a.third.compareTo(b.third)
                    }
                }
                else -> a.third.compareTo(b.third)
            }
        }.mapIndexed { idx, (ch, _, _) ->
            ch.copy(index = idx + 1, discoveryOrder = idx + 1)
        }
        return sorted
    }

    val CHAPTER_DISCOVERY_JS = """
        (function() {
          try {
            var curUrl = window.location.href || '';
            var curPath = (window.location.pathname || '/').replace(/\/+$/, '');
            var host = (window.location.hostname || '').toLowerCase();
            var siteName = host.replace(/^www\./, '');
            var title = '';
            var author = '';
            var summary = '';
            var coverUrl = '';
            var ao3WorkId = '';
            var suggestedType = 'NOVEL';
            var warning = '';
            var items = [];
            var seenUrl = {};

            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('javascript:') === 0 || u.indexOf('#') === 0) return '';
              if (u.indexOf('data:image/') === 0) return u;
              try { return new URL(u, curUrl).href.split('#')[0]; } catch (e) { return ''; }
            }

            function textOf(sel) {
              var el = document.querySelector(sel);
              return el ? (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim() : '';
            }

            function metaOf(prop) {
              var m = document.querySelector('meta[property="' + prop + '"], meta[name="' + prop + '"]');
              return m ? (m.getAttribute('content') || '').trim() : '';
            }

            function pickCoverImg(selectors) {
              for (var i = 0; i < selectors.length; i++) {
                var sel = selectors[i];
                if (sel.indexOf('meta[') === 0) {
                  var mv = absUrl(metaOf(sel.indexOf('og:image') !== -1 ? 'og:image' : 'twitter:image'));
                  if (mv && !/avatar|logo|favicon/i.test(mv)) return mv;
                } else {
                  var el = document.querySelector(sel);
                  if (el) {
                    var src = el.getAttribute('data-src') || el.getAttribute('data-original') || el.getAttribute('data-lazy-src') || el.getAttribute('src') || '';
                    var abs = absUrl(src);
                    if (abs && !/1x1|blank\.gif|avatar|logo|favicon|icon/i.test(abs)) return abs;
                  }
                }
              }
              return '';
            }

            title = textOf('.post-title h1, .manga-title h1, h1.entry-title, h1') || metaOf('og:title') || (document.title || '').trim();
            author = textOf('.author-content a, [rel="author"], .info-item .author a') || '';
            summary = textOf('.summary__content, .description-summary, .manga-excerpt, [itemprop="description"]') || metaOf('description') || metaOf('og:description') || '';
            coverUrl = pickCoverImg([
              '.story-cover img', '.cover img', '[data-testid="cover"] img',
              '.g_thumb img', '.det-hd img', '.summary_image img', '.fic-header img.thumbnail',
              '.novel-cover img', '.book-cover img', '.thumb img', 'meta[og:image]', 'meta[twitter:image]'
            ]);

            function sameUrlNoSlash(a, b) {
              var na = (a || '').split('#')[0].replace(/\/+$/, '');
              var nb = (b || '').split('#')[0].replace(/\/+$/, '');
              return na === nb;
            }

            try {
              var expandBtns = document.querySelectorAll('.chapter-readmore, [data-show-more], #_btnShowAll, button[class*="show-more" i], a[class*="show-more" i], .show-more-chapters, .btn-showmore');
              for (var eb = 0; eb < expandBtns.length && eb < 4; eb++) {
                try { expandBtns[eb].click(); } catch (eClick) {}
              }
            } catch (eExpand) {}

            function addChapter(cTitle, cUrl, locked, lockReason) {
              var u = absUrl(cUrl);
              if (!u || seenUrl[u] || sameUrlNoSlash(u, curUrl)) return;
              seenUrl[u] = true;
              items.push({
                title: (cTitle || '').replace(/\s+/g, ' ').trim().slice(0, 120),
                url: u,
                locked: !!locked,
                lockReason: lockReason || ''
              });
            }

            // 1. AO3 detection (official + mirrors)
            if (host.indexOf('archiveofourown.org') !== -1 || host.indexOf('archive.transformativeworks.org') !== -1 || host === 'ao3.org' || host.endsWith('.ao3.org')) {
              siteName = 'AO3';
              suggestedType = 'NOVEL';
              var wm = curUrl.match(/\/works\/(\d+)/);
              if (wm) ao3WorkId = wm[1];
              title = textOf('.preface h2.title') || textOf('h2.title') || title;
              author = textOf('.preface h3.byline a[rel="author"]') || textOf('.byline a') || 'AO3';
              summary = textOf('.summary .userstuff') || summary;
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
              summary = textOf('.description-text, pre.description') || summary;
              var isPaidStory = !!document.querySelector('.paid-story-badge, [data-testid="paid-story"]');
              var wpLinks = document.querySelectorAll('.table-of-contents a[href], .story-parts a[href], ul.table-of-contents li a[href], a[href*="wattpad.com/"]');
              for (var w = 0; w < wpLinks.length; w++) {
                var a = wpLinks[w];
                var h = absUrl(a.getAttribute('href'));
                if (!h) continue;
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
            // 3. Webnovel detection (__NEXT_DATA__ + catalog DOM)
            else if (host.indexOf('webnovel.com') !== -1) {
              siteName = 'Webnovel';
              suggestedType = 'NOVEL';
              title = textOf('h1.pt4, .det-info h2, h1') || title;
              author = textOf('a[href*="/profile/"]') || 'Webnovel';
              try {
                var nextEl = document.getElementById('__NEXT_DATA__');
                if (nextEl && nextEl.textContent) {
                  var nd = JSON.parse(nextEl.textContent);
                  var pp = nd && nd.props && nd.props.pageProps ? nd.props.pageProps : null;
                  var bInfo = pp ? (pp.bookInfo || (pp.detail && pp.detail.bookInfo)) : null;
                  if (bInfo) {
                    if (bInfo.bookName) title = bInfo.bookName;
                    if (bInfo.authorName) author = bInfo.authorName;
                    if (bInfo.description) summary = bInfo.description;
                  }
                  var cat = pp ? (pp.catalog || pp) : null;
                  var bId = (bInfo && bInfo.bookId) || (curUrl.match(/\/book\/(?:[^_]+_)?(\d+)/) || [])[1] || '';
                  if (cat && bId) {
                    var vols = cat.volumeItems || [{ chapterItems: cat.chapterItems || [] }];
                    for (var vi = 0; vi < vols.length; vi++) {
                      var chArr = (vols[vi] && vols[vi].chapterItems) || [];
                      for (var ci = 0; ci < chArr.length; ci++) {
                        var cObj = chArr[ci];
                        var cid2 = cObj.chapterId || cObj.id;
                        if (!cid2) continue;
                        var isLk2 = ((cObj.chapterLevel || 0) > 0 || (cObj.vipStatus || 0) > 0) && cObj.isAuth !== 1;
                        addChapter(cObj.chapterName || ('Chapter ' + (items.length + 1)), 'https://www.webnovel.com/book/' + bId + '/' + cid2, isLk2, isLk2 ? 'Capítulo VIP / bloqueado' : '');
                      }
                    }
                  }
                }
              } catch (eWn) {}
              if (items.length === 0) {
                var wnBidFallback = (curUrl.match(/\/book\/(?:[^/?#]+_)?(\d+)/i) || [])[1] || '';
                if (wnBidFallback) {
                  var wnChRe = new RegExp('/book/(?:[^/?#]+_)?' + wnBidFallback + '/(?:[^/?#]+_)?(\\d+)(?:[/?#]|$)', 'i');
                  var wnLinks = document.querySelectorAll('a[href*="/book/"]');
                  for (var n = 0; n < wnLinks.length; n++) {
                    var wa = wnLinks[n];
                    if (wa.closest && wa.closest('[class*="recommend" i], [data-report-l1*="recommend" i], [class*="similar" i]')) continue;
                    var wh2 = absUrl(wa.getAttribute('href'));
                    if (!wh2 || !wnChRe.test(wh2)) continue;
                    var wLocked = !!wa.querySelector('svg[class*="lock"], .icon-lock, .g_lock, ._lock') || /vip|lock|coin/i.test(wa.className + ' ' + (wa.parentElement ? wa.parentElement.className : ''));
                    addChapter(wa.innerText || wa.textContent || ('Capítulo ' + (items.length + 1)), wh2, wLocked, wLocked ? 'Capítulo VIP / bloqueado' : '');
                  }
                }
              }
            }

            // 4. Dedicated Manga / Webtoon DOM chapter containers + <select> + smart clustering
            if (host.indexOf('webnovel.com') === -1 && items.length < 2) {
              var bigImgs = 0;
              var readerImgsHint = 0;
              var allImgs = document.querySelectorAll('img');
              for (var ig = 0; ig < allImgs.length; ig++) {
                var r = allImgs[ig].getBoundingClientRect();
                var iSrc = allImgs[ig].getAttribute('data-src') || allImgs[ig].getAttribute('data-original') || allImgs[ig].getAttribute('data-lazy-src') || allImgs[ig].getAttribute('data-url') || allImgs[ig].getAttribute('src') || '';
                if (r.width >= 280 || r.height >= 280) bigImgs++;
                if (iSrc && !/^data:image\/svg/i.test(iSrc) && /chapter|page|manga|comic|scan|webtoon|wp-content\/uploads/i.test(iSrc + ' ' + (allImgs[ig].className || ''))) {
                  readerImgsHint++;
                }
              }
              var readerDomCount = document.querySelectorAll('.reading-content img, #readerarea img, .container-chapter-reader img, #_imageList img, .chapter-content img, .page-break img').length;
              var hasMangaContainer = !!document.querySelector('.wp-manga-chapter, .listing-chapters_wrap, #chapterlist, .eplister, .chapter-list, #_listUl, [class*="manga-chapter"], [data-chapter-id], .reading-content, #readerarea, .container-chapter-reader');
              if (hasMangaContainer || /manga|comic|webtoon|manhwa|manhua|scan|lectormanga|mangadex|webtoons|bato|mangapill|asura|tmo|olympus|leercapitulo/i.test(host + ' ' + curUrl) || bigImgs >= 2 || readerDomCount >= 2 || readerImgsHint >= 2) {
                suggestedType = 'MANGA';
              }

              // 4a. Dedicated Manga/Webtoon chapter list containers
              var containerLinks = document.querySelectorAll(
                '.wp-manga-chapter a[href], .listing-chapters_wrap a[href], ul.main.version-chap li a[href], ' +
                '#chapterlist a[href], #chapter-list a[href], .eplister ul li a[href], .chapter-list a[href], .chapters-list a[href], ' +
                '.list-chapters a[href], #_listUl a[href], .episode_list a[href], a.chapter-link[href], ' +
                '[data-test*="chapter"] a[href], [class*="chapter-item"] a[href], [data-chapter-num] a[href]'
              );
              for (var cl = 0; cl < containerLinks.length; cl++) {
                var ca = containerLinks[cl];
                var chHref = absUrl(ca.getAttribute('href'));
                if (!chHref) continue;
                var chLabel = (ca.innerText || ca.textContent || '').replace(/\s+/g, ' ').trim();
                if (!chLabel || chLabel.length > 120) continue;
                if (/^(siguiente|anterior|next|prev|leer primero|first|last)$/i.test(chLabel)) continue;
                var chLocked = !!ca.querySelector('[class*="lock"], svg[class*="lock"]') || /lock|vip|premium|coin/i.test(ca.className);
                addChapter(chLabel, chHref, chLocked, chLocked ? 'Bloqueado' : '');
              }
            }

            // 4b. Check <select> chapter dropdowns
            if (host.indexOf('webnovel.com') === -1 && items.length < 2) {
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

            // 4c. Cluster same-origin <a> links that look like chapter lists or numeric child routes
            if (host.indexOf('webnovel.com') === -1 && items.length < 2) {
              var curOrigin = window.location.origin;
              var anchors = document.querySelectorAll('a[href]');
              var chapPattern = /(chapter|capitulo|cap[-_\/]?|ch[-_\/]?|ep[-_\/]?|episode|parte|part|tomo|vol|reader|read|leer|ver)/i;
              var numTailRe = /\/(?:c|ch|cap)?\d+(?:[._-]\d+)?\/?$/i;
              var junkPathRe = /\/(genre|genres|genero|tag|tags|author|autor|login|register|signup|search|buscar|user|profile|privacy|dmca|contact|comment|comments|manga-list|library)(\/|$|\?)/i;
              var cleanCandidates = [];
              var chromeCandidates = [];
              var candSeen = {};
              for (var aIdx = 0; aIdx < anchors.length; aIdx++) {
                var anc = anchors[aIdx];
                var href2 = absUrl(anc.getAttribute('href'));
                if (!href2 || candSeen[href2] || sameUrlNoSlash(href2, curUrl)) continue;
                if (href2.indexOf(curOrigin) !== 0) continue;
                if (anc.closest && anc.closest('#thumbnail-container, #thumbs, .thumbs, .thumb-container, .gallerythumb, .gallerythumbs, #related-container, #related, #more-like-this, .similar-galleries')) continue;
                var label = (anc.innerText || anc.textContent || '').replace(/\s+/g, ' ').trim();
                var hPath = '';
                try { hPath = new URL(href2).pathname; } catch (ep) {}
                if (/^\/(?:g|d|gallery|doujin)\/(?:[^\/]+\/)?\d+\/\d+\/?$/i.test(hPath)) continue;
                if (!label || label.length > 100) continue;
                if (junkPathRe.test(hPath)) continue;
                if (anc.querySelector('img') && /^(?:\d+|page\s*\d*)$/i.test(label)) continue;
                var isChildSlug = curPath.length > 1 && hPath.indexOf(curPath + '/') === 0 && numTailRe.test(hPath);
                if (chapPattern.test(href2) || isChildSlug || /^(cap|ch|ep|#|capitulo|chapter|parte|tomo|\d+)/i.test(label)) {
                  candSeen[href2] = true;
                  var isLk = !!anc.querySelector('[class*="lock"], svg[class*="lock"]') || /lock|vip|premium/i.test(anc.className);
                  var isChrome = anc.closest && !!anc.closest('header, nav, footer, aside, .sidebar, #sidebar, .widget, .related, .popular, .recommended, .latest-updates, .breadcrumb, .menu, .navbar');
                  var entry = { title: label, url: href2, locked: isLk };
                  if (isChrome) chromeCandidates.push(entry);
                  else cleanCandidates.push(entry);
                }
              }
              var pickedCandidates = cleanCandidates.length >= 2 ? cleanCandidates : (cleanCandidates.length + chromeCandidates.length >= 2 ? cleanCandidates.concat(chromeCandidates) : []);
              for (var ci = 0; ci < pickedCandidates.length; ci++) {
                addChapter(pickedCandidates[ci].title, pickedCandidates[ci].url, pickedCandidates[ci].locked, pickedCandidates[ci].locked ? 'Bloqueado' : '');
              }
            }

            // 4d. Embedded script JSON fallback for SPAs if DOM yielded < 2 chapters
            if (host.indexOf('webnovel.com') === -1 && items.length < 2) {
              var scripts = document.querySelectorAll('script');
              var chapJsonRe = /https?:(?:\\\/\\\/|\/\/)[^\s"'<>]+\/(?:chapter|capitulo|cap|ch|read|leer)[^\s"'<>]*/gi;
              for (var si = 0; si < scripts.length && items.length < 2; si++) {
                var stxt = (scripts[si].textContent || '').replace(/\\u002F/gi, '/').replace(/\\\//g, '/');
                if (stxt.length < 40 || stxt.length > 400000) continue;
                var sm = stxt.match(chapJsonRe);
                if (sm && sm.length >= 2) {
                  for (var sj = 0; sj < sm.length && items.length < 400; sj++) {
                    addChapter('Capítulo ' + (items.length + 1), sm[sj].replace(/\\+$/, ''), false, '');
                  }
                }
              }
            }

            // Monotonic descending check across sampled numeric chapters
            if (items.length >= 2) {
              var nums = [];
              var step = Math.max(1, Math.floor(items.length / 10));
              for (var ni = 0; ni < items.length; ni += step) {
                var nm = items[ni].title.match(/(?:cap[ií]tulo|chapter|cap\.?|ch\.?|ep\.?|#)?\s*(\d+(?:\.\d+)?)/i) || items[ni].url.match(/(\d+(?:\.\d+)?)\/?$/);
                if (nm) nums.push(parseFloat(nm[1]));
              }
              if (nums.length >= 2) {
                var descPairs = 0;
                var ascPairs = 0;
                for (var pi = 1; pi < nums.length; pi++) {
                  if (nums[pi] < nums[pi - 1]) descPairs++;
                  else if (nums[pi] > nums[pi - 1]) ascPairs++;
                }
                if (descPairs > ascPairs && descPairs >= 1) {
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

            // 5b. Modalidad B helper: detect series index / next chapter links when opened directly on a chapter page
            var seriesIndexUrl = '';
            var nextChapterUrl = '';
            try {
              var idxCandEls = document.querySelectorAll('.breadcrumb a[href], .breadcrumbs a[href], .chapter-header a[href], .allc a[href], .series-title a[href], a[class*="series" i][href], a[class*="manga" i][href], a.back[href], a[rel="up"][href], .nav-links a[href], .select-pagination a[href]');
              for (var ix = 0; ix < idxCandEls.length; ix++) {
                var ia = idxCandEls[ix];
                var ih = absUrl(ia.getAttribute('href'));
                if (!ih || sameUrlNoSlash(ih, curUrl) || ih.indexOf(window.location.origin) !== 0) continue;
                var ilab = (ia.innerText || ia.textContent || '').replace(/\s+/g, ' ').trim();
                var ipath = '';
                try { ipath = new URL(ih).pathname; } catch (ep2) {}
                if (ipath.length > 1 && curUrl.indexOf(ipath.replace(/\/+$/, '')) !== -1 && !/(chapter|capitulo|cap[-_\/]|ch[-_\/])/i.test(ipath)) {
                  seriesIndexUrl = ih;
                  break;
                }
                if (/^(todos|cap[ií]tulos|chapters|index|[ií]ndice|serie|manga|volver)$/i.test(ilab) || /manga|series|comic|title|work/i.test(ipath)) {
                  if (!/(chapter|capitulo|cap[-_\/]|ch[-_\/]|next|prev)/i.test(ipath)) {
                    seriesIndexUrl = ih;
                  }
                }
              }
              var nextChSelectors = 'a.next_page[href], a.ch-next-btn[href], a[rel="next"][href], .nav-next a[href], .next-chap a[href], a[class*="next" i][href]';
              var nextChCand = document.querySelector(nextChSelectors);
              if (nextChCand) {
                var nch = absUrl(nextChCand.getAttribute('href'));
                if (nch && !sameUrlNoSlash(nch, curUrl)) nextChapterUrl = nch;
              }
              if (!nextChapterUrl) {
                var readerNavLinks = document.querySelectorAll('a[href]');
                for (var rnl = 0; rnl < readerNavLinks.length; rnl++) {
                  var rna = readerNavLinks[rnl];
                  var rnt = (rna.innerText || rna.textContent || '').replace(/\s+/g, ' ').trim();
                  if (/^(siguiente|next|siguiente cap[ií]tulo|next chapter|pr[oó]ximo|cap\.?\s*siguiente)\s*[›»>]*$/i.test(rnt)) {
                    var rnh = absUrl(rna.getAttribute('href'));
                    if (rnh && !sameUrlNoSlash(rnh, curUrl) && rnh.indexOf(window.location.origin) === 0) {
                      nextChapterUrl = rnh;
                      break;
                    }
                  }
                }
              }
            } catch (eModB) {}

            // 6. Single-chapter / direct reader page fallback when no multi-chapter TOC exists
            if (items.length === 0) {
              var cleanCurUrl = curUrl.split('#')[0];
              var pageImgs = document.querySelectorAll('img');
              var readerImgs = 0;
              for (var rIdx = 0; rIdx < pageImgs.length; rIdx++) {
                var imgEl = pageImgs[rIdx];
                var rect = imgEl.getBoundingClientRect();
                var srcHint = imgEl.getAttribute('data-full-url') || imgEl.getAttribute('data-original') || imgEl.getAttribute('data-lazy-src') || imgEl.getAttribute('data-src') || imgEl.getAttribute('data-url') || imgEl.getAttribute('src') || '';
                if (!srcHint || /^data:image\/svg/i.test(srcHint) || /blank\./i.test(srcHint)) continue;
                var inReaderBox = !!(imgEl.closest && imgEl.closest('.reading-content, #readerarea, .container-chapter-reader, #_imageList, .chapter-content, .page-break, .viewer_img'));
                if (inReaderBox || rect.width >= 260 || rect.height >= 260 || (imgEl.naturalWidth || 0) >= 350 || /chapter|page|manga|comic|scan|webtoon|wp-content\/uploads/i.test(srcHint + ' ' + (imgEl.className || ''))) {
                  readerImgs++;
                }
              }
              var galleryThumbs = 0;
              var thumbEls = document.querySelectorAll('#thumbnail-container a img, .gallerythumb img, .gallerythumbs img, .thumb-container a img, .thumbs a img');
              for (var gt = 0; gt < thumbEls.length; gt++) {
                var tEl = thumbEls[gt];
                if (tEl.closest && tEl.closest('#related-container, #related, #more-like-this, .similar-galleries')) continue;
                galleryThumbs++;
              }
              var hasReaderMediaScript = /(ts_reader\.run|chapterImages|chapter_data|pageList|imageList|_gallery|window\.gallery|"images"\s*:\s*\[|"pages"\s*:\s*\[)/i.test(document.documentElement ? document.documentElement.innerHTML : '');
              var readerContainer = document.querySelector('.reading-content, #readerarea, .container-chapter-reader, .chapter-content, .entry-content, .story-text, article, .userstuff, #chp_raw');
              var bodyWords = ((readerContainer ? (readerContainer.innerText || '') : (document.body ? document.body.innerText : '')) || '').trim().split(/\s+/).filter(Boolean).length;
              if (readerImgs >= 2 || galleryThumbs >= 2 || hasReaderMediaScript) {
                suggestedType = 'MANGA';
                items.push({
                  title: (title || 'Capítulo 1').slice(0, 120),
                  url: cleanCurUrl,
                  locked: false,
                  lockReason: ''
                });
                warning = 'Se detectó un capítulo individual directo (sin listado de serie).';
              } else if (bodyWords >= 30 && cleanCurUrl) {
                items.push({
                  title: (title || 'Capítulo 1').slice(0, 120),
                  url: cleanCurUrl,
                  locked: false,
                  lockReason: ''
                });
                warning = 'Se detectó un capítulo o lectura directa de esta página.';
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
              coverUrl: coverUrl,
              ao3WorkId: ao3WorkId,
              suggestedType: suggestedType,
              warning: warning,
              nextPageUrl: nextPageUrl,
              seriesIndexUrl: seriesIndexUrl,
              nextChapterUrl: nextChapterUrl,
              chapters: items
            });
          } catch (e) {
            return JSON.stringify({
              sourceUrl: window.location.href || '',
              siteName: 'Web',
              seriesTitle: document.title || '',
              author: '',
              summary: '',
              coverUrl: '',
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
            val coverUrl = obj.optString("coverUrl", "").trim()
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

            val naturalSorted = sortChaptersNaturally(list)
            WebSeriesCrawlDraft(
                sourceUrl = sourceUrl,
                siteName = siteName,
                seriesTitle = seriesTitle,
                author = author,
                summary = summary,
                coverUrl = coverUrl,
                ao3WorkId = ao3WorkId,
                suggestedType = suggestedType,
                warningMessage = warning,
                chapters = naturalSorted,
                nextPageUrl = nextPageUrl
            )
        }.getOrNull()
    }

    private fun extractSeriesAndNextHintsFromRawJson(raw: String?): Pair<String?, String?> {
        if (raw.isNullOrBlank() || raw == "null") return null to null
        return runCatching {
            val unwrapped = when (val tok = JSONTokener(raw).nextValue()) {
                is String -> tok
                is JSONObject -> tok.toString()
                else -> raw
            }
            val obj = JSONObject(unwrapped)
            val seriesIdx = obj.optString("seriesIndexUrl", "").trim().takeIf { it.startsWith("http", true) }
            val nextCh = obj.optString("nextChapterUrl", "").trim().takeIf { it.startsWith("http", true) }
            seriesIdx to nextCh
        }.getOrDefault(null to null)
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
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): WebSeriesCrawlDraft? {
        val rawTrimmed = url.trim()
        if (rawTrimmed.isBlank()) return null
        val cleanUrl = if (rawTrimmed.startsWith("http://", true) || rawTrimmed.startsWith("https://", true)) {
            rawTrimmed
        } else {
            "https://$rawTrimmed"
        }

        onStatus?.invoke("Descubriendo capítulos…")
        HiddenWebViewHost.flushCookies()

        // 1. Vía rápida HTTP (APIs oficiales + Madara/Themesia/SSR estático; Cloudflare o SPAs vacías devuelven null y pasan a WebView real).
        val structuredApiDraft = withContext(Dispatchers.IO) {
            runCatching { tryDiscoverChaptersViaHttp(cleanUrl, allowGenericHtmlFallback = true) }.getOrNull()
        }
        if (structuredApiDraft != null && structuredApiDraft.chapters.size >= 2) {
            KuroDiagnostics.record(
                operation = "chapter_discovery",
                stage = "API_FAST_OK",
                message = "Índice HTTP/API (${structuredApiDraft.chapters.size} cap., ${structuredApiDraft.suggestedType}) en ${KuroDiagnostics.sanitizeUrl(cleanUrl)}"
            )
            return structuredApiDraft
        }

        // 2. Navegador WebView real (adjunto a Window e invisible) ejecutando exactamente CHAPTER_DISCOVERY_JS
        val outcome = withOffscreenWebViewPermit {
            runOffscreenScriptWithRetryOutcome(
                context = context,
                targetUrl = cleanUrl,
                script = CHAPTER_DISCOVERY_JS,
                adGuardEnabled = adGuardEnabled,
                allowImagesAndLazyScroll = false,
                onStatus = onStatus
            )
        }
        val raw = outcome.rawJson
        val webDraft = parseDiscoveredChaptersJson(raw, cleanUrl, "")
        if (webDraft != null && webDraft.chapters.size >= 2) {
            return webDraft
        }

        // Modalidad B: Si la página actual devolvió 0 o 1 capítulo (página de lectura directa),
        // intentamos detectar la serie padre o seguir los enlaces "Siguiente capítulo" sin perder el capítulo actual.
        val (seriesIndexUrl, nextChapterUrl) = extractSeriesAndNextHintsFromRawJson(raw)
        if (!seriesIndexUrl.isNullOrBlank() && normalizeChapterUrl(seriesIndexUrl) != normalizeChapterUrl(cleanUrl)) {
            onStatus?.invoke("Detectando lista completa desde la serie principal…")
            val parentHttpDraft = withContext(Dispatchers.IO) {
                runCatching { tryDiscoverChaptersViaHttp(seriesIndexUrl, allowGenericHtmlFallback = true) }.getOrNull()
            }
            val parentDraft = if (parentHttpDraft != null && parentHttpDraft.chapters.size >= 2) {
                parentHttpDraft
            } else {
                val parentOutcome = withOffscreenWebViewPermit {
                    runOffscreenScriptWithRetryOutcome(
                        context = context,
                        targetUrl = seriesIndexUrl,
                        script = CHAPTER_DISCOVERY_JS,
                        adGuardEnabled = adGuardEnabled,
                        allowImagesAndLazyScroll = false,
                        onStatus = onStatus
                    )
                }
                parseDiscoveredChaptersJson(parentOutcome.rawJson, seriesIndexUrl, "")
            }
            if (parentDraft != null && parentDraft.chapters.size >= 2) {
                val curCanon = normalizeChapterUrl(cleanUrl).ifBlank { cleanUrl }
                val hasCur = parentDraft.chapters.any { it.canonicalUrl == curCanon }
                val mergedChapters = if (hasCur) {
                    parentDraft.chapters
                } else {
                    val curFallback = (webDraft ?: structuredApiDraft)?.chapters?.firstOrNull()
                        ?: DiscoveredChapterLink(
                            id = curCanon,
                            index = 1,
                            title = webDraft?.seriesTitle?.ifBlank { "Capítulo actual" } ?: "Capítulo actual",
                            url = cleanUrl,
                            canonicalUrl = curCanon,
                            discoveryOrder = 1,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    sortChaptersNaturally(listOf(curFallback) + parentDraft.chapters)
                }
                return parentDraft.copy(
                    sourceUrl = cleanUrl,
                    chapters = mergedChapters,
                    warningMessage = null
                )
            }
        }

        val singleDraft = when {
            webDraft != null && webDraft.chapters.isNotEmpty() -> webDraft
            structuredApiDraft != null && structuredApiDraft.chapters.isNotEmpty() -> structuredApiDraft
            else -> null
        }
        if (singleDraft != null && singleDraft.chapters.size == 1 && !nextChapterUrl.isNullOrBlank()) {
            val chained = followNextChaptersLightweight(
                seedChapter = singleDraft.chapters.first(),
                firstNextUrl = nextChapterUrl,
                cookies = runCatching { CookieManager.getInstance().getCookie(cleanUrl).orEmpty() }.getOrDefault(""),
                onStatus = onStatus
            )
            if (chained.size >= 2) {
                return singleDraft.copy(
                    sourceUrl = cleanUrl,
                    chapters = sortChaptersNaturally(chained),
                    warningMessage = "Se incorporaron ${chained.size} capítulos consecutivos desde el capítulo abierto."
                )
            }
        }
        if (singleDraft != null && singleDraft.chapters.isNotEmpty()) {
            return singleDraft
        }
        if (outcome.errorReason == CLOUDFLARE_ACTIONABLE_ERROR) {
            KuroDiagnostics.record(
                operation = "chapter_discovery",
                stage = "CLOUDFLARE_BLOCKED",
                message = "Challenge persistente en ${KuroDiagnostics.sanitizeUrl(cleanUrl)}",
                severity = com.example.data.system.DiagnosticSeverity.WARN
            )
            return WebSeriesCrawlDraft(
                sourceUrl = cleanUrl,
                siteName = runCatching { URI(cleanUrl).host.orEmpty() }.getOrDefault("Web"),
                seriesTitle = "",
                author = "",
                warningMessage = CLOUDFLARE_ACTIONABLE_ERROR,
                chapters = emptyList()
            )
        }

        // 3. Último recurso si WebView no pudo extraer enlaces
        val genericFallback = withContext(Dispatchers.IO) {
            runCatching { tryDiscoverChaptersViaHttp(cleanUrl, allowGenericHtmlFallback = true) }.getOrNull()
        }
        return if (genericFallback != null && genericFallback.chapters.isNotEmpty()) {
            genericFallback
        } else {
            val baseDraft = webDraft ?: genericFallback
            if (baseDraft != null && baseDraft.chapters.isEmpty() && !outcome.errorReason.isNullOrBlank() && baseDraft.warningMessage.isNullOrBlank()) {
                baseDraft.copy(warningMessage = outcome.errorReason)
            } else if (baseDraft == null && !outcome.errorReason.isNullOrBlank()) {
                WebSeriesCrawlDraft(
                    sourceUrl = cleanUrl,
                    siteName = runCatching { URI(cleanUrl).host.orEmpty() }.getOrDefault("Web"),
                    seriesTitle = "",
                    author = "",
                    warningMessage = outcome.errorReason,
                    chapters = emptyList()
                )
            } else {
                baseDraft
            }
        }
    }

    private suspend fun followNextChaptersLightweight(
        seedChapter: DiscoveredChapterLink,
        firstNextUrl: String,
        cookies: String,
        onStatus: ((String) -> Unit)? = null,
        maxFollow: Int = 15
    ): List<DiscoveredChapterLink> = withContext(Dispatchers.IO) {
        val out = mutableListOf(seedChapter)
        val seen = hashSetOf(seedChapter.canonicalUrl)
        var nextUrl: String? = firstNextUrl
        var hops = 0
        while (!nextUrl.isNullOrBlank() && hops < maxFollow) {
            val currentUrl = nextUrl!!
            val canon = normalizeChapterUrl(currentUrl).ifBlank { currentUrl }
            if (!seen.add(canon)) break
            hops++
            onStatus?.invoke("Siguiendo enlace al capítulo siguiente ($hops)…")
            val html = runCatching { httpGetText(currentUrl, cookies, out.last().url) }.getOrNull()
            val pageTitle = html?.let { extractTitleTag(it) }?.take(120)?.ifBlank { null } ?: "Capítulo ${out.size + 1}"
            out.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = out.size + 1,
                    title = pageTitle,
                    url = currentUrl,
                    canonicalUrl = canon,
                    discoveryOrder = out.size + 1,
                    selected = true,
                    status = DiscoveredChapterStatus.SELECTED
                )
            )
            if (html.isNullOrBlank() || isCloudflareChallengeText(html)) break
            val anchorNext = Regex(
                """<a[^>]+(?:rel=["']next["']|class=["'][^"']*(?:next_page|ch-next-btn|nav-next|next-chap)[^"']*["'])[^>]+href=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)
                ?: Regex(
                    """<a[^>]+href=["']([^"']+)["'][^>]*>\s*(?:Siguiente|Next|Siguiente cap[ií]tulo|Next Chapter|Pr[oó]ximo)\s*[›»>]*\s*</a>""",
                    RegexOption.IGNORE_CASE
                ).find(html)?.groupValues?.getOrNull(1)
            nextUrl = anchorNext?.let { resolveAbsUrl(currentUrl, it) }
        }
        out
    }

    private fun isWebtoonsHost(host: String): Boolean =
        host == "webtoons.com" || host.endsWith(".webtoons.com")

    private fun webtoonsQueryParameter(url: String, key: String): String? =
        runCatching {
            URI(url).rawQuery.orEmpty()
                .split('&')
                .firstOrNull { it.substringBefore('=').equals(key, ignoreCase = true) }
                ?.substringAfter('=', "")
                ?.let { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

    internal fun parseWebtoonsEpisodeList(rawJson: String, sourceUrl: String): List<DiscoveredChapterLink> =
        runCatching {
            val root = Json { ignoreUnknownKeys = true; isLenient = true }
                .parseToJsonElement(rawJson) as? JsonObject ?: return emptyList()
            val array = (root["result"] as? JsonObject)?.get("episodeList") as? JsonArray
                ?: return emptyList()
            val entries = buildList {
                for (element in array) {
                    val episode = element as? JsonObject ?: continue
                    val rawViewerUrl = runCatching { episode["viewerLink"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.trim().orEmpty()
                    val viewerUrl = resolveAbsUrl(sourceUrl, rawViewerUrl) ?: continue
                    val viewerHost = runCatching { URI(viewerUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                    if (!isWebtoonsHost(viewerHost)) continue
                    val episodeNo = runCatching { episode["episodeNo"]?.jsonPrimitive?.intOrNull }.getOrNull()
                        ?: runCatching { episode["episodeNo"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() }.getOrNull()
                        ?: -1
                    if (episodeNo < 0) continue
                    val rawTitle = runCatching { episode["episodeTitle"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.trim().orEmpty()
                    val title = decodeHtmlEntitiesSafely(rawTitle)
                        .ifBlank { "Episode $episodeNo" }
                    add(Triple(episodeNo, title, viewerUrl))
                }
            }.sortedBy { it.first }

            entries.mapIndexed { index, entry ->
                val (_, title, viewerUrl) = entry
                val canonicalUrl = normalizeChapterUrl(viewerUrl).ifBlank { viewerUrl }
                DiscoveredChapterLink(
                    id = canonicalUrl,
                    index = index + 1,
                    title = title,
                    url = viewerUrl,
                    canonicalUrl = canonicalUrl,
                    discoveryOrder = index + 1,
                    selected = true,
                    status = DiscoveredChapterStatus.SELECTED
                )
            }
        }.getOrDefault(emptyList())

    internal fun parseWebtoonsChapterImages(html: String, chapterUrl: String): List<ExtractedWebImage> {
        val imageTagRegex = Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE)
        val attrRegex = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
        val uiPlaceholderRe = Regex("""(?:blank\.|loading|spinner|loader|placeholder|watermark|btn_|/icon|/static/|\.svg(?:\?|$))""", RegexOption.IGNORE_CASE)
        val webtoonCdnRe = Regex("""(?:webtoon-phinf\.pstatic\.net|swebtoon-phinf\.pstatic\.net|phinf\.pstatic\.net|img\.webtoons\.com)""", RegexOption.IGNORE_CASE)

        fun scanFragment(fragmentHtml: String): List<ExtractedWebImage> {
            val seen = linkedSetOf<String>()
            val discarded = mutableListOf<String>()
            val result = buildList {
                for (tag in imageTagRegex.findAll(fragmentHtml)) {
                    val attrs = attrRegex.findAll(tag.groupValues[1])
                        .associate { match ->
                            match.groupValues[1].lowercase() to
                                (match.groupValues[2].ifBlank { match.groupValues[3] })
                        }
                    val classes = attrs["class"].orEmpty().split(Regex("""\s+"""))
                    val candidateAttrs = listOfNotNull(
                        attrs["data-url"]?.takeIf { it.isNotBlank() },
                        attrs["data-original"]?.takeIf { it.isNotBlank() },
                        attrs["data-full-url"]?.takeIf { it.isNotBlank() },
                        attrs["data-src"]?.takeIf { it.isNotBlank() },
                        attrs["data-lazy-src"]?.takeIf { it.isNotBlank() },
                        attrs["src"]?.takeIf { it.isNotBlank() }
                    )
                    val rawImageUrl = candidateAttrs.firstOrNull { !uiPlaceholderRe.containsMatchIn(it) }
                        ?: candidateAttrs.firstOrNull()
                    if (rawImageUrl.isNullOrBlank()) continue

                    val hasWebtoonClass = "_images" in classes || "viewer_img" in classes
                    val isCdnUrl = webtoonCdnRe.containsMatchIn(rawImageUrl)
                    if (!hasWebtoonClass && !isCdnUrl) {
                        if (discarded.size < 10) {
                            discarded.add("[Sin clase _images ni CDN Webtoon] ${KuroDiagnostics.sanitizeUrl(rawImageUrl.take(90))}")
                        }
                        continue
                    }
                    if (uiPlaceholderRe.containsMatchIn(rawImageUrl)) {
                        if (discarded.size < 10) {
                            discarded.add("[Placeholder/UI Webtoon] ${KuroDiagnostics.sanitizeUrl(rawImageUrl.take(90))}")
                        }
                        continue
                    }
                    val imageUrl = resolveAbsUrl(chapterUrl, decodeHtmlEntitiesSafely(rawImageUrl)) ?: continue
                    if (!imageUrl.startsWith("https://", ignoreCase = true) && !imageUrl.startsWith("http://", ignoreCase = true)) {
                        continue
                    }
                    if (!seen.add(imageUrl)) {
                        if (discarded.size < 10) {
                            discarded.add("[URL repetida HTML] ${KuroDiagnostics.sanitizeUrl(imageUrl.take(90))}")
                        }
                        continue
                    }
                    add(
                        ExtractedWebImage(
                            id = "webtoon_${size}",
                            url = imageUrl,
                            highResUrl = imageUrl,
                            selected = true
                        )
                    )
                }
            }
            if (discarded.isNotEmpty()) {
                KuroDiagnostics.record(
                    operation = "image_filter",
                    stage = "WEBTOON_HTML",
                    message = "Webtoon HTML (${KuroDiagnostics.sanitizeUrl(chapterUrl)}): conservadas ${result.size}, descartadas: ${discarded.joinToString(" | ")}"
                )
            }
            return result
        }

        val scopedHtml = extractBalancedBlockByMarker(html, listOf("_imageList", "viewer_img"))
        val scopedImages = if (scopedHtml != null) scanFragment(scopedHtml) else emptyList()
        if (scopedImages.size >= 2 || scopedHtml == null) {
            if (scopedImages.isNotEmpty()) return scopedImages
        }

        val strippedHtml = html
            .replace(Regex("""<(script|style|noscript|header|nav|footer|aside)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        val fallbackImages = scanFragment(strippedHtml)
        return if (fallbackImages.size > scopedImages.size) fallbackImages else scopedImages
    }

    private fun httpGetWebtoonsText(
        targetUrl: String,
        referer: String,
        locale: String,
        cookies: String,
        accept: String
    ): String? {
        val cookieHeader = webtoonsCookieHeader(cookies, locale)
        val headers = buildMap {
            if (!accept.contains("text/html", ignoreCase = true)) {
                put("X-Requested-With", "XMLHttpRequest")
            }
            put("Accept", accept)
        }
        repeat(2) { attempt ->
            try {
                return httpGetText(
                    targetUrl = targetUrl,
                    cookies = cookieHeader,
                    referer = referer,
                    additionalHeaders = headers
                )
            } catch (e: SocketException) {
                if (attempt == 1) throw e
            }
        }
        return null
    }

    private fun webtoonsCookieHeader(cookies: String, locale: String): String {
        val mergedCookies = linkedMapOf<String, String>()
        cookies.split(';').forEach { segment ->
            val separator = segment.indexOf('=')
            if (separator > 0) {
                mergedCookies[segment.substring(0, separator).trim()] = segment.substring(separator + 1).trim()
            }
        }
        mergedCookies["ageGatePass"] = "true"
        mergedCookies["locale"] = locale
        mergedCookies["needGDPR"] = "false"
        return mergedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun tryDiscoverChaptersViaHttp(
        rawUrl: String,
        allowGenericHtmlFallback: Boolean = true
    ): WebSeriesCrawlDraft? {
        val url = rawUrl.trim()
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        val cookies = HiddenWebViewHost.getCookiesForUrl(url)

        if (isWebtoonsHost(host)) {
            val titleNo = (webtoonsQueryParameter(url, "title_no")
                ?: webtoonsQueryParameter(url, "titleNo"))
                ?.takeIf { it.toLongOrNull() != null }
                ?: return null
            val isCanvas = runCatching {
                URI(url).path.orEmpty().split('/').any { it.equals("canvas", ignoreCase = true) }
            }.getOrDefault(false)
            val locale = runCatching { URI(url).path.orEmpty().split('/').firstOrNull { it.isNotBlank() } }
                .getOrNull()
                ?.takeIf { it.matches(Regex("[a-zA-Z-]{2,8}")) }
                ?: "en"
            val apiUrl = buildString {
                append("https://m.webtoons.com/api/v1/")
                append(if (isCanvas) "canvas" else "webtoon")
                append("/$titleNo/episodes?pageSize=99999")
                if (isCanvas) append("&readingLanguageCode=$locale")
            }
            val apiJson = httpGetWebtoonsText(
                targetUrl = apiUrl,
                referer = "https://m.webtoons.com/",
                locale = locale,
                cookies = cookies,
                accept = "application/json, text/plain, */*"
            ) ?: return null
            val episodes = parseWebtoonsEpisodeList(apiJson, url)
            if (episodes.isEmpty()) return null

            val requestedEpisode = (
                webtoonsQueryParameter(url, "episode_no")
                    ?: webtoonsQueryParameter(url, "episodeNo")
                )?.toIntOrNull()
            val selectedEpisodes = if (requestedEpisode != null) {
                episodes.filter {
                    (
                        webtoonsQueryParameter(it.url, "episode_no")
                            ?: webtoonsQueryParameter(it.url, "episodeNo")
                        )?.toIntOrNull() == requestedEpisode
                }
            } else {
                episodes
            }
            if (selectedEpisodes.isEmpty()) return null

            val pageHtml = httpGetWebtoonsText(
                targetUrl = url,
                referer = "https://m.webtoons.com/",
                locale = locale,
                cookies = cookies,
                accept = "text/html,application/xhtml+xml"
            )
            val seriesTitle = pageHtml?.let {
                extractMetaContent(it, "og:title")
                    .ifBlank { extractRegexText(it, """<h1[^>]*>(.*?)</h1>""") }
                    .substringBefore(" | WEBTOON")
                    .ifBlank { "Webtoon $titleNo" }
            } ?: "Webtoon $titleNo"
            val author = pageHtml?.let {
                extractMetaContent(it, "com-linewebtoon:webtoon:author")
                    .ifBlank { extractRegexText(it, """class=["'][^"']*author_area[^"']*["'][^>]*>(.*?)</[^>]+>""") }
            }.orEmpty()
            val summary = pageHtml?.let { extractMetaContent(it, "og:description") }.orEmpty()
            val coverUrl = pageHtml?.let { extractMetaContent(it, "og:image") }.orEmpty()

            return WebSeriesCrawlDraft(
                sourceUrl = url,
                siteName = "Webtoon",
                seriesTitle = seriesTitle,
                author = author.ifBlank { "Webtoon" },
                summary = summary,
                coverUrl = coverUrl,
                suggestedType = CrawlTargetType.MANGA,
                chapters = selectedEpisodes
            )
        }

        // 1. MangaDex Series or Chapter URL -> Official REST API (SPA bypass)
        if (host.contains("mangadex.org")) {
            val titleId = Regex("""mangadex\.org/title/([0-9a-fA-F-]{36})""").find(url)?.groupValues?.getOrNull(1)
            val directChapterId = Regex("""mangadex\.org/chapter/([0-9a-fA-F-]{36})""").find(url)?.groupValues?.getOrNull(1)
            if (!titleId.isNullOrBlank()) {
                val mangaJson = httpGetText("https://api.mangadex.org/manga/$titleId?includes[]=author&includes[]=artist", "", url)
                val feedJson = fetchMangaDexFeedCombinedJson(titleId, url)
                val parsed = parseMangaDexSeriesAndFeed(mangaJson, feedJson, url)
                if (parsed != null && parsed.chapters.isNotEmpty()) return parsed
            } else if (!directChapterId.isNullOrBlank()) {
                val chJson = httpGetText("https://api.mangadex.org/chapter/$directChapterId?includes[]=manga", "", url)
                val chObj = chJson?.let { runCatching { JSONObject(it) }.getOrNull() }?.optJSONObject("data")
                val rels = chObj?.optJSONArray("relationships")
                var parentMangaId: String? = null
                if (rels != null) {
                    for (i in 0 until rels.length()) {
                        val rel = rels.optJSONObject(i) ?: continue
                        if (rel.optString("type") == "manga") {
                            parentMangaId = rel.optString("id").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }
                if (!parentMangaId.isNullOrBlank()) {
                    val mangaJson = httpGetText("https://api.mangadex.org/manga/$parentMangaId?includes[]=author&includes[]=artist", "", url)
                    val feedJson = fetchMangaDexFeedCombinedJson(parentMangaId, url)
                    val parsed = parseMangaDexSeriesAndFeed(mangaJson, feedJson, "https://mangadex.org/title/$parentMangaId")
                    if (parsed != null && parsed.chapters.isNotEmpty()) return parsed
                }
                val attrs = chObj?.optJSONObject("attributes")
                val chNum = attrs?.optString("chapter", "").orEmpty()
                val chTitle = attrs?.optString("title", "").orEmpty()
                val label = listOfNotNull(
                    chNum.takeIf { it.isNotBlank() }?.let { "Cap. $it" },
                    chTitle.takeIf { it.isNotBlank() }
                ).joinToString(" - ").ifBlank { "Capítulo MangaDex" }
                return WebSeriesCrawlDraft(
                    sourceUrl = url,
                    siteName = "MangaDex",
                    seriesTitle = label,
                    author = "MangaDex",
                    suggestedType = CrawlTargetType.MANGA,
                    chapters = listOf(
                        DiscoveredChapterLink(
                            id = normalizeChapterUrl(url).ifBlank { url },
                            index = 1,
                            title = label,
                            url = url,
                            canonicalUrl = normalizeChapterUrl(url).ifBlank { url },
                            discoveryOrder = 1,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                )
            }
        }

        // 2. Wattpad Story or Part URL -> Wattpad v3 API
        if (host.contains("wattpad.com")) {
            var storyId = Regex("""wattpad\.com/story/(\d+)""").find(url)?.groupValues?.getOrNull(1)
            if (storyId.isNullOrBlank()) {
                val partId = Regex("""wattpad\.com/(\d{5,})""").find(url)?.groupValues?.getOrNull(1)
                if (!partId.isNullOrBlank()) {
                    val partMeta = httpGetText("https://www.wattpad.com/api/v3/parts/$partId?fields=groupId", cookies, url)
                    storyId = partMeta?.let { runCatching { JSONObject(it).optString("groupId") }.getOrNull() }?.takeIf { it.isNotBlank() }
                }
            }
            if (!storyId.isNullOrBlank()) {
                val storyJson = httpGetText(
                    "https://www.wattpad.com/api/v3/stories/$storyId?fields=id,title,cover,description,user(name,username),parts(id,title,url,isPaywalled)",
                    cookies,
                    url
                )
                if (!storyJson.isNullOrBlank()) {
                    val parsed = parseWattpadStoryJson(storyJson, url)
                    if (parsed != null && parsed.chapters.isNotEmpty()) return parsed
                }
            }
        }

        // 3. AO3 Work URL -> /navigate TOC (handles massive multi-chapter works cleanly)
        if (host.contains("archiveofourown.org")) {
            val ao3WorkId = Regex("""archiveofourown\.org/works/(\d+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.getOrNull(1)
            if (!ao3WorkId.isNullOrBlank()) {
                val ao3Cookie = listOf(cookies, "view_adult=true").filter { it.isNotBlank() }.joinToString("; ")
                val navHtml = httpGetText("https://archiveofourown.org/works/$ao3WorkId/navigate?view_adult=true", ao3Cookie, url)
                val workHtml = httpGetText("https://archiveofourown.org/works/$ao3WorkId?view_adult=true", ao3Cookie, url)
                val baseTitle = workHtml?.let { html ->
                    extractRegexText(html, """<h2[^>]*class=["'][^"']*title[^"']*["'][^>]*>(.*?)</h2>""")
                        .ifBlank { extractTitleTag(html) }
                        .ifBlank { "AO3 $ao3WorkId" }
                } ?: navHtml?.let { extractTitleTag(it) }?.substringBefore(" - ")?.trim().orEmpty().ifBlank { "AO3 $ao3WorkId" }
                val author = workHtml?.let { extractRegexText(it, """<a[^>]*rel=["']author["'][^>]*>(.*?)</a>""") }.orEmpty().ifBlank { "AO3" }
                val summary = workHtml?.let { extractBalancedBlockByMarker(it, listOf("summary module", "userstuff")) }
                    ?.let { stripHtmlText(it).take(400) }.orEmpty()

                val navChapters = mutableListOf<DiscoveredChapterLink>()
                if (!navHtml.isNullOrBlank()) {
                    val linkRe = Regex("""<a[^>]+href=["'](/works/$ao3WorkId/chapters/(\d+)[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    val seen = linkedSetOf<String>()
                    linkRe.findAll(navHtml).forEach { m ->
                        val abs = "https://archiveofourown.org${m.groupValues[1].substringBefore('#')}"
                        val canon = normalizeChapterUrl(abs)
                        if (seen.add(canon)) {
                            val idx = navChapters.size + 1
                            val chTitle = stripHtmlText(m.groupValues[3]).ifBlank { "Capítulo $idx" }
                            navChapters.add(
                                DiscoveredChapterLink(
                                    id = canon,
                                    index = idx,
                                    title = chTitle,
                                    url = abs,
                                    canonicalUrl = canon,
                                    discoveryOrder = idx,
                                    selected = true,
                                    status = DiscoveredChapterStatus.SELECTED
                                )
                            )
                        }
                    }
                }
                if (navChapters.isEmpty() && !workHtml.isNullOrBlank() && workHtml.contains("userstuff", ignoreCase = true)) {
                    val singleUrl = "https://archiveofourown.org/works/$ao3WorkId?view_adult=true"
                    val canon = normalizeChapterUrl(singleUrl)
                    navChapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = 1,
                            title = baseTitle,
                            url = singleUrl,
                            canonicalUrl = canon,
                            discoveryOrder = 1,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
                if (navChapters.isNotEmpty()) {
                    return WebSeriesCrawlDraft(
                        sourceUrl = url,
                        siteName = "AO3",
                        seriesTitle = baseTitle,
                        author = author,
                        summary = summary,
                        ao3WorkId = ao3WorkId,
                        suggestedType = CrawlTargetType.NOVEL,
                        chapters = navChapters
                    )
                }
            }
        }

        // 4. Fetch HTML directly for SSR/WordPress/Themesia/RoyalRoad/ScribbleHub/Direct Chapters
        val html = httpGetText(url, cookies, url) ?: return null
        if (isCloudflareChallengeText(html)) {
            return null // Let WebView attempt challenge solving
        }

        // 4a. RoyalRoad window.chapters JSON or table#chapters
        if (host.contains("royalroad.com")) {
            val rrDraft = parseRoyalRoadHtml(html, url)
            if (rrDraft != null && rrDraft.chapters.isNotEmpty()) return rrDraft
        }

        // 4a-bis. WebNovel, FanFiction, Kakuyomu, NovelAggregators via KuroNovelParsers
        if (host.contains("webnovel.com")) {
            KuroNovelParsers.parseWebNovelBookHtml(html, url)?.let { if (it.chapters.isNotEmpty()) return it }
        }
        if (host.contains("fanfiction.net") || host.contains("fictionpress.com")) {
            KuroNovelParsers.parseFanFictionBookHtml(html, url)?.let { if (it.chapters.isNotEmpty()) return it }
        }
        if (host.contains("kakuyomu.jp")) {
            KuroNovelParsers.parseKakuyomuWorkHtml(html, url)?.let { if (it.chapters.isNotEmpty()) return it }
        }

        // 4b. ScribbleHub AJAX chapter list
        if (host.contains("scribblehub.com")) {
            val seriesId = Regex("""scribblehub\.com/series/(\d+)""").find(url)?.groupValues?.getOrNull(1)
            if (!seriesId.isNullOrBlank()) {
                val ajaxHtml = httpPostForm(
                    "https://www.scribblehub.com/wp-admin/admin-ajax.php",
                    "action=wi_getreleases_pagination&pagenum=-1&mypostid=$seriesId",
                    cookies = cookies,
                    referer = url
                )
                val combined = if (!ajaxHtml.isNullOrBlank()) "$html\n<div id=\"kuro-sh-ajax\">$ajaxHtml</div>" else html
                val parsed = parseGenericHtmlChaptersAndFallback(combined, url)
                if (parsed != null && parsed.chapters.isNotEmpty()) {
                    return parsed.copy(siteName = "ScribbleHub", suggestedType = CrawlTargetType.NOVEL)
                }
            }
        }

        if (!allowGenericHtmlFallback) {
            return null
        }

        // 4c. WordPress Madara AJAX chapter list (fallback only when WebView returned nothing)
        var enrichedHtml = html
        if (html.contains("wp-manga", ignoreCase = true) || html.contains("manga-chapters-holder", ignoreCase = true)) {
            val hasChaptersInHtml = Regex("""class=["'][^"']*wp-manga-chapter""", RegexOption.IGNORE_CASE).containsMatchIn(html)
            if (!hasChaptersInHtml) {
                val ajaxDirect = httpPostForm("${url.trimEnd('/')}/ajax/chapters/", "", cookies = cookies, referer = url)
                val ajaxHtml = if (!ajaxDirect.isNullOrBlank() && ajaxDirect.contains("wp-manga-chapter", ignoreCase = true)) {
                    ajaxDirect
                } else {
                    val postId = Regex("""manga-chapters-holder[^>]+data-id=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
                        ?: Regex("""<link[^>]+rel=["']shortlink["'][^>]+href=["'][^"']*[?&]p=(\d+)""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.getOrNull(1)
                    if (!postId.isNullOrBlank()) {
                        val origin = extractOrigin(url)
                        httpPostForm("$origin/wp-admin/admin-ajax.php", "action=manga_get_chapters&manga=$postId", cookies = cookies, referer = url)
                    } else null
                }
                if (!ajaxHtml.isNullOrBlank()) {
                    enrichedHtml = "$html\n<div id=\"kuro-madara-ajax\">$ajaxHtml</div>"
                }
            }
        }

        val parsed = parseGenericHtmlChaptersAndFallback(enrichedHtml, url)
        if (parsed != null && parsed.chapters.isNotEmpty()) {
            return parsed
        }
        return null
    }

    private fun fetchMangaDexFeedCombinedJson(mangaId: String, referer: String): String {
        val allItems = JSONArray()
        var offset = 0
        val limit = 500
        repeat(4) {
            val feedUrl = "https://api.mangadex.org/manga/$mangaId/feed?limit=$limit&offset=$offset&order[chapter]=asc&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica&contentRating[]=porn&includeExternalUrl=0"
            val raw = httpGetText(feedUrl, "", referer) ?: return@repeat
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@repeat
            val data = obj.optJSONArray("data") ?: return@repeat
            for (i in 0 until data.length()) {
                allItems.put(data.get(i))
            }
            val total = obj.optInt("total", allItems.length())
            offset += data.length()
            if (data.length() == 0 || offset >= total) return@repeat
        }
        return JSONObject().put("data", allItems).toString()
    }

    fun parseMangaDexSeriesAndFeed(
        mangaJson: String?,
        feedJson: String?,
        fallbackUrl: String
    ): WebSeriesCrawlDraft? {
        val feedObj = feedJson?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val dataArr = feedObj.optJSONArray("data") ?: return null
        var title = "MangaDex"
        var author = "MangaDex"
        var summary = ""
        if (!mangaJson.isNullOrBlank()) {
            runCatching {
                val mRoot = JSONObject(mangaJson)
                val mData = mRoot.optJSONObject("data")
                val attrs = mData?.optJSONObject("attributes")
                val titleObj = attrs?.optJSONObject("title")
                title = titleObj?.optString("es")?.takeIf { it.isNotBlank() }
                    ?: titleObj?.optString("es-la")?.takeIf { it.isNotBlank() }
                    ?: titleObj?.optString("en")?.takeIf { it.isNotBlank() }
                    ?: titleObj?.keys()?.asSequence()?.firstOrNull()?.let { titleObj.optString(it) }?.takeIf { it.isNotBlank() }
                    ?: title
                val descObj = attrs?.optJSONObject("description")
                summary = descObj?.optString("es")?.takeIf { it.isNotBlank() }
                    ?: descObj?.optString("en")?.takeIf { it.isNotBlank() }
                    ?: descObj?.keys()?.asSequence()?.firstOrNull()?.let { descObj.optString(it) }.orEmpty()
                val rels = mData?.optJSONArray("relationships")
                if (rels != null) {
                    for (i in 0 until rels.length()) {
                        val rel = rels.optJSONObject(i) ?: continue
                        if (rel.optString("type") == "author") {
                            val name = rel.optJSONObject("attributes")?.optString("name").orEmpty()
                            if (name.isNotBlank()) {
                                author = name
                                break
                            }
                        }
                    }
                }
            }
        }

        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()
        for (i in 0 until dataArr.length()) {
            val ch = dataArr.optJSONObject(i) ?: continue
            val chId = ch.optString("id").trim()
            if (chId.isBlank()) continue
            val attrs = ch.optJSONObject("attributes") ?: continue
            if (!attrs.optString("externalUrl", "").isNullOrBlank() && attrs.optString("externalUrl") != "null") continue
            val pagesCount = attrs.optInt("pages", -1)
            if (pagesCount == 0) continue
            val chNum = attrs.optString("chapter", "").takeIf { it != "null" }.orEmpty()
            val chTitle = attrs.optString("title", "").takeIf { it != "null" }.orEmpty()
            val lang = attrs.optString("translatedLanguage", "").takeIf { it != "null" }.orEmpty()
            val label = buildString {
                if (chNum.isNotBlank()) append("Cap. $chNum") else append("Capítulo ${chapters.size + 1}")
                if (chTitle.isNotBlank()) append(" - $chTitle")
                if (lang.isNotBlank()) append(" [${lang.uppercase()}]")
            }
            val chUrl = "https://mangadex.org/chapter/$chId"
            val canon = normalizeChapterUrl(chUrl)
            if (seen.add(canon)) {
                val ord = chapters.size + 1
                chapters.add(
                    DiscoveredChapterLink(
                        id = canon,
                        index = ord,
                        title = label.take(120),
                        url = chUrl,
                        canonicalUrl = canon,
                        discoveryOrder = ord,
                        selected = true,
                        status = DiscoveredChapterStatus.SELECTED
                    )
                )
            }
        }
        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = fallbackUrl,
            siteName = "MangaDex",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary.take(400),
            suggestedType = CrawlTargetType.MANGA,
            chapters = chapters
        )
    }

    fun parseWattpadStoryJson(storyJson: String, fallbackUrl: String): WebSeriesCrawlDraft? {
        return runCatching {
            val obj = JSONObject(storyJson)
            val title = obj.optString("title", "").trim().ifBlank { "Historia Wattpad" }
            val userObj = obj.optJSONObject("user")
            val author = userObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: userObj?.optString("username")?.takeIf { it.isNotBlank() }
                ?: "Wattpad"
            val summary = obj.optString("description", "").trim()
            val coverUrl = obj.optString("cover", "").trim()
            val parts = obj.optJSONArray("parts") ?: return null
            val chapters = mutableListOf<DiscoveredChapterLink>()
            val seen = linkedSetOf<String>()
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                val pId = p.optString("id", "").trim()
                val pUrl = p.optString("url", "").trim().ifBlank {
                    if (pId.isNotBlank()) "https://www.wattpad.com/$pId" else ""
                }
                if (pUrl.isBlank()) continue
                val canon = normalizeChapterUrl(pUrl)
                if (!seen.add(canon)) continue
                val isPaywalled = p.optBoolean("isPaywalled", false)
                val ord = chapters.size + 1
                chapters.add(
                    DiscoveredChapterLink(
                        id = canon,
                        index = ord,
                        title = p.optString("title", "Parte $ord").ifBlank { "Parte $ord" },
                        url = pUrl,
                        canonicalUrl = canon,
                        discoveryOrder = ord,
                        isLocked = isPaywalled,
                        lockReason = if (isPaywalled) "Capítulo de pago en Wattpad" else "",
                        selected = !isPaywalled,
                        status = if (isPaywalled) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                    )
                )
            }
            if (chapters.isEmpty()) null else WebSeriesCrawlDraft(
                sourceUrl = fallbackUrl,
                siteName = "Wattpad",
                seriesTitle = title.take(120),
                author = author.take(80),
                summary = summary.take(400),
                coverUrl = coverUrl,
                suggestedType = CrawlTargetType.NOVEL,
                chapters = chapters
            )
        }.getOrNull()
    }

    private fun parseRoyalRoadHtml(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val title = extractRegexText(html, """<h1[^>]*>(.*?)</h1>""").ifBlank { extractTitleTag(html) }.ifBlank { "RoyalRoad" }
        val author = extractRegexText(html, """<a[^>]+href=["']/profile/\d+[^"']*["'][^>]*>(.*?)</a>""").ifBlank { "RoyalRoad" }
        val summary = extractBalancedBlockByMarker(html, listOf("description", "fic-header"))?.let { stripHtmlText(it).take(400) }.orEmpty()
        val coverUrl = Regex("""<img[^>]*class=["'][^"']*thumbnail[^"']*["'][^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { resolveAbsUrl(baseUrl, it) }
            ?: extractMetaContent(html, "og:image").takeIf { it.isNotBlank() }?.let { resolveAbsUrl(baseUrl, it) }.orEmpty()
        val chapters = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()

        val jsonMatch = Regex("""window\.chapters\s*=\s*(\[[\s\S]*?\]);""").find(html)?.groupValues?.getOrNull(1)
        if (!jsonMatch.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(jsonMatch)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val rawUrl = obj.optString("url", "").trim()
                    val abs = resolveAbsUrl(baseUrl, rawUrl) ?: continue
                    val canon = normalizeChapterUrl(abs)
                    if (seen.add(canon)) {
                        val ord = chapters.size + 1
                        chapters.add(
                            DiscoveredChapterLink(
                                id = canon,
                                index = ord,
                                title = obj.optString("title", "Chapter $ord").ifBlank { "Chapter $ord" },
                                url = abs,
                                canonicalUrl = canon,
                                discoveryOrder = ord,
                                selected = true,
                                status = DiscoveredChapterStatus.SELECTED
                            )
                        )
                    }
                }
            }
        }

        if (chapters.isEmpty()) {
            val rowLinkRe = Regex("""<a[^>]+href=["'](/fiction/\d+/[^"']+/chapter/\d+[^"']*)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            rowLinkRe.findAll(html).forEach { m ->
                val abs = resolveAbsUrl(baseUrl, m.groupValues[1]) ?: return@forEach
                val canon = normalizeChapterUrl(abs)
                if (seen.add(canon)) {
                    val ord = chapters.size + 1
                    chapters.add(
                        DiscoveredChapterLink(
                            id = canon,
                            index = ord,
                            title = stripHtmlText(m.groupValues[2]).ifBlank { "Chapter $ord" },
                            url = abs,
                            canonicalUrl = canon,
                            discoveryOrder = ord,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                }
            }
        }

        if (chapters.isEmpty()) return null
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = "RoyalRoad",
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = CrawlTargetType.NOVEL,
            chapters = chapters
        )
    }

    fun parseGenericHtmlChaptersAndFallback(html: String, baseUrl: String): WebSeriesCrawlDraft? {
        val host = runCatching { URI(baseUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        val siteName = host.removePrefix("www.").ifBlank { "Web" }
        val title = extractRegexText(html, """<h1[^>]*>(.*?)</h1>""")
            .ifBlank { extractMetaContent(html, "og:title") }
            .ifBlank { extractTitleTag(html) }
            .ifBlank { "Obra Web" }
        val author = extractRegexText(html, """<a[^>]*rel=["']author["'][^>]*>(.*?)</a>""")
            .ifBlank { extractMetaContent(html, "author") }
            .ifBlank { siteName }
        val summary = extractMetaContent(html, "og:description")
            .ifBlank { extractMetaContent(html, "description") }
            .take(400)
        val coverUrl = extractMetaContent(html, "og:image")
            .ifBlank { extractMetaContent(html, "twitter:image") }
            .takeIf { it.isNotBlank() && !it.contains("avatar", true) && !it.contains("logo", true) }
            ?.let { resolveAbsUrl(baseUrl, it) }.orEmpty()

        val cleanCur = normalizeChapterUrl(baseUrl)
        val links = mutableListOf<DiscoveredChapterLink>()
        val seen = linkedSetOf<String>()

        fun addCandidate(rawTitle: String, rawHref: String, locked: Boolean = false, reason: String = "") {
            val abs = resolveAbsUrl(baseUrl, rawHref) ?: return
            val canon = normalizeChapterUrl(abs)
            if (canon.isBlank() || canon == cleanCur || !seen.add(canon)) return
            val label = stripHtmlText(rawTitle).replace(Regex("""\s+"""), " ").trim().take(120)
            if (label.isBlank()) return
            if (Regex("""^(siguiente|anterior|next|prev|leer primero|first|last)$""", RegexOption.IGNORE_CASE).matches(label)) return
            val ord = links.size + 1
            links.add(
                DiscoveredChapterLink(
                    id = canon,
                    index = ord,
                    title = label,
                    url = abs,
                    canonicalUrl = canon,
                    discoveryOrder = ord,
                    isLocked = locked,
                    lockReason = reason,
                    selected = !locked,
                    status = if (locked) DiscoveredChapterStatus.LOCKED else DiscoveredChapterStatus.SELECTED
                )
            )
        }

        // 1. Dedicated chapter containers (Madara, Themesia, Chapter-list, ScribbleHub AJAX)
        val containerBlocks = buildList {
            extractBalancedBlockByMarker(html, listOf("listing-chapters_wrap", "wp-manga-chapters-list", "kuro-madara-ajax"))?.let(::add)
            extractBalancedBlockByMarker(html, listOf("chapterlist", "eplister", "chapter-list", "chapters-list", "kuro-sh-ajax"))?.let(::add)
        }
        val anchorRe = Regex("""<a\b([^>]*)href=["']([^"']+)["']([^>]*)>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        for (block in containerBlocks) {
            anchorRe.findAll(block).forEach { m ->
                val attrs = "${m.groupValues[1]} ${m.groupValues[3]}"
                val locked = Regex("""(lock|vip|premium|coin)""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
                addCandidate(m.groupValues[4], m.groupValues[2], locked, if (locked) "Bloqueado" else "")
            }
        }

        // 2. <select> chapter dropdowns
        if (links.size < 2) {
            val selectRe = Regex("""<select\b[^>]*>(.*?)</select>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val optionRe = Regex("""<option\b([^>]*)>(.*?)</option>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            for (selMatch in selectRe.findAll(html)) {
                val opts = optionRe.findAll(selMatch.groupValues[1]).toList()
                if (opts.size < 2) continue
                val selectCandidates = mutableListOf<Pair<String, String>>()
                for (opt in opts) {
                    val attrs = opt.groupValues[1]
                    val target = Regex("""(?:data-url|data-href|value)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(attrs)
                        .map { it.groupValues[1].trim() }
                        .firstOrNull { it.startsWith("http", true) || it.startsWith("/") }
                    if (!target.isNullOrBlank()) {
                        selectCandidates.add(opt.groupValues[2] to target)
                    }
                }
                if (selectCandidates.size >= 2) {
                    selectCandidates.forEach { (t, h) -> addCandidate(t, h) }
                    break
                }
            }
        }

        // 3. Same-origin anchor clustering
        if (links.size < 2) {
            val origin = extractOrigin(baseUrl)
            val chapPattern = Regex("""(chapter|capitulo|cap[-_/]?|ch[-_/]?|ep[-_/]?|episode|parte|part|tomo|vol|reader|read|leer|ver)""", RegexOption.IGNORE_CASE)
            val galleryViewerHrefRe = Regex("""/(?:g|d|gallery|doujin)/(?:[^/]+/)?\d+/\d+/?$""", RegexOption.IGNORE_CASE)
            val clustered = mutableListOf<Pair<String, String>>()
            val clusterHtml = buildString {
                var stripped = html
                listOf("thumbnail-container", "gallerythumbs", "related-container", "more-like-this", "similar-galleries").forEach { marker ->
                    extractBalancedBlockByMarker(stripped, listOf(marker))?.let { blk ->
                        stripped = stripped.replace(blk, " ")
                    }
                }
                append(stripped)
            }
            anchorRe.findAll(clusterHtml).forEach { m ->
                val abs = resolveAbsUrl(baseUrl, m.groupValues[2]) ?: return@forEach
                if (origin.isNotBlank() && !abs.startsWith(origin, ignoreCase = true)) return@forEach
                val absPath = runCatching { URI(abs).path.orEmpty() }.getOrDefault("")
                if (galleryViewerHrefRe.containsMatchIn(absPath)) return@forEach
                val inner = m.groupValues[4]
                val label = stripHtmlText(inner)
                if (inner.contains("<img", ignoreCase = true) && Regex("""^(?:\d+|page\s*\d*)$""", RegexOption.IGNORE_CASE).matches(label.trim())) return@forEach
                if (label.length in 1..100 && (chapPattern.containsMatchIn(abs) || Regex("""^(cap|ch|ep|#|capitulo|chapter|parte|tomo|\d+)""", RegexOption.IGNORE_CASE).containsMatchIn(label))) {
                    clustered.add(label to abs)
                }
            }
            if (clustered.size >= 2) {
                clustered.forEach { (l, u) -> addCandidate(l, u) }
            }
        }

        // Reverse descending chapter lists (newest chapter first is standard on Madara/Themesia)
        if (links.size >= 2) {
            val sampledNums = links.chunked(maxOf(1, links.size / 10)).mapNotNull { chunk ->
                val item = chunk.first()
                Regex("""(?:cap[ií]tulo|chapter|cap\.?|ch\.?|ep\.?|#)?\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
                    .find(item.title)?.groupValues?.getOrNull(1)?.toFloatOrNull()
                    ?: Regex("""(\d+(?:\.\d+)?)/?$""").find(item.url)?.groupValues?.getOrNull(1)?.toFloatOrNull()
            }
            if (sampledNums.size >= 2) {
                var desc = 0
                var asc = 0
                for (i in 1 until sampledNums.size) {
                    if (sampledNums[i] < sampledNums[i - 1]) desc++ else if (sampledNums[i] > sampledNums[i - 1]) asc++
                }
                if (desc > asc && desc >= 1) {
                    val reversed = links.reversed().mapIndexed { idx, l -> l.copy(index = idx + 1, discoveryOrder = idx + 1) }
                    links.clear()
                    links.addAll(reversed)
                }
            }
        }

        val hasMangaSignals = html.contains("wp-manga-chapter", ignoreCase = true) ||
            html.contains("ts_reader", ignoreCase = true) ||
            html.contains("chapterlist", ignoreCase = true) ||
            html.contains("reading-content", ignoreCase = true) ||
            html.contains("thumbnail-container", ignoreCase = true) ||
            html.contains("gallerythumb", ignoreCase = true) ||
            html.contains("_gallery", ignoreCase = true) ||
            html.contains("image-container", ignoreCase = true) ||
            Regex("""/(?:g|d)/\d+/?""", RegexOption.IGNORE_CASE).containsMatchIn(baseUrl) ||
            Regex("""manga|comic|webtoon|manhwa|manhua|scan|lectormanga|asura|tmo|olympus|leercapitulo|hentai|doujin""", RegexOption.IGNORE_CASE).containsMatchIn("$host $baseUrl")

        var suggestedType = if (hasMangaSignals) CrawlTargetType.MANGA else CrawlTargetType.NOVEL
        var warning: String? = null

        // 4. Single-chapter fallback over HTTP (only when page has genuine static content and is NOT an empty SPA shell)
        if (links.isEmpty()) {
            val mangaImgs = parseThemesiaReaderScriptImages(html, baseUrl)
                .ifEmpty { parseGenericHtmlMangaImages(html, baseUrl) }
            val galleryViewerMatches = Regex("""href=["']([^"']*/(?:g|d|gallery|doujin)/(?:[^/"']+/)?\d+/\d+/?)["']""", RegexOption.IGNORE_CASE)
                .findAll(html).map { it.groupValues[1] }.distinct().take(4).count()
            val galleryThumbBlock = extractBalancedBlockByMarker(html, listOf("thumbnail-container", "gallerythumbs", "thumb-container"))
            val galleryBlockImgs = galleryThumbBlock?.let {
                Regex("""<img\b""", RegexOption.IGNORE_CASE).findAll(it).take(4).count()
            } ?: 0
            if (mangaImgs.size >= 2 || galleryViewerMatches >= 2 || galleryBlockImgs >= 2) {
                suggestedType = CrawlTargetType.MANGA
                links.add(
                    DiscoveredChapterLink(
                        id = cleanCur.ifBlank { baseUrl },
                        index = 1,
                        title = title.take(120),
                        url = baseUrl,
                        canonicalUrl = cleanCur.ifBlank { baseUrl },
                        discoveryOrder = 1,
                        selected = true,
                        status = DiscoveredChapterStatus.SELECTED
                    )
                )
                warning = "Se detectó un capítulo individual directo (sin listado de serie)."
            } else {
                val article = extractGenericArticleHtmlFragment(html)
                val plain = article?.let { WebTextStorage.htmlToEditablePlainText(it) }.orEmpty()
                val words = plain.split(Regex("""\s+""")).count { it.isNotBlank() }
                if (words >= 30) {
                    suggestedType = CrawlTargetType.NOVEL
                    links.add(
                        DiscoveredChapterLink(
                            id = cleanCur.ifBlank { baseUrl },
                            index = 1,
                            title = title.take(120),
                            url = baseUrl,
                            canonicalUrl = cleanCur.ifBlank { baseUrl },
                            discoveryOrder = 1,
                            selected = true,
                            status = DiscoveredChapterStatus.SELECTED
                        )
                    )
                    warning = "Se detectó un capítulo o lectura directa de esta página."
                }
            }
        }

        if (links.isEmpty()) return null
        val sortedLinks = sortChaptersNaturally(links)
        return WebSeriesCrawlDraft(
            sourceUrl = baseUrl,
            siteName = siteName,
            seriesTitle = title.take(120),
            author = author.take(80),
            summary = summary,
            coverUrl = coverUrl,
            suggestedType = suggestedType,
            warningMessage = warning,
            chapters = sortedLinks
        )
    }

    private fun extractOrigin(rawUrl: String): String = runCatching {
        val u = URL(rawUrl)
        "${u.protocol}://${u.authority}"
    }.getOrDefault("")

    private fun resolveAbsUrl(baseUrl: String, href: String): String? {
        val t = href.trim()
        if (t.isBlank() || t.startsWith("javascript:", true) || t.startsWith("#") || t.startsWith("mailto:", true)) return null
        return runCatching {
            val resolved = if (t.startsWith("//")) {
                val scheme = if (baseUrl.startsWith("http://", true)) "http:" else "https:"
                "$scheme$t"
            } else {
                URL(URL(baseUrl), t).toString()
            }
            resolved.substringBefore('#')
        }.getOrNull()
    }

    private fun extractTitleTag(html: String): String =
        Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtmlText).orEmpty()

    private fun decodeHtmlEntitiesSafely(raw: String): String {
        if (raw.isEmpty()) return ""
        return runCatching {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
        }.getOrElse {
            raw.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
        }
    }

    private fun extractMetaContent(html: String, key: String): String {
        val r1 = Regex("""<meta[^>]+(?:property|name)=["']$key["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val r2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$key["']""", RegexOption.IGNORE_CASE)
        val raw = r1.find(html)?.groupValues?.getOrNull(1) ?: r2.find(html)?.groupValues?.getOrNull(1).orEmpty()
        return decodeHtmlEntitiesSafely(raw).trim()
    }

    private fun extractRegexText(html: String, pattern: String): String =
        Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtmlText).orEmpty()

    private fun stripHtmlText(raw: String): String {
        val noTags = raw.replace(Regex("""<[^>]+>"""), " ")
        return decodeHtmlEntitiesSafely(noTags)
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun httpPostForm(targetUrl: String, formBody: String, cookies: String, referer: String): String? {
        return runCatching {
            val urlObj = URL(targetUrl)
            val conn = (urlObj.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 8_000
                readTimeout = 14_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("User-Agent", settingsUserAgentFallback(null))
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                setRequestProperty("Accept", "text/html,application/json,*/*;q=0.8")
                setRequestProperty("Accept-Encoding", "gzip")
                if (referer.isNotBlank()) {
                    setRequestProperty("Referer", referer)
                    extractOrigin(referer).takeIf { it.isNotBlank() }?.let { setRequestProperty("Origin", it) }
                }
                if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
            }
            try {
                conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val rawStream = conn.inputStream
                val stream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) GZIPInputStream(rawStream) else rawStream
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /**
     * HTTP/API-first fast extractor for Wattpad, AO3, and clean HTML novel chapters.
     * Falls back to offscreen WebView only when JS rendering or challenge solving is required.
     */
    suspend fun extractSingleNovelChapterFast(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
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
        return withOffscreenWebViewPermit {
            extractSingleNovelChapterOffscreen(context, chapterLink, adGuardEnabled, onStatus = onStatus)
        }
    }

    private fun tryExtractNovelViaHttp(chapterLink: DiscoveredChapterLink): CrawledChapterNovelResult? {
        val url = chapterLink.url.trim()
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        val cookies = HiddenWebViewHost.getCookiesForUrl(url)

        // 1. Wattpad API fast path (wattpad.com/<partId>-... or /story/.../part/<partId>)
        if (host.contains("wattpad.com")) {
            val partMatch = Regex("""wattpad\.com/(?:story/\d+/part/)?(\d{5,})""", RegexOption.IGNORE_CASE).find(url)
            val partId = partMatch?.groupValues?.getOrNull(1)
            if (!partId.isNullOrBlank()) {
                var resolvedTitle = chapterLink.title.trim()
                val hasUsefulTitle = resolvedTitle.isNotBlank() &&
                    !resolvedTitle.startsWith("Parte", ignoreCase = true) &&
                    !resolvedTitle.startsWith("Capítulo", ignoreCase = true)

                if (hasUsefulTitle) {
                    val fastStoryHtml = httpGetText(
                        "https://www.wattpad.com/apiv2/storytext?id=$partId",
                        cookies = cookies,
                        referer = url
                    )
                    if (!fastStoryHtml.isNullOrBlank()) {
                        val lowerFast = fastStoryHtml.lowercase()
                        if (lowerFast.contains("coin-wall") || lowerFast.contains("paid-story-badge") || lowerFast.contains("part-locked")) {
                            return CrawledChapterNovelResult(null, "LOCKED:Capítulo de pago bloqueado en Wattpad.")
                        }
                        val fastParsed = buildChapterFromRawHtmlFragment(
                            fragmentHtml = fastStoryHtml,
                            chapterIndex = chapterLink.index,
                            chapterTitle = resolvedTitle,
                            minWords = 12,
                            baseUrl = url
                        )
                        if (fastParsed != null) {
                            return CrawledChapterNovelResult(chapter = fastParsed)
                        }
                    }
                }

                // Metadata + fallback fetch when title is missing/generic or storytext was locked/empty
                val metaJson = httpGetText(
                    "https://www.wattpad.com/api/v3/parts/$partId?fields=id,title,isPaywalled,text_url",
                    cookies = cookies,
                    referer = url
                )
                if (!metaJson.isNullOrBlank()) {
                    val metaObj = runCatching { JSONObject(metaJson) }.getOrNull()
                    if (metaObj != null) {
                        if (metaObj.optBoolean("isPaywalled", false)) {
                            return CrawledChapterNovelResult(null, "LOCKED:Este capítulo de Wattpad es de pago o requiere autorización de cuenta.")
                        }
                        val apiTitle = metaObj.optString("title", "").trim()
                        if (apiTitle.isNotBlank() && !hasUsefulTitle) {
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
                        minWords = 12,
                        baseUrl = url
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
        if (isCloudflareChallengeText(html)) {
            return null // Fallback to interactive/offscreen WebView
        }
        if ((host.contains("webnovel.com") && (lower.contains("j_locked") || lower.contains("chapter-lock") || lower.contains("pay-box"))) ||
            (host.contains("wattpad.com") && (lower.contains("paid-story-badge") || lower.contains("coin-wall")))
        ) {
            return CrawledChapterNovelResult(null, "LOCKED:Capítulo VIP o de pago en el sitio de origen.")
        }

        if (host.contains("webnovel.com")) {
            val wnRes = KuroNovelParsers.parseWebNovelChapterHtmlOrNextData(html, chapterLink.index, chapterLink.title, url)
            if (wnRes != null) return wnRes
        }

        val pageTitle = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)
            ?.let { decodeHtmlEntitiesSafely(it).trim() }
            .orEmpty()

        val extractedFragment = when {
            host.contains("archiveofourown.org") || host.contains("archive.transformativeworks.org") || host == "ao3.org" -> extractAo3ChapterHtmlFragment(html)
            host.contains("wattpad.com") -> extractBalancedBlockByMarker(html, listOf("panel-reading", "part-content"))
            host.contains("webnovel.com") -> extractBalancedBlockByMarker(html, listOf("cha-words", "cha-content"))
            else -> KuroNovelParsers.extractReadableNovelFragment(html) ?: extractGenericArticleHtmlFragment(html)
        } ?: return null

        val chapter = buildChapterFromRawHtmlFragment(
            fragmentHtml = extractedFragment,
            chapterIndex = chapterLink.index,
            chapterTitle = chapterLink.title.ifBlank { pageTitle.ifBlank { "Capítulo ${chapterLink.index}" } },
            minWords = 25,
            baseUrl = url
        ) ?: return null

        return CrawledChapterNovelResult(chapter = chapter)
    }

    private fun httpGetText(
        targetUrl: String,
        cookies: String,
        referer: String,
        additionalHeaders: Map<String, String> = emptyMap()
    ): String? {
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .get()
            .header("User-Agent", settingsUserAgentFallback(null))
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
        if (referer.isNotBlank()) reqBuilder.header("Referer", referer)
        if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)
        additionalHeaders.forEach { (name, value) -> reqBuilder.header(name, value) }

        return runCatching {
            crawlerHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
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

    internal fun extractBalancedBlockByMarker(html: String, markers: List<String>): String? {
        for (marker in markers) {
            val markerPattern = Regex.escape(marker).replace("\\ ", "\\s+")
            val attrRegex = Regex(
                """<(div|article|section|main|ul|ol|blockquote|dl|tbody|table|p|span|form)\b[^>]*\b(?:id|class)\s*=\s*(?:"[^"]*(?<![a-z0-9.])$markerPattern(?![a-z0-9.])[^"]*"|'[^']*(?<![a-z0-9.])$markerPattern(?![a-z0-9.])[^']*')[^>]*>""",
                setOf(RegexOption.IGNORE_CASE)
            )
            var bestCandidate: String? = null
            var bestScore = -1
            for (match in attrRegex.findAll(html)) {
                val tagName = match.groupValues[1].lowercase(Locale.ROOT)
                val bodyStart = match.range.last + 1
                val openPrefix = "<$tagName"
                val closeTag = "</$tagName>"
                var depth = 1
                var cursor = bodyStart
                var extracted: String? = null
                while (depth > 0 && cursor < html.length) {
                    var nextOpen = html.indexOf(openPrefix, cursor, ignoreCase = true)
                    while (nextOpen >= 0) {
                        val afterIdx = nextOpen + openPrefix.length
                        val nextCh = if (afterIdx < html.length) html[afterIdx] else '>'
                        if (nextCh == '>' || nextCh == '/' || nextCh.isWhitespace()) break
                        nextOpen = html.indexOf(openPrefix, afterIdx, ignoreCase = true)
                    }
                    val nextClose = html.indexOf(closeTag, cursor, ignoreCase = true)
                    if (nextClose < 0) break
                    if (nextOpen in 0 until nextClose) {
                        depth++
                        cursor = nextOpen + openPrefix.length
                    } else {
                        depth--
                        if (depth == 0) {
                            extracted = html.substring(bodyStart, nextClose)
                            break
                        }
                        cursor = nextClose + closeTag.length
                    }
                }
                if (!extracted.isNullOrBlank()) {
                    val textLen = extracted.replace(Regex("""<[^>]+>"""), " ").trim().length
                    val imgCount = Regex("""<img\b""", RegexOption.IGNORE_CASE).findAll(extracted).take(3).count()
                    val score = if (imgCount > 0 && tagName != "p") textLen + (imgCount * 250) else textLen
                    if (score > bestScore) {
                        bestScore = score
                        bestCandidate = extracted
                    }
                    if (textLen >= 160 || extracted.contains("<a ", ignoreCase = true) || imgCount >= 2) {
                        return extracted
                    }
                }
            }
            if (bestCandidate != null) return bestCandidate
        }
        return null
    }

    private fun buildChapterFromRawHtmlFragment(
        fragmentHtml: String,
        chapterIndex: Int,
        chapterTitle: String,
        minWords: Int,
        baseUrl: String = ""
    ): ExtractedNovelChapter? {
        if (fragmentHtml.isBlank()) return null
        val cleaned = fragmentHtml
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<noscript\b[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<(button|svg|iframe)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<span[^>]*class=["'][^"']*(comment|badge|num-comment|comment-marker)[^"']*["'][^>]*>.*?</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<h3[^>]*class=["']landmark[^"']*["'][^>]*>.*?</h3>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")

        // Preserve meaningful chapter illustrations / photos before plain text cleanup
        val preservedImgs = mutableListOf<Pair<String, String>>()
        val seenImgUrls = hashSetOf<String>()
        val imgTagRe = Regex("""<img\b([^>]*)/?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val withMarkers = imgTagRe.replace(cleaned) { match ->
            val attrs = match.groupValues[1]
            val rawSrc = listOf("data-src", "data-original", "data-lazy-src", "data-cfsrc", "src")
                .firstNotNullOfOrNull { attr ->
                    Regex("""\b$attr\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(attrs)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
                }.orEmpty()
            if (rawSrc.isBlank() ||
                rawSrc.startsWith("data:image/svg", ignoreCase = true) ||
                Regex("""1x1|blank\.gif|spacer|pixel|avatar|emoji|emoticon|badge|spinner|loader""", RegexOption.IGNORE_CASE).containsMatchIn("$rawSrc $attrs")
            ) {
                ""
            } else {
                val resolved = if (rawSrc.startsWith("data:image/", ignoreCase = true)) {
                    rawSrc
                } else if (baseUrl.isNotBlank()) {
                    resolveAbsUrl(baseUrl, rawSrc) ?: rawSrc
                } else {
                    rawSrc
                }
                if (resolved.isBlank() || !seenImgUrls.add(resolved)) {
                    ""
                } else {
                    val alt = Regex("""\balt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(attrs)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    val idx = preservedImgs.size
                    preservedImgs.add(resolved to alt)
                    "\n\n__KURO_IMG_${idx}__\n\n"
                }
            }
        }

        val plain = WebTextStorage.htmlToEditablePlainText(withMarkers)
        val markerRe = Regex("""^__KURO_IMG_(\d+)__$""")
        val paragraphs = plain
            .split(Regex("\\n\\s*\\n+"))
            .map { it.trim() }
            .filter { it.isNotBlank() && !Regex("""^\d{1,4}$""").matches(it) }

        val textOnly = paragraphs.filterNot { markerRe.matches(it) }.joinToString("\n\n")
        val words = textOnly.split(Regex("\\s+")).count { it.isNotBlank() }
        if (words < minWords && preservedImgs.isEmpty()) return null

        val htmlOut = paragraphs.joinToString("\n") { para ->
            val m = markerRe.matchEntire(para)
            if (m != null) {
                val idx = m.groupValues[1].toIntOrNull()
                val pair = idx?.let { preservedImgs.getOrNull(it) }
                if (pair != null) {
                    val safeSrc = pair.first.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                    val safeAlt = pair.second.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                    "<p class=\"epub-img-wrap\"><img src=\"$safeSrc\" alt=\"$safeAlt\" /></p>"
                } else ""
            } else {
                WebTextStorage.plainTextToHtmlBody(para)
            }
        }

        return ExtractedNovelChapter(
            id = "crawl_fast_${chapterIndex}_${System.currentTimeMillis()}",
            chapterNumber = chapterIndex,
            title = chapterTitle.ifBlank { "Capítulo $chapterIndex" },
            htmlBody = htmlOut,
            plainPreview = textOnly.ifBlank { "[Capítulo ilustrado]" }.take(260),
            wordCount = words,
            selected = true
        )
    }

    suspend fun extractSingleNovelChapterOffscreen(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): CrawledChapterNovelResult {
        if (chapterLink.isLocked) {
            return CrawledChapterNovelResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }
        val outcome = runOffscreenScriptWithRetryOutcome(
            context = context,
            targetUrl = chapterLink.url,
            script = WebNovelExtractor.NOVEL_PAGE_SCANNER_JS,
            adGuardEnabled = adGuardEnabled,
            allowImagesAndLazyScroll = false,
            onStatus = onStatus
        )
        val raw = outcome.rawJson
        if (raw.isNullOrBlank() || raw == "null") {
            return CrawledChapterNovelResult(
                null,
                outcome.errorReason ?: "Tiempo de espera agotado o error de carga"
            )
        }

        val draft = WebNovelExtractor.parseScannedNovelJson(raw, chapterLink.url, chapterLink.title)
            ?: return CrawledChapterNovelResult(
                null,
                outcome.errorReason ?: "No se pudo leer el contenido HTML"
            )

        if (draft.isProtectedOrLocked) {
            return CrawledChapterNovelResult(null, draft.protectionReason ?: "Contenido protegido/bloqueado")
        }

        val ch = draft.chapters.firstOrNull()
            ?: return CrawledChapterNovelResult(
                null,
                outcome.errorReason ?: "Sin texto legible en este capítulo"
            )

        return CrawledChapterNovelResult(
            chapter = ch.copy(
                id = "crawl_n_${chapterLink.index}_${System.currentTimeMillis()}",
                chapterNumber = chapterLink.index,
                title = chapterLink.title.ifBlank { ch.title }
            )
        )
    }

    /**
     * Ejecuta exactamente el mismo motor de captura manual que «Capturar Imágenes (Manga)»
     * en WebBrowserScreen (`WebPageImageScanner.PAGE_IMAGE_SCANNER_JS` + `parseScannedImagesJson`),
     * abriendo automáticamente cada enlace de capítulo en un WebView real adjunto a ventana (invisible),
     * con User-Agent real de navegador, cookies, AdGuard DNS + anti-redirección y scroll progresivo.
     * Webtoon y MangaDex usan primero sus APIs oficiales.
     */
    suspend fun extractSingleMangaChapterFast(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): CrawledChapterMangaResult {
        if (chapterLink.isLocked) {
            return CrawledChapterMangaResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }

        val t0 = android.os.SystemClock.elapsedRealtime()
        val fastHttpResult = withContext(Dispatchers.IO) {
            runCatching { tryExtractMangaViaHttp(chapterLink, context) }.getOrNull()
        }
        if (fastHttpResult != null && fastHttpResult.stagedChapter != null) {
            val elapsedFast = (android.os.SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
            com.example.data.system.AdaptiveResourceManager.recordNetworkOutcome(
                durationMs = elapsedFast,
                isRateLimited = false,
                isSuccess = true
            )
            return fastHttpResult
        }

        val result = withOffscreenWebViewPermit {
            extractSingleMangaChapterOffscreen(context, chapterLink, adGuardEnabled, onStatus)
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

    private fun tryExtractMangaViaHttp(
        chapterLink: DiscoveredChapterLink,
        context: Context? = null
    ): CrawledChapterMangaResult? {
        val url = chapterLink.url.trim()
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")

        if (isWebtoonsHost(host)) {
            val locale = runCatching {
                URI(url).path.orEmpty().split('/').firstOrNull { it.isNotBlank() }
            }.getOrNull()?.takeIf { it.matches(Regex("[a-zA-Z-]{2,8}")) } ?: "en"
            val cookies = webtoonsCookieHeader(getCachedCookiesForUrl(url), locale)
            val html = httpGetWebtoonsText(
                targetUrl = url,
                referer = "https://m.webtoons.com/",
                locale = locale,
                cookies = cookies,
                accept = "text/html,application/xhtml+xml"
            ) ?: return null
            val images = parseWebtoonsChapterImages(html, url)
            if (images.size < 3) {
                KuroDiagnostics.record(
                    operation = "image_filter",
                    stage = "WEBTOON_HTTP_FALLBACK",
                    message = "HTML rápido solo obtuvo ${images.size} imagen(es) en ${KuroDiagnostics.sanitizeUrl(url)}; delegando a WebView real."
                )
                return null
            }
            return CrawledChapterMangaResult(
                stagedChapter = StagedWebChapter(
                    id = "crawl_webtoon_${chapterLink.index}_${System.currentTimeMillis()}",
                    chapterNumber = chapterLink.index,
                    title = chapterLink.title.ifBlank { extractTitleTag(html).ifBlank { "Capítulo ${chapterLink.index}" } },
                    pageUrl = url,
                    userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                    cookies = cookies,
                    images = images
                )
            )
        }

        // 1. MangaDex official @home server JSON
        if (host.contains("mangadex.org")) {
            val chId = Regex("""mangadex\.org/chapter/([0-9a-fA-F-]{36})""").find(url)?.groupValues?.getOrNull(1)
            if (!chId.isNullOrBlank()) {
                val atHomeJson = httpGetText("https://api.mangadex.org/at-home/server/$chId", "", url)
                if (!atHomeJson.isNullOrBlank()) {
                    val imgs = parseMangaDexAtHomeImages(atHomeJson, url)
                    if (imgs.isNotEmpty()) {
                        return CrawledChapterMangaResult(
                            stagedChapter = StagedWebChapter(
                                id = "crawl_mdx_${chapterLink.index}_${System.currentTimeMillis()}",
                                chapterNumber = chapterLink.index,
                                title = chapterLink.title.ifBlank { "Capítulo ${chapterLink.index}" },
                                pageUrl = url,
                                userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                                cookies = "",
                                images = imgs
                            )
                        )
                    }
                }
            }
        }

        // 2. Direct SSR / Themesia / Madara / script-array HTTP fast path (skips full WebView visual load)
        val cookies = getCachedCookiesForUrl(url)
        val html = httpGetText(url, cookies = cookies, referer = url)
        if (!html.isNullOrBlank() && !isCloudflareChallengeText(html)) {
            val scriptImages = parseThemesiaReaderScriptImages(html, url)
            val directImages = if (scriptImages.size >= 2) {
                scriptImages
            } else {
                parseGenericHtmlMangaImages(html, url)
            }
            val validNonThumb = directImages.count { img ->
                val target = img.highResUrl ?: img.url
                target.startsWith("http", ignoreCase = true) && !WebPageImageScanner.isLikelyThumbnailUrl(target)
            }
            if (directImages.size >= 2 && validNonThumb >= 2 && directImages.none { it.url.startsWith("blob:", ignoreCase = true) }) {
                val upgraded = directImages.mapIndexed { idx, img ->
                    val rawMain = img.highResUrl ?: img.url
                    val derived = WebMangaCreator.deriveFullResolutionCandidates(rawMain, includeSpeculative = false)
                    val allCands = (derived + img.candidateUrls + listOfNotNull(img.highResUrl, img.url))
                        .map { WebMangaCreator.normalizeFetchUrl(it, url) }
                        .filter { it.isNotBlank() }
                        .distinct()
                    val nonThumbTop = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) } ?: rawMain
                    img.copy(
                        id = "http_m_${chapterLink.index}_$idx",
                        url = nonThumbTop,
                        highResUrl = nonThumbTop,
                        candidateUrls = allCands,
                        selected = true
                    )
                }
                return CrawledChapterMangaResult(
                    stagedChapter = StagedWebChapter(
                        id = "crawl_http_${chapterLink.index}_${System.currentTimeMillis()}",
                        chapterNumber = chapterLink.index,
                        title = chapterLink.title.ifBlank { extractTitleTag(html).ifBlank { "Capítulo ${chapterLink.index}" } },
                        pageUrl = url,
                        userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                        cookies = cookies,
                        images = upgraded
                    )
                )
            }
        }

        return null
    }

    fun parseMangaDexAtHomeImages(atHomeJson: String, chapterUrl: String): List<ExtractedWebImage> {
        return runCatching {
            val root = JSONObject(atHomeJson)
            val baseUrl = root.optString("baseUrl", "").trimEnd('/')
            val ch = root.optJSONObject("chapter") ?: return emptyList()
            val hash = ch.optString("hash", "").trim()
            if (baseUrl.isBlank() || hash.isBlank()) return emptyList()
            val dataArr = ch.optJSONArray("data")
            val saverArr = ch.optJSONArray("dataSaver")
            val (folder, files) = if (dataArr != null && dataArr.length() > 0) {
                "data" to dataArr
            } else if (saverArr != null && saverArr.length() > 0) {
                "data-saver" to saverArr
            } else {
                return emptyList()
            }
            buildList {
                for (i in 0 until files.length()) {
                    val fileName = files.optString(i).trim()
                    if (fileName.isBlank()) continue
                    val fullUrl = "$baseUrl/$folder/$hash/$fileName"
                    add(
                        ExtractedWebImage(
                            id = "mdx_$i",
                            url = fullUrl,
                            highResUrl = fullUrl,
                            selected = true
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun parseThemesiaReaderScriptImages(html: String, baseUrl: String): List<ExtractedWebImage> {
        val m = Regex("""ts_reader\.run\(\s*(\{[\s\S]*?\})\s*\)\s*;?""").find(html) ?: return emptyList()
        return runCatching {
            val json = JSONObject(m.groupValues[1])
            val sources = json.optJSONArray("sources") ?: return emptyList()
            val out = mutableListOf<ExtractedWebImage>()
            val seen = linkedSetOf<String>()
            for (s in 0 until sources.length()) {
                val srcObj = sources.optJSONObject(s) ?: continue
                val imgs = srcObj.optJSONArray("images") ?: continue
                for (i in 0 until imgs.length()) {
                    val raw = imgs.optString(i).trim().replace("\\/", "/")
                    val abs = resolveAbsUrl(baseUrl, raw) ?: continue
                    if (seen.add(abs)) {
                        out.add(ExtractedWebImage(id = "ts_${out.size}", url = abs, highResUrl = abs, selected = true))
                    }
                }
                if (out.isNotEmpty()) break
            }
            out
        }.getOrDefault(emptyList())
    }

    fun parseGenericHtmlMangaImages(html: String, baseUrl: String): List<ExtractedWebImage> {
        val scopedBlock = extractBalancedBlockByMarker(
            html,
            listOf("reading-content", "readerarea", "container-chapter-reader", "chapter-content", "page-break", "chapter_imgs", "images_list", "reader-content", "comic-reader")
        )
        val strippedFullHtml by lazy {
            html.replace(Regex("""<(script|style|noscript|header|nav|footer|aside)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        }

        val junkRe = Regex("""(logo|avatar|banner|icon|favicon|emoji|badge|thumb|spinner|loader|loading|blank|placeholder|ads?|doubleclick|patreon|discord|ko-fi)""", RegexOption.IGNORE_CASE)
        val imgExtRe = Regex("""\.(?:jpe?g|png|webp|avif)(?:\?|$)""", RegexOption.IGNORE_CASE)
        val pictureRe = Regex("""<picture\b[^>]*>([\s\S]*?)</picture>""", RegexOption.IGNORE_CASE)
        val srcsetAttrRe = Regex("""\b(?:data-srcset|srcset)=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val imgTagRe = Regex("""<img\b([^>]*)>""", RegexOption.IGNORE_CASE)
        val attrPriority = listOf(
            "data-full-url", "data-full", "data-orig-file", "data-original-src",
            "data-original", "data-hires", "data-hi-res", "data-raw-src",
            "data-lazy-src", "data-src", "data-cfsrc", "data-wpfc-original-src", "src"
        )

        fun scanHtmlFragment(targetHtml: String, strictReaderScope: Boolean): List<ExtractedWebImage> {
            val out = mutableListOf<ExtractedWebImage>()
            val seen = linkedSetOf<String>()

            fun addImgUrl(rawUrl: String?, extraCandidates: List<String> = emptyList()) {
                val decoded = decodeHtmlEntitiesSafely(rawUrl?.trim()?.replace("\\/", "/") ?: return)
                if (decoded.isBlank() || decoded.startsWith("data:image/svg", true)) return
                val abs = if (decoded.startsWith("data:image/", true)) decoded else resolveAbsUrl(baseUrl, decoded) ?: return
                if (!abs.startsWith("data:image/", true) && junkRe.containsMatchIn(abs.substringAfterLast('/'))) return
                val normExtras = extraCandidates.mapNotNull { cand ->
                    val c = decodeHtmlEntitiesSafely(cand.trim().replace("\\/", "/"))
                    if (c.isBlank() || c.startsWith("data:image/svg", true)) null
                    else if (c.startsWith("data:image/", true)) c
                    else resolveAbsUrl(baseUrl, c)
                }.distinct()
                if (seen.add(abs)) {
                    val derived = WebMangaCreator.deriveFullResolutionCandidates(abs, includeSpeculative = false)
                    val allCands = (derived + normExtras + abs).distinct()
                    val preferred = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) } ?: abs
                    out.add(
                        ExtractedWebImage(
                            id = "himg_${out.size}",
                            url = preferred,
                            highResUrl = preferred,
                            selected = true,
                            candidateUrls = allCands
                        )
                    )
                }
            }

            // Check <picture> blocks first so <source srcset / data-srcset> high-res wins over fallback <img>
            val processedImgBlocks = hashSetOf<String>()
            for (pm in pictureRe.findAll(targetHtml)) {
                val inner = pm.groupValues[1]
                var bestPicUrl: String? = null
                var bestPicScore = -1
                val picCandidates = mutableListOf<String>()
                for (sm in srcsetAttrRe.findAll(inner)) {
                    val picked = WebPageImageScanner.pickHighestResolutionFromSrcset(sm.groupValues[1], baseUrl)
                    if (picked != null) {
                        picCandidates.add(picked.first)
                        if (picked.second >= bestPicScore) {
                            bestPicScore = picked.second
                            bestPicUrl = picked.first
                        }
                    }
                }
                val innerImg = imgTagRe.find(inner)
                if (innerImg != null) processedImgBlocks.add(innerImg.value)
                if (!bestPicUrl.isNullOrBlank()) {
                    addImgUrl(bestPicUrl, picCandidates)
                }
            }

            for (m in imgTagRe.findAll(targetHtml)) {
                if (m.value in processedImgBlocks) continue
                val attrs = m.groupValues[1]
                val cands = mutableListOf<String>()
                var explicitHiRes: String? = null
                for (attr in listOf("data-full-url", "data-full", "data-orig-file", "data-original-src", "data-original", "data-hires", "data-hi-res", "data-raw-src")) {
                    val am = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)
                    val cand = am?.groupValues?.getOrNull(1)?.trim()
                    if (!cand.isNullOrBlank() && !cand.startsWith("data:image/svg", true) && !cand.contains("blank.", true)) {
                        if (explicitHiRes == null) explicitHiRes = cand
                        cands.add(cand)
                    }
                }
                var srcsetBest: Pair<String, Int>? = null
                for (sm in srcsetAttrRe.findAll(attrs)) {
                    val picked = WebPageImageScanner.pickHighestResolutionFromSrcset(sm.groupValues[1], baseUrl)
                    if (picked != null) {
                        cands.add(picked.first)
                        if (srcsetBest == null || picked.second >= srcsetBest.second) {
                            srcsetBest = picked
                        }
                    }
                }
                var fallbackAttr: String? = null
                for (attr in attrPriority) {
                    val am = Regex("""\b$attr=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)
                    val cand = am?.groupValues?.getOrNull(1)?.trim()
                    if (!cand.isNullOrBlank() && !cand.startsWith("data:image/svg", true) && !cand.contains("blank.", true)) {
                        if (fallbackAttr == null) fallbackAttr = cand
                        cands.add(cand)
                    }
                }
                val picked = explicitHiRes
                    ?: srcsetBest?.first?.takeIf { !WebPageImageScanner.isLikelyThumbnailUrl(it) || fallbackAttr == null || WebPageImageScanner.isLikelyThumbnailUrl(fallbackAttr) }
                    ?: fallbackAttr
                val looksLikeChapterImage = picked != null && (
                    imgExtRe.containsMatchIn(picked) ||
                        picked.contains("image", true) ||
                        picked.contains("wp-content/uploads", true) ||
                        picked.startsWith("data:image/", true) ||
                        (strictReaderScope && !picked.contains(".svg", true))
                    )
                if (looksLikeChapterImage) {
                    addImgUrl(picked, cands)
                }
            }
            return out
        }

        var out = if (scopedBlock != null) scanHtmlFragment(scopedBlock, strictReaderScope = true) else emptyList()
        if (out.size < 2) {
            val fallback = scanHtmlFragment(strippedFullHtml, strictReaderScope = false)
            if (fallback.size > out.size) out = fallback
        }

        // Script array fallback (chapterImages, pageList, imageList)
        if (out.size < 2) {
            val seen = out.mapTo(linkedSetOf()) { it.url }
            val jsArrRe = Regex("""(?:chapterImages|chapter_data|pageList|imageList|images_list)\s*[:=]\s*(\[[\s\S]*?\])""", RegexOption.IGNORE_CASE)
            val added = out.toMutableList()
            jsArrRe.find(html)?.groupValues?.getOrNull(1)?.let { arrRaw ->
                runCatching {
                    val arr = JSONArray(arrRaw.replace("\\/", "/"))
                    for (i in 0 until arr.length()) {
                        val clean = decodeHtmlEntitiesSafely(arr.optString(i).trim())
                        if (clean.isBlank() || clean.startsWith("data:image/svg", true)) continue
                        val abs = if (clean.startsWith("data:image/", true)) clean else resolveAbsUrl(baseUrl, clean) ?: continue
                        if (!abs.startsWith("data:image/", true) && junkRe.containsMatchIn(abs.substringAfterLast('/'))) continue
                        if (seen.add(abs)) {
                            val derived = WebMangaCreator.deriveFullResolutionCandidates(abs, includeSpeculative = false)
                            val allCands = (derived + abs).distinct()
                            val preferred = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) } ?: abs
                            added.add(
                                ExtractedWebImage(
                                    id = "himg_${added.size}",
                                    url = preferred,
                                    highResUrl = preferred,
                                    selected = true,
                                    candidateUrls = allCands
                                )
                            )
                        }
                    }
                }
            }
            out = added
        }
        return out
    }

    private data class OffscreenScriptOutcome(
        val rawJson: String?,
        val errorReason: String? = null
    )

    data class WebViewFetchedImage(
        val bytes: ByteArray,
        val mimeType: String
    )

    private class BlobResolveBridge(
        private val onResolved: (String) -> Unit
    ) {
        @JavascriptInterface
        fun resolveDone(updatedJson: String) {
            onResolved(updatedJson)
        }
    }

    private class ImageBatchFetchBridge(
        private val onItem: (index: Int, mime: String, base64Data: String, error: String) -> Unit,
        private val onComplete: () -> Unit
    ) {
        @JavascriptInterface
        fun onImageData(index: Int, mimeType: String, base64Data: String, error: String) {
            onItem(index, mimeType, base64Data, error)
        }

        @JavascriptInterface
        fun onBatchFinished() {
            onComplete()
        }
    }

    suspend fun extractSingleMangaChapterOffscreen(
        context: Context,
        chapterLink: DiscoveredChapterLink,
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): CrawledChapterMangaResult {
        if (chapterLink.isLocked) {
            return CrawledChapterMangaResult(null, chapterLink.lockReason.ifBlank { "Capítulo bloqueado/VIP" })
        }
        onStatus?.invoke("Reconociendo imágenes (Cap. ${chapterLink.index})…")
        KuroDiagnostics.record(
            operation = "manga_extract",
            stage = "WEBVIEW_UNIFIED_SCAN",
            message = "Reconociendo imágenes en capítulo ${chapterLink.index} con WebView real: ${KuroDiagnostics.sanitizeUrl(chapterLink.url)}"
        )
        val interceptedNetworkImgs = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
        val outcome = runOffscreenScriptWithRetryOutcome(
            context = context,
            targetUrl = chapterLink.url,
            script = WebPageImageScanner.PAGE_IMAGE_SCANNER_JS,
            adGuardEnabled = adGuardEnabled,
            allowImagesAndLazyScroll = true,
            onStatus = onStatus,
            capturedImageUrlsOut = interceptedNetworkImgs
        )
        val raw = outcome.rawJson
        if (raw.isNullOrBlank() || raw == "null") {
            return CrawledChapterMangaResult(
                null,
                outcome.errorReason ?: "Tiempo de espera agotado o error de carga"
            )
        }

        val initialDraft = WebPageImageScanner.parseScannedImagesJson(
            raw = raw,
            fallbackUrl = chapterLink.url,
            fallbackTitle = chapterLink.title,
            cookies = ""
        )
        val resolvedPageUrl = initialDraft?.pageUrl?.ifBlank { chapterLink.url } ?: chapterLink.url
        var cookies = HiddenWebViewHost.getCookiesForUrl(resolvedPageUrl)
            .ifBlank { HiddenWebViewHost.getCookiesForUrl(chapterLink.url) }

        var draft = initialDraft?.copy(cookies = cookies)
        val viewerTargets = draft?.images.orEmpty()
            .filter { img ->
                !img.viewerPageUrl.isNullOrBlank() &&
                    !img.qualityReason.contains("ruido", ignoreCase = true) &&
                    !img.qualityReason.contains("fuera del visor", ignoreCase = true) &&
                    (img.highResUrl.isNullOrBlank() ||
                        WebPageImageScanner.isLikelyThumbnailUrl(img.highResUrl) ||
                        maxOf(img.width, img.height) < 480)
            }
            .mapNotNull { it.viewerPageUrl?.trim()?.takeIf { u -> u.isNotBlank() } }
            .distinct()

        if (draft != null && viewerTargets.isNotEmpty()) {
            onStatus?.invoke("Extrayendo originales (${viewerTargets.size} páginas)…")
            val resolvedMap = resolveViewerPagesViaHiddenWebViewInternal(
                context = context,
                viewerUrls = viewerTargets,
                pageReferer = resolvedPageUrl,
                adGuardEnabled = adGuardEnabled,
                acquirePermit = false,
                trySameOriginFetchFirst = true,
                onProgress = { done, total ->
                    onStatus?.invoke("Extrayendo originales ($done/$total)…")
                }
            )
            if (resolvedMap.isNotEmpty()) {
                val mapped = resolvedMap.mapValues { (vp, res) ->
                    WebPageImageScanner.ViewerLinkResolution(
                        viewerPageUrl = vp,
                        imageUrl = res.imageUrl,
                        width = res.width,
                        height = res.height,
                        candidates = res.candidates,
                        needsWebViewOpen = false
                    )
                }
                draft = WebPageImageScanner.applyViewerLinkResolutionsToDraft(draft, mapped)
                val freshCookie = resolvedMap.values.firstOrNull { it.cookies.isNotBlank() }?.cookies
                    ?: HiddenWebViewHost.getCookiesForUrl(resolvedPageUrl)
                if (freshCookie.isNotBlank()) {
                    cookies = freshCookie
                    draft = draft.copy(cookies = cookies)
                }
            }
        }

        val filteredDraft = draft?.let { WebPageImageScanner.filterRelevantMangaDraft(it) }
        val baseCaptured = filteredDraft?.images
            ?.filter { img ->
                img.selected ||
                    (!img.highResUrl.isNullOrBlank() && !img.qualityReason.contains("fuera del visor", ignoreCase = true)) ||
                    (img.width == 0 && img.height == 0 && !img.qualityReason.contains("fuera del visor", ignoreCase = true) && !img.qualityReason.contains("miniatura", ignoreCase = true))
            }
            ?.ifEmpty { filteredDraft.images }
            .orEmpty()

        val noiseImagePattern = Regex("""(favicon|logo|avatar|icon|badge|emoji|spinner|loader|loading|blank|placeholder|ads?|doubleclick|banner)""", RegexOption.IGNORE_CASE)
        val filteredNetworkImgs = synchronized(interceptedNetworkImgs) {
            interceptedNetworkImgs.filter { u ->
                !noiseImagePattern.containsMatchIn(u.substringAfterLast('/')) &&
                    !WebPageImageScanner.isLikelyThumbnailUrl(u)
            }
        }

        val combinedList = if (baseCaptured.size < 2 && filteredNetworkImgs.size >= 2) {
            filteredNetworkImgs.mapIndexed { idx, netUrl ->
                val derived = WebMangaCreator.deriveFullResolutionCandidates(netUrl, includeSpeculative = false)
                val allCands = (derived + netUrl).distinct()
                val preferred = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) } ?: netUrl
                ExtractedWebImage(
                    id = "cimg_${chapterLink.index}_$idx",
                    url = preferred,
                    highResUrl = preferred,
                    selected = true,
                    candidateUrls = allCands
                )
            }
        } else {
            val domKnownUrls = baseCaptured.flatMap { it.candidateUrls + listOfNotNull(it.url, it.highResUrl) }.toSet()
            val extraNetworkImgs = filteredNetworkImgs
                .filter { it !in domKnownUrls && !domKnownUrls.any { d -> d.contains(it.substringAfterLast('/')) } }
                .take(4)
            val upgradedCaptured = baseCaptured.mapIndexed { idx, img ->
                val rawTarget = img.highResUrl ?: img.url
                val derived = WebMangaCreator.deriveFullResolutionCandidates(rawTarget, includeSpeculative = false)
                val allCands = (derived + img.candidateUrls + listOfNotNull(img.highResUrl, img.url))
                    .map { WebMangaCreator.normalizeFetchUrl(it, resolvedPageUrl) }
                    .filter { it.isNotBlank() }
                    .distinct()
                val bestNonThumb = allCands.firstOrNull { !WebPageImageScanner.isLikelyThumbnailUrl(it) }
                img.copy(
                    id = "cimg_${chapterLink.index}_$idx",
                    url = bestNonThumb ?: img.url,
                    highResUrl = bestNonThumb ?: img.highResUrl,
                    candidateUrls = allCands,
                    selected = true
                )
            }
            if (upgradedCaptured.isEmpty() && extraNetworkImgs.isNotEmpty()) {
                extraNetworkImgs.mapIndexed { idx, u ->
                    ExtractedWebImage(
                        id = "cimg_${chapterLink.index}_net_$idx",
                        url = u,
                        highResUrl = u,
                        selected = true,
                        candidateUrls = listOf(u)
                    )
                }
            } else {
                upgradedCaptured
            }
        }

        if (draft == null || combinedList.isEmpty()) {
            return CrawledChapterMangaResult(
                null,
                outcome.errorReason ?: "No se detectaron imágenes válidas en el capítulo"
            )
        }

        return CrawledChapterMangaResult(
            stagedChapter = StagedWebChapter(
                id = "crawl_m_${chapterLink.index}_${System.currentTimeMillis()}",
                chapterNumber = chapterLink.index,
                title = chapterLink.title.ifBlank { draft.pageTitle.ifBlank { "Capítulo ${chapterLink.index}" } },
                pageUrl = resolvedPageUrl,
                userAgent = HiddenWebViewHost.stripWebViewToken(draft.userAgent)
                    .ifBlank { HiddenWebViewHost.resolveBrowserUserAgent(context) },
                cookies = cookies,
                images = combinedList
            )
        )
    }

    private suspend fun runOffscreenScriptWithRetry(
        context: Context,
        targetUrl: String,
        script: String,
        adGuardEnabled: Boolean,
        allowImagesAndLazyScroll: Boolean = false,
        onStatus: ((String) -> Unit)? = null
    ): String? {
        return runOffscreenScriptWithRetryOutcome(
            context = context,
            targetUrl = targetUrl,
            script = script,
            adGuardEnabled = adGuardEnabled,
            allowImagesAndLazyScroll = allowImagesAndLazyScroll,
            onStatus = onStatus
        ).rawJson
    }

    private suspend fun runOffscreenScriptWithRetryOutcome(
        context: Context,
        targetUrl: String,
        script: String,
        adGuardEnabled: Boolean,
        allowImagesAndLazyScroll: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
        capturedImageUrlsOut: MutableSet<String>? = null
    ): OffscreenScriptOutcome {
        var lastOutcome = OffscreenScriptOutcome(null, "Error de carga")
        for (attempt in 0..1) {
            val res = runOffscreenScript(
                context = context,
                targetUrl = targetUrl,
                script = script,
                adGuardEnabled = adGuardEnabled,
                allowImagesAndLazyScroll = allowImagesAndLazyScroll,
                onStatus = onStatus,
                capturedImageUrlsOut = capturedImageUrlsOut
            )
            if (!res.rawJson.isNullOrBlank() && res.rawJson != "null") return res
            lastOutcome = res
            // Avoid redundant second 90s wait on persistent Cloudflare challenge, HTTP errors, or full timeouts
            if (res.errorReason == CLOUDFLARE_ACTIONABLE_ERROR ||
                res.errorReason?.contains("404") == true ||
                res.errorReason?.contains("403") == true ||
                res.errorReason?.contains("429") == true ||
                res.errorReason?.contains("Tiempo de espera") == true
            ) {
                break
            }
        }
        return lastOutcome
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private suspend fun runOffscreenScript(
        context: Context,
        targetUrl: String,
        script: String,
        adGuardEnabled: Boolean,
        allowImagesAndLazyScroll: Boolean = false,
        onStatus: ((String) -> Unit)? = null,
        capturedImageUrlsOut: MutableSet<String>? = null
    ): OffscreenScriptOutcome {
        var challengeEverDetected = false
        return withTimeoutOrNull(OFFSCREEN_SCRIPT_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont: CancellableContinuation<OffscreenScriptOutcome> ->
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = allowImagesAndLazyScroll
                    )
                    val webView = attached.webView
                    val vh = 1920

                    var destroyed = false
                    var hasCompletedExtraction = false
                    var pendingPollRunnable: Runnable? = null
                    var generation = 0
                    var lastMainHttpErrorCode: Int? = null
                    var lastMainNetworkError: String? = null
                    var blobResolutionCallback: ((String) -> Unit)? = null

                    fun cleanup() {
                        if (destroyed) return
                        destroyed = true
                        blobResolutionCallback = null
                        pendingPollRunnable?.let { webView.removeCallbacks(it) }
                        pendingPollRunnable = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }

                    fun finishWith(outcome: OffscreenScriptOutcome) {
                        if (hasCompletedExtraction) return
                        hasCompletedExtraction = true
                        cleanup()
                        if (cont.isActive) cont.resume(outcome)
                    }

                    cont.invokeOnCancellation {
                        webView.post { cleanup() }
                    }

                    webView.addJavascriptInterface(
                        BlobResolveBridge { updatedJson ->
                            webView.post {
                                blobResolutionCallback?.invoke(updatedJson)
                            }
                        },
                        "__kuroBlobBridge"
                    )

                    val readinessProbeJs = if (allowImagesAndLazyScroll) {
                        """
                        (function() {
                          var bodyText = document.body ? (document.body.innerText || '').trim() : '';
                          var lower = bodyText.toLowerCase();
                          var htmlLower = document.documentElement ? (document.documentElement.innerHTML || '').slice(0, 6000).toLowerCase() : '';
                          var isCf = (
                            lower.indexOf('just a moment') !== -1 ||
                            lower.indexOf('checking your browser') !== -1 ||
                            lower.indexOf('enable javascript and cookies to continue') !== -1 ||
                            lower.indexOf('verify you are human') !== -1 ||
                            lower.indexOf('attention required! | cloudflare') !== -1 ||
                            htmlLower.indexOf('cf-browser-verification') !== -1 ||
                            htmlLower.indexOf('challenge-platform') !== -1 ||
                            htmlLower.indexOf('__cf_chl_') !== -1 ||
                            !!document.querySelector('#challenge-running, #challenge-form, .cf-turnstile, iframe[src*="challenges.cloudflare.com"]')
                          );
                          if (isCf && (document.images ? document.images.length : 0) < 3) {
                            return 'CHALLENGE';
                          }
                          var ready = document.readyState === 'complete';
                          var interactiveOrComplete = document.readyState !== 'loading';
                          var imgs = document.querySelectorAll('img');
                          var largeMedia = 0;
                          var directUrlMedia = 0;
                          var hasBlobOrCanvas = document.querySelectorAll('canvas').length > 0;
                          for (var i = 0; i < imgs.length; i++) {
                            var el = imgs[i];
                            var rawCur = el.currentSrc || el.getAttribute('src') || '';
                            if (rawCur.indexOf('blob:') === 0) hasBlobOrCanvas = true;
                            var r = el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0 };
                            var hasLazy = !!(el.getAttribute('data-full') || el.getAttribute('data-full-url') || el.getAttribute('data-src') || el.getAttribute('data-original') || el.getAttribute('data-lazy-src') || el.getAttribute('data-lazy') || el.getAttribute('data-srcset') || el.getAttribute('srcset') || el.getAttribute('data-url'));
                            var directValidSrc = rawCur && rawCur.indexOf('http') === 0 && !/(blank|placeholder|spinner|loading|loader|1x1|favicon|avatar)/i.test(rawCur);
                            var inReader = !!(el.closest && el.closest('.reading-content, #readerarea, .container-chapter-reader, #_imageList, .chapter-content, .page-break, .viewer_img, main'));
                            if (hasLazy || inReader || (el.naturalWidth || 0) >= 200 || r.width >= 200 || r.height >= 200) {
                              largeMedia++;
                            }
                            if ((hasLazy || directValidSrc) && !isCf) {
                              directUrlMedia++;
                            }
                          }
                          var canvasLen = document.querySelectorAll('canvas').length;
                          var scriptsHaveMedia = /(ts_reader|chapterImages|chapter_data|pageList|imageList|"images"\s*:)/i.test(document.documentElement ? document.documentElement.innerHTML : '');
                          if (interactiveOrComplete && !hasBlobOrCanvas && (directUrlMedia >= 2 || scriptsHaveMedia)) return 'FAST_DIRECT';
                          return (ready && (largeMedia >= 2 || canvasLen >= 1 || scriptsHaveMedia)) ? 'READY' : 'WAIT';
                        })();
                        """.trimIndent()
                    } else {
                        """
                        (function() {
                          var bodyText = document.body ? (document.body.innerText || '').trim() : '';
                          var lower = bodyText.toLowerCase();
                          var htmlLower = document.documentElement ? (document.documentElement.innerHTML || '').slice(0, 6000).toLowerCase() : '';
                          var isCf = (
                            lower.indexOf('just a moment') !== -1 ||
                            lower.indexOf('checking your browser') !== -1 ||
                            lower.indexOf('enable javascript and cookies to continue') !== -1 ||
                            lower.indexOf('verify you are human') !== -1 ||
                            lower.indexOf('attention required! | cloudflare') !== -1 ||
                            htmlLower.indexOf('cf-browser-verification') !== -1 ||
                            htmlLower.indexOf('challenge-platform') !== -1 ||
                            htmlLower.indexOf('__cf_chl_') !== -1 ||
                            !!document.querySelector('#challenge-running, #challenge-form, .cf-turnstile, iframe[src*="challenges.cloudflare.com"]')
                          );
                          if (isCf && document.querySelectorAll('a[href]').length < 4) {
                            return 'CHALLENGE';
                          }
                          var ready = document.readyState === 'complete';
                          try {
                            var expandBtns = document.querySelectorAll('.chapter-readmore, [data-show-more], #_btnShowAll, button[class*="show-more" i], .show-more-chapters');
                            for (var eb = 0; eb < expandBtns.length && eb < 3; eb++) {
                              if (!expandBtns[eb].dataset.kuroClicked) {
                                expandBtns[eb].dataset.kuroClicked = '1';
                                expandBtns[eb].click();
                              }
                            }
                          } catch (eEx) {}
                          var hasChapters = !!document.querySelector('.wp-manga-chapter a, #chapterlist a, #chapter-list a, .eplister a, .chapter-list a, .chapters-list a, .table-of-contents a, #_listUl a, .reading-content img, #readerarea img, .userstuff, #chp_raw, .chapter-content, article p');
                          var awaitsMadaraAjax = !!document.querySelector('#manga-chapters-holder, .listing-chapters_wrap') && !document.querySelector('.wp-manga-chapter a');
                          if (awaitsMadaraAjax) return 'WAIT';
                          var selOpts = document.querySelectorAll('select option').length;
                          var chapAnchors = 0;
                          var anchors = document.querySelectorAll('a[href]');
                          for (var i = 0; i < anchors.length && chapAnchors < 3; i++) {
                            if (/(chapter|capitulo|cap[-_\/]?|ch[-_\/]?|ep[-_\/]?|parte|tomo)/i.test(anchors[i].href || '')) chapAnchors++;
                          }
                          var imgLen = document.images ? document.images.length : 0;
                          var txtLen = bodyText.length;
                          return (ready && (hasChapters || selOpts >= 3 || chapAnchors >= 2 || imgLen >= 3 || txtLen >= 600)) ? 'READY' : 'WAIT';
                        })();
                        """.trimIndent()
                    }

                    val scrollStepJs = """
                        (function(passIdx, stepIdx) {
                          try {
                            if (passIdx === 0 && stepIdx === 0) {
                              var lazyImgs = document.querySelectorAll('img[loading="lazy"]');
                              for (var li = 0; li < lazyImgs.length; li++) {
                                lazyImgs[li].loading = 'eager';
                                try { lazyImgs[li].decoding = 'sync'; } catch (eDec) {}
                              }
                            }
                            var docEl = document.documentElement;
                            var body = document.body;
                            var maxH = Math.max(body ? body.scrollHeight : 0, docEl ? docEl.scrollHeight : 0, 1920);
                            var totalSteps = Math.max(8, Math.min(20, Math.ceil(maxH / 1600)));
                            var targetY = 0;
                            if (passIdx === 0) {
                              targetY = stepIdx === 0 ? 0 : Math.min(maxH, Math.round((maxH / totalSteps) * stepIdx));
                            } else {
                              var upSteps = 6;
                              var ratio = Math.max(0, 1 - (stepIdx / upSteps));
                              targetY = Math.round(maxH * ratio);
                            }
                            window.scrollTo(0, targetY);
                            try { window.dispatchEvent(new Event('scroll')); } catch (e1) {}
                            try { document.dispatchEvent(new Event('scroll')); } catch (e2) {}
                            try { window.dispatchEvent(new Event('resize')); } catch (e3) {}
                            try { window.dispatchEvent(new Event('lazyload')); } catch (e3b) {}
                            try {
                              if (window.requestAnimationFrame) {
                                window.requestAnimationFrame(function() {});
                              }
                            } catch (eRaf) {}
                            var scrollers = document.querySelectorAll('div, main, section');
                            for (var i = 0; i < scrollers.length && i < 20; i++) {
                              var s = scrollers[i];
                              if (s.scrollHeight > s.clientHeight + 250 && s.clientHeight > 300) {
                                s.scrollTop = passIdx === 0
                                  ? Math.min(s.scrollHeight, Math.round((s.scrollHeight / totalSteps) * stepIdx))
                                  : Math.round(s.scrollHeight * Math.max(0, 1 - (stepIdx / 6)));
                              }
                            }
                            var imgs = document.querySelectorAll('img, [data-src], [data-original], [data-lazy-src], canvas');
                            var loadedCount = 0;
                            var allImgs = document.querySelectorAll('img');
                            for (var j = 0; j < allImgs.length; j++) {
                              if (allImgs[j].complete && allImgs[j].naturalWidth > 0) loadedCount++;
                            }
                            return JSON.stringify({
                              y: Math.round(window.scrollY || window.pageYOffset || targetY),
                              maxH: Math.round(maxH),
                              totalSteps: totalSteps,
                              count: imgs.length,
                              loaded: loadedCount
                            });
                          } catch (e) {
                            return JSON.stringify({ y: 0, maxH: 1920, totalSteps: 10, count: 0, loaded: 0 });
                          }
                        })
                    """.trimIndent()

                    fun buildErrorReason(challengeStuck: Boolean): String? = when {
                        challengeStuck -> CLOUDFLARE_ACTIONABLE_ERROR
                        lastMainHttpErrorCode == 403 -> "Acceso denegado (HTTP 403) en el capítulo"
                        lastMainHttpErrorCode == 404 -> "Capítulo no encontrado (HTTP 404)"
                        lastMainHttpErrorCode == 429 -> "Límite temporal de peticiones (HTTP 429)"
                        lastMainHttpErrorCode != null && lastMainHttpErrorCode!! >= 500 -> "Error del servidor remoto (HTTP $lastMainHttpErrorCode)"
                        !lastMainNetworkError.isNullOrBlank() -> lastMainNetworkError
                        else -> null
                    }

                    fun resolveBlobsAndFinish(rawValue: String?, errReason: String?) {
                        if (hasCompletedExtraction || destroyed) return
                        val unwrapped = rawValue?.let { raw ->
                            runCatching {
                                when (val tok = JSONTokener(raw).nextValue()) {
                                    is String -> tok
                                    is JSONObject -> tok.toString()
                                    else -> raw
                                }
                            }.getOrDefault(raw)
                        }
                        if (!allowImagesAndLazyScroll || unwrapped.isNullOrBlank() || !unwrapped.contains("blob:")) {
                            finishWith(OffscreenScriptOutcome(rawValue, errReason))
                            return
                        }
                        var completedBlobStep = false
                        val timeoutRunnable = Runnable {
                            if (!completedBlobStep && !hasCompletedExtraction) {
                                completedBlobStep = true
                                blobResolutionCallback = null
                                finishWith(OffscreenScriptOutcome(rawValue, errReason))
                            }
                        }
                        blobResolutionCallback = { updatedJson ->
                            if (!completedBlobStep && !hasCompletedExtraction) {
                                completedBlobStep = true
                                webView.removeCallbacks(timeoutRunnable)
                                blobResolutionCallback = null
                                finishWith(OffscreenScriptOutcome(updatedJson, errReason))
                            }
                        }
                        webView.postDelayed(timeoutRunnable, BLOB_RESOLUTION_TIMEOUT_MS)
                        val blobResolverJs = """
                            (async function(payload) {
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
                                window.__kuroBlobBridge && window.__kuroBlobBridge.resolveDone(JSON.stringify(payload));
                              } catch (err) {
                                window.__kuroBlobBridge && window.__kuroBlobBridge.resolveDone(JSON.stringify(payload));
                              }
                            })($unwrapped);
                        """.trimIndent()
                        webView.evaluateJavascript(blobResolverJs, null)
                    }

                    var extraScanRetried = false
                    fun runFinalExtraction(challengeStuck: Boolean) {
                        if (!cont.isActive || destroyed || hasCompletedExtraction) return
                        webView.evaluateJavascript(script) { value ->
                            if (hasCompletedExtraction) return@evaluateJavascript
                            val parsedPreview = if (allowImagesAndLazyScroll) {
                                runCatching {
                                    WebPageImageScanner.parseScannedImagesJson(value, targetUrl, "", "")
                                }.getOrNull()
                            } else null
                            if (allowImagesAndLazyScroll &&
                                !extraScanRetried &&
                                !challengeStuck &&
                                (parsedPreview == null || parsedPreview.images.size < 2)
                            ) {
                                extraScanRetried = true
                                onStatus?.invoke("Activando carga rápida de imágenes…")
                                webView.evaluateJavascript("$scrollStepJs(0, 3);", null)
                                webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS, null)
                                webView.postDelayed({
                                    if (!destroyed && !hasCompletedExtraction) {
                                        runFinalExtraction(challengeStuck = false)
                                    }
                                }, 500L)
                                return@evaluateJavascript
                            }
                            val err = buildErrorReason(challengeStuck)
                            resolveBlobsAndFinish(value, err)
                        }
                    }

                    fun waitForLazyDecodeAndExtract(activeGen: Int, pollAttempt: Int) {
                        if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return
                        webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS) { _ ->
                            if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return@evaluateJavascript
                            webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_PROBE_JS) { probeRaw ->
                                if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return@evaluateJavascript
                                val probeObj = runCatching {
                                    val tok = JSONTokener(probeRaw ?: "").nextValue()
                                    JSONObject(if (tok is String) tok else (probeRaw ?: "{}"))
                                }.getOrNull()
                                val pending = probeObj?.optInt("pending", 0) ?: 0
                                val unhydrated = probeObj?.optInt("unhydratedLazy", 0) ?: 0
                                if ((pending == 0 && unhydrated == 0) || pollAttempt >= 8) {
                                    runFinalExtraction(challengeStuck = false)
                                } else {
                                    webView.postDelayed({
                                        waitForLazyDecodeAndExtract(activeGen, pollAttempt + 1)
                                    }, 140L)
                                }
                            }
                        }
                    }

                    fun performProgressiveLazyScroll(
                        activeGen: Int,
                        passIdx: Int,
                        stepIdx: Int,
                        lastImgCount: Int,
                        lastLoadedCount: Int,
                        unchangedAtBottomCount: Int
                    ) {
                        if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return
                        if (passIdx == 0 && stepIdx == 0) {
                            webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS, null)
                        }
                        webView.evaluateJavascript("$scrollStepJs($passIdx, $stepIdx);") { rawState ->
                            if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return@evaluateJavascript
                            val obj = runCatching {
                                val tok = JSONTokener(rawState ?: "").nextValue()
                                val jsonStr = if (tok is String) tok else rawState
                                JSONObject(jsonStr ?: "{}")
                            }.getOrNull()
                            val curY = obj?.optInt("y", 0) ?: 0
                            val maxH = obj?.optInt("maxH", 1920) ?: 1920
                            val totalSteps = obj?.optInt("totalSteps", 12)?.coerceIn(6, 20) ?: 12
                            val imgCount = obj?.optInt("count", lastImgCount) ?: lastImgCount
                            val loadedCount = obj?.optInt("loaded", lastLoadedCount) ?: lastLoadedCount

                            if (passIdx == 0) {
                                val reachedBottom = (curY + vh) >= (maxH - 40)
                                val countsStable = imgCount <= lastImgCount && loadedCount <= lastLoadedCount
                                val stableCount = if (reachedBottom && countsStable) {
                                    unchangedAtBottomCount + 1
                                } else 0

                                if ((reachedBottom && stableCount >= 1) || stepIdx >= totalSteps) {
                                    webView.evaluateJavascript(
                                        "try{window.scrollTo(0,0);window.requestAnimationFrame&&window.requestAnimationFrame(function(){});}catch(e){}",
                                        null
                                    )
                                    webView.postDelayed({
                                        if (activeGen == generation) waitForLazyDecodeAndExtract(activeGen, 0)
                                    }, 180L)
                                } else {
                                    webView.postDelayed({
                                        performProgressiveLazyScroll(
                                            activeGen = activeGen,
                                            passIdx = 0,
                                            stepIdx = stepIdx + 1,
                                            lastImgCount = maxOf(lastImgCount, imgCount),
                                            lastLoadedCount = maxOf(lastLoadedCount, loadedCount),
                                            unchangedAtBottomCount = stableCount
                                        )
                                    }, 130L)
                                }
                            } else {
                                if (stepIdx >= 2 || curY <= 20) {
                                    webView.evaluateJavascript(
                                        "try{window.scrollTo(0,0);window.requestAnimationFrame&&window.requestAnimationFrame(function(){});}catch(e){}",
                                        null
                                    )
                                    webView.postDelayed({
                                        if (activeGen == generation) waitForLazyDecodeAndExtract(activeGen, 0)
                                    }, 150L)
                                } else {
                                    webView.postDelayed({
                                        performProgressiveLazyScroll(
                                            activeGen = activeGen,
                                            passIdx = 1,
                                            stepIdx = stepIdx + 1,
                                            lastImgCount = maxOf(lastImgCount, imgCount),
                                            lastLoadedCount = maxOf(lastLoadedCount, loadedCount),
                                            unchangedAtBottomCount = 0
                                        )
                                    }, 130L)
                                }
                            }
                        }
                    }

                    fun pollReadinessAndExtract(activeGen: Int, attempt: Int, challengeNotified: Boolean) {
                        if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return
                        webView.evaluateJavascript(readinessProbeJs) { probeResult ->
                            if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return@evaluateJavascript
                            val isChallenge = probeResult?.contains("CHALLENGE") == true
                            val isFastDirect = probeResult?.contains("FAST_DIRECT") == true
                            val isReady = probeResult?.contains("READY") == true
                            if (isChallenge) {
                                challengeEverDetected = true
                                if (!challengeNotified) {
                                    onStatus?.invoke("Resolviendo protección anti-bot…")
                                }
                                if (attempt >= 145) {
                                    finishWith(OffscreenScriptOutcome(null, CLOUDFLARE_ACTIONABLE_ERROR))
                                } else {
                                    webView.postDelayed({
                                        pollReadinessAndExtract(activeGen, attempt + 1, challengeNotified = true)
                                    }, 450L)
                                }
                                return@evaluateJavascript
                            }
                            if (isFastDirect && allowImagesAndLazyScroll) {
                                // Direct URLs / scripts already present: hydrate lazy attrs and extract immediately without waiting for visual paint/scroll
                                webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS) { _ ->
                                    if (!cont.isActive || destroyed || hasCompletedExtraction || activeGen != generation) return@evaluateJavascript
                                    runFinalExtraction(challengeStuck = false)
                                }
                                return@evaluateJavascript
                            }
                            if (isReady || attempt >= 32) {
                                if (allowImagesAndLazyScroll) {
                                    performProgressiveLazyScroll(
                                        activeGen = activeGen,
                                        passIdx = 0,
                                        stepIdx = 0,
                                        lastImgCount = 0,
                                        lastLoadedCount = 0,
                                        unchangedAtBottomCount = 0
                                    )
                                } else {
                                    webView.postDelayed({
                                        if (activeGen == generation) runFinalExtraction(challengeStuck = false)
                                    }, 90L)
                                }
                            } else {
                                webView.postDelayed({
                                    pollReadinessAndExtract(activeGen, attempt + 1, challengeNotified)
                                }, 90L)
                            }
                        }
                    }

                    var hasAnyMainPageFinished = false
                    val networkImgPattern = Regex("""\.(?:jpe?g|png|webp|avif|bmp)(?:\?|$)""", RegexOption.IGNORE_CASE)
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
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) {
                                return true
                            }
                            val host = request?.url?.host?.lowercase().orEmpty()
                            if (adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)) {
                                return true
                            }
                            return false
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString().orEmpty()
                            val host = request?.url?.host?.lowercase() ?: return null
                            if (adGuardEnabled && AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            if (allowImagesAndLazyScroll && capturedImageUrlsOut != null && reqUrl.startsWith("http", ignoreCase = true)) {
                                val accept = request?.requestHeaders?.get("Accept").orEmpty()
                                val dest = request?.requestHeaders?.get("Sec-Fetch-Dest").orEmpty()
                                if (dest.equals("image", ignoreCase = true) ||
                                    accept.contains("image/", ignoreCase = true) ||
                                    networkImgPattern.containsMatchIn(reqUrl)
                                ) {
                                    capturedImageUrlsOut.add(reqUrl)
                                }
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (destroyed || hasCompletedExtraction) return
                            CoroutineScope(Dispatchers.IO).launch {
                                HiddenWebViewHost.flushCookies()
                            }
                            hasAnyMainPageFinished = true
                            generation++
                            val activeGen = generation
                            pendingPollRunnable?.let { view?.removeCallbacks(it) }
                            val runnable = Runnable { pollReadinessAndExtract(activeGen, 0, challengeEverDetected) }
                            pendingPollRunnable = runnable
                            val startDelayMs = if (allowImagesAndLazyScroll) 140L else 120L
                            view?.postDelayed(runnable, startDelayMs)
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?
                        ) {
                            if (request?.isForMainFrame == true && errorResponse != null) {
                                lastMainHttpErrorCode = errorResponse.statusCode
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !hasCompletedExtraction) {
                                val desc = error?.description?.toString().orEmpty().ifBlank { "Error de red al cargar la página" }
                                lastMainNetworkError = desc
                                if (!hasAnyMainPageFinished && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                    finishWith(OffscreenScriptOutcome(null, desc))
                                }
                            }
                        }
                    }
                    webView.loadUrl(targetUrl)
                }
            }
        } ?: OffscreenScriptOutcome(
            null,
            if (challengeEverDetected) CLOUDFLARE_ACTIONABLE_ERROR
            else "Tiempo de espera agotado al cargar el capítulo"
        )
    }

    private data class PendingWebImageRequest(
        val candidateUrls: List<String>,
        val deferred: CompletableDeferred<WebViewFetchedImage?>
    )

    private class CoalescedRefererQueue {
        val pending = ArrayDeque<PendingWebImageRequest>()
        var active = false
    }

    private val coalescedImageQueues = ConcurrentHashMap<String, CoalescedRefererQueue>()

    /**
     * Descarga imágenes bloqueadas por Cloudflare / hotlink / blob usando una única sesión WebView
     * real adjunta a ventana por capítulo (agrupando peticiones simultáneas del mismo [pageReferer]).
     */
    suspend fun fetchImageViaWebViewCoalesced(
        context: Context,
        imageUrl: String,
        pageReferer: String,
        adGuardEnabled: Boolean
    ): WebViewFetchedImage? {
        val cleanUrl = imageUrl.trim()
        if (cleanUrl.isBlank()) return null
        return fetchFirstValidImageViaWebViewCoalesced(
            context = context,
            candidateUrls = listOf(cleanUrl),
            pageReferer = pageReferer,
            adGuardEnabled = adGuardEnabled
        )
    }

    /**
     * Prueba una lista ordenada de URLs candidatas para una misma imagen dentro de una sola sesión
     * WebView compartida por capítulo, evitando recargar la página por cada candidato o lote.
     */
    suspend fun fetchFirstValidImageViaWebViewCoalesced(
        context: Context,
        candidateUrls: List<String>,
        pageReferer: String,
        adGuardEnabled: Boolean
    ): WebViewFetchedImage? {
        val cleanCandidates = candidateUrls.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("data:", ignoreCase = true) && !it.startsWith("file:", ignoreCase = true) }
            .distinct()
            .take(5)
            .toList()
        if (cleanCandidates.isEmpty()) return null

        val primaryUrl = cleanCandidates.first()
        val refererKey = normalizeChapterUrl(pageReferer).ifBlank { pageReferer }.ifBlank { primaryUrl }
        val deferred = CompletableDeferred<WebViewFetchedImage?>()
        val queueState = coalescedImageQueues.computeIfAbsent(refererKey) { CoalescedRefererQueue() }

        val isLeader = synchronized(queueState) {
            queueState.pending.addLast(PendingWebImageRequest(cleanCandidates, deferred))
            if (!queueState.active) {
                queueState.active = true
                true
            } else {
                false
            }
        }

        if (isLeader) {
            try {
                // Breve pausa de coalescencia sin bloquear la adquisición si llegan ráfagas simultáneas
                delay(50L)
                while (true) {
                    val hasPending = synchronized(queueState) {
                        if (queueState.pending.isEmpty()) {
                            queueState.active = false
                            coalescedImageQueues.remove(refererKey, queueState)
                            false
                        } else {
                            true
                        }
                    }
                    if (!hasPending) break
                    withOffscreenWebViewPermit {
                        executeWebViewImageBatch(
                            context = context,
                            pageReferer = pageReferer.ifBlank { primaryUrl },
                            queueState = queueState,
                            adGuardEnabled = adGuardEnabled
                        )
                    }
                }
            } catch (_: Throwable) {
                // Cleanup handles pending requests below
            } finally {
                synchronized(queueState) {
                    while (queueState.pending.isNotEmpty()) {
                        queueState.pending.removeFirst().deferred.complete(null)
                    }
                    queueState.active = false
                }
                coalescedImageQueues.remove(refererKey, queueState)
                deferred.complete(null)
            }
        }

        return withTimeoutOrNull(OFFSCREEN_SCRIPT_TIMEOUT_MS) {
            deferred.await()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private suspend fun executeWebViewImageBatch(
        context: Context,
        pageReferer: String,
        queueState: CoalescedRefererQueue,
        adGuardEnabled: Boolean
    ) {
        withTimeoutOrNull(OFFSCREEN_BATCH_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = true
                    )
                    val webView = attached.webView
                    var destroyed = false
                    var finished = false
                    var generation = 0
                    var pageReadyForBatch = false
                    var batchInProgress = false
                    var pendingPollRunnable: Runnable? = null
                    var activeBatch: List<PendingWebImageRequest> = emptyList()

                    fun pollNextBatchLocked(): List<PendingWebImageRequest> = synchronized(queueState) {
                        if (queueState.pending.isEmpty()) {
                            emptyList()
                        } else {
                            val list = queueState.pending.toList()
                            queueState.pending.clear()
                            list
                        }
                    }

                    fun cleanup() {
                        if (destroyed) return
                        destroyed = true
                        pendingPollRunnable?.let { webView.removeCallbacks(it) }
                        pendingPollRunnable = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }

                    fun finishBatch() {
                        if (finished) return
                        finished = true
                        activeBatch.forEach { it.deferred.complete(null) }
                        activeBatch = emptyList()
                        synchronized(queueState) {
                            if (queueState.pending.isEmpty()) {
                                queueState.active = false
                            }
                        }
                        cleanup()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    cont.invokeOnCancellation {
                        webView.post {
                            activeBatch.forEach { it.deferred.complete(null) }
                            activeBatch = emptyList()
                            synchronized(queueState) {
                                while (queueState.pending.isNotEmpty()) {
                                    queueState.pending.removeFirst().deferred.complete(null)
                                }
                                queueState.active = false
                            }
                            cleanup()
                        }
                    }

                    fun dispatchNextBatchIfAny() {
                        if (destroyed || finished || batchInProgress) return
                        val next = pollNextBatchLocked()
                        if (next.isEmpty()) {
                            finishBatch()
                            return
                        }
                        batchInProgress = true
                        activeBatch = next
                        val groupsJson = JSONArray().apply {
                            next.forEach { req ->
                                val sub = JSONArray()
                                req.candidateUrls.forEach { sub.put(it) }
                                put(sub)
                            }
                        }.toString()
                        val jsConcurrency = 12
                        val fetchScript = """
                            (async function(groups) {
                              function blobToBase64(blob) {
                                return new Promise(function(resolve) {
                                  try {
                                    var reader = new FileReader();
                                    reader.onloadend = function() {
                                      var res = reader.result || '';
                                      var comma = res.indexOf(',');
                                      if (comma > 0) {
                                        var header = res.substring(0, comma);
                                        var mime = (header.match(/data:([^;]+)/) || [])[1] || blob.type || 'image/jpeg';
                                        resolve({ mime: mime, b64: res.substring(comma + 1) });
                                      } else {
                                        resolve(null);
                                      }
                                    };
                                    reader.onerror = function() { resolve(null); };
                                    reader.readAsDataURL(blob);
                                  } catch (e) { resolve(null); }
                                });
                              }
                              async function tryFetchMode(targetUrl, opts) {
                                try {
                                  var ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
                                  var fetchTimer = ctrl ? setTimeout(function() { try { ctrl.abort(); } catch (ae) {} }, 8000) : null;
                                  var reqOpts = ctrl ? Object.assign({}, opts, { signal: ctrl.signal }) : opts;
                                  var resp = await fetch(targetUrl, reqOpts);
                                  if (fetchTimer) clearTimeout(fetchTimer);
                                  if (resp && resp.ok) {
                                    var ct = ((resp.headers && resp.headers.get('content-type')) || '').toLowerCase();
                                    if (ct.indexOf('text/html') !== -1) return null;
                                    var blob = await resp.blob();
                                    if (blob && blob.size > 32) {
                                      var parsed = await blobToBase64(blob);
                                      if (parsed && parsed.b64) return parsed;
                                    }
                                  }
                                } catch (e) {}
                                return null;
                              }
                              function tryXhrMode(targetUrl, withCreds) {
                                return new Promise(function(resolve) {
                                  try {
                                    var xhr = new XMLHttpRequest();
                                    xhr.open('GET', targetUrl, true);
                                    xhr.responseType = 'blob';
                                    xhr.withCredentials = !!withCreds;
                                    xhr.timeout = 9500;
                                    xhr.onload = function() {
                                      if (xhr.status >= 200 && xhr.status < 300 && xhr.response && xhr.response.size > 32) {
                                        var ct = (xhr.getResponseHeader('content-type') || '').toLowerCase();
                                        if (ct.indexOf('text/html') !== -1) { resolve(null); return; }
                                        blobToBase64(xhr.response).then(resolve).catch(function() { resolve(null); });
                                      } else {
                                        resolve(null);
                                      }
                                    };
                                    xhr.onerror = function() { resolve(null); };
                                    xhr.ontimeout = function() { resolve(null); };
                                    xhr.send();
                                  } catch (xe) { resolve(null); }
                                });
                              }
                              async function fetchOne(targetUrl, allowCanvasFallback) {
                                var r1 = await tryFetchMode(targetUrl, { credentials: 'include', mode: 'cors' });
                                if (r1) return r1;
                                var r2 = await tryFetchMode(targetUrl, { credentials: 'omit', mode: 'cors' });
                                if (r2) return r2;
                                var r3 = await tryFetchMode(targetUrl, { credentials: 'omit', mode: 'cors', referrerPolicy: 'no-referrer' });
                                if (r3) return r3;
                                var r4 = await tryXhrMode(targetUrl, true);
                                if (r4) return r4;
                                var r5 = await tryXhrMode(targetUrl, false);
                                if (r5) return r5;
                                if (!allowCanvasFallback) return null;
                                return await new Promise(function(resolve) {
                                  try {
                                    var img = new Image();
                                    img.crossOrigin = 'anonymous';
                                    var timer = setTimeout(function() { resolve(null); }, 4500);
                                    img.onload = function() {
                                      clearTimeout(timer);
                                      try {
                                        var cv = document.createElement('canvas');
                                        cv.width = img.naturalWidth || img.width;
                                        cv.height = img.naturalHeight || img.height;
                                        if (cv.width > 0 && cv.height > 0) {
                                          cv.getContext('2d').drawImage(img, 0, 0);
                                          var dataUrl = cv.toDataURL('image/png');
                                          var comma = dataUrl.indexOf(',');
                                          if (comma > 0) {
                                            resolve({ mime: 'image/png', b64: dataUrl.substring(comma + 1) });
                                            return;
                                          }
                                        }
                                      } catch (ce) {}
                                      resolve(null);
                                    };
                                    img.onerror = function() { clearTimeout(timer); resolve(null); };
                                    img.src = targetUrl;
                                  } catch (e2) { resolve(null); }
                                });
                              }
                              async function fetchGroup(candList) {
                                for (var ci = 0; ci < candList.length; ci++) {
                                  var res = await fetchOne(candList[ci], ci < 2);
                                  if (res && res.b64) return res;
                                }
                                return null;
                              }
                              var concurrency = $jsConcurrency;
                              var cursor = 0;
                              async function worker() {
                                while (cursor < groups.length) {
                                  var idx = cursor++;
                                  var out = await fetchGroup(groups[idx] || []);
                                  if (out && out.b64) {
                                    window.__kuroImgBatchBridge && window.__kuroImgBatchBridge.onImageData(idx, out.mime || 'image/jpeg', out.b64, '');
                                  } else {
                                    window.__kuroImgBatchBridge && window.__kuroImgBatchBridge.onImageData(idx, '', '', 'fetch_failed');
                                  }
                                }
                              }
                              var workers = [];
                              for (var w = 0; w < Math.min(concurrency, groups.length); w++) workers.push(worker());
                              await Promise.all(workers);
                              window.__kuroImgBatchBridge && window.__kuroImgBatchBridge.onBatchFinished();
                            })($groupsJson);
                        """.trimIndent()
                        webView.evaluateJavascript(fetchScript, null)
                    }

                    webView.addJavascriptInterface(
                        ImageBatchFetchBridge(
                            onItem = { index, mime, b64, error ->
                                val req = activeBatch.getOrNull(index) ?: return@ImageBatchFetchBridge
                                if (error.isBlank() && b64.isNotBlank()) {
                                    val decoded = runCatching {
                                        Base64.decode(b64, Base64.DEFAULT)
                                    }.getOrNull()
                                    if (decoded != null && decoded.size >= 16) {
                                        req.deferred.complete(
                                            WebViewFetchedImage(
                                                bytes = decoded,
                                                mimeType = mime.ifBlank { "image/jpeg" }
                                            )
                                        )
                                        return@ImageBatchFetchBridge
                                    }
                                }
                                req.deferred.complete(null)
                            },
                            onComplete = {
                                webView.post {
                                    activeBatch.forEach { it.deferred.complete(null) }
                                    activeBatch = emptyList()
                                    batchInProgress = false
                                    dispatchNextBatchIfAny()
                                }
                            }
                        ),
                        "__kuroImgBatchBridge"
                    )

                    val probeJs = """
                        (function() {
                          var t = document.body ? (document.body.innerText || '').toLowerCase() : '';
                          var h = document.documentElement ? (document.documentElement.innerHTML || '').slice(0, 4000).toLowerCase() : '';
                          var isCf = (
                            t.indexOf('just a moment') !== -1 ||
                            t.indexOf('checking your browser') !== -1 ||
                            t.indexOf('verify you are human') !== -1 ||
                            h.indexOf('cf-browser-verification') !== -1 ||
                            h.indexOf('challenge-platform') !== -1
                          );
                          if (isCf && (document.images ? document.images.length : 0) < 3) return 'CHALLENGE';
                          if (document.readyState === 'complete') return 'READY';
                          if (document.readyState === 'interactive') return 'INTERACTIVE';
                          return 'WAIT';
                        })();
                    """.trimIndent()

                    fun pollReady(activeGen: Int, attempt: Int) {
                        if (destroyed || finished || pageReadyForBatch || activeGen != generation) return
                        webView.evaluateJavascript(probeJs) { status ->
                            if (destroyed || finished || pageReadyForBatch || activeGen != generation) return@evaluateJavascript
                            val challenge = status?.contains("CHALLENGE") == true
                            val ready = status?.contains("READY") == true
                            val interactive = status?.contains("INTERACTIVE") == true
                            if (challenge && attempt < 100) {
                                webView.postDelayed({ pollReady(activeGen, attempt + 1) }, 450L)
                            } else if (challenge) {
                                finishBatch()
                            } else if (ready || (interactive && attempt >= 4) || attempt >= 16) {
                                pageReadyForBatch = true
                                dispatchNextBatchIfAny()
                            } else {
                                webView.postDelayed({ pollReady(activeGen, attempt + 1) }, 200L)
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
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) return true
                            val host = request?.url?.host?.lowercase().orEmpty()
                            if (adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)) return true
                            return false
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase() ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (destroyed || finished || pageReadyForBatch) return
                            CoroutineScope(Dispatchers.IO).launch {
                                HiddenWebViewHost.flushCookies()
                            }
                            generation++
                            val activeGen = generation
                            pendingPollRunnable?.let { view?.removeCallbacks(it) }
                            val r = Runnable { pollReady(activeGen, 0) }
                            pendingPollRunnable = r
                            view?.postDelayed(r, 220L)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !pageReadyForBatch && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                finishBatch()
                            }
                        }
                    }
                    webView.loadUrl(pageReferer)
                }
            }
        } ?: run {
            synchronized(queueState) {
                while (queueState.pending.isNotEmpty()) {
                    queueState.pending.removeFirst().deferred.complete(null)
                }
                queueState.active = false
            }
        }
    }

    private class SameOriginBatchBridge(
        private val onItem: (index: Int, urlUsed: String, mime: String, base64Data: String, error: String) -> Unit,
        private val onComplete: () -> Unit,
        private val onWarmup: (reason: String) -> Unit = {}
    ) {
        @JavascriptInterface
        fun onImageData(index: Int, urlUsed: String, mimeType: String, base64Data: String, error: String) {
            onItem(index, urlUsed, mimeType, base64Data, error)
        }

        @JavascriptInterface
        fun onBatchFinished() {
            onComplete()
        }

        @JavascriptInterface
        fun onNeedWarmup(reason: String) {
            onWarmup(reason)
        }
    }

    /**
     * Same-Origin Chromium CDN Batch Engine:
     * Navigates ONE real hidden WebView directly onto the CDN origin (e.g. `https://cdn.3hentai.net/...`)
     * with the gallery `Referer` header. Because `window.location.origin` now matches the image CDN:
     *  - ZERO CORS errors (`mode: 'same-origin'` works even without `Access-Control-Allow-Origin`)
     *  - Genuine Chromium TLS/JA3/HTTP2 fingerprint + Cloudflare `cf_clearance` cookies
     *  - 100% original uncompressed bytes (reads `blob` -> base64, no canvas recompression unless last resort)
     *  - Automatically warms up CDN Cloudflare clearance via top-level navigation if needed
     *  - Streams each page back immediately as it completes so progress updates live.
     */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    suspend fun fetchImagesSameOriginBatchViaCdnWebView(
        context: Context,
        items: List<Pair<String, List<String>>>,
        pageReferer: String,
        adGuardEnabled: Boolean,
        jsConcurrency: Int = 8,
        onImageFetched: (slotKey: String, urlUsed: String, image: WebViewFetchedImage) -> Unit,
        onImageFailed: (slotKey: String, error: String) -> Unit = { _, _ -> }
    ): Int {
        val cleanItems = items.mapNotNull { (slotKey, cands) ->
            val filtered = cands.asSequence()
                .map { it.trim() }
                .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                .distinct()
                .take(8)
                .toList()
            if (slotKey.isNotBlank() && filtered.isNotEmpty()) slotKey to filtered else null
        }
        if (cleanItems.isEmpty()) return 0

        val anchorUrl = cleanItems.first().second.first()
        val anchorOrigin = runCatching {
            val u = URI(anchorUrl)
            "${u.scheme}://${u.authority}".lowercase()
        }.getOrDefault("")
        val dynamicTimeoutMs = maxOf(45_000L, (cleanItems.size * 2_000L).coerceAtMost(150_000L))
        val successCounter = java.util.concurrent.atomic.AtomicInteger(0)

        withOffscreenWebViewPermit {
            withTimeoutOrNull(dynamicTimeoutMs) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        HiddenWebViewHost.flushCookies()
                        val attached = HiddenWebViewHost.createAndAttachWebView(
                            context = context,
                            allowImages = true
                        )
                        val webView = attached.webView
                        var destroyed = false
                        var finished = false
                        var startedScript = false
                        var generation = 0
                        var pendingPollRunnable: Runnable? = null
                        val reportedSlots = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

                        fun cleanup() {
                            if (destroyed) return
                            destroyed = true
                            pendingPollRunnable?.let { webView.removeCallbacks(it) }
                            pendingPollRunnable = null
                            HiddenWebViewHost.flushCookies()
                            attached.cleanup()
                        }

                        fun finishSession() {
                            if (finished) return
                            finished = true
                            cleanup()
                            if (cont.isActive) cont.resume(Unit)
                        }

                        cont.invokeOnCancellation {
                            webView.post {
                                cleanup()
                            }
                        }

                        fun launchBatchScript() {
                            if (destroyed || finished || startedScript) return
                            startedScript = true
                            val groupsJson = JSONArray().apply {
                                cleanItems.forEach { (_, cands) ->
                                    val sub = JSONArray()
                                    cands.forEach { sub.put(it) }
                                    put(sub)
                                }
                            }.toString()
                            val safeAnchorOrigin = org.json.JSONObject.quote(anchorOrigin)
                            val clampedConc = jsConcurrency.coerceIn(2, 10)
                            val script = """
                                (async function(groups, anchorOrigin) {
                                  function blobToBase64(blob) {
                                    return new Promise(function(resolve) {
                                      try {
                                        var reader = new FileReader();
                                        reader.onloadend = function() {
                                          var res = reader.result || '';
                                          var comma = res.indexOf(',');
                                          if (comma > 0) {
                                            var header = res.substring(0, comma);
                                            var mime = (header.match(/data:([^;]+)/) || [])[1] || blob.type || 'image/jpeg';
                                            resolve({ mime: mime, b64: res.substring(comma + 1) });
                                          } else {
                                            resolve(null);
                                          }
                                        };
                                        reader.onerror = function() { resolve(null); };
                                        reader.readAsDataURL(blob);
                                      } catch (e) { resolve(null); }
                                    });
                                  }
                                  function isSameOriginUrl(u) {
                                    try {
                                      var parsed = new URL(u, window.location.href);
                                      return parsed.origin.toLowerCase() === (window.location.origin || anchorOrigin).toLowerCase();
                                    } catch (e) { return false; }
                                  }
                                  async function tryFetch(u, opts) {
                                    try {
                                      var ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
                                      var timer = ctrl ? setTimeout(function() { try { ctrl.abort(); } catch (ae) {} }, 8000) : null;
                                      var reqOpts = ctrl ? Object.assign({}, opts, { signal: ctrl.signal }) : opts;
                                      var resp = await fetch(u, reqOpts);
                                      if (timer) clearTimeout(timer);
                                      if (resp && resp.ok) {
                                        var ct = ((resp.headers && resp.headers.get('content-type')) || '').toLowerCase();
                                        if (ct.indexOf('text/html') !== -1 || ct.indexOf('application/json') !== -1) {
                                          return { ok: false, status: resp.status || 0, err: 'HTML/JSON (' + ct + ')' };
                                        }
                                        var blob = await resp.blob();
                                        if (blob && blob.size > 128) {
                                          var parsed = await blobToBase64(blob);
                                          if (parsed && parsed.b64) {
                                            return { ok: true, mime: parsed.mime, b64: parsed.b64, url: u };
                                          }
                                        }
                                        return { ok: false, status: resp.status || 0, err: 'empty_blob' };
                                      }
                                      var st = resp ? resp.status : 0;
                                      return { ok: false, status: st, err: 'HTTP ' + st };
                                    } catch (e) {
                                      return { ok: false, status: 0, err: String(e && e.message || e || 'fetch_err') };
                                    }
                                  }
                                  function tryXhr(u, withCreds) {
                                    return new Promise(function(resolve) {
                                      try {
                                        var xhr = new XMLHttpRequest();
                                        xhr.open('GET', u, true);
                                        xhr.responseType = 'blob';
                                        xhr.withCredentials = !!withCreds;
                                        xhr.timeout = 8000;
                                        xhr.onload = function() {
                                          if (xhr.status >= 200 && xhr.status < 300 && xhr.response && xhr.response.size > 128) {
                                            var ct = (xhr.getResponseHeader('content-type') || '').toLowerCase();
                                            if (ct.indexOf('text/html') !== -1) { resolve({ ok: false, status: xhr.status, err: 'HTML' }); return; }
                                            blobToBase64(xhr.response).then(function(parsed) {
                                              if (parsed && parsed.b64) resolve({ ok: true, mime: parsed.mime, b64: parsed.b64, url: u });
                                              else resolve({ ok: false, status: xhr.status, err: 'b64_err' });
                                            }).catch(function() { resolve({ ok: false, status: xhr.status, err: 'b64_err' }); });
                                          } else {
                                            resolve({ ok: false, status: xhr.status || 0, err: 'XHR HTTP ' + xhr.status });
                                          }
                                        };
                                        xhr.onerror = function() { resolve({ ok: false, status: 0, err: 'xhr_err' }); };
                                        xhr.ontimeout = function() { resolve({ ok: false, status: 0, err: 'xhr_timeout' }); };
                                        xhr.send();
                                      } catch (xe) { resolve({ ok: false, status: 0, err: 'xhr_ex' }); }
                                    });
                                  }
                                  function tryImgCanvas(u, isSame, noReferrer) {
                                    return new Promise(function(resolve) {
                                      try {
                                        var img = new Image();
                                        if (!isSame) img.crossOrigin = 'anonymous';
                                        if (noReferrer) img.referrerPolicy = 'no-referrer';
                                        img.decoding = 'sync';
                                        var done = false;
                                        var timer = setTimeout(function() {
                                          if (!done) { done = true; resolve({ ok: false, err: 'img_timeout' }); }
                                        }, 7000);
                                        img.onload = function() {
                                          if (done) return;
                                          done = true;
                                          clearTimeout(timer);
                                          try {
                                            var w = img.naturalWidth || img.width;
                                            var h = img.naturalHeight || img.height;
                                            if (w > 0 && h > 0) {
                                              var cv = document.createElement('canvas');
                                              cv.width = w;
                                              cv.height = h;
                                              var ctx = cv.getContext('2d');
                                              ctx.drawImage(img, 0, 0);
                                              var dataUrl = cv.toDataURL('image/png');
                                              var comma = dataUrl.indexOf(',');
                                              if (comma > 0) {
                                                resolve({ ok: true, mime: 'image/png', b64: dataUrl.substring(comma + 1), url: u });
                                                return;
                                              }
                                            }
                                            resolve({ ok: false, err: 'canvas_empty' });
                                          } catch (ce) {
                                            resolve({ ok: false, err: 'canvas_err:' + (ce && ce.message || ce) });
                                          }
                                        };
                                        img.onerror = function() {
                                          if (!done) { done = true; clearTimeout(timer); resolve({ ok: false, err: 'img_error' }); }
                                        };
                                        img.src = u;
                                      } catch (e2) {
                                        resolve({ ok: false, err: 'img_ex' });
                                      }
                                    });
                                  }
                                  async function fetchOne(u) {
                                    var same = isSameOriginUrl(u);
                                    var lastErr = 'failed';
                                    var lastStatus = 0;
                                    if (same) {
                                      var a = await tryFetch(u, { credentials: 'include', mode: 'same-origin' });
                                      if (a.ok) return a;
                                      lastErr = a.err || lastErr;
                                      lastStatus = a.status || 0;
                                      if (lastStatus === 404 || lastStatus === 410) return { ok: false, err: lastErr };
                                      var b = await tryFetch(u, { credentials: 'omit', mode: 'same-origin', referrerPolicy: 'no-referrer' });
                                      if (b.ok) return b;
                                      lastErr = b.err || lastErr;
                                      if (b.status) lastStatus = b.status;
                                      if (lastStatus === 404 || lastStatus === 410) return { ok: false, err: lastErr };
                                    } else {
                                      var c1 = await tryFetch(u, { credentials: 'include', mode: 'cors' });
                                      if (c1.ok) return c1;
                                      lastErr = c1.err || lastErr;
                                      lastStatus = c1.status || 0;
                                      if (lastStatus === 404 || lastStatus === 410) return { ok: false, err: lastErr };
                                      var c2 = await tryFetch(u, { credentials: 'omit', mode: 'cors', referrerPolicy: 'no-referrer' });
                                      if (c2.ok) return c2;
                                      lastErr = c2.err || lastErr;
                                      if (c2.status) lastStatus = c2.status;
                                      if (lastStatus === 404 || lastStatus === 410) return { ok: false, err: lastErr };
                                    }
                                    if (lastStatus === 0) {
                                      var x1 = await tryXhr(u, true);
                                      if (x1.ok) return x1;
                                      lastErr = x1.err || lastErr;
                                      if (x1.status === 404 || x1.status === 410) return { ok: false, err: lastErr };
                                      if (!x1.status) {
                                        var x2 = await tryXhr(u, false);
                                        if (x2.ok) return x2;
                                        lastErr = x2.err || lastErr;
                                      }
                                    }
                                    var ic1 = await tryImgCanvas(u, same, false);
                                    if (ic1.ok) return ic1;
                                    lastErr = ic1.err || lastErr;
                                    var ic2 = await tryImgCanvas(u, same, true);
                                    if (ic2.ok) return ic2;
                                    lastErr = ic2.err || lastErr;
                                    return { ok: false, err: lastErr };
                                  }
                                  async function fetchGroup(cands) {
                                    var lastErr = 'no_candidates';
                                    for (var i = 0; i < cands.length; i++) {
                                      var res = await fetchOne(cands[i]);
                                      if (res && res.ok && res.b64) return res;
                                      if (res && res.err) lastErr = res.err;
                                    }
                                    return { ok: false, err: lastErr };
                                  }
                                  var concurrency = $clampedConc;
                                  var cursor = 0;
                                  async function worker() {
                                    while (cursor < groups.length) {
                                      var idx = cursor++;
                                      var out = await fetchGroup(groups[idx] || []);
                                      if (out && out.ok && out.b64) {
                                        window.__kuroSameOriginBridge && window.__kuroSameOriginBridge.onImageData(idx, out.url || '', out.mime || 'image/jpeg', out.b64, '');
                                      } else {
                                        window.__kuroSameOriginBridge && window.__kuroSameOriginBridge.onImageData(idx, '', '', '', (out && out.err) || 'same_origin_failed');
                                      }
                                    }
                                  }
                                  var workers = [];
                                  for (var w = 0; w < Math.min(concurrency, groups.length); w++) workers.push(worker());
                                  await Promise.all(workers);
                                  window.__kuroSameOriginBridge && window.__kuroSameOriginBridge.onBatchFinished();
                                })($groupsJson, $safeAnchorOrigin);
                            """.trimIndent()
                            webView.evaluateJavascript(script, null)
                        }

                        val cfProbeJs = """
                            (function() {
                              var t = document.body ? (document.body.innerText || '').toLowerCase() : '';
                              var h = document.documentElement ? (document.documentElement.innerHTML || '').slice(0, 4000).toLowerCase() : '';
                              var isCf = (
                                t.indexOf('just a moment') !== -1 ||
                                t.indexOf('checking your browser') !== -1 ||
                                t.indexOf('verify you are human') !== -1 ||
                                h.indexOf('cf-browser-verification') !== -1 ||
                                h.indexOf('challenge-platform') !== -1
                              );
                              if (isCf) return 'CHALLENGE';
                              if (document.readyState === 'complete' || document.readyState === 'interactive') return 'READY';
                              return 'WAIT';
                            })();
                        """.trimIndent()

                        fun pollAnchorReady(activeGen: Int, attempt: Int) {
                            if (destroyed || finished || startedScript || activeGen != generation) return
                            webView.evaluateJavascript(cfProbeJs) { status ->
                                if (destroyed || finished || startedScript || activeGen != generation) return@evaluateJavascript
                                val isCf = status?.contains("CHALLENGE") == true
                                val isReady = status?.contains("READY") == true
                                if (isCf && attempt < 70) {
                                    webView.postDelayed({ pollAnchorReady(activeGen, attempt + 1) }, 450L)
                                } else if (isReady || attempt >= 10) {
                                    launchBatchScript()
                                } else {
                                    webView.postDelayed({ pollAnchorReady(activeGen, attempt + 1) }, 220L)
                                }
                            }
                        }

                        webView.addJavascriptInterface(
                            SameOriginBatchBridge(
                                onItem = { index, urlUsed, mime, b64, err ->
                                    val pair = cleanItems.getOrNull(index) ?: return@SameOriginBatchBridge
                                    val slotKey = pair.first
                                    if (!reportedSlots.add(slotKey)) return@SameOriginBatchBridge
                                    if (err.isBlank() && b64.isNotBlank()) {
                                        val decoded = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                                        if (decoded != null && decoded.size >= 128) {
                                            successCounter.incrementAndGet()
                                            val resolvedUrl = urlUsed.ifBlank { pair.second.first() }
                                            onImageFetched(
                                                slotKey,
                                                resolvedUrl,
                                                WebViewFetchedImage(
                                                    bytes = decoded,
                                                    mimeType = mime.ifBlank { "image/jpeg" }
                                                )
                                            )
                                            return@SameOriginBatchBridge
                                        }
                                    }
                                    onImageFailed(slotKey, err.ifBlank { "Fallo en navegador Chromium" })
                                },
                                onComplete = {
                                    webView.post { finishSession() }
                                }
                            ),
                            "__kuroSameOriginBridge"
                        )

                        val syntheticAnchorUrl = if (anchorOrigin.startsWith("http", ignoreCase = true)) {
                            "$anchorOrigin/__kuro_same_origin_bridge__"
                        } else {
                            ""
                        }
                        val syntheticAnchorHtmlBytes = "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>"
                            .toByteArray(Charsets.UTF_8)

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
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString()?.substringBefore('#')?.substringBefore('?').orEmpty()
                                if (syntheticAnchorUrl.isNotBlank() && reqUrl.equals(syntheticAnchorUrl, ignoreCase = true)) {
                                    // Serves a clean, genuine same-origin HTML document instantaneously (0 ms, no CSP, no 403, real origin + cookies)
                                    return WebResourceResponse(
                                        "text/html",
                                        "utf-8",
                                        200,
                                        "OK",
                                        mapOf("Cache-Control" to "no-store"),
                                        ByteArrayInputStream(syntheticAnchorHtmlBytes)
                                    )
                                }
                                if (!adGuardEnabled) return null
                                val host = request?.url?.host?.lowercase() ?: return null
                                return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                } else null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (destroyed || finished || startedScript) return
                                CoroutineScope(Dispatchers.IO).launch { HiddenWebViewHost.flushCookies() }
                                generation++
                                val activeGen = generation
                                pendingPollRunnable?.let { view?.removeCallbacks(it) }
                                val r = Runnable { pollAnchorReady(activeGen, 0) }
                                pendingPollRunnable = r
                                view?.postDelayed(r, 120L)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true && !startedScript && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                    val reqUrl = request.url?.toString()?.substringBefore('#')?.substringBefore('?').orEmpty()
                                    if (syntheticAnchorUrl.isNotBlank() && reqUrl.equals(syntheticAnchorUrl, ignoreCase = true)) {
                                        return
                                    }
                                    val curOrigin = view?.url.orEmpty()
                                    if (anchorOrigin.isNotBlank() && curOrigin.startsWith(anchorOrigin, ignoreCase = true)) {
                                        launchBatchScript()
                                    } else {
                                        finishSession()
                                    }
                                }
                            }
                        }

                        if (syntheticAnchorUrl.isNotBlank()) {
                            webView.loadUrl(syntheticAnchorUrl)
                        } else {
                            if (pageReferer.isNotBlank()) {
                                webView.loadUrl(anchorUrl, mapOf("Referer" to pageReferer))
                            } else {
                                webView.loadUrl(anchorUrl)
                            }
                        }
                        // Hard safety timer: launch if origin committed, otherwise finish cleanly so we never hang!
                        webView.postDelayed({
                            if (!destroyed && !finished && !startedScript) {
                                val curUrl = webView.url.orEmpty()
                                if (anchorOrigin.isNotBlank() && curUrl.startsWith(anchorOrigin, ignoreCase = true)) {
                                    launchBatchScript()
                                } else {
                                    finishSession()
                                }
                            }
                        }, 6_000L)
                    }
                }
            }
        }
        return successCounter.get()
    }

    /**
     * Direct-Navigation Pooled Chromium Image Extractor:
     * Navigates each candidate image URL directly in a top-level hidden WebView with the genuine
     * page `Referer` header. Because Chromium opens the image top-level:
     *  - Hotlink / Referer-strict CDNs accept the real `Referer` header
     *  - Cloudflare solves automatically on the CDN origin
     *  - `fetch(window.location.href, { cache: 'force-cache', credentials: 'include' })` reads the
     *    100% original bytes directly out of Chrome's HTTP cache without duplicate transfer or recompression,
     *    falling back cleanly to same-origin `<canvas>` extraction (never tainted).
     */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    suspend fun fetchImagesDirectNavigationViaWebView(
        context: Context,
        items: List<Pair<String, List<String>>>,
        pageReferer: String,
        adGuardEnabled: Boolean,
        poolSize: Int = 2,
        onImageFetched: (slotKey: String, urlUsed: String, image: WebViewFetchedImage) -> Unit,
        onImageFailed: (slotKey: String, error: String) -> Unit = { _, _ -> }
    ): Int {
        val cleanItems = items.mapNotNull { (slotKey, cands) ->
            val filtered = cands.asSequence()
                .map { it.trim() }
                .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                .distinct()
                .take(4)
                .toList()
            if (slotKey.isNotBlank() && filtered.isNotEmpty()) slotKey to filtered else null
        }
        if (cleanItems.isEmpty()) return 0

        val successCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val queue = ConcurrentLinkedQueue<Pair<String, List<String>>>(cleanItems)
        val workersCount = poolSize.coerceIn(1, 2).coerceAtMost(cleanItems.size)

        val cfProbeJs = """
            (function() {
              var t = document.body ? (document.body.innerText || '').toLowerCase() : '';
              var h = document.documentElement ? (document.documentElement.innerHTML || '').slice(0, 4000).toLowerCase() : '';
              var isCf = (
                t.indexOf('just a moment') !== -1 ||
                t.indexOf('checking your browser') !== -1 ||
                t.indexOf('verify you are human') !== -1 ||
                h.indexOf('cf-browser-verification') !== -1 ||
                h.indexOf('challenge-platform') !== -1
              );
              if (isCf) return 'CHALLENGE';
              var imgs = document.images;
              if (imgs && imgs.length > 0 && imgs[0].complete) return 'READY';
              if (document.readyState === 'complete') return 'READY';
              return 'WAIT';
            })();
        """.trimIndent()

        val extractCurrentImageJs = """
            (async function() {
              function finish(url, mime, b64, err) {
                window.__kuroDirectNavBridge && window.__kuroDirectNavBridge.onImageData(0, url || '', mime || '', b64 || '', err || '');
              }
              function blobToBase64(blob) {
                return new Promise(function(resolve) {
                  try {
                    var reader = new FileReader();
                    reader.onloadend = function() {
                      var res = reader.result || '';
                      var comma = res.indexOf(',');
                      if (comma > 0) {
                        var header = res.substring(0, comma);
                        var mime = (header.match(/data:([^;]+)/) || [])[1] || blob.type || 'image/jpeg';
                        resolve({ mime: mime, b64: res.substring(comma + 1) });
                      } else { resolve(null); }
                    };
                    reader.onerror = function() { resolve(null); };
                    reader.readAsDataURL(blob);
                  } catch (e) { resolve(null); }
                });
              }
              try {
                var targetUrl = (document.images && document.images[0] && document.images[0].src) || window.location.href;
                try {
                  var resp = await fetch(targetUrl, { cache: 'force-cache', credentials: 'include' });
                  if (resp && resp.ok) {
                    var ct = ((resp.headers && resp.headers.get('content-type')) || '').toLowerCase();
                    if (ct.indexOf('text/html') === -1 && ct.indexOf('application/json') === -1) {
                      var blob = await resp.blob();
                      if (blob && blob.size >= 128) {
                        var parsed = await blobToBase64(blob);
                        if (parsed && parsed.b64) {
                          finish(resp.url || targetUrl, parsed.mime, parsed.b64, '');
                          return;
                        }
                      }
                    }
                  }
                } catch (fe) {}
                var im = document.images && document.images[0];
                if (im && (im.naturalWidth || im.width) > 0 && (im.naturalHeight || im.height) > 0) {
                  var cv = document.createElement('canvas');
                  cv.width = im.naturalWidth || im.width;
                  cv.height = im.naturalHeight || im.height;
                  cv.getContext('2d').drawImage(im, 0, 0);
                  var dUrl = cv.toDataURL('image/png');
                  var idx = dUrl.indexOf(',');
                  if (idx > 0) {
                    finish(im.src || targetUrl, 'image/png', dUrl.substring(idx + 1), '');
                    return;
                  }
                }
                finish('', '', '', 'direct_nav_empty');
              } catch (e) {
                finish('', '', '', String(e && e.message || e || 'direct_nav_err'));
              }
            })();
        """.trimIndent()

        suspend fun runSingleWorker() {
            withOffscreenWebViewPermit {
                val attached = withContext(Dispatchers.Main) {
                    HiddenWebViewHost.flushCookies()
                    HiddenWebViewHost.createAndAttachWebView(context = context, allowImages = true)
                }
                val webView = attached.webView
                var activeAttemptDone: ((String, WebViewFetchedImage?, String) -> Unit)? = null

                try {
                    withContext(Dispatchers.Main) {
                        webView.addJavascriptInterface(
                            SameOriginBatchBridge(
                                onItem = { _, urlUsed, mime, b64, err ->
                                    if (err.isBlank() && b64.isNotBlank()) {
                                        val decoded = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                                        if (decoded != null && decoded.size >= 128) {
                                            activeAttemptDone?.invoke(
                                                urlUsed,
                                                WebViewFetchedImage(bytes = decoded, mimeType = mime.ifBlank { "image/jpeg" }),
                                                ""
                                            )
                                            return@SameOriginBatchBridge
                                        }
                                    }
                                    activeAttemptDone?.invoke("", null, err.ifBlank { "direct_nav_failed" })
                                },
                                onComplete = {}
                            ),
                            "__kuroDirectNavBridge"
                        )
                        webView.webChromeClient = WebChromeClient()
                    }

                    while (true) {
                        if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == false) break
                        val nextItem = queue.poll() ?: break
                        val (slotKey, candUrls) = nextItem
                        var fetchedPair: Pair<String, WebViewFetchedImage>? = null
                        var lastErr = "direct_nav_failed"

                        for (candUrl in candUrls) {
                            val attemptRes = withTimeoutOrNull(18_000L) {
                                withContext(Dispatchers.Main) {
                                    suspendCancellableCoroutine<Pair<WebViewFetchedImage?, String>> { cont ->
                                        var completed = false
                                        var gen = 0
                                        var pollRunnable: Runnable? = null

                                        fun finishAttempt(img: WebViewFetchedImage?, err: String) {
                                            if (completed) return
                                            completed = true
                                            pollRunnable?.let { webView.removeCallbacks(it) }
                                            pollRunnable = null
                                            activeAttemptDone = null
                                            if (cont.isActive) cont.resume(img to err)
                                        }

                                        activeAttemptDone = { urlOut, img, err ->
                                            val resolvedUrl = urlOut.ifBlank { candUrl }
                                            finishAttempt(img, if (img != null) resolvedUrl else err)
                                        }

                                        cont.invokeOnCancellation {
                                            webView.post {
                                                completed = true
                                                pollRunnable?.let { webView.removeCallbacks(it) }
                                                activeAttemptDone = null
                                            }
                                        }

                                        fun pollReady(activeGen: Int, step: Int) {
                                            if (completed || activeGen != gen) return
                                            webView.evaluateJavascript(cfProbeJs) { st ->
                                                if (completed || activeGen != gen) return@evaluateJavascript
                                                val isCf = st?.contains("CHALLENGE") == true
                                                val isReady = st?.contains("READY") == true
                                                if (isCf && step < 40) {
                                                    val r = Runnable { pollReady(activeGen, step + 1) }
                                                    pollRunnable = r
                                                    webView.postDelayed(r, 400L)
                                                } else if (isReady || step >= 10) {
                                                    webView.evaluateJavascript(extractCurrentImageJs, null)
                                                } else {
                                                    val r = Runnable { pollReady(activeGen, step + 1) }
                                                    pollRunnable = r
                                                    webView.postDelayed(r, 200L)
                                                }
                                            }
                                        }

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
                                            override fun shouldInterceptRequest(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): WebResourceResponse? {
                                                if (!adGuardEnabled) return null
                                                val host = request?.url?.host?.lowercase() ?: return null
                                                return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                                } else null
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                if (completed) return
                                                CoroutineScope(Dispatchers.IO).launch { HiddenWebViewHost.flushCookies() }
                                                gen++
                                                val activeGen = gen
                                                pollRunnable?.let { view?.removeCallbacks(it) }
                                                val r = Runnable { pollReady(activeGen, 0) }
                                                pollRunnable = r
                                                view?.postDelayed(r, 120L)
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?
                                            ) {
                                                if (request?.isForMainFrame == true && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                                    finishAttempt(null, "webview_err_${error?.errorCode ?: -1}")
                                                }
                                            }
                                        }

                                        if (pageReferer.isNotBlank()) {
                                            webView.loadUrl(candUrl, mapOf("Referer" to pageReferer))
                                        } else {
                                            webView.loadUrl(candUrl)
                                        }
                                    }
                                }
                            }
                            if (attemptRes?.first != null) {
                                val resolvedUrl = attemptRes.second.ifBlank { candUrl }
                                fetchedPair = resolvedUrl to attemptRes.first!!
                                break
                            } else if (attemptRes != null) {
                                lastErr = attemptRes.second.ifBlank { lastErr }
                            } else {
                                lastErr = "direct_nav_timeout"
                            }
                        }

                        if (fetchedPair != null) {
                            successCounter.incrementAndGet()
                            onImageFetched(slotKey, fetchedPair.first, fetchedPair.second)
                        } else {
                            onImageFailed(slotKey, lastErr)
                        }
                    }
                } finally {
                    withContext(NonCancellable + Dispatchers.Main) {
                        activeAttemptDone = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                    }
                }
            }
        }

        coroutineScope {
            (0 until workersCount).map {
                async(Dispatchers.IO) { runSingleWorker() }
            }.awaitAll()
        }
        return successCounter.get()
    }

    data class ResolvedViewerImage(
        val viewerUrl: String,
        val imageUrl: String,
        val width: Int = 0,
        val height: Int = 0,
        val candidates: List<String> = emptyList(),
        val cookies: String = ""
    )

    private data class PendingViewerResolveRequest(
        val viewerUrl: String,
        val deferred: CompletableDeferred<ResolvedViewerImage?>
    )

    private class CoalescedViewerQueue {
        val pending = ArrayDeque<PendingViewerResolveRequest>()
        var active = false
    }

    private val coalescedViewerQueues = ConcurrentHashMap<String, CoalescedViewerQueue>()

    /**
     * Agrupa llamadas concurrentes a enlaces individuales de visor del mismo sitio/capítulo
     * y los resuelve de forma invisible con WebViews reales en paralelo limitado.
     * Utiliza un bucle de drenado sincronizado para que ningún seguidor tardío quede esperando sin líder.
     */
    suspend fun resolveViewerPageViaHiddenWebViewCoalesced(
        context: Context,
        viewerUrl: String,
        pageReferer: String,
        adGuardEnabled: Boolean,
        skipHttpBatch: Boolean = false,
        timeoutMs: Long = OFFSCREEN_SCRIPT_TIMEOUT_MS
    ): ResolvedViewerImage? {
        val cleanUrl = viewerUrl.trim()
        if (cleanUrl.isBlank()) return null
        val hostKey = runCatching { URI(cleanUrl).host?.lowercase().orEmpty() }.getOrDefault("")
            .ifBlank { normalizeChapterUrl(pageReferer).ifBlank { cleanUrl } }
        val deferred = CompletableDeferred<ResolvedViewerImage?>()
        val queueState = coalescedViewerQueues.computeIfAbsent(hostKey) { CoalescedViewerQueue() }

        val isLeader = synchronized(queueState) {
            queueState.pending.addLast(PendingViewerResolveRequest(cleanUrl, deferred))
            if (!queueState.active) {
                queueState.active = true
                true
            } else {
                false
            }
        }

        if (isLeader) {
            try {
                delay(70L)
                while (true) {
                    val batch: List<PendingViewerResolveRequest> = synchronized(queueState) {
                        if (queueState.pending.isEmpty()) {
                            queueState.active = false
                            coalescedViewerQueues.remove(hostKey, queueState)
                            emptyList()
                        } else {
                            val list = queueState.pending.toList()
                            queueState.pending.clear()
                            list
                        }
                    }
                    if (batch.isEmpty()) break
                    try {
                        val uniqueUrls = batch.map { it.viewerUrl }.distinct()
                        val resolvedMap = resolveViewerPagesViaHiddenWebViewInternal(
                            context = context,
                            viewerUrls = uniqueUrls,
                            pageReferer = pageReferer.ifBlank { uniqueUrls.first() },
                            adGuardEnabled = adGuardEnabled,
                            acquirePermit = true,
                            trySameOriginFetchFirst = !skipHttpBatch && uniqueUrls.size >= 3 && pageReferer.isNotBlank()
                        )
                        val normMap = resolvedMap.entries.associate { (k, v) ->
                            normalizeChapterUrl(k).ifBlank { k } to v
                        }
                        batch.forEach { req ->
                            val hit = resolvedMap[req.viewerUrl]
                                ?: normMap[normalizeChapterUrl(req.viewerUrl).ifBlank { req.viewerUrl }]
                            req.deferred.complete(hit)
                        }
                    } catch (_: Throwable) {
                        batch.forEach { it.deferred.complete(null) }
                    }
                }
            } finally {
                synchronized(queueState) {
                    while (queueState.pending.isNotEmpty()) {
                        queueState.pending.removeFirst().deferred.complete(null)
                    }
                    queueState.active = false
                }
                coalescedViewerQueues.remove(hostKey, queueState)
                deferred.complete(null)
            }
        }

        return withTimeoutOrNull(timeoutMs.coerceAtLeast(5_000L)) {
            deferred.await()
        }
    }

    /**
     * Abre de forma invisible una lista de enlaces de visor en un pool reutilizable de WebViews reales
     * (hasta 3 en paralelo) para extraer la imagen original de máxima resolución.
     */
    suspend fun resolveViewerPagesViaHiddenWebView(
        context: Context,
        viewerUrls: List<String>,
        pageReferer: String,
        adGuardEnabled: Boolean,
        trySameOriginFetchFirst: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, ResolvedViewerImage> = resolveViewerPagesViaHiddenWebViewInternal(
        context = context,
        viewerUrls = viewerUrls,
        pageReferer = pageReferer,
        adGuardEnabled = adGuardEnabled,
        acquirePermit = true,
        trySameOriginFetchFirst = trySameOriginFetchFirst,
        onProgress = onProgress
    )

    private suspend fun resolveViewerPagesViaHiddenWebViewInternal(
        context: Context,
        viewerUrls: List<String>,
        pageReferer: String,
        adGuardEnabled: Boolean,
        acquirePermit: Boolean,
        trySameOriginFetchFirst: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, ResolvedViewerImage> {
        val uniqueUrls = viewerUrls.map { it.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
        if (uniqueUrls.isEmpty()) return emptyMap()

        suspend fun execute(): Map<String, ResolvedViewerImage> {
            val results = ConcurrentHashMap<String, ResolvedViewerImage>()
            val doneCounter = AtomicInteger(0)
            val total = uniqueUrls.size
            var pendingUrls = uniqueUrls

            if (trySameOriginFetchFirst && pageReferer.startsWith("http", true)) {
                val fastHttpMap = WebMangaCreator.resolveViewerPagesBatchFast(
                    context = context,
                    viewerUrls = uniqueUrls,
                    pageReferer = pageReferer,
                    userAgent = HiddenWebViewHost.resolveBrowserUserAgent(context),
                    cookies = HiddenWebViewHost.getCookiesForUrl(pageReferer),
                    onProgress = { _, _ -> }
                )
                val stillForWarmJs = mutableListOf<String>()
                for (u in uniqueUrls) {
                    val fastHit = fastHttpMap[u]
                    if (fastHit != null && fastHit.imageUrl.isNotBlank()) {
                        results[u] = ResolvedViewerImage(
                            viewerUrl = u,
                            imageUrl = fastHit.imageUrl,
                            width = 0,
                            height = 0,
                            candidates = fastHit.candidates,
                            cookies = HiddenWebViewHost.getCookiesForUrl(u)
                        )
                        onProgress(doneCounter.incrementAndGet(), total)
                    } else {
                        stillForWarmJs.add(u)
                    }
                }
                if (stillForWarmJs.isEmpty()) {
                    return results.toMap()
                }
                val warmBaseDone = doneCounter.get()
                val fastResolved = tryResolveViewerBatchViaWarmWebView(
                    context = context,
                    viewerUrls = stillForWarmJs,
                    pageReferer = pageReferer,
                    adGuardEnabled = adGuardEnabled,
                    onProgress = { d, _ ->
                        onProgress((warmBaseDone + d).coerceAtMost(total), total)
                    }
                )
                val stillNeedOpen = mutableListOf<String>()
                for (u in stillForWarmJs) {
                    val item = fastResolved[u]
                    if (item != null && !item.needsWebViewOpen && item.imageUrl.isNotBlank()) {
                        results[u] = ResolvedViewerImage(
                            viewerUrl = u,
                            imageUrl = item.imageUrl,
                            width = item.width,
                            height = item.height,
                            candidates = item.candidates,
                            cookies = HiddenWebViewHost.getCookiesForUrl(u)
                        )
                        onProgress(doneCounter.incrementAndGet(), total)
                    } else {
                        stillNeedOpen.add(u)
                    }
                }
                pendingUrls = stillNeedOpen
            }

            if (pendingUrls.isEmpty()) {
                return results.toMap()
            }

            val queue = ConcurrentLinkedQueue(pendingUrls)
            val poolSize = pendingUrls.size.coerceIn(1, configuredMaxConcurrency.coerceIn(1, 6))
            coroutineScope {
                (0 until poolSize).map {
                    async {
                        val attached = withContext(Dispatchers.Main) {
                            HiddenWebViewHost.flushCookies()
                            HiddenWebViewHost.createAndAttachWebView(
                                context = context,
                                allowImages = true
                            )
                        }
                        try {
                            while (true) {
                                val nextUrl = queue.poll() ?: break
                                val resolved = runCatching {
                                    resolveSingleViewerUrlOnWebView(
                                        attached = attached,
                                        targetUrl = nextUrl,
                                        adGuardEnabled = adGuardEnabled
                                    )
                                }.getOrNull()
                                if (resolved != null && resolved.imageUrl.isNotBlank()) {
                                    results[nextUrl] = resolved
                                }
                                onProgress(doneCounter.incrementAndGet(), total)
                            }
                        } finally {
                            withContext(Dispatchers.Main + NonCancellable) {
                                HiddenWebViewHost.flushCookies()
                                attached.cleanup()
                            }
                        }
                    }
                }.awaitAll()
            }
            return results.toMap()
        }

        return if (acquirePermit) {
            withOffscreenWebViewPermit { execute() }
        } else {
            execute()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private suspend fun tryResolveViewerBatchViaWarmWebView(
        context: Context,
        viewerUrls: List<String>,
        pageReferer: String,
        adGuardEnabled: Boolean,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Map<String, WebPageImageScanner.ViewerLinkResolution> {
        val dynamicTimeoutMs = maxOf(45_000L, viewerUrls.size * 1_200L)
        return withTimeoutOrNull(dynamicTimeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    HiddenWebViewHost.flushCookies()
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = true
                    )
                    val webView = attached.webView
                    var finished = false
                    var generation = 0
                    var batchStarted = false
                    var pendingRunnable: Runnable? = null

                    fun finish(rawJson: String?) {
                        if (finished) return
                        finished = true
                        pendingRunnable?.let { webView.removeCallbacks(it) }
                        pendingRunnable = null
                        HiddenWebViewHost.flushCookies()
                        attached.cleanup()
                        val list = WebPageImageScanner.parseViewerLinksResolutionJson(rawJson, pageReferer)
                        val map = list.associateBy { it.viewerPageUrl }
                        if (cont.isActive) cont.resume(map)
                    }

                    cont.invokeOnCancellation {
                        webView.post {
                            if (!finished) {
                                finished = true
                                pendingRunnable?.let { webView.removeCallbacks(it) }
                                attached.cleanup()
                            }
                        }
                    }

                    val chunkBuf = StringBuilder()
                    webView.addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun resolveDone(updatedJson: String) {
                                webView.post { finish(updatedJson) }
                            }

                            @JavascriptInterface
                            fun resolveStart(transferId: String) {
                                chunkBuf.setLength(0)
                            }

                            @JavascriptInterface
                            fun resolveChunk(transferId: String, chunk: String) {
                                chunkBuf.append(chunk)
                            }

                            @JavascriptInterface
                            fun resolveEnd(transferId: String) {
                                val full = chunkBuf.toString()
                                chunkBuf.setLength(0)
                                webView.post { finish(full) }
                            }

                            @JavascriptInterface
                            fun reportProgress(done: Int, total: Int) {
                                webView.post { onProgress(done, total) }
                            }
                        },
                        "__kuroViewerBatchBridge"
                    )

                    fun startBatchScript() {
                        if (batchStarted || finished) return
                        batchStarted = true
                        val urlsJson = JSONArray().apply { viewerUrls.forEach { put(it) } }.toString()
                        val js = WebPageImageScanner.buildViewerLinksBatchResolverJs(urlsJson, "__kuroViewerBatchBridge")
                        webView.evaluateJavascript(js, null)
                    }

                    fun pollChallenge(activeGen: Int, attempt: Int) {
                        if (finished || batchStarted || activeGen != generation) return
                        val probe = """
                            (function(){
                              var t = document.body ? (document.body.innerText || '').toLowerCase() : '';
                              var h = document.documentElement ? (document.documentElement.innerHTML || '').slice(0,4000).toLowerCase() : '';
                              var isCf = t.indexOf('just a moment')!==-1 || t.indexOf('checking your browser')!==-1 || h.indexOf('cf-browser-verification')!==-1 || h.indexOf('challenge-platform')!==-1;
                              if (isCf) return 'CHALLENGE';
                              return document.readyState === 'complete' ? 'READY' : 'WAIT';
                            })();
                        """.trimIndent()
                        webView.evaluateJavascript(probe) { st ->
                            if (finished || batchStarted || activeGen != generation) return@evaluateJavascript
                            when {
                                st?.contains("CHALLENGE") == true && attempt < 45 -> {
                                    val r = Runnable { pollChallenge(activeGen, attempt + 1) }
                                    pendingRunnable = r
                                    webView.postDelayed(r, 450L)
                                }
                                st?.contains("CHALLENGE") == true -> finish(null)
                                st?.contains("READY") == true || attempt >= 18 -> startBatchScript()
                                else -> {
                                    val r = Runnable { pollChallenge(activeGen, attempt + 1) }
                                    pendingRunnable = r
                                    webView.postDelayed(r, 180L)
                                }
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
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) return true
                            val host = request?.url?.host?.lowercase().orEmpty()
                            return adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase() ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (finished || batchStarted) return
                            generation++
                            val activeGen = generation
                            pendingRunnable?.let { view?.removeCallbacks(it) }
                            val r = Runnable { pollChallenge(activeGen, 0) }
                            pendingRunnable = r
                            view?.postDelayed(r, 180L)
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true && !batchStarted && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                finish(null)
                            }
                        }
                    }
                    webView.loadUrl(pageReferer)
                }
            }
        } ?: emptyMap()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun resolveSingleViewerUrlOnWebView(
        attached: HiddenWebViewHost.AttachedHiddenWebView,
        targetUrl: String,
        adGuardEnabled: Boolean
    ): ResolvedViewerImage? {
        return withTimeoutOrNull(45_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val webView = attached.webView
                    var settled = false
                    var generation = 0
                    var pendingRunnable: Runnable? = null

                    fun finish(res: ResolvedViewerImage?) {
                        if (settled) return
                        settled = true
                        pendingRunnable?.let { webView.removeCallbacks(it) }
                        pendingRunnable = null
                        HiddenWebViewHost.flushCookies()
                        if (cont.isActive) cont.resume(res)
                    }

                    cont.invokeOnCancellation {
                        settled = true
                        pendingRunnable?.let { webView.removeCallbacks(it) }
                        pendingRunnable = null
                        webView.post { runCatching { webView.stopLoading() } }
                    }

                    fun evaluateViewer(activeGen: Int, attempt: Int) {
                        if (settled || activeGen != generation) return
                        webView.evaluateJavascript(WebPageImageScanner.PAGE_LAZY_HYDRATION_JS) { _ ->
                            if (settled || activeGen != generation) return@evaluateJavascript
                            webView.evaluateJavascript(WebPageImageScanner.VIEWER_PAGE_ORIGINAL_IMAGE_JS) { raw ->
                                if (settled || activeGen != generation) return@evaluateJavascript
                                val jsonObj = runCatching {
                                    val tok = JSONTokener(raw ?: "").nextValue()
                                    JSONObject(if (tok is String) tok else (raw ?: "{}"))
                                }.getOrNull()
                                val imgUrl = jsonObj?.optString("imageUrl", "")?.trim().orEmpty()
                                    .takeIf { it.isNotBlank() }
                                    ?.let { WebMangaCreator.normalizeFetchUrl(it, targetUrl) }
                                    .orEmpty()
                                val w = jsonObj?.optInt("w", 0) ?: 0
                                val h = jsonObj?.optInt("h", 0) ?: 0
                                val inPrimary = jsonObj?.optBoolean("inPrimary", false) ?: false
                                val mainPending = jsonObj?.optBoolean("mainPending", false) ?: false
                                val isChallenge = jsonObj?.optBoolean("isChallenge", false) ?: false
                                val ready = jsonObj?.optBoolean("ready", false) ?: false
                                val candsArr = jsonObj?.optJSONArray("candidates")
                                val cands = buildList {
                                    if (candsArr != null) {
                                        for (i in 0 until candsArr.length()) {
                                            val c = candsArr.optString(i).trim()
                                            if (c.isNotBlank()) add(WebMangaCreator.normalizeFetchUrl(c, targetUrl))
                                        }
                                    }
                                }.distinct()

                                if (isChallenge) {
                                    if (attempt >= 85) {
                                        finish(null)
                                    } else {
                                        val nextR = Runnable { evaluateViewer(activeGen, attempt + 1) }
                                        pendingRunnable = nextR
                                        webView.postDelayed(nextR, 450L)
                                    }
                                    return@evaluateJavascript
                                }

                                val hasGoodImage = imgUrl.isNotBlank() &&
                                    !WebPageImageScanner.isLikelyThumbnailUrl(imgUrl) &&
                                    (inPrimary || maxOf(w, h) >= 350)
                                if ((mainPending || !ready) && attempt < 18 && !hasGoodImage) {
                                    val nextR = Runnable { evaluateViewer(activeGen, attempt + 1) }
                                    pendingRunnable = nextR
                                    webView.postDelayed(nextR, 170L)
                                    return@evaluateJavascript
                                }

                                if (imgUrl.isNotBlank()) {
                                    finish(
                                        ResolvedViewerImage(
                                            viewerUrl = targetUrl,
                                            imageUrl = imgUrl,
                                            width = w,
                                            height = h,
                                            candidates = (listOf(imgUrl) + cands).distinct().take(8),
                                            cookies = HiddenWebViewHost.getCookiesForUrl(targetUrl)
                                        )
                                    )
                                } else if (attempt < 10) {
                                    val nextR = Runnable { evaluateViewer(activeGen, attempt + 1) }
                                    pendingRunnable = nextR
                                    webView.postDelayed(nextR, 200L)
                                } else {
                                    finish(null)
                                }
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
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (AdGuardDnsBlocker.isMaliciousRedirectScheme(reqUrl)) return true
                            val host = request?.url?.host?.lowercase().orEmpty()
                            return adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(host)
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val host = request?.url?.host?.lowercase() ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(host, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (settled) return
                            generation++
                            val activeGen = generation
                            pendingRunnable?.let { view?.removeCallbacks(it) }
                            val r = Runnable { evaluateViewer(activeGen, 0) }
                            pendingRunnable = r
                            view?.postDelayed(r, 110L)
                        }

                        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                            if (request?.isForMainFrame == true && errorResponse != null) {
                                val code = errorResponse.statusCode
                                if (code in 400..499 && code != 403 && code != 429) {
                                    finish(null)
                                }
                            }
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true && error?.errorCode != WebViewClient.ERROR_UNKNOWN) {
                                finish(null)
                            }
                        }
                    }
                    webView.loadUrl(targetUrl)
                }
            }
        }
    }

    private fun settingsUserAgentFallback(current: String?): String =
        HiddenWebViewHost.stripWebViewToken(current).ifBlank {
            HiddenWebViewHost.resolveBrowserUserAgent(null)
        }

    fun normalizeMangaInputUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val firstHttp = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(trimmed)?.value
        if (!firstHttp.isNullOrBlank()) return firstHttp.trimEnd('.', ',', ';', ')', ']')
        if (trimmed.contains('.') && !trimmed.contains(' ')) return "https://$trimmed"
        return trimmed
    }

    fun extractMangaDomainNameForSearch(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val candidateUrl = normalizeMangaInputUrl(trimmed)
        val hasUrlShape = candidateUrl.startsWith("http://", true) || candidateUrl.startsWith("https://", true)
        if (!hasUrlShape) return ""
        val rawHost = runCatching {
            URI(candidateUrl).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")?.trim()
        }.getOrNull().orEmpty()
        if (rawHost.isBlank()) return ""
        return when {
            rawHost.contains("mangadex") -> "MangaDex"
            rawHost.contains("webtoons") -> "Webtoon"
            rawHost.contains("tumangaonline") || rawHost.contains("zonatmo") || rawHost.contains("lectortmo") -> "TMO"
            rawHost.contains("olympus") -> "Olympus"
            rawHost.contains("leercapitulo") -> "LeerCapitulo"
            rawHost.contains("asura") -> "Asura Scans"
            rawHost.contains("bato.") || rawHost == "bato.to" -> "Bato.to"
            rawHost.contains("mangapill") -> "Mangapill"
            rawHost.contains("mangaplus") -> "MangaPlus"
            rawHost.contains("inmanga") -> "InManga"
            rawHost.contains("manganato") || rawHost.contains("chapmanganato") -> "Manganato"
            else -> rawHost
        }
    }

    fun buildWebSearchQueryForMangaUrl(rawUrl: String): String {
        val domainName = extractMangaDomainNameForSearch(rawUrl)
        if (domainName.isNotBlank()) return "descargar manga de $domainName gratis"
        val plain = rawUrl.trim()
        if (plain.isNotBlank() && !plain.contains("://") && !plain.contains(".com", true)) {
            return "descargar manga $plain gratis"
        }
        return "descargar manga gratis online"
    }

    fun buildWebSearchUrlForMangaUrl(
        rawUrl: String,
        searchEngine: String = "google"
    ): String {
        val query = buildWebSearchQueryForMangaUrl(rawUrl)
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when (searchEngine.trim().lowercase()) {
            "duckduckgo" -> "https://duckduckgo.com/?q=$encoded"
            else -> "https://www.google.com/search?q=$encoded"
        }
    }

    private fun deriveMangaSearchQueryFromInput(rawInput: String): String {
        val clean = normalizeMangaInputUrl(rawInput)
        if (clean.isBlank()) return ""
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            return clean
        }
        val segments = runCatching {
            URI(clean).path.orEmpty().split('/').filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        val ignored = setOf(
            "manga", "mangas", "comic", "comics", "webtoon", "series", "title", "titles",
            "chapter", "chapters", "capitulo", "capitulos", "read", "leer", "ver", "viewer",
            "en", "es", "es-la", "pt", "fr", "library", "book", "list"
        )
        val pickedSlug = segments
            .filterNot { seg ->
                val lower = seg.lowercase()
                lower in ignored ||
                    lower.matches(Regex("""[0-9a-f-]{24,36}""")) ||
                    lower.matches(Regex("""(?:cap|ch|ep|chapter|capitulo)?[-_]?\d+(?:\.\d+)?"""))
            }
            .maxByOrNull { it.length }
            .orEmpty()
        return pickedSlug
            .replace('-', ' ')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    suspend fun resolveMangaWithManualPage(
        context: Context,
        rawMangaUrlOrTitle: String,
        rawManualPageUrl: String,
        adGuardEnabled: Boolean,
        onStatus: ((String) -> Unit)? = null
    ): WebSeriesCrawlDraft? {
        val manualUrl = normalizeMangaInputUrl(rawManualPageUrl)
        if (!manualUrl.startsWith("http://", true) && !manualUrl.startsWith("https://", true)) {
            return null
        }

        onStatus?.invoke("Analizando página alternativa…")
        val directDraft = discoverChaptersFromUrlOffscreen(
            context = context,
            url = manualUrl,
            adGuardEnabled = adGuardEnabled,
            onStatus = onStatus
        )
        if (directDraft != null && directDraft.chapters.isNotEmpty()) {
            return directDraft
        }

        val query = deriveMangaSearchQueryFromInput(rawMangaUrlOrTitle)
        if (query.length < 2) {
            return directDraft
        }

        onStatus?.invoke("Buscando «$query» dentro de la página…")
        val quotedQuery = JSONObject.quote(query)
        val searchScript = """
            (function() {
              try {
                var q = $quotedQuery;
                var inputs = Array.from(document.querySelectorAll(
                  'input[type="search"], input[name*="s" i], input[name*="q" i], input[name*="search" i], input[placeholder*="buscar" i], input[placeholder*="search" i], input[type="text"]'
                )).filter(function(el) {
                  var r = el.getBoundingClientRect();
                  return r.width > 40 && r.height > 12 && !el.disabled && !el.readOnly;
                });
                if (!inputs.length) return JSON.stringify({ found: false });
                var inp = inputs[0];
                inp.focus();
                var proto = window.HTMLInputElement && window.HTMLInputElement.prototype;
                var setter = proto && Object.getOwnPropertyDescriptor(proto, 'value');
                if (setter && setter.set) setter.set.call(inp, q);
                else inp.value = q;
                inp.dispatchEvent(new Event('input', { bubbles: true }));
                inp.dispatchEvent(new Event('change', { bubbles: true }));
                var form = inp.form || inp.closest('form');
                if (form) {
                  var btn = form.querySelector('button[type="submit"], input[type="submit"], button');
                  if (btn) btn.click();
                  else form.submit();
                } else {
                  inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                  inp.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                }
                return JSON.stringify({ submitted: true });
              } catch (e) {
                return JSON.stringify({ error: String(e) });
              }
            })();
        """.trimIndent()

        val matchedSeriesUrl = withContext(Dispatchers.Main) {
            withTimeoutOrNull(25_000L) {
                suspendCancellableCoroutine<String?> { cont ->
                    val attached = HiddenWebViewHost.createAndAttachWebView(
                        context = context,
                        allowImages = false
                    )
                    val webView = attached.webView
                    var done = false
                    var submittedSearch = false
                    var destroyed = false

                    fun finish(url: String?) {
                        if (done) return
                        done = true
                        destroyed = true
                        attached.cleanup()
                        if (cont.isActive) cont.resume(url)
                    }

                    cont.invokeOnCancellation {
                        destroyed = true
                        webView.post { attached.cleanup() }
                    }

                    val pickSeriesJs = """
                        (function() {
                          var words = ${quotedQuery}.toLowerCase().split(/\s+/).filter(function(w){ return w.length >= 2; });
                          var anchors = Array.from(document.querySelectorAll('a[href]'));
                          var cur = window.location.href;
                          var best = null;
                          var bestScore = -1;
                          for (var i = 0; i < anchors.length; i++) {
                            var a = anchors[i];
                            var href = a.href || '';
                            if (!href || href === cur || href.indexOf('http') !== 0) continue;
                            if (/login|register|genre|tag|privacy|dmca|comment|search|page=\d+/i.test(href)) continue;
                            var txt = ((a.innerText || a.title || '') + ' ' + href).toLowerCase();
                            var score = 0;
                            for (var w = 0; w < words.length; w++) {
                              if (txt.indexOf(words[w]) !== -1) score += 10;
                            }
                            if (/manga|comic|webtoon|series|title|leer/i.test(href)) score += 3;
                            if (score > bestScore && score >= 10) {
                              bestScore = score;
                              best = href;
                            }
                          }
                          return best || '';
                        })();
                    """.trimIndent()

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
                            val h = request?.url?.host?.lowercase().orEmpty()
                            return adGuardEnabled && AdGuardDnsBlocker.matchesLocalAdBlocklist(h)
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            if (!adGuardEnabled) return null
                            val h = request?.url?.host?.lowercase() ?: return null
                            return if (AdGuardDnsBlocker.isHostBlocked(h, useAdGuardDns = true, allowRemoteDoH = false)) {
                                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                            } else null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (destroyed || done) return
                            if (!submittedSearch) {
                                webView.postDelayed({
                                    if (destroyed || done) return@postDelayed
                                    submittedSearch = true
                                    webView.evaluateJavascript(searchScript) {
                                        webView.postDelayed({
                                            if (!destroyed && !done) {
                                                webView.evaluateJavascript(pickSeriesJs) { rawPick: String? ->
                                                    val cleanPick = rawPick?.trim()?.trim('"')
                                                        ?.replace("\\\"", "\"")
                                                        ?.replace("\\/", "/")
                                                        ?.takeIf { it.startsWith("http", true) }
                                                    if (!cleanPick.isNullOrBlank()) finish(cleanPick)
                                                }
                                            }
                                        }, 2_200L)
                                    }
                                }, 700L)
                            } else {
                                webView.postDelayed({
                                    if (destroyed || done) return@postDelayed
                                    webView.evaluateJavascript(pickSeriesJs) { rawPick: String? ->
                                        val cleanPick = rawPick?.trim()?.trim('"')
                                            ?.replace("\\\"", "\"")
                                            ?.replace("\\/", "/")
                                            ?.takeIf { it.startsWith("http", true) }
                                        finish(cleanPick)
                                    }
                                }, 900L)
                            }
                        }
                    }
                    webView.loadUrl(manualUrl)
                }
            }
        }

        if (!matchedSeriesUrl.isNullOrBlank()) {
            onStatus?.invoke("Cargando ficha encontrada…")
            return discoverChaptersFromUrlOffscreen(
                context = context,
                url = matchedSeriesUrl,
                adGuardEnabled = adGuardEnabled,
                onStatus = onStatus
            )
        }
        return directDraft
    }
}
