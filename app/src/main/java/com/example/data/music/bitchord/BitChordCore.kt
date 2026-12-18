/*
 * Ported from BitChord (https://github.com/kushagrasinghx/BitChord),
 * licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music.bitchord

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

internal object BitChordClock {
    fun nowMs(): Long = SystemClock.elapsedRealtime()
}

internal object BitChordLog {
    private const val PREFIX = "KuroBitChord"

    class About(val videoId: String) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<About>
    }

    fun about(videoId: String): CoroutineContext = About(videoId)

    fun d(tag: String, msg: String, about: String? = null) {
        val suffix = if (!about.isNullOrBlank()) " [$about]" else ""
        Log.d("$PREFIX/$tag", "$msg$suffix")
    }

    fun w(tag: String, msg: String, err: Throwable? = null, about: String? = null) {
        val suffix = if (!about.isNullOrBlank()) " [$about]" else ""
        if (err != null) Log.w("$PREFIX/$tag", "$msg$suffix", err)
        else Log.w("$PREFIX/$tag", "$msg$suffix")
    }

    fun e(tag: String, msg: String, err: Throwable? = null, about: String? = null) {
        val suffix = if (!about.isNullOrBlank()) " [$about]" else ""
        if (err != null) Log.e("$PREFIX/$tag", "$msg$suffix", err)
        else Log.e("$PREFIX/$tag", "$msg$suffix")
    }
}

internal object BitChordLocale {
    private const val ZH_HANT = "zh-Hant"
    private const val ZH_HANS = "zh-Hans"
    private const val ZH_TW_WIRE = "zh-TW"
    private const val ZH_CN_WIRE = "zh-CN"

    fun appTag(): String {
        val loc = Locale.getDefault()
        return loc.toLanguageTag().ifBlank { "es" }
    }

    fun normalizeAppTag(tag: String): String {
        val t = tag.trim().replace('_', '-')
        if (t.isBlank()) return "es"
        val lower = t.lowercase(Locale.ROOT)
        if (lower.startsWith("zh")) {
            if ("tw" in lower || "hant" in lower || "hk" in lower || "mo" in lower) return ZH_HANT
            if ("cn" in lower || "hans" in lower || "sg" in lower) return ZH_HANS
            return ZH_HANS
        }
        return t
    }

    fun ytHl(appTag: String = appTag()): String {
        return when (val norm = normalizeAppTag(appTag)) {
            ZH_HANT -> ZH_TW_WIRE
            ZH_HANS -> ZH_CN_WIRE
            else -> norm.substringBefore('-').ifBlank { "es" }
        }
    }

    fun ytGl(appTag: String = appTag()): String {
        val country = Locale.getDefault().country.uppercase(Locale.ROOT)
        if (country.length == 2) return country
        return when (normalizeAppTag(appTag)) {
            ZH_HANT -> "TW"
            ZH_HANS -> "SG"
            else -> "US"
        }
    }

    fun ytSearchGl(appTag: String = appTag()): String? = when (normalizeAppTag(appTag)) {
        ZH_HANT, ZH_HANS -> ytGl(appTag)
        else -> null
    }

    fun acceptLanguage(appTag: String = appTag()): String {
        return when (normalizeAppTag(appTag)) {
            ZH_HANT -> "zh-TW,zh-Hant;q=0.9,zh;q=0.8,en-US;q=0.7,en;q=0.6"
            ZH_HANS -> "zh-CN,zh-Hans;q=0.9,zh;q=0.8,en-US;q=0.7,en;q=0.6"
            "en" -> "en-US,en;q=0.9"
            else -> {
                val base = normalizeAppTag(appTag).substringBefore('-').ifBlank { "es" }
                "$base,en-US;q=0.8,en;q=0.7"
            }
        }
    }
}

/**
 * Pins YouTube / googlevideo hosts to IPv4 on networks where dual-stack splits
 * the player request (youtubei) from the media fetch (googlevideo.com) across IPv6 vs IPv4
 * and triggers HTTP 403 refusals. Exact port of BitChord's YouTubeAddressFamily.
 */
object YouTubeAddressFamily {
    interface Store {
        fun read(): String?
        fun write(value: String)
    }

    @Volatile
    var networkKey: () -> String = { UNKNOWN_NETWORK }

    const val UNKNOWN_NETWORK = "unknown"

    @Volatile
    private var store: Store? = null
    private val ipv4Networks = LinkedHashSet<String>()
    private val trials = HashSet<String>()
    private val noHelpAt = ConcurrentHashMap<String, Long>()

    fun install(store: Store) {
        this.store = store
        val saved = runCatching { store.read() }.getOrNull().orEmpty()
            .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        synchronized(this) { ipv4Networks.addAll(saved) }
    }

    fun ipv4Only(): Boolean {
        val key = networkKey()
        return synchronized(this) { key in ipv4Networks }
    }

    fun isYouTubeHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        return YOUTUBE_DOMAINS.any { h == it || h.endsWith(".$it") }
    }

    val dns = Dns { host -> addressesFor(host, Dns.SYSTEM.lookup(host)) }

    internal fun addressesFor(host: String, all: List<InetAddress>): List<InetAddress> {
        if (!isYouTubeHost(host) || !ipv4Only()) return all
        return all.filter { it is Inet4Address }.ifEmpty { all }
    }

    val connectGuard = Interceptor { chain ->
        try {
            chain.proceed(chain.request())
        } catch (e: ConnectException) {
            onConnectFailed(chain.request().url.host)
            throw e
        } catch (e: NoRouteToHostException) {
            onConnectFailed(chain.request().url.host)
            throw e
        }
    }

    fun beginTrial(): String? {
        val key = networkKey()
        val now = BitChordClock.nowMs()
        noHelpAt[key]?.let { if (now - it < TRIAL_COOLDOWN_MS) return null }
        synchronized(this) {
            if (key in ipv4Networks) return null
            ipv4Networks += key
            trials += key
        }
        BitChordHttp.evictConnections()
        BitChordLog.w(TAG, "link refused; asking again with YouTube on IPv4 only (${short(key)})")
        return key
    }

    fun endTrial(key: String, played: Boolean) {
        if (played) {
            val saved = synchronized(this) {
                if (!trials.remove(key)) return
                confirmed()
            }
            persist(saved)
            BitChordLog.w(TAG, "IPv4 fixed the refusal; keeping IPv4 for network (${short(key)})")
        } else {
            synchronized(this) {
                if (!trials.remove(key)) return
                ipv4Networks -= key
            }
            noHelpAt[key] = BitChordClock.nowMs()
            BitChordHttp.evictConnections()
            BitChordLog.w(TAG, "refused over IPv4 too (${short(key)})")
        }
    }

    private fun onConnectFailed(host: String) {
        if (!isYouTubeHost(host)) return
        val key = networkKey()
        val saved = synchronized(this) {
            if (key !in ipv4Networks) return
            ipv4Networks -= key
            trials -= key
            confirmed()
        }
        persist(saved)
        noHelpAt[key] = BitChordClock.nowMs()
        BitChordLog.w(TAG, "IPv4 connect failed for $host (${short(key)})")
    }

    private fun confirmed(): String = (ipv4Networks - trials - UNKNOWN_NETWORK).joinToString("\n")

    private fun persist(joined: String) {
        val kept = joined.lines().filter(String::isNotEmpty).takeLast(MAX_REMEMBERED)
        runCatching { store?.write(kept.joinToString("\n")) }
    }

    private fun short(key: String) = key.hashCode().toUInt().toString(16)

    private const val TAG = "YouTubeIPv4"
    private const val TRIAL_COOLDOWN_MS = 30 * 60 * 1000L
    private const val MAX_REMEMBERED = 16
    private val YOUTUBE_DOMAINS = listOf(
        "googlevideo.com",
        "youtube.com",
        "youtubei.googleapis.com",
        "youtube-nocookie.com"
    )
}

internal object AndroidNetworkKey {
    @Volatile
    private var current = UNKNOWN

    @Volatile
    var isConnected: Boolean = true
        private set

    fun install(context: Context) {
        val app = context.applicationContext
        val connectivity = app.getSystemService(ConnectivityManager::class.java) ?: return
        val telephony = app.getSystemService(TelephonyManager::class.java)
        isConnected = runCatching {
            val active = connectivity.activeNetwork
            val caps = active?.let { connectivity.getNetworkCapabilities(it) }
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)

        val callback = object : ConnectivityManager.NetworkCallback() {
            private var caps: NetworkCapabilities? = null
            private var link: LinkProperties? = null

            override fun onAvailable(network: Network) = synchronized(this) {
                isConnected = true
                caps = null
                link = null
                current = UNKNOWN
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) =
                synchronized(this) {
                    isConnected = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    caps = capabilities
                    publish()
                }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) =
                synchronized(this) {
                    link = linkProperties
                    publish()
                }

            override fun onLost(network: Network) = synchronized(this) {
                isConnected = false
                caps = null
                link = null
                current = UNKNOWN
            }

            private fun publish() {
                val c = caps ?: return
                val l = link ?: return
                current = runCatching { keyFor(c, l, telephony) }.getOrDefault(UNKNOWN)
            }
        }
        if (runCatching { connectivity.registerDefaultNetworkCallback(callback) }.isSuccess) {
            YouTubeAddressFamily.networkKey = { current }
        }
    }

    private fun keyFor(caps: NetworkCapabilities, link: LinkProperties, telephony: TelephonyManager?): String {
        val identity = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn|" + linkIdentity(link)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                "cell|" + (carrier(telephony) ?: linkIdentity(link))
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi|" + linkIdentity(link)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "eth|" + linkIdentity(link)
            else -> "other|" + linkIdentity(link)
        }
        return sha256(identity).take(16)
    }

    private fun carrier(telephony: TelephonyManager?): String? {
        telephony ?: return null
        val dataSim = SubscriptionManager.getDefaultDataSubscriptionId()
        val forData = if (dataSim != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            runCatching { telephony.createForSubscriptionId(dataSim) }.getOrNull()
        } else {
            null
        }
        return (forData ?: telephony).networkOperator?.takeIf { it.isNotBlank() }
    }

    private fun linkIdentity(link: LinkProperties): String {
        val gateways = link.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway?.hostAddress }.sorted()
        val dns = link.dnsServers.mapNotNull { it.hostAddress }.sorted()
        return "gw=${gateways.joinToString(",")};dns=${dns.joinToString(",")};domains=${link.domains.orEmpty()}"
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private const val UNKNOWN = YouTubeAddressFamily.UNKNOWN_NETWORK
}

/**
 * Shared OkHttp client matching BitChord's `Http`:
 * - ProcessLifetimeExecutor protects the Dispatcher thread pool when Ktor clients close.
 * - YouTubeAddressFamily.dns + connectGuard pins YouTube + googlevideo to IPv4 where needed.
 */
object BitChordHttp {
    private val connectionEvictor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "Kuro-BitChord-evictor").apply { isDaemon = true }
    }

    private class ProcessLifetimeExecutor(
        private val delegate: ExecutorService
    ) : AbstractExecutorService() {
        override fun execute(command: Runnable) = delegate.execute(command)
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = false
    }

    private val dispatcherExecutor: ExecutorService = ProcessLifetimeExecutor(
        ThreadPoolExecutor(0, Int.MAX_VALUE, 60, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "KuroBitChord-OkHttp").apply { isDaemon = false }
        }
    )

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher(dispatcherExecutor).apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .dns(YouTubeAddressFamily.dns)
        .addInterceptor(YouTubeAddressFamily.connectGuard)
        .build()

    fun evictConnections() {
        connectionEvictor.execute { runCatching { client.connectionPool.evictAll() } }
    }
}

internal object BitChordUploadedTracks {
    private val uploadedIds = ConcurrentHashMap.newKeySet<String>()

    fun mark(videoId: String) {
        if (videoId.isNotBlank()) uploadedIds.add(videoId)
    }

    fun contains(videoId: String): Boolean = videoId in uploadedIds

    fun clear() {
        uploadedIds.clear()
    }
}
