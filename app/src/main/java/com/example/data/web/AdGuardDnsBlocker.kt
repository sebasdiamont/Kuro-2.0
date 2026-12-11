package com.example.data.web

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object AdGuardDnsBlocker {

    private const val ADGUARD_DOH_URL = "https://dns.adguard-dns.com/resolve"
    private val cache = ConcurrentHashMap<String, Boolean>()

    // Instant local blocklist for well-known ad/popup/malvertising networks
    private val localBlockedSuffixes = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "adsterratools.com",
        "effectivegatecpm.com",
        "highperformanceformat.com",
        "exoclick.com",
        "exosrv.com",
        "realsrv.com",
        "juicyads.com",
        "trafficjunky.net",
        "trafficjunky.com",
        "hilltopads.net",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "revcontent.com",
        "clickadu.com",
        "onclickalgo.com",
        "onclkds.com",
        "adnxs.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "criteo.com",
        "criteo.net",
        "adsrvr.org",
        "adcolony.com",
        "applovin.com",
        "vungle.com",
        "unityads.unity3d.com",
        "mc.yandex.ru",
        "yandexadexchange.net",
        "scorecardresearch.com",
        "quantserve.com",
        "connect.facebook.net",
        "analytics.tiktok.com",
        "ads-twitter.com",
        "amazon-adsystem.com",
        "media.net",
        "monetag.com",
        "richpush.co",
        "acscdn.com",
        "tsyndicate.com",
        "pushame.com",
        "notifpush.com"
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
        "mangaplus.shueisha.co.jp",
        "archive.org",
        "localhost",
        "127.0.0.1"
    )

    fun clearCache() {
        cache.clear()
    }

    fun isMaliciousRedirectScheme(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("intent://") ||
            lower.startsWith("market://") ||
            lower.startsWith("tel:") ||
            lower.startsWith("sms:") ||
            lower.startsWith("mailto:")
    }

    fun matchesLocalAdBlocklist(host: String): Boolean {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return false
        return localBlockedSuffixes.any { suffix ->
            clean == suffix || clean.endsWith(".$suffix")
        }
    }

    /**
     * Checks if [host] is blocked by AdGuard DNS (`dns.adguard-dns.com`) or the fast local filter.
     * Safe to call on background threads (e.g., WebViewClient.shouldInterceptRequest).
     */
    fun isHostBlocked(
        host: String?,
        useAdGuardDns: Boolean,
        allowRemoteDoH: Boolean = true
    ): Boolean {
        if (!useAdGuardDns || host.isNullOrBlank()) return false
        val cleanHost = host.trim().lowercase().removeSuffix(".")
        if (cleanHost.isEmpty() || safeBypassHosts.contains(cleanHost)) return false

        // Skip raw IP addresses
        if (cleanHost.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$"))) return false

        cache[cleanHost]?.let { return it }

        if (matchesLocalAdBlocklist(cleanHost)) {
            cache[cleanHost] = true
            return true
        }

        if (!allowRemoteDoH) {
            return false
        }

        val blockedByDoH = queryAdGuardDoH(cleanHost)
        if (cache.size > 1500) {
            cache.clear()
        }
        cache[cleanHost] = blockedByDoH
        return blockedByDoH
    }

    private fun queryAdGuardDoH(host: String): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(host, "UTF-8")
            val url = URL("$ADGUARD_DOH_URL?name=$encoded&type=A")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 900
                readTimeout = 900
                setRequestProperty("Accept", "application/dns-json")
                setRequestProperty("User-Agent", "KuroLibrary/2.5")
            }
            if (conn.responseCode != 200) return false
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = Json.parseToJsonElement(body).jsonObject
            val answers = root["Answer"]?.jsonArray ?: return false
            answers.any { element ->
                val data = element.jsonObject["data"]?.jsonPrimitive?.content?.trim()
                data == "0.0.0.0" || data == "::" || data == "127.0.0.1"
            }
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }
}
