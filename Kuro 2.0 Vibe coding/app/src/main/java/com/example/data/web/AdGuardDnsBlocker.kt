package com.example.data.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

object AdGuardDnsBlocker {

    private const val ADGUARD_DOH_URL = "https://dns.adguard-dns.com/resolve"
    private const val MAX_CACHE_ENTRIES = 4000
    private const val DOH_SYNC_WAIT_MS = 650L
    private val IPV4_REGEX = Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$")
    private val cache = ConcurrentHashMap<String, Boolean>()
    private val dohSemaphore = Semaphore(10)
    private val inFlightLookups = ConcurrentHashMap<String, CompletableFuture<Boolean>>()
    private val warmupHosts = ConcurrentHashMap.newKeySet<String>()
    private val dohExecutor = Executors.newFixedThreadPool(4) { runnable ->
        Thread(runnable, "kuro-adguard-doh").apply { isDaemon = true }
    }

    private val dohClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(6, 2, TimeUnit.MINUTES))
            .connectTimeout(450, TimeUnit.MILLISECONDS)
            .readTimeout(450, TimeUnit.MILLISECONDS)
            .callTimeout(650, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    // Expanded local blocklist covering ad networks, popunders, push ads, trackers, and malvertising
    private val localBlockedSuffixes = setOf(
        "doubleclick.net",
        "2mdn.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "googletagmanager.com",
        "google-analytics.com",
        "imasdk.googleapis.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "adsterratools.com",
        "effectivegatecpm.com",
        "highperformanceformat.com",
        "topcreativeformat.com",
        "profitabledisplaynetwork.com",
        "exoclick.com",
        "exosrv.com",
        "realsrv.com",
        "magsrv.com",
        "pemsrv.com",
        "juicyads.com",
        "trafficjunky.net",
        "trafficjunky.com",
        "trafficstars.com",
        "hilltopads.net",
        "hilltopads.com",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "adskeeper.com",
        "adskeeper.co.uk",
        "revcontent.com",
        "clickadu.com",
        "onclickalgo.com",
        "onclkds.com",
        "onclickmax.com",
        "onclicksuper.com",
        "onclickperformance.com",
        "alwingulla.com",
        "galaksion.com",
        "evadav.com",
        "pushprofit.net",
        "ad-maven.com",
        "admaven.com",
        "adcash.com",
        "bidvertiser.com",
        "infolinks.com",
        "a-ads.com",
        "coinzilla.com",
        "bitmedia.io",
        "cointraffic.io",
        "bidgear.com",
        "pubfuture.com",
        "adtrue.com",
        "reklamstore.com",
        "adnxs.com",
        "appnexus.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "indexww.com",
        "lijit.com",
        "sovrn.com",
        "triplelift.com",
        "33across.com",
        "sharethrough.com",
        "yieldmo.com",
        "kargo.com",
        "teads.tv",
        "smartadserver.com",
        "adform.net",
        "criteo.com",
        "criteo.net",
        "adsrvr.org",
        "spotxchange.com",
        "spotx.tv",
        "springserve.com",
        "flashtalking.com",
        "sizmek.com",
        "innovid.com",
        "moatads.com",
        "doubleverify.com",
        "adsafeprotected.com",
        "adcolony.com",
        "applovin.com",
        "vungle.com",
        "unityads.unity3d.com",
        "ironsrc.com",
        "chartboost.com",
        "inmobi.com",
        "smaato.net",
        "tapjoy.com",
        "mc.yandex.ru",
        "yandexadexchange.net",
        "scorecardresearch.com",
        "quantserve.com",
        "chartbeat.com",
        "parsely.com",
        "hotjar.com",
        "clarity.ms",
        "mouseflow.com",
        "fullstory.com",
        "segment.io",
        "segment.com",
        "mixpanel.com",
        "amplitude.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "onesignal.com",
        "pushengage.com",
        "izooto.com",
        "gravitec.net",
        "connect.facebook.net",
        "analytics.tiktok.com",
        "ads-twitter.com",
        "ads.twitter.com",
        "ads.reddit.com",
        "ads.pinterest.com",
        "ads.linkedin.com",
        "tr.snapchat.com",
        "sc-static.net",
        "amazon-adsystem.com",
        "media.net",
        "monetag.com",
        "richpush.co",
        "acscdn.com",
        "tsyndicate.com",
        "pushame.com",
        "notifpush.com",
        "ezoic.net",
        "ezoic.com",
        "mediavine.com",
        "nitropay.com",
        "venatusmedia.com",
        "snigelweb.com",
        "freestar.com",
        "setupad.com",
        "adpushup.com",
        "aniview.com",
        "connatix.com",
        "primis.tech",
        "brid.tv",
        "vdo.ai",
        "skimresources.com",
        "viglink.com",
        "sharethis.com",
        "addthis.com",
        "chaturbate.com",
        "stripchat.com",
        "bongacams.com",
        "livejasmin.com",
        "camsoda.com",
        "cam4.com",
        "1xbet.com",
        "bet365.com",
        "mostbet.com",
        "melbet.com",
        "shorte.st",
        "adf.ly",
        "ouo.io",
        "ouo.press",
        "bc.vc",
        "linkvertise.com",
        "work.ink",
        "loot-link.com",
        "lootlinks.co",
        "clk.sh",
        "za.gl",
        "exe.io",
        "fc.lc",
        "gplinks.co",
        "shrinkme.io",
        "zorocdn.xyz",
        "parklogic.com",
        "headlinelogic.com",
        "waust.at",
        "hentaicoins.com"
    )

    private val heuristicAdLabels = setOf(
        "ad", "ads", "adserver", "adservice", "adsystem", "adnetwork",
        "adclick", "adclicks", "adtrack", "adtracker", "adframe", "adview",
        "popads", "popcash", "popunder", "popunders", "clicktrack", "banners",
        "tsyndicate", "realsrv", "magsrv", "pemsrv", "exosrv", "telemetry"
    )

    private val safeBypassHosts = setOf(
        "dns.adguard-dns.com",
        "duckduckgo.com",
        "html.duckduckgo.com",
        "links.duckduckgo.com",
        "www.google.com",
        "google.com",
        "translate.google.com",
        "translate.google.es",
        "translate.googleusercontent.com",
        "wordbridge-traduction.lovable.app",
        "wpd.my",
        "archiveofourown.org",
        "download.archiveofourown.org",
        "archive.transformativeworks.org",
        "ao3.org",
        "www.webnovel.com",
        "m.webnovel.com",
        "img.webnovel.com",
        "www.wattpad.com",
        "api.wattpad.com",
        "w.tt",
        "www.royalroad.com",
        "www.scribblehub.com",
        "www.fanfiction.net",
        "www.fictionpress.com",
        "www.gutenberg.org",
        "standardebooks.org",
        "ncode.syosetu.com",
        "kakuyomu.jp",
        "mangadex.org",
        "uploads.mangadex.org",
        "api.mangadex.org",
        "cdn.mangadex.org",
        "challenges.cloudflare.com",
        "static.cloudflareinsights.com",
        "www.webtoons.com",
        "webtoon-phinf.pstatic.net",
        "swebtoon-phinf.pstatic.net",
        "phinf.pstatic.net",
        "i0.wp.com",
        "i1.wp.com",
        "i2.wp.com",
        "i3.wp.com",
        "nhentai.net",
        "www.nhentai.net",
        "nhentai.xxx",
        "www.nhentai.xxx",
        "dl.nhentai.net",
        "nhentai.zip",
        "3hentai.net",
        "www.3hentai.net",
        "i.nhentai.net",
        "i1.nhentai.net",
        "i2.nhentai.net",
        "i3.nhentai.net",
        "i4.nhentai.net",
        "i5.nhentai.net",
        "i7.nhentai.net",
        "i9.nhentai.net",
        "t.nhentai.net",
        "t1.nhentai.net",
        "t2.nhentai.net",
        "t3.nhentai.net",
        "t4.nhentai.net",
        "t5.nhentai.net",
        "t7.nhentai.net",
        "t9.nhentai.net",
        "cdn.3hentai.net",
        "t.3hentai.net",
        "brave.com",
        "search.brave.com",
        "mangaplus.shueisha.co.jp",
        "archive.org",
        "telegram.org",
        "web.telegram.org",
        "t.me",
        "telegram.me",
        "telesco.pe",
        "localhost",
        "127.0.0.1"
    )

    private val trustedRootSuffixes = setOf(
        "google.com",
        "gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "duckduckgo.com",
        "brave.com",
        "cloudflare.com",
        "jsdelivr.net",
        "unpkg.com",
        "cdnjs.cloudflare.com",
        "github.com",
        "githubusercontent.com",
        "wp.com",
        "mangadex.org",
        "nhentai.net",
        "nhentai.xxx",
        "nhentaimg.com",
        "3hentai.net",
        "webtoons.com",
        "pstatic.net",
        "wattpad.com",
        "archiveofourown.org",
        "royalroad.com",
        "scribblehub.com",
        "shueisha.co.jp",
        "disqus.com",
        "disquscdn.com",
        "hcaptcha.com",
        "recaptcha.net",
        "telegram.org",
        "t.me",
        "telegram.me",
        "telesco.pe",
        "cdn-telegram.org",
        "telegram-cdn.org"
    )

    fun clearCache() {
        cache.clear()
        warmupHosts.clear()
        inFlightLookups.clear()
    }

    fun isSafeBypassHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        return clean.isNotEmpty() && safeBypassHosts.contains(clean)
    }

    fun isSearchEngineHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        if (clean.isEmpty()) return false
        return clean == "google.com" || clean.endsWith(".google.com") ||
            clean == "duckduckgo.com" || clean.endsWith(".duckduckgo.com") ||
            clean == "bing.com" || clean.endsWith(".bing.com") ||
            clean == "brave.com" || clean.endsWith(".brave.com")
    }

    fun registrableBaseDomain(host: String?): String {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        if (clean.isEmpty() || IPV4_REGEX.matches(clean)) return clean
        val parts = clean.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return clean
        val last = parts.last()
        val secondLast = parts[parts.size - 2]
        return if (last.length == 2 && secondLast in setOf("co", "com", "net", "org", "edu", "gob", "gov")) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    fun isThirdPartyUrl(targetUrl: String, pageUrlOrHost: String?): Boolean {
        val targetHost = extractHost(targetUrl) ?: return false
        val pageHost = if (pageUrlOrHost.isNullOrBlank()) return false else {
            if (pageUrlOrHost.contains("://")) extractHost(pageUrlOrHost) else pageUrlOrHost.trim().lowercase(Locale.ROOT)
        }
        if (pageHost.isNullOrBlank()) return false
        return registrableBaseDomain(targetHost) != registrableBaseDomain(pageHost)
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        val schemeEnd = trimmed.indexOf("://")
        val start = if (schemeEnd >= 0) schemeEnd + 3 else return runCatching {
            URI(trimmed).host?.lowercase(Locale.ROOT)?.removeSuffix(".")
        }.getOrNull()
        if (start >= trimmed.length) return null
        var end = trimmed.indexOf('/', start)
        val qIdx = trimmed.indexOf('?', start)
        if (qIdx in start until (if (end >= 0) end else trimmed.length)) end = qIdx
        val hIdx = trimmed.indexOf('#', start)
        if (hIdx in start until (if (end >= 0) end else trimmed.length)) end = hIdx
        var authority = if (end >= 0) trimmed.substring(start, end) else trimmed.substring(start)
        val atIdx = authority.lastIndexOf('@')
        if (atIdx >= 0) authority = authority.substring(atIdx + 1)
        if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket > 0) authority = authority.substring(1, closeBracket)
        } else {
            val colonIdx = authority.indexOf(':')
            if (colonIdx >= 0) authority = authority.substring(0, colonIdx)
        }
        val clean = authority.lowercase(Locale.ROOT).removeSuffix(".")
        return clean.takeIf { it.isNotEmpty() }
    }

    fun isMaliciousRedirectScheme(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("intent://") ||
            lower.startsWith("market://") ||
            lower.startsWith("tel:") ||
            lower.startsWith("sms:") ||
            lower.startsWith("mailto:")
    }

    private fun hasTrustedRoot(cleanHost: String): Boolean {
        if (safeBypassHosts.contains(cleanHost)) return true
        for (suffix in trustedRootSuffixes) {
            if (cleanHost == suffix || cleanHost.endsWith(".$suffix")) return true
        }
        return false
    }

    fun matchesAdHeuristic(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).removeSuffix(".")
        if (clean.isEmpty() || hasTrustedRoot(clean)) return false
        val labels = clean.split('.')
        if (labels.size < 2) return false
        val subLabels = labels.dropLast(1)
        if (subLabels.any { it in heuristicAdLabels }) return true
        val first = labels.first()
        if (first.startsWith("adserv") ||
            first.startsWith("popunder") ||
            first.startsWith("popads") ||
            first.startsWith("clicktrack") ||
            first.startsWith("adtrack")
        ) {
            return true
        }
        return false
    }

    fun matchesLocalAdBlocklist(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).removeSuffix(".")
        if (clean.isEmpty()) return false
        if (safeBypassHosts.contains(clean)) return false
        if (BraveShieldsEngine.isAdParkedDownloadHost(clean)) return true
        if (localBlockedSuffixes.contains(clean)) return true
        var dotIdx = clean.indexOf('.')
        while (dotIdx >= 0 && dotIdx + 1 < clean.length) {
            val suffix = clean.substring(dotIdx + 1)
            if (localBlockedSuffixes.contains(suffix)) return true
            dotIdx = clean.indexOf('.', dotIdx + 1)
        }
        if (BraveShieldsEngine.matchesBraveHost(clean)) return true
        return matchesAdHeuristic(clean)
    }

    fun isAdRequestUrl(url: String, pageUrlOrHost: String? = null): Boolean {
        val lower = url.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false
        if (isMaliciousRedirectScheme(lower)) return true

        val host = extractHost(lower)
        if (host != null && safeBypassHosts.contains(host)) return false
        if (host != null && matchesLocalAdBlocklist(host)) return true

        val cleanPath = lower.substringBefore('?').substringBefore('#')
        val isTrustedImgAsset = host != null && hasTrustedRoot(host) && (
            cleanPath.endsWith(".jpg") || cleanPath.endsWith(".jpeg") ||
                cleanPath.endsWith(".png") || cleanPath.endsWith(".webp") ||
                cleanPath.endsWith(".avif") || cleanPath.endsWith(".gif")
            )
        if (isTrustedImgAsset) return false

        val isThirdParty = pageUrlOrHost.isNullOrBlank() || isThirdPartyUrl(lower, pageUrlOrHost)
        if (lower.contains("/pagead/") ||
            lower.contains("adsbygoogle") ||
            lower.contains("/prebid") ||
            lower.contains("/popunder") ||
            lower.contains("popunder.js") ||
            lower.contains("pop.js?") ||
            lower.contains("/vast.xml") ||
            lower.contains("/vmap.xml") ||
            lower.contains("/pubads_impl") ||
            lower.contains("/adserver") ||
            lower.contains("/ad_banner") ||
            lower.contains("/banner_ad")
        ) {
            return true
        }
        if (isThirdParty && (
                lower.contains("/afs/ads") ||
                    lower.contains("/ads/js") ||
                    lower.contains("/adx/") ||
                    (lower.contains("zoneid=") && (lower.contains("pop") || lower.contains("banner") || lower.contains("redirect"))) ||
                    lower.contains("/sponsor/")
                )
        ) {
            return true
        }
        return false
    }

    /**
     * Checks if [host] is blocked by the fast local filter, heuristics, cache, or AdGuard DoH (`dns.adguard-dns.com`).
     * When [allowRemoteDoH] is true (called from WebView background `shouldInterceptRequest`), performs a bounded
     * coalesced AdGuard DoH lookup (~20-650ms) on cache misses so unknown ad/popunder domains are blocked
     * on their very first request before loading.
     */
    fun isHostBlocked(
        host: String?,
        useAdGuardDns: Boolean,
        allowRemoteDoH: Boolean = true
    ): Boolean {
        if (!useAdGuardDns || host.isNullOrBlank()) return false
        val cleanHost = host.trim().lowercase(Locale.ROOT).removeSuffix(".")
        if (cleanHost.isEmpty() || safeBypassHosts.contains(cleanHost) || hasTrustedRoot(cleanHost)) return false
        if (IPV4_REGEX.matches(cleanHost)) return false

        cache[cleanHost]?.let { return it }

        if (matchesLocalAdBlocklist(cleanHost)) {
            cacheHostResult(cleanHost, true)
            return true
        }

        if (!allowRemoteDoH) {
            scheduleDoHWarmup(cleanHost)
            return false
        }

        return queryDoHSynchronousCoalesced(cleanHost)
    }

    private fun queryDoHSynchronousCoalesced(cleanHost: String): Boolean {
        var created = false
        val future = inFlightLookups.computeIfAbsent(cleanHost) {
            created = true
            CompletableFuture<Boolean>()
        }
        if (created) {
            if (!dohSemaphore.tryAcquire()) {
                inFlightLookups.remove(cleanHost, future)
                future.complete(false)
                return false
            }
            try {
                val res = queryAdGuardDoH(cleanHost)
                if (res != null) {
                    cacheHostResult(cleanHost, res)
                    future.complete(res)
                    return res
                }
                future.complete(false)
                return false
            } catch (_: Throwable) {
                future.complete(false)
                return false
            } finally {
                inFlightLookups.remove(cleanHost, future)
                dohSemaphore.release()
            }
        }
        return runCatching {
            future.get(DOH_SYNC_WAIT_MS, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
    }

    private fun scheduleDoHWarmup(cleanHost: String) {
        if (!warmupHosts.add(cleanHost)) return
        if (!dohSemaphore.tryAcquire()) {
            warmupHosts.remove(cleanHost)
            return
        }
        runCatching {
            dohExecutor.execute {
                try {
                    val res = queryAdGuardDoH(cleanHost)
                    if (res != null) {
                        cacheHostResult(cleanHost, res)
                    }
                } finally {
                    warmupHosts.remove(cleanHost)
                    dohSemaphore.release()
                }
            }
        }.onFailure {
            warmupHosts.remove(cleanHost)
            dohSemaphore.release()
        }
    }

    private fun cacheHostResult(host: String, blocked: Boolean) {
        if (cache.size >= MAX_CACHE_ENTRIES) {
            val iterator = cache.keys.iterator()
            var removed = 0
            while (iterator.hasNext() && removed < 750) {
                iterator.next()
                iterator.remove()
                removed++
            }
        }
        cache[host] = blocked
    }

    /**
     * Returns `true` if AdGuard DoH returns a null-routed sinkhole IP (`0.0.0.0`, `::`, `127.0.0.1`),
     * `false` if AdGuard DoH returns a normal answer, or `null` if the DoH query failed/timed out.
     */
    private fun queryAdGuardDoH(host: String): Boolean? {
        return try {
            val encoded = URLEncoder.encode(host, "UTF-8")
            val req = Request.Builder()
                .url("$ADGUARD_DOH_URL?name=$encoded&type=A")
                .header("Accept", "application/dns-json")
                .header("User-Agent", "KuroLibrary/2.5")
                .get()
                .build()
            dohClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = Json.parseToJsonElement(body).jsonObject
                val answers = root["Answer"]?.jsonArray ?: return false
                answers.any { element ->
                    val data = element.jsonObject["data"]?.jsonPrimitive?.content?.trim()
                    data == "0.0.0.0" || data == "::" || data == "127.0.0.1"
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun buildCosmeticAndPopupShieldJs(blockPopups: Boolean): String {
        val blockPopFlag = if (blockPopups) "true" else "false"
        return """
            (function(){
              try {
                if (!document.getElementById('__kuro_adguard_css')) {
                  var st = document.createElement('style');
                  st.id = '__kuro_adguard_css';
                  st.textContent = [
                    'ins.adsbygoogle',
                    '[id^="div-gpt-ad"]',
                    '[id*="ad_unit"]',
                    '[class*="adsby"]',
                    '[class*="popunder"]',
                    'iframe[src*="doubleclick.net"]',
                    'iframe[src*="googlesyndication"]',
                    'iframe[src*="adsterra"]',
                    'iframe[src*="exoclick"]',
                    'iframe[src*="realsrv"]',
                    'iframe[src*="magsrv"]',
                    'iframe[src*="popads"]',
                    'iframe[src*="tsyndicate"]'
                  ].join(',') + ' { display:none !important; visibility:hidden !important; pointer-events:none !important; height:0 !important; width:0 !important; }';
                  (document.head || document.documentElement).appendChild(st);
                }

                if ($blockPopFlag && !window.__kuroPopupShieldInstalled) {
                  window.__kuroPopupShieldInstalled = true;
                  var origOpen = window.open;
                  var adHostRe = /(doubleclick|googlesyndication|adsterra|highperformanceformat|effectivegatecpm|popads|popcash|propeller|monetag|onclick|exoclick|realsrv|magsrv|tsyndicate|clickadu|hilltopads|galaksion|evadav|admaven|adcash|mgid|adskeeper|juicyads|trafficjunky|trafficstars|1xbet|bet365|mostbet)/i;
                  window.open = function(url, target, features) {
                    try {
                      var u = (url || '').toString().trim();
                      if (!u || u === 'about:blank') return null;
                      if (/^(blob:|data:)/i.test(u)) return origOpen.apply(window, arguments);
                      var a = document.createElement('a');
                      a.href = u;
                      var h = (a.hostname || '').toLowerCase();
                      if (adHostRe.test(h) || /\/(popunder|adclick|adserver)/i.test(u)) return null;
                      var isDownloadUrl = /\.(zip|cbz|cbr|cb7|epub|pdf|rar|7z)(\?|$)|\/(download|dl)\b|action=download|download=/i.test(u);
                      if (!isDownloadUrl && h && h !== location.hostname.toLowerCase() && !h.endsWith('.' + location.hostname.toLowerCase())) {
                        return null;
                      }
                    } catch(e) {}
                    return origOpen.apply(window, arguments);
                  };
                }

                var sweepOverlays = function() {
                  try {
                    var now = Date.now();
                    if (window.__kuroLastSweepAt && (now - window.__kuroLastSweepAt) < 900) return;
                    window.__kuroLastSweepAt = now;
                    var vw = window.innerWidth || 360;
                    var vh = window.innerHeight || 640;
                    var nodes = document.querySelectorAll('body > div, body > a, body > section, body > aside, [style*="z-index"], [style*="fixed"]');
                    var limit = Math.min(nodes.length, 48);
                    for (var i = 0; i < limit; i++) {
                      var el = nodes[i];
                      if (!el || el.dataset.__kuroChecked) continue;
                      el.dataset.__kuroChecked = '1';
                      var w = el.offsetWidth || 0;
                      var h = el.offsetHeight || 0;
                      if (w < vw * 0.65 || h < vh * 0.55) continue;
                      var cs = getComputedStyle(el);
                      if (cs.position !== 'fixed' && cs.position !== 'absolute') continue;
                      var z = parseInt(cs.zIndex || '0', 10);
                      if (isNaN(z) || z < 999) continue;
                      var hasMedia = el.querySelector('img,canvas,video,input,textarea');
                      var textLen = (el.innerText || '').trim().length;
                      if (!hasMedia && textLen < 8 && (parseFloat(cs.opacity || '1') < 0.15 || cs.backgroundColor === 'rgba(0, 0, 0, 0)' || cs.backgroundColor === 'transparent')) {
                        el.style.setProperty('display', 'none', 'important');
                        el.style.setProperty('pointer-events', 'none', 'important');
                      }
                    }
                  } catch(e) {}
                };
                if (!window.__kuroOverlayObserver && document.body) {
                  window.__kuroOverlayObserver = true;
                  sweepOverlays();
                  setTimeout(sweepOverlays, 1200);
                }
              } catch(e) {}
            })();
        """.trimIndent()
    }
}
