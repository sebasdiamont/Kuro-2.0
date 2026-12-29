/*
 * Ported from BitChord (https://github.com/kushagrasinghx/BitChord),
 * licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.example.data.music.bitchord

import android.content.Context
import android.content.pm.ApplicationInfo
import android.webkit.WebView
import com.example.data.music.MusicStreamRegistry
import com.example.data.music.ResolvedMusicStream
import com.example.data.music.YtmAccountManager
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogLevel
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.PoTokenResult as ItxPoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.extraction.strategy.PlaybackClientCatalog
import com.metrolist.innertubex.models.YouTubeLocale
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response as NewPipeResponse
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.SoundCloudGoPlusContentException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal object PlayabilityLog {
    private const val TAG = "Playability"
    private const val PEEK_BYTES = 64L * 1024
    private const val MAX_REQUEST_BYTES = 64L * 1024
    private val STATUS =
        Regex(""""playabilityStatus"\s*:\s*\{\s*"status"\s*:\s*"([A-Z_]+)"(?:\s*,\s*"reason"\s*:\s*"((?:[^"\\]|\\.)*)")?""")
    private val CLIENT_NAME = Regex(""""clientName"\s*:\s*"([A-Z0-9_]+)"""")
    private val VIDEO_ID = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
    private val UNICODE_ESCAPE = Regex("""\\u([0-9a-fA-F]{4})""")

    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (request.url.encodedPath.endsWith("/player") && response.isSuccessful) {
            runCatching {
                val sent = request.body?.takeIf { !it.isOneShot() && it.contentLength() in 0..MAX_REQUEST_BYTES }
                    ?.let { body -> Buffer().also(body::writeTo).readUtf8() }
                    .orEmpty()
                describe(sent, response.peekBody(PEEK_BYTES).string())?.let { (videoId, line) ->
                    BitChordLog.w(TAG, line, about = videoId)
                }
            }
        }
        response
    }

    private fun describe(requestJson: String, responseHead: String): Pair<String?, String>? {
        val status = STATUS.find(responseHead) ?: return null
        val (state, reason) = status.destructured
        if (state == "OK") return null
        val client = CLIENT_NAME.find(requestJson)?.groupValues?.get(1) ?: "?"
        val videoId = VIDEO_ID.find(requestJson)?.groupValues?.get(1)
        val why = reason.takeIf { it.isNotEmpty() }?.let { " — ${unescape(it)}" }.orEmpty()
        return videoId to "player $client: $state$why"
    }

    private fun unescape(text: String): String =
        UNICODE_ESCAPE.replace(text) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("\\\"", "\"")
            .replace("\\n", " ")
            .replace("\\\\", "\\")
}

data class BitChordPlayerClient(
    val clientName: String,
    val clientVersion: String,
    val userAgent: String,
    val origin: String? = null
) {
    val referer: String? get() = origin?.let { "$it/" }

    fun mediaHeaders(): Map<String, String> = buildMap {
        put("User-Agent", userAgent)
        origin?.let { put("Origin", it) }
        referer?.let { put("Referer", it) }
    }

    companion object {
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

        val IOS = BitChordPlayerClient(
            clientName = "IOS",
            clientVersion = "21.26.4",
            userAgent = "com.google.ios.youtube/21.26.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        )
        val IOS_RECENT = IOS.copy(
            clientVersion = "21.29.1",
            userAgent = "com.google.ios.youtube/21.29.1 (iPhone16,2; U; CPU iOS 18_5 like Mac OS X;)"
        )
        val ANDROID = BitChordPlayerClient(
            clientName = "ANDROID",
            clientVersion = "21.26.364",
            userAgent = "com.google.android.youtube/21.26.364 " +
                "(Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002; Cronet/132.0.6834.79) gzip"
        )
        val ANDROID_MUSIC = BitChordPlayerClient(
            clientName = "ANDROID_MUSIC",
            clientVersion = "8.39.42",
            userAgent = "com.google.android.apps.youtube.music/8.39.42 " +
                "(Linux; U; Android 15; en_US; Pixel 9 Pro; Build/AP4A.250205.002) gzip"
        )
        val ANDROID_VR = BitChordPlayerClient(
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
                "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        )
        val ANDROID_VR_LEGACY = ANDROID_VR.copy(
            clientVersion = "1.43.32",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.43.32 " +
                "(Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)"
        )
        val WEB_REMIX = BitChordPlayerClient(
            clientName = "WEB_REMIX",
            clientVersion = "1.20260707.12.00",
            userAgent = WEB_USER_AGENT,
            origin = MUSIC_ORIGIN
        )
        val WEB = BitChordPlayerClient(
            clientName = "WEB",
            clientVersion = "2.20260708.00.00",
            userAgent = WEB_USER_AGENT,
            origin = YOUTUBE_ORIGIN
        )
        val TVHTML5 = BitChordPlayerClient(
            clientName = "TVHTML5",
            clientVersion = "7.20260707.07.00",
            userAgent = "Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 " +
                "(KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15",
            origin = YOUTUBE_ORIGIN
        )

        fun forStreamUrl(url: String): BitChordPlayerClient {
            val parsed = url.toHttpUrlOrNull() ?: return IOS
            val name = parsed.queryParameter("c")?.uppercase(Locale.ROOT) ?: return IOS
            val version = parsed.queryParameter("cver")
            return when {
                name.startsWith("IOS") ->
                    if (version == IOS_RECENT.clientVersion) IOS_RECENT else IOS
                name == "ANDROID_VR" ->
                    if (version == ANDROID_VR_LEGACY.clientVersion) ANDROID_VR_LEGACY else ANDROID_VR
                name == "ANDROID_MUSIC" -> ANDROID_MUSIC
                name.startsWith("ANDROID") -> ANDROID
                name.startsWith("TVHTML5") -> TVHTML5
                name == "WEB_REMIX" -> WEB_REMIX
                name.startsWith("WEB") || name == "MWEB" -> WEB
                name == "VISIONOS" -> visionOs(version)
                else -> IOS
            }
        }

        private fun visionOs(version: String?): BitChordPlayerClient {
            val ua = runCatching {
                YoutubeParsingHelper.getVisionOsUserAgent(NewPipe.getPreferredLocalization())
            }.getOrDefault(IOS.userAgent)
            return BitChordPlayerClient(
                clientName = "VISIONOS",
                clientVersion = version ?: "1.02",
                userAgent = ua
            )
        }

        fun rangeBytesFor(url: String): Long {
            val parsed = url.toHttpUrlOrNull() ?: return Long.MAX_VALUE
            if (!parsed.host.endsWith("googlevideo.com", ignoreCase = true)) return Long.MAX_VALUE
            val name = parsed.queryParameter("c")?.uppercase(Locale.ROOT)
            return if (name == "ANDROID_VR" || name?.startsWith("TVHTML5_SIMPLY") == true) {
                NARROW_RANGE_BYTES
            } else {
                RANGE_BYTES
            }
        }

        private const val RANGE_BYTES = 1024L * 1024L
        private const val NARROW_RANGE_BYTES = 512L * 1024L
    }
}

object InnerTubeXResolver {
    private const val TAG = "InnerTubeX"
    private const val PLAYER_CONFIG_URL =
        "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json"
    private const val LOW_KBPS = 64
    private const val PREMIUM_OPUS_KBPS = 256
    private const val EXCLUDE_MS = 10 * 60 * 1000L
    const val VISIONOS_CLIENT = "VISIONOS_0_1"
    private const val SIGNED_IN_CLIENT = "WEB_REMIX"
    private const val SIGNED_IN_FAILURE_LIMIT = 3
    private const val SIGNED_IN_PAUSE_MS = 30 * 60 * 1000L
    private const val MAX_REMEMBERED = 64
    private const val WARM_DELAY_MS = 2_000L
    private const val KEPT_PLAYERS = 3

    class Extracted(
        val videoId: String,
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double?,
        val clientName: String,
        val profileId: String,
        val headers: Map<String, String>
    )

    interface ConfigStore {
        fun getString(key: String): String?
        fun getLong(key: String): Long?
        fun putString(key: String, value: String)
        fun putLong(key: String, value: Long)
    }

    @Volatile
    var debugLogging: Boolean = false

    private var prefs: ConfigStore? = null
    private var poTokens: TokenProvider? = null
    private var playerDir: File? = null
    private var warmup: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val minted = ConcurrentHashMap<String, Extracted>()
    private val excluded = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()

    @Volatile
    private var signedInFailures = 0

    @Volatile
    private var signedInPausedUntil = 0L

    private val _sessionGeneration = MutableStateFlow(0)
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    private val ACCOUNT_CLIENT_IDS: Set<String> by lazy {
        PlaybackClientCatalog.manifests.filter { it.client.loginSupported }.mapTo(HashSet()) { it.id }
    }

    private val tokenProvider = object : TokenProvider {
        override val capabilities: TokenProviderCapabilities
            get() = poTokens?.capabilities ?: TokenProviderCapabilities(providers = emptySet(), usesWebView = false)

        override suspend fun getPoToken(
            videoId: String,
            visitorData: String,
            cookie: String?
        ): ItxPoTokenResult? = poTokens?.getPoToken(videoId, visitorData, cookie)

        override suspend fun close() {
            poTokens?.close()
        }
    }

    private val http = HttpClient(OkHttp) {
        engine {
            preconfigured = BitChordHttp.client.newBuilder()
                .addInterceptor(PlayabilityLog.interceptor)
                .build()
        }
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 20_000
        }
        expectSuccess = false
    }

    private val logger = InnerTubeLogger { event ->
        if (event.level == InnerTubeLogLevel.DEBUG && !debugLogging) return@InnerTubeLogger
        val details = if (event.details.isEmpty()) "" else event.details.entries.joinToString(prefix = " [", postfix = "]") { "${it.key}=${it.value}" }
        val line = "ITX ${event.tag}: ${event.message}$details"
        if (event.level == InnerTubeLogLevel.INFO || event.level == InnerTubeLogLevel.DEBUG) {
            BitChordLog.d(TAG, line)
        } else {
            BitChordLog.w(TAG, line)
        }
    }

    private val repository = object : PlayerConfigRepository {
        override val enabled: Boolean get() = prefs != null
        override val sourceUrl: String = PLAYER_CONFIG_URL
        override val defaultSourceUrl: String = PLAYER_CONFIG_URL
        override var cachedJson: String
            get() = prefs?.getString("json").orEmpty()
            set(value) { prefs?.putString("json", value) }
        override var cachedAtMs: Long
            get() = prefs?.getLong("cached_at_ms") ?: 0L
            set(value) { prefs?.putLong("cached_at_ms", value) }
        override var cachedSourceUrl: String
            get() = prefs?.getString("source_url").orEmpty()
            set(value) { prefs?.putString("source_url", value) }
        override var cachedEtag: String
            get() = prefs?.getString("etag").orEmpty()
            set(value) { prefs?.putString("etag", value) }
    }

    private val innerTube = InnerTube(http, logger = logger)
    private val remoteStore = RemotePlayerConfigStore(http, repository, logger)
    private val cipherService = YouTubeCipherService(http, remoteStore, logger)
    private val extractor = InnerTubeExtractor(
        configParser = YtConfigParserImpl(http, innerTube, remoteStore, logger),
        cipherService = cipherService,
        innerTube = innerTube,
        tokenProvider = tokenProvider,
        logger = logger
    )

    fun init(filesDir: File, store: ConfigStore, poTokenProvider: TokenProvider?) {
        prefs = store
        poTokens = poTokenProvider
        playerDir = File(filesDir, "innertubex_players").apply { mkdirs() }
        scope.launch {
            cipherService.setPreprocessedPlayerCache(::readPlayer, ::writePlayer)
            warm(WARM_DELAY_MS)
        }
    }

    private fun warm(delayMs: Long) {
        warmup?.cancel()
        warmup = scope.launch {
            delay(delayMs)
            runCatching {
                innerTube.cookie = BitChordInnertube.cookie
                innerTube.visitorData = BitChordInnertube.ensureVisitorData()
                innerTube.locale = YouTubeLocale(
                    gl = BitChordInnertube.currentRegion,
                    hl = BitChordInnertube.currentLanguage
                )
                extractor.prewarm()
            }
        }
    }

    private fun readPlayer(key: String): String? =
        playerDir?.let { File(it, key) }?.takeIf { it.isFile }?.readText()

    private fun writePlayer(key: String, value: String?) {
        val dir = playerDir ?: return
        val file = File(dir, key)
        if (value == null) {
            file.delete()
            return
        }
        val tmp = File(dir, "$key.tmp")
        tmp.writeText(value)
        tmp.renameTo(file)
        dir.listFiles()?.filter { !it.name.endsWith(".tmp") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(KEPT_PLAYERS)
            ?.forEach { it.delete() }
    }

    suspend fun extract(
        videoId: String,
        maxKbps: Int = Int.MAX_VALUE,
        skipClients: Set<String> = emptySet(),
        requireM4a: Boolean = false,
        uploaded: Boolean = false,
        premium: Boolean = false,
        anonymousOnly: Boolean = false,
        client: String? = null
    ): Extracted? {
        innerTube.cookie = BitChordInnertube.cookie
        innerTube.visitorData = BitChordInnertube.ensureVisitorData()
        innerTube.locale = YouTubeLocale(
            gl = BitChordInnertube.currentRegion,
            hl = BitChordInnertube.currentLanguage
        )
        val premiumOpus = premium && !requireM4a && maxKbps >= PREMIUM_OPUS_KBPS
        val hints = ContentHints(isUploaded = true.takeIf { uploaded })
            .withPremium(premiumOpus)
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = true)
        val excludedClients = excludedFor(videoId) + skipClients +
            (if (anonymousOnly) ACCOUNT_CLIENT_IDS else emptySet())
        val audioQuality = when {
            requireM4a -> AudioQuality.MP4
            maxKbps <= LOW_KBPS -> AudioQuality.LOW
            premiumOpus -> AudioQuality.HIGH
            else -> AudioQuality.AUTO
        }

        if (client != null) {
            val named = extractor.extract(
                videoId = videoId,
                hints = hints.copy(playbackClientOverrideId = client),
                excludedClients = excludedClients,
                audioQuality = audioQuality,
                clientPlaybackNonce = generateClientPlaybackNonce()
            ) ?: return null
            return remember(videoId, named)
        }

        if (signedInFirst(premiumOpus, uploaded, excludedClients)) {
            val signedIn = try {
                extractor.extract(
                    videoId = videoId,
                    hints = hints.copy(playbackClientOverrideId = SIGNED_IN_CLIENT),
                    excludedClients = excludedClients,
                    audioQuality = audioQuality,
                    clientPlaybackNonce = generateClientPlaybackNonce()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (signedIn != null && signedIn.sabrBootstrap == null) {
                return remember(videoId, signedIn)
            }
            onSignedInFirstFailed()
        }

        val stream = extractor.extract(
            videoId = videoId,
            hints = hints,
            excludedClients = excludedClients,
            audioQuality = audioQuality,
            clientPlaybackNonce = generateClientPlaybackNonce()
        ) ?: return null
        return remember(videoId, stream)
    }

    private fun remember(videoId: String, stream: ExtractedStream): Extracted {
        check(stream.sabrBootstrap == null) { "SABR is not supported" }
        val mime = stream.mimeType.orEmpty()
        val extracted = Extracted(
            videoId = videoId,
            url = stream.audioUrl,
            kbps = (stream.bitrate ?: 0) / 1000,
            mimeType = if (stream.codecs.isNullOrBlank()) mime else "$mime; codecs=\"${stream.codecs}\"",
            loudnessDb = stream.loudnessDb,
            clientName = stream.clientName,
            profileId = stream.profileId,
            headers = stream.headers
        )
        if (minted.size >= MAX_REMEMBERED) minted.clear()
        minted[extracted.url] = extracted
        return extracted
    }

    private fun signedInFirst(
        premiumOpus: Boolean,
        uploaded: Boolean,
        excludedClients: Set<String>
    ): Boolean = !premiumOpus && !uploaded &&
        !BitChordInnertube.cookie.isNullOrBlank() &&
        excludedClients.none(::isSignedInClient) &&
        BitChordClock.nowMs() >= signedInPausedUntil

    private fun isSignedInClient(profileId: String): Boolean =
        profileId == SIGNED_IN_CLIENT || profileId.startsWith("${SIGNED_IN_CLIENT}__")

    fun onProbed(profileId: String, playable: Boolean) {
        if (!isSignedInClient(profileId)) return
        if (playable) signedInFailures = 0 else onSignedInFirstFailed()
    }

    private fun onSignedInFirstFailed() {
        if (++signedInFailures < SIGNED_IN_FAILURE_LIMIT) return
        signedInFailures = 0
        signedInPausedUntil = BitChordClock.nowMs() + SIGNED_IN_PAUSE_MS
    }

    fun headersFor(url: String): Map<String, String>? = minted[url]?.headers

    fun onRefused(url: String): String? {
        val refused = minted.remove(url) ?: return null
        exclude(refused.videoId, refused.profileId)
        scope.launch { runCatching { cipherService.refreshAfterStreamRejection() } }
        return refused.videoId
    }

    fun exclude(videoId: String, profileId: String) {
        excluded.getOrPut(videoId) { ConcurrentHashMap() }[profileId] = BitChordClock.nowMs() + EXCLUDE_MS
    }

    fun onSessionChanged() {
        excluded.clear()
        minted.clear()
        signedInFailures = 0
        signedInPausedUntil = 0L
        if (prefs != null) warm(0L)
        _sessionGeneration.update { it + 1 }
    }

    private fun excludedFor(videoId: String): Set<String> {
        val entries = excluded[videoId] ?: return emptySet()
        val now = BitChordClock.nowMs()
        entries.entries.removeAll { it.value <= now }
        return entries.keys.toSet()
    }
}

/**
 * Exact port of BitChord's `StreamResolver` (InnerTubeX -> 1.5s hedged ask -> IPv4 trial
 * -> past-1MiB 16KiB byte-range probe -> live HLS -> NewPipe v0.26.3 w/ 5s extractorClient &
 * EMPTY_NEXT_RESPONSE bypass).
 */
object BitChordStreamResolver {
    private const val TAG = "BitChordStream"
    private const val NEXT_ENDPOINT = "/youtubei/v1/next"
    private const val EMPTY_NEXT_RESPONSE =
        """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""
    private const val PING_INTERVAL_SECONDS = 5L
    private const val EXTRACTOR_TIMEOUT_SECONDS = 5L
    private const val PROBE_TIMEOUT_SECONDS = 6L
    private const val AUTH_BOUNDARY_BYTES = 1024L * 1024L
    private const val PROBE_READ_BYTES = 16L * 1024L
    private const val HEDGE_DELAY_MS = 1_500L
    private const val INNERTUBEX_ATTEMPTS = 3
    private const val EXTRACTION_ATTEMPTS = 3
    private const val EXTRACTION_RETRY_MS = 1000L
    private const val URL_TTL_MS = 20 * 60 * 1000L
    private const val UNPLAYABLE_TTL_MS = 10 * 60 * 1000L
    private const val MAX_REMEMBERED = 32
    private val REFUSAL_CODES = setOf(403, 404, 410)

    class PermanentlyUnplayableException(reason: String) : IOException(reason)

    class Stream(
        val url: String,
        val kbps: Int,
        val mimeType: String,
        val loudnessDb: Double? = null,
        val clientName: String = "",
        val headers: Map<String, String> = emptyMap()
    ) {
        val downloadExtension: String
            get() = if ("mp4" in mimeType || "m4a" in mimeType) "m4a" else "webm"

        val downloadMimeType: String
            get() = if (downloadExtension == "m4a") "audio/mp4" else "audio/webm"

        val codecLabel: String
            get() {
                val base = when {
                    mimeType.contains("opus", ignoreCase = true) -> "Opus"
                    mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("mp4a", ignoreCase = true) -> "AAC"
                    mimeType.contains("mpegurl", ignoreCase = true) -> "HLS"
                    else -> "Audio"
                }
                return if (kbps > 0) "$base $kbps" else base
            }
    }

    private enum class Probe { OK, REFUSED, UNREACHABLE }

    private class Probed(
        val found: InnerTubeXResolver.Extracted,
        val verdict: Probe,
        val alsoFailed: Set<String> = emptySet()
    )

    private class Verdict(val reason: String, val at: Long)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var sharedPoGenerator: PoTokenGenerator? = null

    @Volatile
    private var installed = false
    private val installLock = Any()

    @Volatile
    private var cachedSignatureTimestamp: Int? = null

    private val resolverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<Stream>>()
    private val recent = ConcurrentHashMap<String, Pair<Stream, Long>>()
    private val unplayable = ConcurrentHashMap<String, Verdict>()
    private val loudness = ConcurrentHashMap<String, Double>()
    private val jsPlayerMutex = Mutex()
    private val extractionGate = Mutex()

    private val extractorClient by lazy {
        BitChordHttp.client.newBuilder()
            .connectionPool(ConnectionPool(4, 30, TimeUnit.SECONDS))
            .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
            .callTimeout(EXTRACTOR_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private val prober by lazy {
        BitChordHttp.client.newBuilder()
            .callTimeout(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    private class OkHttpDownloader : Downloader() {
        override fun execute(request: NewPipeRequest): NewPipeResponse {
            if (NEXT_ENDPOINT in request.url()) {
                return NewPipeResponse(200, "OK", emptyMap(), EMPTY_NEXT_RESPONSE, request.url())
            }
            val builder = Request.Builder()
                .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
                .url(request.url())
            var hasUserAgent = false
            request.headers().forEach { (name, values) ->
                if (name.equals("User-Agent", ignoreCase = true) && values.isNotEmpty()) {
                    hasUserAgent = true
                }
                when {
                    values.size > 1 -> {
                        builder.removeHeader(name)
                        values.forEach { builder.addHeader(name, it) }
                    }
                    values.size == 1 -> builder.header(name, values[0])
                }
            }
            if (!hasUserAgent) {
                builder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                )
            }
            extractorClient.newCall(builder.build()).execute().use { response ->
                val headers = response.headers.toMultimap()
                val body = response.body?.string().orEmpty()
                return NewPipeResponse(
                    response.code,
                    response.message,
                    headers,
                    body,
                    response.request.url.toString()
                )
            }
        }
    }

    fun installEarly(context: Context) {
        if (installed) return
        synchronized(installLock) {
            if (installed) return
            val app = context.applicationContext
            appContext = app

            val isDebug = (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            InnerTubeXResolver.debugLogging = isDebug

            val ipv4Prefs = app.getSharedPreferences("kuro_bitchord_ipv4", Context.MODE_PRIVATE)
            YouTubeAddressFamily.install(object : YouTubeAddressFamily.Store {
                override fun read(): String? = ipv4Prefs.getString("networks", null)
                override fun write(value: String) {
                    ipv4Prefs.edit().putString("networks", value).apply()
                }
            })
            AndroidNetworkKey.install(app)

            val loc = Localization(BitChordLocale.ytHl(), BitChordLocale.ytGl())
            runCatching { NewPipe.init(OkHttpDownloader(), loc) }

            val itxPrefs = app.getSharedPreferences("kuro_bitchord_itx", Context.MODE_PRIVATE)
            val configStore = object : InnerTubeXResolver.ConfigStore {
                override fun getString(key: String): String? = itxPrefs.getString(key, null)
                override fun getLong(key: String): Long? =
                    if (itxPrefs.contains(key)) itxPrefs.getLong(key, 0L) else null

                override fun putString(key: String, value: String) {
                    itxPrefs.edit().putString(key, value).apply()
                }

                override fun putLong(key: String, value: Long) {
                    itxPrefs.edit().putLong(key, value).apply()
                }
            }

            val poGen = PoTokenGenerator(
                createMinter = { PoTokenWebView.getNewPoTokenGenerator(app) },
                available = { runCatching { WebView.getCurrentWebViewPackage() != null }.getOrDefault(true) }
            )
            sharedPoGenerator = poGen
            InnerTubeXResolver.init(app.filesDir, configStore, poGen.asTokenProvider())

            val ytmSession = YtmAccountManager.getInstance(app).getSessionCookies()
            if (ytmSession.isNotBlank()) {
                BitChordInnertube.cookie = ytmSession
            }

            installed = true
        }
    }

    suspend fun getSharedPoToken(
        context: Context,
        videoId: String,
        visitorData: String,
        timeoutMs: Long = 11_000L
    ): PoTokenResult? {
        installEarly(context.applicationContext)
        val gen = sharedPoGenerator ?: return null
        return gen.getWebClientPoToken(videoId, visitorData, timeoutMs = timeoutMs)
    }

    fun getExtractorDownloader(): Downloader = OkHttpDownloader()

    suspend fun resolve(videoId: String): String = resolveStream(videoId).url

    suspend fun resolveStream(videoId: String): Stream {
        appContext?.let { installEarly(it) }
        recent[videoId]
            ?.takeIf { BitChordClock.nowMs() - it.second < URL_TTL_MS }
            ?.let { return it.first }
        unplayableReason(videoId)?.let { throw PermanentlyUnplayableException(it) }

        val stream = coalescedResolve(videoId)
        stream.loudnessDb?.let { loudness[videoId] = it }
        remember(videoId, stream)
        MusicStreamRegistry.putResolved(
            videoId,
            ResolvedMusicStream(
                url = stream.url,
                codecLabel = stream.codecLabel,
                bitrateKbps = stream.kbps,
                clientName = stream.clientName,
                headers = mediaHeadersFor(stream.url)
            )
        )
        return stream
    }

    suspend fun resolveForDownload(
        videoId: String,
        requireM4a: Boolean = false,
        maxKbps: Int = Int.MAX_VALUE
    ): Stream = withContext(Dispatchers.IO) {
        appContext?.let { installEarly(it) }
        unplayableReason(videoId)?.let { throw PermanentlyUnplayableException(it) }

        var offered = false
        val found = innerTubeXStreamAllowingUploads(videoId, maxKbps, requireM4a)
            ?.takeIf { if (requireM4a) it.downloadExtension == "m4a" else it.downloadExtension == "webm" }
        if (found != null) {
            offered = true
            if (found.kbps <= maxKbps) return@withContext found
        }

        val extResult = runCatching {
            newPipeStream(videoId) { candidates ->
                val matching = candidates.filter {
                    if (requireM4a) it.second.format == MediaFormat.M4A
                    else it.second.format == MediaFormat.WEBMA_OPUS
                }
                underCeiling(matching, maxKbps)?.also { offered = true }
            }
        }
        extResult.onSuccess { return@withContext it }

        found?.let { return@withContext it }
        if (offered) error("No se pudo alcanzar el archivo de audio ahora — intenta de nuevo")
        error("No hay audio descargable disponible para esta canción")
    }

    fun isPermanentUnplayable(videoId: String): String? = unplayableReason(videoId)

    fun mediaHeadersFor(url: String): Map<String, String> =
        InnerTubeXResolver.headersFor(url) ?: BitChordPlayerClient.forStreamUrl(url).mediaHeaders()

    fun isLiveUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return parsed.queryParameter("live") == "1" ||
            parsed.queryParameter("source") == "yt_live_broadcast"
    }

    fun onPlaybackRefused(url: String, responseCode: Int) {
        if (responseCode !in REFUSAL_CODES) return
        if (url.toHttpUrlOrNull()?.host?.endsWith("googlevideo.com", ignoreCase = true) != true) return
        val videoId = InnerTubeXResolver.onRefused(url)
            ?: recent.entries.firstOrNull { it.value.first.url == url }?.key
            ?: return
        recent.remove(videoId)
    }

    fun forgetTrack(videoId: String) {
        recent.remove(videoId)
    }

    fun onSessionChanged() {
        InnerTubeXResolver.onSessionChanged()
        unplayable.clear()
        recent.clear()
        BitChordUploadedTracks.clear()
    }

    suspend fun signatureTimestamp(videoId: String): Int? {
        cachedSignatureTimestamp?.let { return it }
        return runCatching {
            jsPlayerMutex.withLock { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }
        }.getOrNull()?.also { cachedSignatureTimestamp = it }
    }

    private suspend fun coalescedResolve(videoId: String): Stream {
        inFlight[videoId]?.let { return it.await() }
        val walk = resolverScope.async(BitChordLog.about(videoId), start = CoroutineStart.LAZY) {
            resolveUncached(videoId)
        }
        val running = inFlight.putIfAbsent(videoId, walk)
        if (running != null) {
            walk.cancel()
            return running.await()
        }
        walk.invokeOnCompletion { inFlight.remove(videoId, walk) }
        walk.start()
        return walk.await()
    }

    private suspend fun resolveUncached(videoId: String): Stream {
        return try {
            innerTubeXStreamAllowingUploads(videoId)
                ?.let { found ->
                    if (!isLiveUrl(found.url)) found
                    else liveHlsStream(videoId) ?: found
                }
                ?: newPipeStream(videoId, ::pickForQuality)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LinkageError) {
            throw IOException("El extractor de audio no es compatible en este dispositivo: $e", e)
        } catch (e: Exception) {
            permanentReason(e)?.let { reason ->
                rememberUnplayable(videoId, reason)
                if (e is PermanentlyUnplayableException) throw e
                throw PermanentlyUnplayableException(reason)
            }
            throw e
        }
    }

    private suspend fun innerTubeXStreamAllowingUploads(
        videoId: String,
        maxKbps: Int = Int.MAX_VALUE,
        requireM4a: Boolean = false
    ): Stream? {
        val known = BitChordUploadedTracks.contains(videoId)
        if (known) {
            innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = true, playRefusedUpload = true)
                ?.let { return it }
            return innerTubeXStream(videoId, maxKbps, requireM4a, uploaded = false, escalateToUpload = false)
        }
        return innerTubeXStream(videoId, maxKbps, requireM4a)
    }

    private suspend fun innerTubeXStream(
        videoId: String,
        maxKbps: Int = Int.MAX_VALUE,
        requireM4a: Boolean = false,
        uploaded: Boolean = false,
        escalateToUpload: Boolean = true,
        playRefusedUpload: Boolean = false
    ): Stream? {
        val skip = HashSet<String>()
        val named = HashSet<String>()
        var attempt = 0
        var ipv4Trial: String? = null
        var trialClient: String? = null

        fun visionOsDue() = !uploaded && !requireM4a && !named.contains(InnerTubeXResolver.VISIONOS_CLIENT) &&
            skip.none { it.startsWith(InnerTubeXResolver.VISIONOS_CLIENT) }

        try {
            while (attempt < INNERTUBEX_ATTEMPTS) {
                val probed = when {
                    trialClient != null ->
                        askAndProbe(videoId, maxKbps, skip, requireM4a, uploaded, client = trialClient)
                    attempt == 0 && !uploaded && ipv4Trial == null ->
                        hedgedAsk(videoId, maxKbps, skip, requireM4a, named)
                    else ->
                        askAndProbe(videoId, maxKbps, skip, requireM4a, uploaded)
                }
                if (probed == null) {
                    if (ipv4Trial != null) break
                    if (escalateToUpload && attempt == 0 && !uploaded && !BitChordInnertube.cookie.isNullOrBlank()) {
                        return askAsUpload(videoId, maxKbps, requireM4a)
                    }
                    break
                }

                val found = probed.found
                val verdict = probed.verdict
                skip += probed.alsoFailed

                val trialEnded = ipv4Trial != null
                ipv4Trial?.let { YouTubeAddressFamily.endTrial(it, played = verdict == Probe.OK) }
                ipv4Trial = null
                trialClient = null

                if (verdict == Probe.OK) {
                    return Stream(
                        url = found.url,
                        kbps = found.kbps,
                        mimeType = found.mimeType,
                        loudnessDb = found.loudnessDb,
                        clientName = found.clientName,
                        headers = found.headers
                    )
                }

                if (verdict == Probe.REFUSED && !trialEnded) {
                    ipv4Trial = YouTubeAddressFamily.beginTrial()
                    trialClient = InnerTubeXResolver.VISIONOS_CLIENT.takeIf {
                        found.profileId.startsWith(InnerTubeXResolver.VISIONOS_CLIENT)
                    }
                    if (ipv4Trial != null) continue
                }

                if (playRefusedUpload && uploaded && verdict == Probe.REFUSED) {
                    return Stream(
                        url = found.url,
                        kbps = found.kbps,
                        mimeType = found.mimeType,
                        loudnessDb = found.loudnessDb,
                        clientName = found.clientName,
                        headers = found.headers
                    )
                }

                skip += found.profileId
                if (escalateToUpload && attempt == 0 && !uploaded && verdict == Probe.REFUSED && !BitChordInnertube.cookie.isNullOrBlank()) {
                    askAsUpload(videoId, maxKbps, requireM4a)?.let { return it }
                }
                attempt++
            }
        } finally {
            ipv4Trial?.let { YouTubeAddressFamily.endTrial(it, played = false) }
        }

        if (visionOsDue()) {
            val last = askAndProbe(
                videoId, maxKbps, skip, requireM4a, uploaded = false,
                client = InnerTubeXResolver.VISIONOS_CLIENT
            )
            if (last?.verdict == Probe.OK) {
                val f = last.found
                return Stream(f.url, f.kbps, f.mimeType, f.loudnessDb, f.clientName, f.headers)
            }
        }
        return null
    }

    private suspend fun askAsUpload(videoId: String, maxKbps: Int, requireM4a: Boolean): Stream? {
        val found = try {
            InnerTubeXResolver.extract(videoId, maxKbps, emptySet(), requireM4a, uploaded = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } ?: return null
        val verdict = runInterruptible(Dispatchers.IO) { probe(found.url) }
        if (verdict != Probe.OK) return null
        BitChordUploadedTracks.mark(videoId)
        return Stream(found.url, found.kbps, found.mimeType, found.loudnessDb, found.clientName, found.headers)
    }

    private suspend fun askAndProbe(
        videoId: String,
        maxKbps: Int,
        skip: Set<String>,
        requireM4a: Boolean,
        uploaded: Boolean,
        anonymousOnly: Boolean = false,
        client: String? = null
    ): Probed? {
        val found = try {
            InnerTubeXResolver.extract(
                videoId = videoId,
                maxKbps = maxKbps,
                skipClients = skip,
                requireM4a = requireM4a,
                uploaded = uploaded,
                premium = false,
                anonymousOnly = anonymousOnly,
                client = client
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            BitChordLog.w(TAG, "InnerTubeX extract failed: ${e.message}", about = videoId)
            return null
        } ?: return null
        val verdict = runInterruptible(Dispatchers.IO) { probe(found.url) }
        InnerTubeXResolver.onProbed(found.profileId, playable = verdict == Probe.OK)
        return Probed(found, verdict)
    }

    private suspend fun hedgedAsk(
        videoId: String,
        maxKbps: Int,
        skip: Set<String>,
        requireM4a: Boolean,
        named: MutableSet<String>
    ): Probed? {
        val primary = resolverScope.async(BitChordLog.about(videoId)) {
            askAndProbe(videoId, maxKbps, skip, requireM4a, uploaded = false)
        }
        var hedge: Deferred<Probed?>? = null
        try {
            if (withTimeoutOrNull(HEDGE_DELAY_MS) { primary.join() } != null) {
                return primary.await()
            }
            val visionOs = skip.none { it.startsWith(InnerTubeXResolver.VISIONOS_CLIENT) }
            if (visionOs) named += InnerTubeXResolver.VISIONOS_CLIENT
            hedge = resolverScope.async(BitChordLog.about(videoId)) {
                if (visionOs) {
                    askAndProbe(
                        videoId, maxKbps, skip, requireM4a, uploaded = false,
                        client = InnerTubeXResolver.VISIONOS_CLIENT
                    )
                } else {
                    askAndProbe(
                        videoId, maxKbps, skip, requireM4a, uploaded = false,
                        anonymousOnly = true
                    )
                }
            }
            val pending = mutableListOf(primary, hedge)
            val failed = mutableListOf<Pair<Deferred<Probed?>, Probed>>()
            while (pending.isNotEmpty()) {
                val (done, result) = select {
                    pending.forEach { d -> d.onAwait { d to it } }
                }
                pending.remove(done)
                if (result?.verdict == Probe.OK) return result
                if (result != null) failed += done to result
            }
            val lead = failed.firstOrNull { it.first === primary } ?: failed.firstOrNull() ?: return null
            val others = failed.filter { it !== lead }.mapTo(HashSet()) { it.second.found.profileId }
            return Probed(lead.second.found, lead.second.verdict, others)
        } finally {
            primary.cancel()
            hedge?.cancel()
        }
    }

    private suspend fun newPipeStream(
        videoId: String,
        select: (List<Pair<Int, AudioStream>>) -> AudioStream?
    ): Stream {
        var failure: Exception? = null
        repeat(EXTRACTION_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(EXTRACTION_RETRY_MS * attempt)
            try {
                return extractStream(videoId, select)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LinkageError) {
                throw IOException("Extractor incompatible en este dispositivo: $e", e)
            } catch (e: Exception) {
                permanentReason(e)?.let { throw e }
                failure = e
            }
        }
        throw failure ?: IllegalStateException("Pista no disponible: sin flujos de audio")
    }

    private suspend fun extractStream(
        videoId: String,
        select: (List<Pair<Int, AudioStream>>) -> AudioStream?
    ): Stream = extractionGate.withLock {
        withContext(Dispatchers.IO) {
            val extractor = ServiceList.YouTube.getStreamExtractor(
                "https://www.youtube.com/watch?v=$videoId"
            )
            extractor.fetchPage()
            val candidates = extractor.audioStreams.filter {
                !it.content.isNullOrBlank() &&
                    it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
            }
            val stream = select(candidates.map { it.averageBitrate to it })
                ?: error("Pista no disponible: sin flujos de audio")
            Stream(
                url = stream.content,
                kbps = stream.averageBitrate,
                mimeType = stream.format?.mimeType.orEmpty(),
                clientName = "NEWPIPE",
                headers = BitChordPlayerClient.forStreamUrl(stream.content).mediaHeaders()
            )
        }
    }

    private suspend fun liveHlsStream(videoId: String): Stream? = try {
        extractionGate.withLock {
            withContext(Dispatchers.IO) {
                val extractor = ServiceList.YouTube.getStreamExtractor(
                    "https://www.youtube.com/watch?v=$videoId"
                )
                extractor.fetchPage()
                val live = extractor.streamType == StreamType.LIVE_STREAM ||
                    extractor.streamType == StreamType.AUDIO_LIVE_STREAM
                extractor.hlsUrl.takeIf { live && it.isNotBlank() }?.let { hls ->
                    Stream(
                        url = hls,
                        kbps = 0,
                        mimeType = "application/x-mpegURL",
                        clientName = "HLS",
                        headers = BitChordPlayerClient.WEB.mediaHeaders()
                    )
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun <T> pickForQuality(candidates: List<Pair<Int, T>>): T? =
        underCeiling(candidates, Int.MAX_VALUE)

    private fun <T> underCeiling(candidates: List<Pair<Int, T>>, maxKbps: Int): T? {
        if (candidates.isEmpty()) return null
        val withinBudget = candidates.filter { it.first <= maxKbps }
        return (withinBudget.maxByOrNull { it.first } ?: candidates.minByOrNull { it.first })?.second
    }

    private fun probe(url: String): Probe {
        val length = url.toHttpUrlOrNull()?.queryParameter("clen")?.toLongOrNull()
        val start = if (length != null && length > AUTH_BOUNDARY_BYTES + PROBE_READ_BYTES) AUTH_BOUNDARY_BYTES else 0L
        val window = BitChordPlayerClient.rangeBytesFor(url)
        val range = when {
            window != Long.MAX_VALUE -> "bytes=$start-${minOf(start + window, length ?: Long.MAX_VALUE) - 1}"
            length != null -> "bytes=$start-${length - 1}"
            else -> "bytes=$start-"
        }
        val builder = Request.Builder().url(url).header("Range", range)
        mediaHeadersFor(url).forEach { (name, value) -> builder.header(name, value) }

        return try {
            prober.newCall(builder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                when {
                    response.code in REFUSAL_CODES -> Probe.REFUSED
                    response.code !in 200..299 && response.code != 416 -> Probe.UNREACHABLE
                    contentType?.startsWith("audio/", ignoreCase = true) != true -> Probe.REFUSED
                    response.body?.source()?.request(PROBE_READ_BYTES) != true -> Probe.UNREACHABLE
                    else -> Probe.OK
                }
            }
        } catch (_: Exception) {
            Probe.UNREACHABLE
        }
    }

    private fun permanentReason(e: Throwable): String? = when (e) {
        is PermanentlyUnplayableException -> e.message ?: "Esta pista no se puede reproducir"
        is AgeRestrictedContentException ->
            if (BitChordInnertube.cookie == null) {
                "Esta canción tiene restricción de edad. Inicia sesión en YouTube Music para escucharla."
            } else {
                "YouTube restringió la reproducción de esta pista en este dispositivo."
            }
        is GeographicRestrictionException,
        is UnsupportedContentInCountryException -> "Esta pista no está disponible en tu país"
        is PaidContentException -> "Este contenido es de pago"
        is YoutubeMusicPremiumContentException -> "Requiere YouTube Music Premium"
        is PrivateContentException -> "Esta pista es privada"
        is AccountTerminatedException -> "El canal de esta pista fue cancelado"
        is SoundCloudGoPlusContentException -> "Requiere SoundCloud Go+"
        else -> e.cause?.takeIf { it !== e }?.let(::permanentReason)
    }

    private fun unplayableReason(videoId: String): String? {
        val entry = unplayable[videoId] ?: return null
        if (BitChordClock.nowMs() - entry.at < UNPLAYABLE_TTL_MS) return entry.reason
        unplayable.remove(videoId)
        return null
    }

    private fun rememberUnplayable(videoId: String, reason: String) {
        if (unplayable.size > MAX_REMEMBERED) unplayable.clear()
        unplayable[videoId] = Verdict(reason, BitChordClock.nowMs())
    }

    private fun remember(videoId: String, stream: Stream) {
        if (recent.size >= MAX_REMEMBERED) {
            val cutoff = BitChordClock.nowMs() - URL_TTL_MS
            recent.entries.removeAll { it.value.second < cutoff }
            if (recent.size >= MAX_REMEMBERED) recent.clear()
        }
        recent[videoId] = stream to BitChordClock.nowMs()
    }
}
