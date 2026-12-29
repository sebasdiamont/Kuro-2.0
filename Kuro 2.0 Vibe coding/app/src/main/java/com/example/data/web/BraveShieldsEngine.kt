package com.example.data.web

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Motor multicapa estilo Brave Shields:
 * 1) Base integrada inmediata (0 ms) para redes publicitarias, popunders, rastreadores y dominios aparcados (ParkLogic/zorocdn).
 * 2) Sincronización en segundo plano de listas abiertas reales (Peter Lowe, HaGeZi Light, AdGuard SDN Filter) cacheadas en disco.
 * 3) Reglas de URL/script de terceros (estilo EasyList) + scriptlets cosméticos, bloqueo de window.open, clics trampa y anti-adblock.
 */
object BraveShieldsEngine {

    private const val CACHE_FILENAME = "brave_shields_domains_v1.txt"
    private const val SYNC_META_FILENAME = "brave_shields_sync_meta_v1.txt"
    private const val SYNC_TTL_MS = 24L * 3600L * 1000L
    private const val MAX_DYNAMIC_DOMAINS = 120_000

    private val REMOTE_FILTER_SOURCES = listOf(
        // Peter Lowe's Ad & Tracking list (~3.7k hosts)
        "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        // HaGeZi Light DNS blocklist (~45k+ domains, fast jsDelivr CDN)
        "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/domains/light.txt",
        // AdGuard SDNS Filter (||domain^ syntax)
        "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"
    )

    private val syncClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 1, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val diskLoaded = AtomicBoolean(false)
    private val syncRunning = AtomicBoolean(false)

    @Volatile
    var dynamicBlockedDomains: HashSet<String> = HashSet()
        private set

    @Volatile
    var lastSyncTimestampMs: Long = 0L
        private set

    // Dominios muertos/aparcados en ParkLogic o pasarelas publicitarias falsas de descarga
    private val adParkedDownloadHosts = setOf(
        "zorocdn.xyz",
        "parklogic.com",
        "router.parklogic.com",
        "headlinelogic.com",
        "trafficrouter.io",
        "bodis.com",
        "sedoparking.com",
        "parkingcrew.net",
        "above.com",
        "trellian.com"
    )

    // Dominios extra de anuncios, rastreadores, popunders y telemetría (complementan a AdGuardDnsBlocker)
    private val coreExtraBlockedSuffixes = setOf(
        "zorocdn.xyz",
        "parklogic.com",
        "headlinelogic.com",
        "waust.at",
        "hentaicoins.com",
        "juicyads.com",
        "exosrv.com",
        "realsrv.com",
        "magsrv.com",
        "pemsrv.com",
        "exoclick.com",
        "tsyndicate.com",
        "trafficstars.com",
        "trafficjunky.net",
        "trafficjunky.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "monetag.com",
        "adsterra.com",
        "adsterratools.com",
        "effectivegatecpm.com",
        "highperformanceformat.com",
        "topcreativeformat.com",
        "profitabledisplaynetwork.com",
        "clickadu.com",
        "hilltopads.net",
        "hilltopads.com",
        "galaksion.com",
        "evadav.com",
        "admaven.com",
        "ad-maven.com",
        "adcash.com",
        "onclickalgo.com",
        "onclkds.com",
        "onclickmax.com",
        "onclicksuper.com",
        "onclickperformance.com",
        "alwingulla.com",
        "pushprofit.net",
        "richpush.co",
        "acscdn.com",
        "pushame.com",
        "notifpush.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagmanager.com",
        "google-analytics.com",
        "clarity.ms",
        "hotjar.com",
        "fullstory.com",
        "mouseflow.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "adskeeper.com",
        "revcontent.com",
        "criteo.com",
        "criteo.net",
        "adnxs.com",
        "appnexus.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "adsrvr.org",
        "smartadserver.com",
        "adform.net",
        "teads.tv",
        "amazon-adsystem.com",
        "mediavine.com",
        "ezoic.net",
        "ezoic.com",
        "nitropay.com",
        "freestar.com",
        "snigelweb.com",
        "venatusmedia.com",
        "connatix.com",
        "primis.tech",
        "aniview.com",
        "vdo.ai",
        "mc.yandex.ru",
        "yandexadexchange.net",
        "connect.facebook.net",
        "analytics.tiktok.com",
        "ads-twitter.com",
        "ads.twitter.com",
        "ads.reddit.com",
        "ads.pinterest.com",
        "ads.linkedin.com",
        "tr.snapchat.com",
        "scorecardresearch.com",
        "quantserve.com",
        "chartbeat.com",
        "sentry.io",
        "bugsnag.com",
        "newrelic.com",
        "nr-data.net",
        "chaturbate.com",
        "stripchat.com",
        "bongacams.com",
        "livejasmin.com",
        "camsoda.com",
        "cam4.com",
        "1xbet.com",
        "mostbet.com",
        "melbet.com",
        "ouo.io",
        "ouo.press",
        "adf.ly",
        "shorte.st",
        "linkvertise.com",
        "work.ink",
        "loot-link.com",
        "lootlinks.co",
        "shrinkme.io"
    )

    fun activeRuleCount(): Int = coreExtraBlockedSuffixes.size + dynamicBlockedDomains.size

    fun isSyncingNow(): Boolean = syncRunning.get()

    fun isAdParkedDownloadHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        if (clean.isEmpty()) return false
        if (adParkedDownloadHosts.contains(clean)) return true
        return adParkedDownloadHosts.any { suffix -> clean == suffix || clean.endsWith(".$suffix") }
    }

    fun isAdParkedHtml(htmlSnippet: String): Boolean {
        if (htmlSnippet.isBlank()) return false
        val lower = htmlSnippet.lowercase(Locale.ROOT)
        return lower.contains("parklogic.com") ||
            lower.contains("headlinelogic.com") ||
            lower.contains("ad-overlay google-ad-bottom-outer") ||
            (lower.contains("adblockingdetected") && lower.contains("router.")) ||
            (lower.contains("<title>redirecting...</title>") && lower.contains("loading"))
    }

    fun ensureInitializedFromDisk(context: Context) {
        if (!diskLoaded.compareAndSet(false, true)) return
        runCatching {
            val appCtx = context.applicationContext
            val metaFile = File(appCtx.filesDir, SYNC_META_FILENAME)
            if (metaFile.isFile) {
                lastSyncTimestampMs = metaFile.readText().trim().toLongOrNull() ?: 0L
            }
            val cacheFile = File(appCtx.filesDir, CACHE_FILENAME)
            if (cacheFile.isFile && cacheFile.length() > 0L) {
                val loaded = HashSet<String>(16_384)
                cacheFile.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val clean = raw.trim().lowercase(Locale.ROOT)
                        if (clean.isNotEmpty() && !clean.startsWith("#") && loaded.size < MAX_DYNAMIC_DOMAINS) {
                            loaded.add(clean)
                        }
                    }
                }
                if (loaded.isNotEmpty()) {
                    dynamicBlockedDomains = loaded
                }
            }
        }
    }

    suspend fun syncFilterListsIfNeeded(context: Context, force: Boolean = false): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        ensureInitializedFromDisk(appCtx)
        val now = System.currentTimeMillis()
        if (!force && dynamicBlockedDomains.isNotEmpty() && (now - lastSyncTimestampMs) < SYNC_TTL_MS) {
            return@withContext activeRuleCount()
        }
        if (!syncRunning.compareAndSet(false, true)) {
            return@withContext activeRuleCount()
        }
        try {
            val merged = HashSet<String>(65_536)
            for (sourceUrl in REMOTE_FILTER_SOURCES) {
                if (merged.size >= MAX_DYNAMIC_DOMAINS) break
                runCatching {
                    val req = Request.Builder()
                        .url(sourceUrl)
                        .header("User-Agent", "BraveShields-Kuro/1.0")
                        .get()
                        .build()
                    syncClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body ?: return@use
                        body.charStream().buffered(64 * 1024).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null && merged.size < MAX_DYNAMIC_DOMAINS) {
                                parseFilterLineInto(line, merged)
                                line = reader.readLine()
                            }
                        }
                    }
                }
            }
            if (merged.isNotEmpty()) {
                dynamicBlockedDomains = merged
                lastSyncTimestampMs = System.currentTimeMillis()
                runCatching {
                    val tmp = File(appCtx.filesDir, "$CACHE_FILENAME.tmp")
                    tmp.bufferedWriter(Charsets.UTF_8, 64 * 1024).use { w ->
                        merged.forEach { domain ->
                            w.write(domain)
                            w.newLine()
                        }
                    }
                    val target = File(appCtx.filesDir, CACHE_FILENAME)
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    File(appCtx.filesDir, SYNC_META_FILENAME).writeText(lastSyncTimestampMs.toString())
                }
            }
            activeRuleCount()
        } finally {
            syncRunning.set(false)
        }
    }

    private fun parseFilterLineInto(rawLine: String, out: MutableSet<String>) {
        var line = rawLine.trim()
        if (line.isEmpty()) return
        val first = line[0]
        if (first == '#' || first == '!' || first == '[' || first == '@' || first == '/' || first == '.') return
        // Hosts file format: "0.0.0.0 ads.example.com" or "127.0.0.1 ads.example.com"
        if (line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") || line.startsWith("::1 ")) {
            val spaceIdx = line.indexOf(' ')
            val tabIdx = line.indexOf('\t')
            val sep = when {
                spaceIdx > 0 && tabIdx > 0 -> minOf(spaceIdx, tabIdx)
                spaceIdx > 0 -> spaceIdx
                else -> tabIdx
            }
            if (sep > 0) {
                line = line.substring(sep + 1).substringBefore('#').trim()
            }
        } else if (line.startsWith("||")) {
            // Adblock / Brave filter syntax: "||ads.example.com^" or "||ads.example.com^$third-party"
            val body = line.substring(2)
            val caretIdx = body.indexOf('^')
            val slashIdx = body.indexOf('/')
            val dollarIdx = body.indexOf('$')
            // Skip path-specific rules or exception modifiers here; pure host rules only
            if (slashIdx in 0 until (if (caretIdx >= 0) caretIdx else body.length)) return
            val endIdx = listOf(caretIdx, dollarIdx).filter { it >= 0 }.minOrNull() ?: body.length
            line = body.substring(0, endIdx).trim()
        } else if (line.contains('$') || line.contains('#') || line.contains('/') || line.contains('*')) {
            return
        }

        val clean = line.lowercase(Locale.ROOT).removePrefix("*.").removeSuffix(".")
        if (clean.length < 4 || !clean.contains('.')) return
        if (clean == "localhost" || clean == "localdomain" || clean == "broadcasthost") return
        if (clean.any { ch -> !(ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '-') }) return
        if (!AdGuardDnsBlocker.isSafeBypassHost(clean)) {
            out.add(clean)
        }
    }

    fun matchesBraveHost(cleanHost: String): Boolean {
        if (cleanHost.isEmpty()) return false
        if (AdGuardDnsBlocker.isSafeBypassHost(cleanHost)) return false
        if (coreExtraBlockedSuffixes.contains(cleanHost) || dynamicBlockedDomains.contains(cleanHost)) return true
        var dotIdx = cleanHost.indexOf('.')
        while (dotIdx >= 0 && dotIdx + 1 < cleanHost.length) {
            val suffix = cleanHost.substring(dotIdx + 1)
            if (coreExtraBlockedSuffixes.contains(suffix) || dynamicBlockedDomains.contains(suffix)) {
                return true
            }
            dotIdx = cleanHost.indexOf('.', dotIdx + 1)
        }
        return false
    }

    fun isBlockedRequest(
        url: String,
        host: String?,
        pageUrl: String?,
        braveEnabled: Boolean,
        aggressive: Boolean
    ): Boolean {
        if (!braveEnabled) return false
        val cleanHost = host?.trim()?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        if (cleanHost.isEmpty()) return false
        if (isAdParkedDownloadHost(cleanHost)) return true
        if (matchesBraveHost(cleanHost)) return true

        val lower = url.trim().lowercase(Locale.ROOT)
        val cleanPath = lower.substringBefore('?').substringBefore('#')
        val isTrustedImgAsset = AdGuardDnsBlocker.isSafeBypassHost(cleanHost) && (
            cleanPath.endsWith(".jpg") || cleanPath.endsWith(".jpeg") ||
                cleanPath.endsWith(".png") || cleanPath.endsWith(".webp") ||
                cleanPath.endsWith(".avif") || cleanPath.endsWith(".gif")
            )
        if (isTrustedImgAsset) return false

        val isThirdParty = !pageUrl.isNullOrBlank() && AdGuardDnsBlocker.isThirdPartyUrl(lower, pageUrl)
        if (lower.contains("/promo_banner") ||
            lower.contains("popunder") ||
            lower.contains("pop_ads") ||
            lower.contains("/ads/banner") ||
            lower.contains("/banner_ads") ||
            lower.contains("/vast.xml") ||
            lower.contains("/vmap.xml") ||
            lower.contains("adsbygoogle") ||
            lower.contains("/pagead/") ||
            lower.contains("/prebid") ||
            lower.contains("/pubads_impl") ||
            lower.contains("/adserver")
        ) {
            return true
        }
        if (aggressive && isThirdParty && (
                lower.contains("gtag/js") ||
                    lower.contains("analytics.js") ||
                    lower.contains("fbevents.js") ||
                    lower.contains("/beacon?") ||
                    lower.contains("/pixel.gif") ||
                    lower.contains("/track.js") ||
                    lower.contains("/adx/") ||
                    lower.contains("/adframe") ||
                    lower.contains("/adview") ||
                    lower.contains("clicktrack") ||
                    lower.contains("aff_id=") ||
                    lower.contains("zoneid=") ||
                    (cleanPath.endsWith(".js") && (cleanHost.startsWith("ad.") || cleanHost.startsWith("ads.") || cleanHost.startsWith("trk.") || cleanHost.startsWith("track.")))
                )
        ) {
            return true
        }
        return false
    }

    /**
     * Scriptlets Brave Shields (cosmético, anti-popunder, anti-click-hijack, bloqueo de rastreadores beacon y anti-adblock).
     */
    fun buildBraveShieldsScript(blockPopups: Boolean, aggressive: Boolean): String {
        val blockPopFlag = if (blockPopups) "true" else "false"
        val aggressiveFlag = if (aggressive) "true" else "false"
        return """
            (function(){
              try {
                try {
                  window.canRunAds = true;
                  window.isAdBlockActive = false;
                  window.__braveShieldsActive = true;
                } catch(e) {}

                if (!document.getElementById('__kuro_brave_css')) {
                  var st = document.createElement('style');
                  st.id = '__kuro_brave_css';
                  st.textContent = [
                    'ins.adsbygoogle',
                    '[id^="div-gpt-ad"]',
                    '[id*="ad_unit"]',
                    '[id^="middle-ban"]',
                    '[id*="bottom-ban"]',
                    '[id*="top-ban"]',
                    '[class*="adsby"]',
                    '[class*="popunder"]',
                    '[class*="site-promo-banner"]',
                    '[class*="ad-banner"]',
                    '[class*="ad_banner"]',
                    'a[href*="hentaicoins.com"]',
                    'a[href*="adsterra"]',
                    'a[href*="exoclick"]',
                    'a[href*="juicyads"]',
                    'iframe[src*="doubleclick.net"]',
                    'iframe[src*="googlesyndication"]',
                    'iframe[src*="adsterra"]',
                    'iframe[src*="exoclick"]',
                    'iframe[src*="realsrv"]',
                    'iframe[src*="magsrv"]',
                    'iframe[src*="popads"]',
                    'iframe[src*="tsyndicate"]',
                    'iframe[src*="juicyads"]',
                    'iframe[src*="trafficjunky"]',
                    'iframe[src*="trafficstars"]',
                    'iframe[src*="parklogic"]'
                  ].join(',') + ' { display:none !important; visibility:hidden !important; pointer-events:none !important; height:0 !important; width:0 !important; }';
                  (document.head || document.documentElement).appendChild(st);
                }

                var adHostRe = /(doubleclick|googlesyndication|googletagmanager|google-analytics|adsterra|highperformanceformat|effectivegatecpm|popads|popcash|propeller|monetag|onclick|exoclick|realsrv|magsrv|tsyndicate|clickadu|hilltopads|galaksion|evadav|admaven|adcash|mgid|adskeeper|juicyads|trafficjunky|trafficstars|1xbet|bet365|mostbet|hentaicoins|waust\.at)/i;
                var downloadBypassRe = /\.(zip|cbz|cbr|cb7|epub|pdf|rar|7z)(\?|$)|download\.php|action=download|[?&]download=|zorocdn\.xyz/i;

                if ($aggressiveFlag && !window.__kuroBraveBeaconShield && navigator.sendBeacon) {
                  window.__kuroBraveBeaconShield = true;
                  var origBeacon = navigator.sendBeacon.bind(navigator);
                  navigator.sendBeacon = function(url, data) {
                    try {
                      var u = (url || '').toString();
                      if (adHostRe.test(u) || /parklogic|headlinelogic|\/(collect|beacon|analytics|track|log_event)/i.test(u)) return true;
                    } catch(e) {}
                    return origBeacon(url, data);
                  };
                }

                if ($blockPopFlag && !window.__kuroPopupShieldInstalled) {
                  window.__kuroPopupShieldInstalled = true;
                  var origOpen = window.open;
                  window.open = function(url, target, features) {
                    try {
                      var u = (url || '').toString().trim();
                      if (!u || u === 'about:blank') return null;
                      if (/^(blob:|data:)/i.test(u) || downloadBypassRe.test(u)) return origOpen.apply(window, arguments);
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

                  // Bloquear clics en enlaces trampa/anuncios o capas transparentes de popunder (sin tocar enlaces de descarga)
                  document.addEventListener('click', function(ev) {
                    try {
                      var t = ev.target;
                      var anchor = t && t.closest ? t.closest('a[href]') : null;
                      if (anchor) {
                        var href = (anchor.getAttribute('href') || '').trim();
                        if (href && !/^(#|javascript:|blob:|data:)/i.test(href) && !downloadBypassRe.test(href)) {
                          var probe = document.createElement('a');
                          probe.href = href;
                          var ph = (probe.hostname || '').toLowerCase();
                          if (adHostRe.test(ph) || adHostRe.test(href)) {
                            ev.preventDefault();
                            ev.stopPropagation();
                            return false;
                          }
                        }
                      }
                    } catch(e) {}
                  }, true);
                }

                var sweepOverlays = function() {
                  try {
                    var now = Date.now();
                    if (window.__kuroLastSweepAt && (now - window.__kuroLastSweepAt) < 850) return;
                    window.__kuroLastSweepAt = now;
                    var vw = window.innerWidth || 360;
                    var vh = window.innerHeight || 640;
                    var nodes = document.querySelectorAll('body > div, body > a, body > section, body > aside, [style*="z-index"], [style*="fixed"]');
                    var limit = Math.min(nodes.length, 56);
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
                      if (isNaN(z) || z < 200) continue;
                      var hasMedia = el.querySelector('img,canvas,video,input,textarea,form');
                      var textLen = (el.innerText || '').trim().length;
                      if (!hasMedia && textLen < 8 && (parseFloat(cs.opacity || '1') < 0.15 || cs.backgroundColor === 'rgba(0, 0, 0, 0)' || cs.backgroundColor === 'transparent')) {
                        el.style.setProperty('display', 'none', 'important');
                        el.style.setProperty('pointer-events', 'none', 'important');
                      }
                    }
                    if ($aggressiveFlag) {
                      var badScripts = document.querySelectorAll('iframe[src*="exoclick"],iframe[src*="adsterra"],iframe[src*="juicyads"],iframe[src*="tsyndicate"],aside.site-promo-banner');
                      for (var j = 0; j < badScripts.length; j++) {
                        badScripts[j].remove();
                      }
                    }
                  } catch(e) {}
                };
                if (!window.__kuroOverlayObserver && document.body) {
                  window.__kuroOverlayObserver = true;
                  sweepOverlays();
                  setTimeout(sweepOverlays, 1100);
                }
              } catch(e) {}
            })();
        """.trimIndent()
    }
}
