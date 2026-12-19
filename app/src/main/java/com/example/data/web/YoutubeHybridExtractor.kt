package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.example.data.music.bitchord.BitChordHttp
import com.example.data.music.bitchord.BitChordInnertube
import com.example.data.music.bitchord.BitChordPlayerClient
import com.example.data.music.bitchord.BitChordStreamResolver
import com.example.data.music.bitchord.PoTokenGenerator
import com.example.data.music.bitchord.PoTokenWebView
import com.example.data.music.bitchord.YouTubeAddressFamily
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Hybrid YouTube extraction & download helper:
 * - Tier 1 (Zero overhead): Pure Kotlin Innertube clients (ANDROID_VR, IOS, ANDROID, TVHTML5, WEB) +
 *   BotGuard WebView PO Token (`PoTokenWebView`) + IPv4-aware `BitChordHttp` + `NewPipeExtractor`,
 *   pairing adaptive DASH video + audio up to 4K/2160p after a real past-cutoff byte-read probe.
 * - Tier 2 (Lazy fallback): Killable `--dump-single-json` `youtubedl-android` (`yt-dlp`) + `FFmpeg`
 *   with PO Token / visitorData injection and crisp stall watchdogs.
 */
object YoutubeHybridExtractor {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
    private const val VR_UA =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val TV_UA =
        "Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 (KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15"

    private const val YTDLP_PREFS = "kuro_ytdlp_prefs"
    private const val KEY_LAST_YTDLP_UPDATE_MS = "last_ytdlp_update_ms"
    private const val YTDLP_UPDATE_INTERVAL_MS = 12L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val poGenMutex = Mutex()
    private val jsDeobfMutex = Mutex()
    private val activeYtdlpProcessIds = java.util.Collections.synchronizedSet(HashSet<String>())
    private val poBundleCache = ConcurrentHashMap<String, Pair<Long, YoutubePoBundle>>()
    private val cachedCandidatesByVideoId = ConcurrentHashMap<String, Pair<Long, MutableList<StreamCandidate>>>()

    private const val PO_CACHE_TTL_MS = 8L * 60L * 1000L
    private const val CANDIDATE_CACHE_TTL_MS = 18L * 60L * 1000L

    @Volatile
    private var sharedPoTokenGenerator: PoTokenGenerator? = null

    private val youtubeProbeClient by lazy {
        BitChordHttp.client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    internal data class YoutubePoBundle(
        val visitorData: String,
        val sessionPot: String,
        val videoPot: String
    )

    internal fun cacheCandidatesForVideo(videoId: String, newCandidates: List<StreamCandidate>) {
        if (videoId.isBlank() || newCandidates.isEmpty()) return
        val now = System.currentTimeMillis()
        if (cachedCandidatesByVideoId.size > 40) {
            cachedCandidatesByVideoId.entries.removeIf { now - it.value.first > CANDIDATE_CACHE_TTL_MS }
        }
        val entry = cachedCandidatesByVideoId.compute(videoId) { _, existing ->
            val list = if (existing != null && now - existing.first <= CANDIDATE_CACHE_TTL_MS) {
                ArrayList(existing.second)
            } else {
                ArrayList()
            }
            val seen = list.asSequence().map { it.url }.toHashSet()
            newCandidates.forEach { cand ->
                if (cand.url.startsWith("http") && seen.add(cand.url)) {
                    list.add(cand)
                }
            }
            now to list
        }
        entry
    }

    internal fun buildYoutubeExtractorArgs(
        playerClients: String,
        poBundle: YoutubePoBundle?
    ): String? {
        val parts = ArrayList<String>(4)
        if (playerClients.isNotBlank()) {
            parts.add("player_client=$playerClients")
        }
        if (poBundle != null) {
            if (poBundle.visitorData.isNotBlank()) {
                parts.add("visitor_data=${poBundle.visitorData}")
            }
            val tokenEntries = ArrayList<String>(3)
            if (poBundle.videoPot.isNotBlank()) {
                tokenEntries.add("web.gvs+${poBundle.videoPot}")
                tokenEntries.add("mweb.gvs+${poBundle.videoPot}")
            }
            if (poBundle.sessionPot.isNotBlank()) {
                tokenEntries.add("web.player+${poBundle.sessionPot}")
            }
            if (tokenEntries.isNotEmpty()) {
                parts.add("po_token=${tokenEntries.joinToString(",")}")
            }
        }
        return if (parts.isEmpty()) null else "youtube:${parts.joinToString(";")}"
    }

    internal suspend fun resolvePoTokenAndVisitor(
        context: Context,
        videoId: String,
        timeoutMs: Long = 10_500L
    ): YoutubePoBundle? {
        val now = System.currentTimeMillis()
        poBundleCache[videoId]?.let { (ts, cached) ->
            if (now - ts <= PO_CACHE_TTL_MS && cached.visitorData.isNotBlank()) {
                return cached
            }
        }
        return withTimeoutOrNull(timeoutMs) {
            val visitorData = runCatching {
                BitChordInnertube.ensureVisitorData()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@withTimeoutOrNull null

            val poToken = runCatching {
                if (videoId.isBlank()) null
                else BitChordStreamResolver.getSharedPoToken(
                    context = context.applicationContext,
                    videoId = videoId,
                    visitorData = visitorData,
                    timeoutMs = (timeoutMs - 600L).coerceAtLeast(3_000L)
                )
            }.getOrNull()

            YoutubePoBundle(
                visitorData = visitorData,
                sessionPot = poToken?.playerRequestPoToken.orEmpty(),
                videoPot = poToken?.streamingDataPoToken.orEmpty()
            ).also {
                if (videoId.isNotBlank() && it.visitorData.isNotBlank()) {
                    poBundleCache[videoId] = System.currentTimeMillis() to it
                }
            }
        }
    }

    @Volatile
    private var ytdlpInitialized = false

    @Volatile
    private var ffmpegInitialized = false

    @Volatile
    private var ytdlpNightlyCheckedThisSession = false

    data class YtdlpProgressUpdate(
        val percent: Float? = null,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
        val speedBytesPerSec: Long = 0L,
        val etaSec: Long = -1L,
        val stageText: String = ""
    )

    fun cancelAllYtdlpProcesses() {
        val snapshot = synchronized(activeYtdlpProcessIds) { activeYtdlpProcessIds.toList() }
        snapshot.forEach { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
    }

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonObject?.str(key: String, fallback: String = ""): String =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }) ?: fallback
    private fun JsonObject?.intVal(key: String, fallback: Int = 0): Int =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() })
            ?: str(key).toIntOrNull()
            ?: fallback
    private fun JsonObject?.longVal(key: String, fallback: Long = 0L): Long =
        (this?.get(key)?.let { runCatching { it.jsonPrimitive.longOrNull }.getOrNull() })
            ?: str(key).toLongOrNull()
            ?: fallback

    data class StreamCandidate(
        val id: String,
        val url: String,
        val mimeType: String,
        val codecs: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val bitrate: Int,
        val contentLength: Long,
        val qualityLabel: String,
        val isMuxed: Boolean,
        val isVideo: Boolean,
        val isAudio: Boolean,
        val headers: Map<String, String> = emptyMap(),
        val formatId: String = ""
    )

    suspend fun ensureYtdlpInitialized(context: Context): Boolean = initMutex.withLock {
        val appCtx = context.applicationContext
        withContext(Dispatchers.IO) {
            if (!ytdlpInitialized) {
                runCatching {
                    YoutubeDL.getInstance().init(appCtx)
                    ytdlpInitialized = true
                }.onFailure {
                    return@withContext false
                }
            }
            if (!ffmpegInitialized) {
                runCatching {
                    FFmpeg.getInstance().init(appCtx)
                    ffmpegInitialized = true
                }
            }
            ytdlpInitialized
        }
    }

    suspend fun ensureYtdlpUpdated(context: Context, forceNightly: Boolean = false): Boolean = updateMutex.withLock {
        if (!ensureYtdlpInitialized(context)) return@withLock false
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(YTDLP_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastMs = prefs.getLong(KEY_LAST_YTDLP_UPDATE_MS, 0L)
        if (!forceNightly && now - lastMs < YTDLP_UPDATE_INTERVAL_MS) {
            return@withLock true
        }
        if (forceNightly && ytdlpNightlyCheckedThisSession) {
            return@withLock true
        }
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(12_000L) {
                runCatching {
                    val channel = if (forceNightly) {
                        ytdlpNightlyCheckedThisSession = true
                        YoutubeDL.UpdateChannel._NIGHTLY
                    } else {
                        YoutubeDL.UpdateChannel._STABLE
                    }
                    YoutubeDL.getInstance().updateYoutubeDL(appCtx, channel)
                    prefs.edit().putLong(KEY_LAST_YTDLP_UPDATE_MS, System.currentTimeMillis()).apply()
                    true
                }.getOrDefault(false)
            } ?: false
        }
    }

    private fun maxVideoHeight(source: ResolvedVideoSource): Int =
        source.videos.firstOrNull()?.options.orEmpty()
            .filter { !it.isAudioOnly && !it.isHls }
            .maxOfOrNull { opt ->
                Regex("""(\d{3,4})p""").find(opt.label)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            } ?: 0

    private fun mergeResolvedYoutubeSources(
        sources: List<ResolvedVideoSource>
    ): ResolvedVideoSource? {
        if (sources.isEmpty()) return null
        if (sources.size == 1) return sources.first()
        val ordered = sources.sortedWith(
            compareByDescending<ResolvedVideoSource> { maxVideoHeight(it) }
                .thenByDescending { it.videos.firstOrNull()?.options?.size ?: 0 }
        )
        val primary = ordered.first()
        val mergedOpts = mutableListOf<VideoQualityOption>()
        val seenOptSignatures = HashSet<String>()
        for (src in ordered) {
            for (opt in src.videos.firstOrNull()?.options.orEmpty()) {
                val height = Regex("""(\d{3,4})p""").find(opt.label)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val sigKey = when {
                    opt.isAudioOnly -> "aud:${opt.ext}:${opt.qualityLabel}"
                    opt.isHls -> "hls"
                    opt.isDashMuxedPair -> "dash:${height}:${opt.label.contains("60fps", true)}"
                    else -> "mux:${height}:${opt.ext}"
                }
                if (seenOptSignatures.add(sigKey)) {
                    mergedOpts.add(opt)
                }
            }
        }
        val firstItem = primary.videos.firstOrNull() ?: return primary
        return primary.copy(
            videos = listOf(firstItem.copy(options = mergedOpts))
        )
    }

    suspend fun resolveYoutubeHybridWithDiagnostic(
        context: Context,
        cleanUrl: String,
        videoId: String,
        hasReachableMediaOption: (ResolvedVideoSource) -> Boolean,
        onStatus: (String) -> Unit,
        excludedClients: Set<String> = emptySet(),
        skipMidStreamProbe: Boolean = false
    ): Pair<ResolvedVideoSource?, String?> {
        runCatching { BitChordStreamResolver.installEarly(context.applicationContext) }
        var diagnosticReason: String? = null
        val ytCookies = HiddenWebViewHost.getCookiesForUrl("https://www.youtube.com/")

        onStatus("Conectando con YouTube (multi-motor paralelo)…")
        // Fast cached visitorData / PO bundle without stalling before launching native Innertube + NewPipe clients
        val cachedPo = poBundleCache[videoId]?.takeIf {
            System.currentTimeMillis() - it.first <= PO_CACHE_TTL_MS
        }?.second
        val fastVisitor = cachedPo?.visitorData?.takeIf { it.isNotBlank() }
            ?: runCatching { BitChordInnertube.ensureVisitorData() }.getOrNull().orEmpty()

        val nativeAppClients = listOf(
            InnertubeClientSpec(
                name = "ANDROID_VR",
                version = BitChordPlayerClient.ANDROID_VR.clientVersion,
                clientHeaderId = "28",
                ua = BitChordPlayerClient.ANDROID_VR.userAgent,
                extraClientFields = mapOf(
                    "deviceMake" to "Oculus",
                    "deviceModel" to "Quest 3",
                    "osName" to "Android",
                    "osVersion" to "12L",
                    "androidSdkVersion" to 32
                ),
                isNativeAppClient = true
            ),
            InnertubeClientSpec(
                name = "ANDROID_VR",
                version = BitChordPlayerClient.ANDROID_VR_LEGACY.clientVersion,
                clientHeaderId = "28",
                ua = BitChordPlayerClient.ANDROID_VR_LEGACY.userAgent,
                extraClientFields = mapOf(
                    "deviceMake" to "Oculus",
                    "deviceModel" to "Quest 3",
                    "osName" to "Android",
                    "osVersion" to "12",
                    "androidSdkVersion" to 32
                ),
                isNativeAppClient = true
            ),
            InnertubeClientSpec(
                name = "IOS",
                version = BitChordPlayerClient.IOS_RECENT.clientVersion,
                clientHeaderId = "5",
                ua = BitChordPlayerClient.IOS_RECENT.userAgent,
                extraClientFields = mapOf(
                    "deviceMake" to "Apple",
                    "deviceModel" to "iPhone16,2",
                    "osName" to "iOS",
                    "osVersion" to "18.5.0.22F76"
                ),
                isNativeAppClient = true
            ),
            InnertubeClientSpec(
                name = "ANDROID",
                version = BitChordPlayerClient.ANDROID.clientVersion,
                clientHeaderId = "3",
                ua = BitChordPlayerClient.ANDROID.userAgent,
                extraClientFields = mapOf(
                    "androidSdkVersion" to 35,
                    "osName" to "Android",
                    "osVersion" to "15"
                ),
                isNativeAppClient = true
            )
        ).filterNot { it.name.uppercase(Locale.ROOT) in excludedClients }

        val webAndTvClients = listOf(
            InnertubeClientSpec(
                name = "TVHTML5",
                version = BitChordPlayerClient.TVHTML5.clientVersion,
                clientHeaderId = "7",
                ua = BitChordPlayerClient.TVHTML5.userAgent,
                isThirdPartyEmbed = false,
                isNativeAppClient = false
            ),
            InnertubeClientSpec(
                name = "WEB",
                version = BitChordPlayerClient.WEB.clientVersion,
                clientHeaderId = "1",
                ua = BitChordPlayerClient.WEB.userAgent,
                isThirdPartyEmbed = false,
                isNativeAppClient = false
            )
        ).filterNot { it.name.uppercase(Locale.ROOT) in excludedClients }

        val capturedDiag = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val collectedSources = java.util.Collections.synchronizedList(ArrayList<ResolvedVideoSource>())
        var poBundleResolved: YoutubePoBundle? = cachedPo

        coroutineScope {
            // Fire PO-token + signatureTimestamp in background immediately at t=0 without blocking mobile/NewPipe
            val poDeferred = async(Dispatchers.IO) {
                resolvePoTokenAndVisitor(context, videoId, timeoutMs = 6_500L).also { poBundleResolved = it }
            }
            val sigTsDeferred = async(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(3_200L) { BitChordStreamResolver.signatureTimestamp(videoId) }
                }.getOrNull()
            }

            val raceChannel = kotlinx.coroutines.channels.Channel<ResolvedVideoSource?>(capacity = 12)
            val launchedJobs = mutableListOf<kotlinx.coroutines.Job>()

            // 1. Immediate native Innertube clients (start at 0ms!)
            nativeAppClients.forEach { spec ->
                launchedJobs.add(
                    launch(Dispatchers.IO) {
                        val res = runCatching {
                            val payload = buildInnertubePayload(
                                videoId = videoId,
                                spec = spec,
                                visitorData = fastVisitor.ifBlank { null },
                                poTokenForPlayerRequest = null,
                                signatureTimestamp = null
                            )
                            val resp = httpPostJson(
                                targetUrl = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                                jsonBody = payload,
                                userAgent = spec.ua,
                                referer = "",
                                cookies = "",
                                clientHeaderId = spec.clientHeaderId,
                                clientVersion = spec.version,
                                visitorData = fastVisitor
                            ) ?: return@runCatching null

                            val (resolved, reason) = parsePlayerJsonWithOptionalDecipher(
                                context = context,
                                videoId = videoId,
                                playerJson = resp,
                                watchHtml = null,
                                sourceUrl = cleanUrl,
                                streamReferer = "",
                                userAgent = spec.ua,
                                cookies = "",
                                poToken = null
                            )
                            if (reason != null) capturedDiag.compareAndSet(null, reason)
                            if (resolved != null && hasReachableMediaOption(resolved) &&
                                (skipMidStreamProbe || passesYoutubeMidStreamCheck(resolved))
                            ) resolved else null
                        }.getOrNull()
                        raceChannel.trySend(res)
                    }
                )
            }

            // 2. Immediate pure-JVM NewPipeExtractor (starts at 0ms, resolves ALL 4K/1440p/1080p DASH cleanly!)
            if ("NEWPIPE" !in excludedClients) {
                launchedJobs.add(
                    launch(Dispatchers.IO) {
                        val npRes = runCatching {
                            val npResolved = UniversalVideoExtractorEngine.resolveYoutubeWithNewPipe(
                                cleanUrl = cleanUrl,
                                timeoutMs = 8_500L,
                                context = context
                            )
                            if (npResolved != null && hasReachableMediaOption(npResolved) &&
                                (skipMidStreamProbe || passesYoutubeMidStreamCheck(npResolved))
                            ) npResolved else null
                        }.getOrNull()
                        raceChannel.trySend(npRes)
                    }
                )
            }

            // 3. Web/TV clients wait ONLY on sigTs + PO (max ~3.2s) and deobfuscate signatures & n-param!
            webAndTvClients.forEach { spec ->
                launchedJobs.add(
                    launch(Dispatchers.IO) {
                        val res = runCatching {
                            val sigTs = sigTsDeferred.await()
                            val po = withTimeoutOrNull(3_800L) { poDeferred.await() } ?: cachedPo
                            val vData = po?.visitorData?.takeIf { it.isNotBlank() } ?: fastVisitor
                            val vPot = po?.videoPot?.takeIf { it.isNotBlank() }
                            val sPot = po?.sessionPot?.takeIf { it.isNotBlank() }
                            if (spec.name == "WEB" && vPot.isNullOrBlank()) return@runCatching null

                            val clientReferer = "https://www.youtube.com/watch?v=$videoId"
                            val payload = buildInnertubePayload(
                                videoId = videoId,
                                spec = spec,
                                visitorData = vData.ifBlank { null },
                                poTokenForPlayerRequest = sPot,
                                signatureTimestamp = sigTs
                            )
                            val resp = httpPostJson(
                                targetUrl = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                                jsonBody = payload,
                                userAgent = spec.ua,
                                referer = clientReferer,
                                cookies = ytCookies,
                                clientHeaderId = spec.clientHeaderId,
                                clientVersion = spec.version,
                                visitorData = vData
                            ) ?: return@runCatching null

                            val (resolved, reason) = parsePlayerJsonWithOptionalDecipher(
                                context = context,
                                videoId = videoId,
                                playerJson = resp,
                                watchHtml = null,
                                sourceUrl = cleanUrl,
                                streamReferer = clientReferer,
                                userAgent = spec.ua,
                                cookies = ytCookies,
                                poToken = vPot
                            )
                            if (reason != null) capturedDiag.compareAndSet(null, reason)
                            if (resolved != null && hasReachableMediaOption(resolved) &&
                                (skipMidStreamProbe || passesYoutubeMidStreamCheck(resolved))
                            ) resolved else null
                        }.getOrNull()
                        raceChannel.trySend(res)
                    }
                )
            }

            // Collect first valid winner, plus a short grace window so 4K/1440p clients aren't cut off by a faster 1080p/360p client!
            val totalExpected = launchedJobs.size
            val raceDeadlineMono = android.os.SystemClock.elapsedRealtime() + 9_500L
            var receivedCount = 0
            var graceUntilMono = -1L
            while (receivedCount < totalExpected) {
                val now = android.os.SystemClock.elapsedRealtime()
                val effectiveDeadline = if (graceUntilMono > 0L) minOf(raceDeadlineMono, graceUntilMono) else raceDeadlineMono
                val remMs = effectiveDeadline - now
                if (remMs <= 0L) break
                val nextItem = withTimeoutOrNull(remMs) { raceChannel.receive() }
                if (nextItem == null && android.os.SystemClock.elapsedRealtime() >= effectiveDeadline) {
                    break
                }
                receivedCount++
                if (nextItem != null) {
                    collectedSources.add(nextItem)
                    if (graceUntilMono < 0L) {
                        val h = maxVideoHeight(nextItem)
                        // Give higher-res / alternate clients a short 1.4s–2.2s window to also contribute 4K/1440p & backup URLs
                        graceUntilMono = android.os.SystemClock.elapsedRealtime() + if (h >= 1440) 1_100L else 2_200L
                    } else if (collectedSources.size >= 3 && collectedSources.any { maxVideoHeight(it) >= 2160 }) {
                        break
                    }
                }
            }
            launchedJobs.forEach { it.cancel() }
            if (collectedSources.isEmpty()) {
                poBundleResolved = poBundleResolved ?: withTimeoutOrNull(500L) { poDeferred.await() }
            }
        }

        val mergedWinner = mergeResolvedYoutubeSources(collectedSources.toList())
        if (mergedWinner != null) {
            return mergedWinner to null
        }
        diagnosticReason = capturedDiag.get()

        // Tier 1C: Watch page HTML ytInitialPlayerResponse + WebView/NewPipe JS deciphering
        if ("WATCH" !in excludedClients) {
            onStatus("Analizando página directa de YouTube…")
            val watchHtml = withTimeoutOrNull(6_500L) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        HighSpeedDownloadEngine.fetchTextFast(
                            urlStr = "https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1",
                            userAgent = DESKTOP_UA,
                            cookies = ytCookies,
                            connectTimeoutMs = 4_000,
                            readTimeoutMs = 5_000
                        )
                    }.getOrNull()
                }
            }
            if (!watchHtml.isNullOrBlank()) {
                val playerJson = extractBalancedJsonObject(watchHtml, "ytInitialPlayerResponse")
                if (!playerJson.isNullOrBlank()) {
                    val (resolved, reason) = parsePlayerJsonWithOptionalDecipher(
                        context = context,
                        videoId = videoId,
                        playerJson = playerJson,
                        watchHtml = watchHtml,
                        sourceUrl = cleanUrl,
                        streamReferer = "https://www.youtube.com/",
                        userAgent = DESKTOP_UA,
                        cookies = ytCookies,
                        poToken = poBundleResolved?.videoPot?.takeIf { it.isNotBlank() }
                    )
                    if (resolved != null && hasReachableMediaOption(resolved) && (skipMidStreamProbe || passesYoutubeMidStreamCheck(resolved))) {
                        return resolved to null
                    }
                    if (diagnosticReason == null && !reason.isNullOrBlank()) {
                        diagnosticReason = reason
                    }
                }
            }
        }

        // Tier 2: Killable yt-dlp --dump-single-json fallback (fast client order)
        onStatus("Iniciando motor avanzado YouTube (yt-dlp)…")
        val ytdlpResolved = resolveWithYtdlpInfo(
            context = context,
            cleanUrl = cleanUrl,
            ytCookies = ytCookies,
            poBundle = poBundleResolved,
            onStatus = onStatus
        )
        if (ytdlpResolved != null) {
            return ytdlpResolved to null
        }

        return null to diagnosticReason
    }

    /**
     * Resolves a fresh alternative YouTube option during download recovery when an active direct
     * stream fails or gets HTTP 403 mid-transfer, avoiding stalled repeated downloads.
     */
    suspend fun resolveFreshYoutubeFallbackOption(
        context: Context,
        cleanUrl: String,
        failedStreamUrl: String,
        wantedHeight: Int,
        isAudioOnly: Boolean
    ): VideoQualityOption? {
        val videoId = OnlineVideoDownloaderService.extractYoutubeVideoId(cleanUrl) ?: return null
        val failedClient = failedStreamUrl.substringAfter("c=", "").substringBefore('&')
            .uppercase(Locale.ROOT).takeIf { it.isNotBlank() && it != failedStreamUrl.uppercase(Locale.ROOT) }
        val excluded = if (failedClient != null) setOf(failedClient) else emptySet()
        val (fresh, _) = resolveYoutubeHybridWithDiagnostic(
            context = context,
            cleanUrl = cleanUrl,
            videoId = videoId,
            hasReachableMediaOption = { it.videos.any { v -> v.options.isNotEmpty() } },
            onStatus = {},
            excludedClients = excluded,
            skipMidStreamProbe = true
        )
        val opts = fresh?.videos?.firstOrNull()?.options.orEmpty()
        if (opts.isEmpty()) return null
        return if (isAudioOnly) {
            opts.firstOrNull { it.isAudioOnly } ?: opts.firstOrNull()
        } else {
            val videoOpts = opts.filter { !it.isAudioOnly && !it.isHls }
            if (wantedHeight > 0) {
                videoOpts.minByOrNull { opt ->
                    val h = Regex("""(\d{3,4})p""").find(opt.label)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    kotlin.math.abs(h - wantedHeight)
                } ?: videoOpts.firstOrNull() ?: opts.firstOrNull()
            } else {
                videoOpts.firstOrNull() ?: opts.firstOrNull()
            }
        }
    }

    /**
     * Resolves a fresh googlevideo.com stream URL matching the exact `itag` (or exact `clen`)
     * of an active download that hit HTTP 403/416/cutoff mid-stream, checking the pre-collected
     * multi-client pool FIRST (0ms failover) before querying fresh Innertube/NewPipe sessions.
     */
    suspend fun resolveFreshYoutubeStreamUrl(
        context: Context,
        cleanUrl: String,
        failedUrls: Set<String>,
        targetItag: String?,
        expectedClen: Long,
        wantedHeight: Int,
        isAudioTrack: Boolean,
        byteOffset: Long
    ): HighSpeedDownloadEngine.RefreshedStreamUrl? {
        val videoId = OnlineVideoDownloaderService.extractYoutubeVideoId(cleanUrl) ?: return null
        val failedClients = failedUrls.mapNotNull { u ->
            u.substringAfter("c=", "").substringBefore('&')
                .uppercase(Locale.ROOT)
                .takeIf { it.isNotBlank() && it != u.uppercase(Locale.ROOT) }
        }.toSet()

        fun extractItag(u: String): String? =
            u.substringAfter("itag=", "").substringBefore('&').takeIf { it.isNotBlank() && it.all(Char::isDigit) }

        fun extractClen(u: String): Long =
            u.substringAfter("clen=", "").substringBefore('&').toLongOrNull() ?: -1L

        fun probeAtOffset(
            candUrl: String,
            ua: String,
            ref: String,
            hdrs: Map<String, String>,
            cookies: String
        ): Boolean {
            if (candUrl.isBlank() || candUrl in failedUrls) return false
            val end = if (expectedClen > 0L) minOf(byteOffset + 4_095L, expectedClen - 1L) else byteOffset + 4_095L
            if (byteOffset > end && expectedClen > 0L) return false
            val merged = LinkedHashMap<String, String>().apply {
                putAll(BitChordPlayerClient.forStreamUrl(candUrl).mediaHeaders())
                if (ua.isNotBlank() && !ua.contains("Mozilla/5.0 (Windows", true)) put("User-Agent", ua)
                if (ref.isNotBlank()) put("Referer", ref)
                hdrs.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) put(k, v) }
            }
            val builder = Request.Builder()
                .url(candUrl)
                .header("Range", "bytes=$byteOffset-$end")
            merged.forEach { (k, v) -> builder.header(k, v) }
            if (cookies.isNotBlank()) builder.header("Cookie", cookies)
            return runCatching {
                youtubeProbeClient.newCall(builder.build()).execute().use { resp ->
                    val code = resp.code
                    if (code != 200 && code != 206) return@use false
                    val ct = resp.header("Content-Type").orEmpty()
                    if (HighSpeedDownloadEngine.isRejectedNonMediaMime(ct)) return@use false
                    resp.body?.source()?.request(256L) == true
                }
            }.getOrDefault(false)
        }

        fun pickFromRawCandidates(
            rawCandidates: List<StreamCandidate>,
            defaultUa: String,
            defaultRef: String,
            defaultCookies: String
        ): HighSpeedDownloadEngine.RefreshedStreamUrl? {
            val filtered = rawCandidates.filter { c ->
                c.url.contains("googlevideo.com", true) &&
                    if (isAudioTrack) (c.isAudio && !c.isVideo) else (c.isVideo && !c.isAudio || c.isMuxed)
            }
            val exactMatched = filtered.filter { c ->
                val cItag = c.formatId.ifBlank { extractItag(c.url).orEmpty() }
                val cClen = c.contentLength.takeIf { it > 0L } ?: extractClen(c.url)
                val itagOk = !targetItag.isNullOrBlank() && cItag == targetItag
                val clenOk = expectedClen > 0L && cClen == expectedClen
                (itagOk && (expectedClen <= 0L || cClen <= 0L || cClen == expectedClen)) ||
                    (clenOk && (targetItag.isNullOrBlank() || cItag.isBlank() || cItag == targetItag))
            }.distinctBy { it.url }

            val ordered = if (exactMatched.isNotEmpty()) {
                exactMatched
            } else if (!isAudioTrack && wantedHeight > 0 && expectedClen > 0L) {
                filtered.filter { (it.contentLength.takeIf { l -> l > 0L } ?: extractClen(it.url)) == expectedClen }
                    .distinctBy { it.url }
            } else {
                emptyList()
            }
            for (cand in ordered) {
                val candRef = cand.headers["Referer"] ?: defaultRef
                val candUa = cand.headers["User-Agent"] ?: defaultUa
                if (probeAtOffset(cand.url, candUa, candRef, cand.headers, defaultCookies)) {
                    return HighSpeedDownloadEngine.RefreshedStreamUrl(
                        url = cand.url,
                        userAgent = candUa,
                        referer = candRef,
                        headers = cand.headers,
                        cookies = defaultCookies
                    )
                }
            }
            return null
        }

        // Sweep 0 (0 ms): Try untested alternate client URLs already cached during extraction!
        val cachedPool = cachedCandidatesByVideoId[videoId]?.takeIf {
            System.currentTimeMillis() - it.first <= CANDIDATE_CACHE_TTL_MS
        }?.second?.toList().orEmpty()
        if (cachedPool.isNotEmpty()) {
            pickFromRawCandidates(cachedPool, "", "", "")?.let { return it }
        }

        fun pickMatchingCandidate(opts: List<VideoQualityOption>): HighSpeedDownloadEngine.RefreshedStreamUrl? {
            val candidates = mutableListOf<HighSpeedDownloadEngine.RefreshedStreamUrl>()
            for (opt in opts) {
                if (isAudioTrack) {
                    if (opt.isAudioOnly && opt.downloadUrl.contains("googlevideo.com", true)) {
                        candidates.add(
                            HighSpeedDownloadEngine.RefreshedStreamUrl(
                                url = opt.downloadUrl,
                                userAgent = opt.userAgent,
                                referer = opt.referer,
                                headers = opt.headers,
                                cookies = opt.cookies
                            )
                        )
                    }
                    if (opt.auxiliaryAudioUrl.contains("googlevideo.com", true)) {
                        candidates.add(
                            HighSpeedDownloadEngine.RefreshedStreamUrl(
                                url = opt.auxiliaryAudioUrl,
                                userAgent = opt.userAgent,
                                referer = opt.referer,
                                headers = opt.auxiliaryAudioHeaders.ifEmpty { opt.headers },
                                cookies = opt.cookies
                            )
                        )
                    }
                } else if (!opt.isAudioOnly && !opt.isHls && opt.downloadUrl.contains("googlevideo.com", true)) {
                    candidates.add(
                        HighSpeedDownloadEngine.RefreshedStreamUrl(
                            url = opt.downloadUrl,
                            userAgent = opt.userAgent,
                            referer = opt.referer,
                            headers = opt.headers,
                            cookies = opt.cookies
                        )
                    )
                }
            }
            val exactMatched = candidates.filter { cand ->
                val cItag = extractItag(cand.url)
                val cClen = extractClen(cand.url)
                val itagOk = !targetItag.isNullOrBlank() && cItag == targetItag
                val clenOk = expectedClen > 0L && cClen == expectedClen
                (itagOk && (expectedClen <= 0L || cClen <= 0L || cClen == expectedClen)) ||
                    (clenOk && (targetItag.isNullOrBlank() || cItag.isNullOrBlank() || cItag == targetItag))
            }.distinctBy { it.url }

            val ordered = if (exactMatched.isNotEmpty()) {
                exactMatched
            } else if (!isAudioTrack && wantedHeight > 0 && expectedClen > 0L) {
                candidates.filter { extractClen(it.url) == expectedClen }.distinctBy { it.url }
            } else {
                emptyList()
            }
            for (cand in ordered) {
                if (probeAtOffset(cand.url, cand.userAgent, cand.referer, cand.headers, cand.cookies)) {
                    return cand
                }
            }
            return null
        }

        // Sweep 1: rotate across alternate clients first, then allow fresh same-client session tokens
        val sweepExcluded = if (failedClients.isNotEmpty()) listOf(failedClients, emptySet()) else listOf(emptySet())
        for (excluded in sweepExcluded) {
            val (fresh, _) = resolveYoutubeHybridWithDiagnostic(
                context = context,
                cleanUrl = cleanUrl,
                videoId = videoId,
                hasReachableMediaOption = { it.videos.any { v -> v.options.isNotEmpty() } },
                onStatus = {},
                excludedClients = excluded,
                skipMidStreamProbe = true
            )
            // First search ALL raw candidates discovered across every responding client (even codecs not picked as top UI option!)
            val rawFresh = cachedCandidatesByVideoId[videoId]?.second?.toList().orEmpty()
            if (rawFresh.isNotEmpty()) {
                pickFromRawCandidates(rawFresh, "", "", "")?.let { return it }
            }
            val opts = fresh?.videos?.firstOrNull()?.options.orEmpty()
            pickMatchingCandidate(opts)?.let { return it }
        }
        return null
    }

    /**
     * Probes real payload bytes (4 KiB) past 1 MiB AND past 8.5 MiB on googlevideo.com streams using
     * IPv4-aware BitChordHttp + exact client headers so any PO-token 403 cutoff is rejected cleanly
     * during extraction without falsely discarding valid 4K/1440p DASH sources.
     */
    private fun passesYoutubeMidStreamCheck(source: ResolvedVideoSource): Boolean {
        val topOpt = source.videos.firstOrNull()?.options?.firstOrNull { !it.isAudioOnly && !it.isHls }
            ?: return true
        val url = topOpt.downloadUrl.trim()
        if (!url.contains("googlevideo.com", ignoreCase = true)) return true
        val estVideoSize = if (topOpt.fileSizeBytes > 0L && topOpt.auxiliaryAudioSizeBytes > 0L) {
            (topOpt.fileSizeBytes - topOpt.auxiliaryAudioSizeBytes).coerceAtLeast(0L)
        } else {
            topOpt.fileSizeBytes
        }

        val probeOffsets = buildList {
            if (estVideoSize <= 0L || estVideoSize > 2L * 1024L * 1024L) {
                add(1024L * 1024L) // 1 MiB boundary
            }
            if (estVideoSize > 11L * 1024L * 1024L) {
                add(8_912_896L) // 8.5 MiB boundary (catches 6-9 MB PO-token cutoffs!)
            } else if (estVideoSize > 5L * 1024L * 1024L) {
                add((estVideoSize * 6L) / 10L)
            }
        }
        if (probeOffsets.isEmpty()) return true

        val mergedHeaders = LinkedHashMap<String, String>().apply {
            putAll(BitChordPlayerClient.forStreamUrl(url).mediaHeaders())
            if (topOpt.userAgent.isNotBlank() && !topOpt.userAgent.contains("Mozilla/5.0 (Windows", true)) {
                put("User-Agent", topOpt.userAgent)
            }
            if (topOpt.referer.isNotBlank()) put("Referer", topOpt.referer)
            topOpt.headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) put(k, v) }
        }

        fun probeAtOffset(offset: Long): Int {
            val end = offset + 4_095L
            val builder = Request.Builder()
                .url(url)
                .header("Range", "bytes=$offset-$end")
            mergedHeaders.forEach { (k, v) -> builder.header(k, v) }
            if (topOpt.cookies.isNotBlank()) builder.header("Cookie", topOpt.cookies)
            return try {
                youtubeProbeClient.newCall(builder.build()).execute().use { resp ->
                    val code = resp.code
                    if (code !in 200..299 && code != 416) return@use code
                    val ct = resp.header("Content-Type").orEmpty()
                    if (HighSpeedDownloadEngine.isRejectedNonMediaMime(ct)) return@use 403
                    val bodyOk = resp.body?.source()?.request(512L) == true
                    if (bodyOk) 200 else 599
                }
            } catch (_: Throwable) {
                599
            }
        }

        var ipv4TrialKey: String? = null
        try {
            for (offset in probeOffsets) {
                var status = probeAtOffset(offset)
                if ((status == 403 || status == 599) && !YouTubeAddressFamily.ipv4Only() && ipv4TrialKey == null) {
                    ipv4TrialKey = YouTubeAddressFamily.beginTrial()
                    if (ipv4TrialKey != null) {
                        status = probeAtOffset(offset)
                        YouTubeAddressFamily.endTrial(ipv4TrialKey, played = status == 200)
                        ipv4TrialKey = null
                    }
                }
                if (status != 200 && status != 206) {
                    return false
                }
            }
            return true
        } finally {
            ipv4TrialKey?.let { YouTubeAddressFamily.endTrial(it, played = false) }
        }
    }

    internal suspend fun resolveWatchPageOnly(
        context: Context,
        videoId: String
    ): ResolvedVideoSource? {
        val cleanUrl = "https://www.youtube.com/watch?v=$videoId"
        val ytCookies = HiddenWebViewHost.getCookiesForUrl("https://www.youtube.com/")
        val watchHtml = withTimeoutOrNull(5_500L) {
            withContext(Dispatchers.IO) {
                runCatching {
                    HighSpeedDownloadEngine.fetchTextFast(
                        urlStr = "https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1",
                        userAgent = DESKTOP_UA,
                        cookies = ytCookies,
                        connectTimeoutMs = 4_500,
                        readTimeoutMs = 5_500
                    )
                }.getOrNull()
            }
        } ?: return null
        if (watchHtml.isBlank()) return null
        val playerJson = extractBalancedJsonObject(watchHtml, "ytInitialPlayerResponse") ?: return null
        val (resolved, _) = parsePlayerJsonWithOptionalDecipher(
            context = context,
            videoId = videoId,
            playerJson = playerJson,
            watchHtml = watchHtml,
            sourceUrl = cleanUrl,
            streamReferer = "https://www.youtube.com/",
            userAgent = DESKTOP_UA,
            cookies = ytCookies
        )
        return resolved
    }

    private suspend fun executeKillableYtdlpJson(
        req: YoutubeDLRequest,
        timeoutMs: Long = 14_000L
    ): JsonObject? = withContext(Dispatchers.IO) {
        val processId = "kuro_ytinfo_${UUID.randomUUID()}"
        activeYtdlpProcessIds.add(processId)
        val timedOut = AtomicBoolean(false)
        val startedMono = System.nanoTime()
        val watchdog = Thread {
            while (!Thread.currentThread().isInterrupted) {
                val elapsedMs = (System.nanoTime() - startedMono) / 1_000_000L
                if (elapsedMs >= timeoutMs) {
                    timedOut.set(true)
                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                    break
                }
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }.apply { isDaemon = true; start() }

        try {
            val outText = runCatching {
                YoutubeDL.getInstance().execute(req, processId) { _, _, _ -> }.out?.trim().orEmpty()
            }.getOrNull()
            if (timedOut.get() || outText.isNullOrBlank()) return@withContext null
            val jsonLine = outText.lineSequence().lastOrNull { it.trimStart().startsWith("{") } ?: outText
            runCatching { json.parseToJsonElement(jsonLine).asObj() }.getOrNull()
        } finally {
            watchdog.interrupt()
            activeYtdlpProcessIds.remove(processId)
        }
    }

    private suspend fun resolveWithYtdlpInfo(
        context: Context,
        cleanUrl: String,
        ytCookies: String,
        poBundle: YoutubePoBundle? = null,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        if (!ensureYtdlpInitialized(context)) return null
        val attempts = buildList {
            add(Triple("tv,android_vr,ios", false, false))
            add(Triple("android_vr,mweb,web_safari", false, false))
            add(Triple("", false, true))
            if (ytCookies.isNotBlank()) {
                add(Triple("tv,web_safari,mweb", true, false))
            }
        }
        for ((idx, spec) in attempts.withIndex()) {
            val (playerClients, useCookies, tryUpdateFirst) = spec
            if (tryUpdateFirst) {
                onStatus("Actualizando motor YouTube (yt-dlp)…")
                ensureYtdlpUpdated(context, forceNightly = true)
            } else {
                onStatus(if (idx == 0) "Extrayendo con motor avanzado (yt-dlp)…" else "Probando estrategia alternativa YouTube…")
            }
            val cookieFile = if (useCookies) writeNetscapeCookiesTempFile(context, ytCookies, ".youtube.com") else null
            try {
                val req = YoutubeDLRequest(cleanUrl).apply {
                    addOption("--dump-single-json")
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--no-update")
                    addOption("--force-ipv4")
                    addOption("--socket-timeout", "10")
                    val extArgs = buildYoutubeExtractorArgs(playerClients, poBundle)
                    if (!extArgs.isNullOrBlank()) {
                        addOption("--extractor-args", extArgs)
                    }
                    if (cookieFile != null) addOption("--cookies", cookieFile.absolutePath)
                }
                val root = executeKillableYtdlpJson(req, timeoutMs = 16_000L)
                if (root != null) {
                    val mapped = mapYtdlpDumpJsonToResolved(
                        root = root,
                        sourceUrl = cleanUrl,
                        cookies = if (useCookies) ytCookies else "",
                        preferYtdlpDownload = false
                    )
                    if (mapped != null) return mapped
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Try next strategy
            } finally {
                runCatching { cookieFile?.delete() }
            }
        }
        return null
    }

    internal fun mapYtdlpDumpJsonToResolved(
        root: JsonObject,
        sourceUrl: String,
        cookies: String,
        preferYtdlpDownload: Boolean = true
    ): ResolvedVideoSource? {
        val rawFormats = root["formats"].asArr().orEmpty()
        val directUrl = root.str("url").trim()
        val manifestUrl = root.str("manifest_url").trim()
        if (rawFormats.isEmpty() && !directUrl.startsWith("http") && !manifestUrl.startsWith("http")) {
            return null
        }

        val candidates = ArrayList<StreamCandidate>(rawFormats.size + 1)
        for ((idx, el) in rawFormats.withIndex()) {
            val fmt = el.asObj() ?: continue
            val dlUrl = fmt.str("url").trim()
            if (!dlUrl.startsWith("http")) continue
            val vcodec = fmt.str("vcodec").trim().lowercase(Locale.ROOT)
            val acodec = fmt.str("acodec").trim().lowercase(Locale.ROOT)
            val ext = fmt.str("ext").trim().lowercase(Locale.ROOT)
            val hasVideo = vcodec.isNotBlank() && vcodec != "none"
            val hasAudio = acodec.isNotBlank() && acodec != "none"
            if (!hasVideo && !hasAudio) continue
            val isM3u8 = dlUrl.contains(".m3u8", ignoreCase = true) || ext == "m3u8"
            if (isM3u8 && !hasVideo) continue
            val mime = when {
                isM3u8 -> "application/x-mpegURL"
                !hasVideo && ext == "webm" -> "audio/webm"
                !hasVideo -> "audio/mp4"
                ext == "webm" -> "video/webm"
                else -> "video/mp4"
            }
            val size = fmt.longVal("filesize", -1L).takeIf { it > 0L }
                ?: fmt.longVal("filesize_approx", -1L)
            val height = fmt.intVal("height", 0)
            val qLabel = fmt.str("format_note").takeIf { it.isNotBlank() }
                ?: if (height > 0) "${height}p" else if (!hasVideo) "Audio" else "Video"
            val fmtHeaders = fmt["http_headers"].asObj()?.entries?.mapNotNull { (k, v) ->
                val sv = runCatching { v.jsonPrimitive.contentOrNull }.getOrNull()
                if (!sv.isNullOrBlank()) k to sv else null
            }?.toMap().orEmpty()
            val tbr = fmt.intVal("tbr", 0)
            val abr = fmt.intVal("abr", 0)
            val fmtId = fmt.str("format_id")
            candidates.add(
                StreamCandidate(
                    id = fmtId.ifBlank { "yt_$idx" },
                    url = dlUrl,
                    mimeType = mime,
                    codecs = listOf(vcodec, acodec).filter { it.isNotBlank() && it != "none" }.joinToString(","),
                    width = fmt.intVal("width", 0),
                    height = height,
                    fps = fmt.intVal("fps", 30),
                    bitrate = if (tbr > 0) tbr * 1000 else abr * 1000,
                    contentLength = size,
                    qualityLabel = qLabel,
                    isMuxed = hasVideo && hasAudio,
                    isVideo = hasVideo,
                    isAudio = hasAudio,
                    headers = fmtHeaders,
                    formatId = fmtId
                )
            )
        }

        val rootHeaders = root["http_headers"].asObj()
        val defaultUa = rootHeaders?.entries
            ?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.let { runCatching { it.value.jsonPrimitive.contentOrNull }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: DESKTOP_UA

        val options = buildCombinedYoutubeOptions(
            candidates = candidates,
            hlsManifestUrl = manifestUrl,
            sourceUrl = sourceUrl,
            streamReferer = if (cookies.isBlank()) "" else sourceUrl,
            userAgent = defaultUa,
            cookies = cookies,
            ytdlpSourceUrl = sourceUrl,
            preferYtdlpDownload = preferYtdlpDownload
        )
        if (options.isEmpty()) return null

        val title = root.str("title").trim().ifBlank { "Vídeo de YouTube" }.take(120)
        val dur = root.longVal("duration", 0L)
        val durationText = if (dur > 0L) formatDurationSec(dur) else ""
        val thumb = root.str("thumbnail").trim()

        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "YouTube",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "yt_ytdlp_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durationText,
                    options = options
                )
            ),
            serviceUsed = "YouTube Hybrid (yt-dlp)"
        )
    }

    internal fun mapYtdlpVideoInfoToResolved(
        info: VideoInfo,
        sourceUrl: String,
        cookies: String,
        preferYtdlpDownload: Boolean = false
    ): ResolvedVideoSource? {
        val rawFormats = info.formats.orEmpty()
        if (rawFormats.isEmpty() && info.url.isNullOrBlank() && info.manifestUrl.isNullOrBlank()) {
            return null
        }
        val candidates = ArrayList<StreamCandidate>(rawFormats.size)
        for ((idx, fmt) in rawFormats.withIndex()) {
            val dlUrl = fmt.url?.trim().orEmpty()
            if (!dlUrl.startsWith("http")) continue
            val vcodec = fmt.vcodec?.trim().orEmpty().lowercase(Locale.ROOT)
            val acodec = fmt.acodec?.trim().orEmpty().lowercase(Locale.ROOT)
            val ext = fmt.ext?.trim().orEmpty().lowercase(Locale.ROOT)
            val hasVideo = vcodec.isNotBlank() && vcodec != "none"
            val hasAudio = acodec.isNotBlank() && acodec != "none"
            if (!hasVideo && !hasAudio) continue
            val isM3u8 = dlUrl.contains(".m3u8", ignoreCase = true) || ext == "m3u8"
            if (isM3u8 && !hasVideo) continue
            val mime = when {
                isM3u8 -> "application/x-mpegURL"
                !hasVideo && ext == "webm" -> "audio/webm"
                !hasVideo -> "audio/mp4"
                ext == "webm" -> "video/webm"
                else -> "video/mp4"
            }
            val size = when {
                fmt.fileSize > 0L -> fmt.fileSize
                fmt.fileSizeApproximate > 0L -> fmt.fileSizeApproximate
                else -> -1L
            }
            val qLabel = fmt.formatNote?.takeIf { it.isNotBlank() }
                ?: if (fmt.height > 0) "${fmt.height}p" else if (!hasVideo) "Audio" else "Video"
            candidates.add(
                StreamCandidate(
                    id = fmt.formatId?.ifBlank { "yt_$idx" } ?: "yt_$idx",
                    url = dlUrl,
                    mimeType = mime,
                    codecs = listOf(vcodec, acodec).filter { it.isNotBlank() && it != "none" }.joinToString(","),
                    width = fmt.width,
                    height = fmt.height,
                    fps = fmt.fps,
                    bitrate = if (fmt.tbr > 0) fmt.tbr * 1000 else fmt.abr * 1000,
                    contentLength = size,
                    qualityLabel = qLabel,
                    isMuxed = hasVideo && hasAudio,
                    isVideo = hasVideo,
                    isAudio = hasAudio,
                    headers = fmt.httpHeaders.orEmpty(),
                    formatId = fmt.formatId.orEmpty()
                )
            )
        }

        val defaultUa = info.httpHeaders?.entries
            ?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DESKTOP_UA

        val options = buildCombinedYoutubeOptions(
            candidates = candidates,
            hlsManifestUrl = info.manifestUrl?.trim().orEmpty(),
            sourceUrl = sourceUrl,
            streamReferer = if (cookies.isBlank()) "" else sourceUrl,
            userAgent = defaultUa,
            cookies = cookies,
            ytdlpSourceUrl = sourceUrl,
            preferYtdlpDownload = preferYtdlpDownload
        )
        if (options.isEmpty()) return null

        val title = info.title?.trim().orEmpty().ifBlank { "Vídeo de YouTube" }.take(120)
        val durationText = if (info.duration > 0) formatDurationSec(info.duration.toLong()) else ""
        val thumb = info.thumbnail.orEmpty()

        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "YouTube",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "yt_ytdlp_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durationText,
                    options = options
                )
            ),
            serviceUsed = "YouTube Hybrid (yt-dlp)"
        )
    }

    /**
     * Parses `streamingData` (both muxed `formats` and adaptive DASH `adaptiveFormats`) into
     * 4K/1440p/1080p/720p/480p/360p MP4+Audio options + standalone Audio-only tracks.
     */
    fun parseYoutubeStreamingDataToSource(
        root: JsonObject,
        sourceUrl: String,
        userAgent: String,
        cookies: String = "",
        decipheredUrls: Map<String, String> = emptyMap(),
        serviceUsedLabel: String = "Extractor YouTube directo",
        streamReferer: String = sourceUrl,
        poToken: String? = null
    ): ResolvedVideoSource? {
        val streaming = root["streamingData"].asObj() ?: return null
        val details = root["videoDetails"].asObj()
        val title = details.str("title").ifBlank { "Vídeo de YouTube" }
        val durationSec = details.longVal("lengthSeconds", 0L)
        val durationText = if (durationSec > 0L) formatDurationSec(durationSec) else ""
        val thumb = details?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.str("url").orEmpty()

        val cleanPot = poToken?.trim()?.takeIf { it.isNotBlank() }
        val candidates = ArrayList<StreamCandidate>()
        fun absorb(arr: JsonArray?, muxed: Boolean) {
            if (arr == null) return
            for ((idx, el) in arr.withIndex()) {
                val f = el.asObj() ?: continue
                val itag = f.intVal("itag", idx).toString()
                val cipherKey = f.str("signatureCipher").ifBlank { f.str("cipher") }
                val rawUrl = f.str("url").trim().ifBlank {
                    decipheredUrls[cipherKey].orEmpty()
                }
                val baseResolvedUrl = decipheredUrls[rawUrl]?.takeIf { it.startsWith("http") } ?: rawUrl
                if (!baseResolvedUrl.startsWith("http")) continue
                val resolvedUrl = if (cleanPot != null &&
                    baseResolvedUrl.contains("googlevideo.com", ignoreCase = true) &&
                    !baseResolvedUrl.contains("pot=", ignoreCase = true)
                ) {
                    val sep = if (baseResolvedUrl.contains('?')) '&' else '?'
                    "$baseResolvedUrl${sep}pot=${URLEncoder.encode(cleanPot, "UTF-8")}"
                } else {
                    baseResolvedUrl
                }
                val clientHdrs = BitChordPlayerClient.forStreamUrl(resolvedUrl).mediaHeaders()

                val mimeFull = f.str("mimeType", "video/mp4")
                val mime = mimeFull.substringBefore(';').trim().ifBlank { "video/mp4" }
                val codecs = Regex("""codecs\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(mimeFull)?.groupValues?.getOrNull(1).orEmpty()
                val isAudio = mime.startsWith("audio/", ignoreCase = true)
                val isVideo = mime.startsWith("video/", ignoreCase = true)
                val height = f.intVal("height", 0)
                val width = f.intVal("width", 0)
                val fps = f.intVal("fps", 30)
                val qLabel = f.str("qualityLabel").ifBlank {
                    if (isAudio) "Audio" else if (height > 0) "${height}p" else "SD"
                }
                candidates.add(
                    StreamCandidate(
                        id = "${if (muxed) "m" else "a"}_${itag}_$idx",
                        url = resolvedUrl,
                        mimeType = mime,
                        codecs = codecs,
                        width = width,
                        height = height,
                        fps = fps,
                        bitrate = f.intVal("bitrate", 0),
                        contentLength = f.longVal("contentLength", -1L),
                        qualityLabel = qLabel,
                        isMuxed = muxed,
                        isVideo = isVideo,
                        isAudio = isAudio || muxed,
                        headers = clientHdrs,
                        formatId = itag
                    )
                )
            }
        }

        absorb(streaming["formats"].asArr(), muxed = true)
        absorb(streaming["adaptiveFormats"].asArr(), muxed = false)

        OnlineVideoDownloaderService.extractYoutubeVideoId(sourceUrl)?.let { vid ->
            cacheCandidatesForVideo(vid, candidates)
        }

        val hlsManifest = streaming.str("hlsManifestUrl").trim()
        val options = buildCombinedYoutubeOptions(
            candidates = candidates,
            hlsManifestUrl = hlsManifest,
            sourceUrl = sourceUrl,
            streamReferer = streamReferer,
            userAgent = userAgent,
            cookies = cookies,
            ytdlpSourceUrl = sourceUrl,
            preferYtdlpDownload = false
        )
        if (options.isEmpty()) return null

        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title.take(120),
            platform = "YouTube",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "yt_item_0",
                    title = title.take(120),
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durationText,
                    options = options
                )
            ),
            serviceUsed = serviceUsedLabel
        )
    }

    internal fun buildCombinedYoutubeOptions(
        candidates: List<StreamCandidate>,
        hlsManifestUrl: String,
        sourceUrl: String,
        userAgent: String,
        cookies: String,
        ytdlpSourceUrl: String,
        preferYtdlpDownload: Boolean,
        streamReferer: String = sourceUrl
    ): List<VideoQualityOption> {
        val scored = mutableListOf<Pair<Int, VideoQualityOption>>()
        val seenKeys = hashSetOf<String>()

        // Pick best audio candidates: best AAC/M4A for zero-reencode MP4 muxing, plus best Opus/WebM
        val audioOnly = candidates.filter { it.isAudio && !it.isVideo && it.url.startsWith("http") }
        val bestMp4Audio = audioOnly
            .filter { it.mimeType.contains("mp4", true) || it.codecs.contains("mp4a", true) }
            .maxByOrNull { it.bitrate }
        val bestAnyAudio = bestMp4Audio ?: audioOnly.maxByOrNull { it.bitrate }
        val bestWebmAudio = audioOnly
            .filter { it.mimeType.contains("webm", true) }
            .maxByOrNull { it.bitrate }

        // 1. Standalone muxed direct formats (e.g. 360p/720p progressive MP4)
        for (c in candidates.filter { it.isMuxed && it.isVideo }) {
            if (!seenKeys.add("mux:${c.url}")) continue
            val ext = if (c.mimeType.contains("webm", true)) "webm" else "mp4"
            val qLabel = c.qualityLabel.ifBlank { if (c.height > 0) "${c.height}p" else "SD" }
            val resText = if (c.width > 0 && c.height > 0) "${c.width}x${c.height}" else ""
            scored.add(
                (2000 + c.height * 10) to VideoQualityOption(
                    id = "yt_mux_${c.id}",
                    label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                    qualityLabel = qLabel,
                    resolutionText = resText,
                    ext = ext,
                    mimeType = c.mimeType,
                    downloadUrl = c.url,
                    referer = streamReferer,
                    userAgent = userAgent,
                    cookies = cookies,
                    headers = c.headers,
                    fileSizeBytes = c.contentLength,
                    ytdlpSourceUrl = ytdlpSourceUrl,
                    ytdlpFormatSelector = c.formatId,
                    preferYtdlpDownload = preferYtdlpDownload
                )
            )
        }

        // 2. Adaptive DASH Video + Audio pairs (1080p, 1440p, 4K 2160p, 720p, 480p, 360p)
        val adaptiveVideos = candidates.filter { !it.isMuxed && it.isVideo && !it.isAudio && it.height >= 240 }
        val groupedByHeight = adaptiveVideos.groupBy { it.height }
        for ((height, listAtHeight) in groupedByHeight) {
            // Prefer H.264/AVC MP4 first for ultra-fast native MediaMuxer without re-encoding;
            // fall back to VP9/AV1 if higher bitrate/only codec at 1440p/4K
            val chosenVideo = listAtHeight
                .sortedWith(
                    compareByDescending<StreamCandidate> {
                        val isAvc = it.codecs.contains("avc1", true) || it.codecs.contains("h264", true)
                        val isMp4 = it.mimeType.contains("mp4", true)
                        when {
                            isMp4 && isAvc -> 3
                            isMp4 -> 2
                            else -> 1
                        }
                    }.thenByDescending { it.fps >= 50 }
                        .thenByDescending { it.bitrate }
                )
                .firstOrNull() ?: continue

            val pairedAudio = if (chosenVideo.mimeType.contains("mp4", true)) {
                bestMp4Audio ?: bestAnyAudio
            } else {
                bestWebmAudio ?: bestAnyAudio
            } ?: continue

            val pairKey = "dash:${height}:${chosenVideo.url}"
            if (!seenKeys.add(pairKey)) continue

            val combinedBytes = if (chosenVideo.contentLength > 0L && pairedAudio.contentLength > 0L) {
                chosenVideo.contentLength + pairedAudio.contentLength
            } else {
                chosenVideo.contentLength
            }
            val heightBadge = when {
                height >= 2160 -> "4K 2160p"
                height >= 1440 -> "1440p QHD"
                height >= 1080 -> "1080p HD"
                else -> "${height}p"
            }
            val fpsSuffix = if (chosenVideo.fps >= 50) " ${chosenVideo.fps}fps" else ""
            val resText = if (chosenVideo.width > 0) "${chosenVideo.width}x$height" else ""
            val fmtSelector = when {
                height > 0 ->
                    "bestvideo[height<=${height}][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=${height}]+bestaudio/best[height<=${height}]/best"
                chosenVideo.formatId.isNotBlank() && pairedAudio.formatId.isNotBlank() ->
                    "${chosenVideo.formatId}+${pairedAudio.formatId}/best"
                else -> ""
            }

            scored.add(
                (5000 + height * 10 + if (chosenVideo.mimeType.contains("mp4", true)) 5 else 0) to VideoQualityOption(
                    id = "yt_dash_${height}_${chosenVideo.id}",
                    label = "$heightBadge$fpsSuffix · MP4 (DASH)",
                    qualityLabel = heightBadge,
                    resolutionText = resText,
                    ext = "mp4",
                    mimeType = "video/mp4",
                    downloadUrl = chosenVideo.url,
                    referer = streamReferer,
                    userAgent = userAgent,
                    cookies = cookies,
                    headers = chosenVideo.headers,
                    fileSizeBytes = combinedBytes,
                    auxiliaryAudioUrl = pairedAudio.url,
                    auxiliaryAudioMimeType = pairedAudio.mimeType,
                    auxiliaryAudioHeaders = pairedAudio.headers,
                    auxiliaryAudioSizeBytes = pairedAudio.contentLength,
                    ytdlpSourceUrl = ytdlpSourceUrl,
                    ytdlpFormatSelector = fmtSelector,
                    preferYtdlpDownload = preferYtdlpDownload
                )
            )
        }

        // 3. HLS Manifest fallback
        if (hlsManifestUrl.startsWith("http") && seenKeys.add("hls:$hlsManifestUrl")) {
            scored.add(
                1500 to VideoQualityOption(
                    id = "yt_hls_0",
                    label = "HD · HLS",
                    qualityLabel = "HD HLS",
                    ext = "mp4",
                    mimeType = "application/x-mpegURL",
                    downloadUrl = hlsManifestUrl,
                    referer = streamReferer,
                    userAgent = userAgent,
                    cookies = cookies,
                    isHls = true,
                    ytdlpSourceUrl = ytdlpSourceUrl
                )
            )
        }

        // 4. Standalone Audio-only options (best M4A and best WebM/Opus)
        listOfNotNull(bestMp4Audio, bestWebmAudio?.takeIf { it.url != bestMp4Audio?.url })
            .ifEmpty { listOfNotNull(bestAnyAudio) }
            .forEachIndexed { idx, aud ->
                if (!seenKeys.add("aud:${aud.url}")) return@forEachIndexed
                val audioExt = if (aud.mimeType.contains("webm", true)) "webm" else "m4a"
                val kbps = aud.bitrate / 1000
                val lbl = if (kbps > 0) "Audio ${kbps}kbps · ${audioExt.uppercase(Locale.ROOT)}"
                else "Solo Audio · ${audioExt.uppercase(Locale.ROOT)}"
                scored.add(
                    (50 - idx) to VideoQualityOption(
                        id = "yt_aud_${idx}_${aud.id}",
                        label = lbl,
                        qualityLabel = "Audio",
                        ext = audioExt,
                        mimeType = aud.mimeType,
                        downloadUrl = aud.url,
                        referer = streamReferer,
                        userAgent = userAgent,
                        cookies = cookies,
                        headers = aud.headers,
                        fileSizeBytes = aud.contentLength,
                        isAudioOnly = true,
                        ytdlpSourceUrl = ytdlpSourceUrl,
                        ytdlpFormatSelector = aud.formatId,
                        preferYtdlpDownload = preferYtdlpDownload
                    )
                )
            }

        return scored.sortedByDescending { it.first }.map { it.second }
    }

    /**
     * Downloads & muxes a YouTube video using lazy-initialized yt-dlp + FFmpeg (`youtubedl-android`).
     * Automatically updates yt-dlp if outdated and rotates player_client strategies (android_vr, tv,
     * web_safari) without WebView cookie poisoning to prevent YouTube SABR & HTTP 403 failures.
     */
    suspend fun downloadWithYtdlp(
        context: Context,
        videoUrl: String,
        formatSelector: String,
        destFile: File,
        isAudioOnly: Boolean,
        isCancelled: () -> Boolean,
        onProgress: (YtdlpProgressUpdate) -> Unit,
        audioOutputFormat: String? = null
    ): FastDownloadResult {
        onProgress(YtdlpProgressUpdate(percent = null, stageText = "Iniciando motor de descarga…"))
        runCatching { BitChordStreamResolver.installEarly(context.applicationContext) }
        if (!ensureYtdlpInitialized(context)) {
            throw IOException("No se pudo inicializar el motor yt-dlp en este dispositivo.")
        }
        val isYoutube = videoUrl.contains("youtube.com", ignoreCase = true) ||
            videoUrl.contains("youtu.be", ignoreCase = true)
        val youtubeVideoId = if (isYoutube) OnlineVideoDownloaderService.extractYoutubeVideoId(videoUrl).orEmpty() else ""
        val ytPoBundle = if (isYoutube && youtubeVideoId.isNotBlank()) {
            val cached = poBundleCache[youtubeVideoId]?.takeIf {
                System.currentTimeMillis() - it.first <= PO_CACHE_TTL_MS
            }?.second
            cached ?: resolvePoTokenAndVisitor(context, youtubeVideoId, timeoutMs = 2_800L)
        } else null
        val platformLabel = DynamicWebSearchVideoDownloader.recognizePlatform(videoUrl).label
        val cookieDomain = UniversalVideoExtractorEngine.cookieDomainForUrl(videoUrl)
        val siteCookies = if (isYoutube) {
            HiddenWebViewHost.getCookiesForUrl("https://www.youtube.com/")
        } else {
            HiddenWebViewHost.getCookiesForUrl(videoUrl).ifBlank {
                HiddenWebViewHost.getCookiesForUrl("https://${cookieDomain.removePrefix(".")}/")
            }
        }
        val outDir = (destFile.parentFile ?: context.cacheDir).apply { mkdirs() }
        val baseStamp = "ytdlp_${System.currentTimeMillis()}"
        val outTemplate = File(outDir, "$baseStamp.%(ext)s").absolutePath
        val cleanAudioFmt = audioOutputFormat?.trim()?.lowercase(Locale.ROOT)?.takeIf { isAudioOnly && it.isNotBlank() }
        val wantedExt = when {
            !isAudioOnly -> "mp4"
            cleanAudioFmt == "mp3" -> "mp3"
            cleanAudioFmt == "opus" || cleanAudioFmt == "webm" -> "webm"
            else -> "m4a"
        }

        val relaxedFormat = when {
            !isAudioOnly -> "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
            cleanAudioFmt == "mp3" -> "bestaudio/best"
            cleanAudioFmt == "opus" || cleanAudioFmt == "webm" -> "bestaudio[ext=webm]/bestaudio/best"
            else -> "bestaudio[ext=m4a]/bestaudio/best"
        }
        val primaryFormat = when {
            formatSelector.isBlank() -> relaxedFormat
            isYoutube && !isAudioOnly && !formatSelector.contains("bestvideo") ->
                "${formatSelector.removeSuffix("/best")}/$relaxedFormat"
            formatSelector.endsWith("/best") && !isAudioOnly ->
                "${formatSelector.removeSuffix("/best")}/bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
            else -> formatSelector
        }

        val universalFinalFormat = if (isAudioOnly) relaxedFormat else "best[ext=mp4]/best"
        val attempts = if (isYoutube) {
            buildList {
                add(YtdlpAttempt("tv,android_vr,ios", useCookies = false, primaryFormat, clearCache = false, tryNightlyUpdateFirst = false, httpChunkSize = null))
                add(YtdlpAttempt("android_vr,mweb,web_safari", useCookies = false, relaxedFormat, clearCache = false, tryNightlyUpdateFirst = false, httpChunkSize = "2M"))
                add(YtdlpAttempt("", useCookies = false, primaryFormat, clearCache = true, tryNightlyUpdateFirst = true, httpChunkSize = "2M"))
                add(YtdlpAttempt("ios,android_vr,tv", useCookies = false, universalFinalFormat, clearCache = true, tryNightlyUpdateFirst = false, httpChunkSize = "1M"))
                if (siteCookies.isNotBlank()) {
                    add(YtdlpAttempt("tv,web_safari,mweb", useCookies = true, relaxedFormat, clearCache = true, tryNightlyUpdateFirst = false, httpChunkSize = "2M"))
                }
            }
        } else {
            buildList {
                add(YtdlpAttempt("", useCookies = siteCookies.isNotBlank(), primaryFormat, clearCache = false, tryNightlyUpdateFirst = false))
                if (siteCookies.isNotBlank()) {
                    add(YtdlpAttempt("", useCookies = false, relaxedFormat, clearCache = false, tryNightlyUpdateFirst = false))
                }
                add(YtdlpAttempt("", useCookies = siteCookies.isNotBlank(), universalFinalFormat, clearCache = true, tryNightlyUpdateFirst = true))
                add(YtdlpAttempt("", useCookies = false, "best", clearCache = true, tryNightlyUpdateFirst = false))
            }
        }

        var lastError: Throwable? = null
        try {
            for ((idx, attempt) in attempts.withIndex()) {
                if (isCancelled()) throw CancellationException("Descarga cancelada")
                if (attempt.tryNightlyUpdateFirst) {
                    onProgress(YtdlpProgressUpdate(percent = null, stageText = "Actualizando extractor $platformLabel…"))
                    ensureYtdlpUpdated(context, forceNightly = isYoutube)
                }

                // Clean leftover partials from any previous failed attempt
                runCatching {
                    outDir.listFiles()?.filter { it.name.startsWith(baseStamp) && it != destFile }?.forEach { it.delete() }
                }

                val cookieFile = if (attempt.useCookies && siteCookies.isNotBlank()) {
                    writeNetscapeCookiesTempFile(context, siteCookies, cookieDomain)
                } else null
                val processId = "kuro_yt_${UUID.randomUUID()}"
                activeYtdlpProcessIds.add(processId)

                try {
                    onProgress(
                        YtdlpProgressUpdate(
                            percent = null,
                            stageText = if (idx == 0) "Conectando con $platformLabel…" else "Reintentando estrategia alternativa…"
                        )
                    )
                    var lastKnownTotalBytes = -1L
                    var lastKnownPct: Float? = null
                    var lastSeenBytes = 0L
                    val lastCallbackMono = AtomicLong(System.nanoTime())
                    val lastProgressMono = AtomicLong(System.nanoTime())
                    val sawRealProgress = AtomicBoolean(false)
                    val isPostProcessingActive = AtomicBoolean(false)
                    val stalledReason = java.util.concurrent.atomic.AtomicReference<String?>(null)
                    val initialNoProgressTimeoutMs = if (isYoutube) 18_000L else 22_000L
                    val midDownloadStallTimeoutMs = 60_000L
                    val postProcessTimeoutMs = 180_000L
                    val attemptStartedMono = System.nanoTime()
                    withContext(Dispatchers.IO) {
                        val req = YoutubeDLRequest(videoUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-update")
                            addOption("--no-warnings")
                            addOption("--no-mtime")
                            addOption("--no-color")
                            addOption("--progress")
                            addOption("--continue")
                            addOption("--geo-bypass")
                            addOption("--newline")
                            addOption("--force-ipv4")
                            addOption("--socket-timeout", "25")
                            addOption("--extractor-retries", "3")
                            addOption("--concurrent-fragments", if (isYoutube) "1" else if (idx == 0) "2" else "1")
                            addOption("--retries", "10")
                            addOption("--fragment-retries", "10")
                            addOption("--buffer-size", "16k")
                            if (!attempt.httpChunkSize.isNullOrBlank()) {
                                addOption("--http-chunk-size", attempt.httpChunkSize)
                            }
                            if (attempt.clearCache) {
                                addOption("--rm-cache-dir")
                            }
                            if (isYoutube) {
                                val extArgs = buildYoutubeExtractorArgs(attempt.playerClients, ytPoBundle)
                                if (!extArgs.isNullOrBlank()) {
                                    addOption("--extractor-args", extArgs)
                                }
                            } else if (attempt.playerClients.isNotBlank()) {
                                addOption("--extractor-args", "youtube:player_client=${attempt.playerClients}")
                            }
                            if (!isYoutube) {
                                addOption("--user-agent", DESKTOP_UA)
                                addOption("--referer", videoUrl)
                                addOption("--add-header", "Accept-Language:es-ES,es;q=0.9,en;q=0.8")
                            }
                            addOption("-f", attempt.formatExpr)
                            if (isAudioOnly && cleanAudioFmt == "mp3") {
                                addOption("-x")
                                addOption("--audio-format", "mp3")
                                addOption("--audio-quality", "0")
                            } else if (!isAudioOnly) {
                                addOption("--merge-output-format", "mp4")
                            }
                            if (cookieFile != null) {
                                addOption("--cookies", cookieFile.absolutePath)
                            }
                            addOption("-o", outTemplate)
                        }

                        var lastHeartbeatSec = 0L
                        val watchCancel = Thread {
                            while (!Thread.currentThread().isInterrupted) {
                                if (isCancelled()) {
                                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                    break
                                }
                                val nowNano = System.nanoTime()
                                val silenceMs = (nowNano - lastCallbackMono.get()) / 1_000_000L
                                val noProgressMs = (nowNano - lastProgressMono.get()) / 1_000_000L
                                val elapsedSec = (nowNano - attemptStartedMono) / 1_000_000_000L
                                if (!sawRealProgress.get() && silenceMs >= 1_800L && elapsedSec > lastHeartbeatSec && elapsedSec >= 2L) {
                                    lastHeartbeatSec = elapsedSec
                                    onProgress(
                                        YtdlpProgressUpdate(
                                            percent = null,
                                            stageText = if (idx == 0) "Preparando motor $platformLabel (${elapsedSec}s)…" else "Probando ruta alternativa ${idx + 1} (${elapsedSec}s)…"
                                        )
                                    )
                                }
                                if (!sawRealProgress.get() && noProgressMs > initialNoProgressTimeoutMs) {
                                    stalledReason.compareAndSet(null, "Sin progreso inicial en yt-dlp (timeout ${initialNoProgressTimeoutMs / 1000L}s)")
                                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                    break
                                }
                                if (sawRealProgress.get()) {
                                    val allowedIdleMs = if (isPostProcessingActive.get()) postProcessTimeoutMs else midDownloadStallTimeoutMs
                                    val allowedSilenceMs = if (isPostProcessingActive.get()) postProcessTimeoutMs else 75_000L
                                    if (noProgressMs > allowedIdleMs || silenceMs > allowedSilenceMs) {
                                        stalledReason.compareAndSet(null, "La descarga dejó de avanzar en yt-dlp")
                                        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                        break
                                    }
                                }
                                try {
                                    Thread.sleep(250L)
                                } catch (_: InterruptedException) {
                                    break
                                }
                            }
                        }.apply { isDaemon = true; start() }

                        try {
                            YoutubeDL.getInstance().execute(req, processId) { progress, etaSec, line ->
                                lastCallbackMono.set(System.nanoTime())
                                if (isCancelled()) {
                                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                } else {
                                    val parsed = parseYtdlpProgressLine(
                                        rawProgress = progress,
                                        etaSec = etaSec,
                                        rawLine = line,
                                        previousTotalBytes = lastKnownTotalBytes,
                                        previousPercent = lastKnownPct
                                    )
                                    if (parsed.totalBytes > 0L) lastKnownTotalBytes = parsed.totalBytes
                                    val pctAdvanced = parsed.percent != null && parsed.percent > 0f && parsed.percent != lastKnownPct
                                    val bytesAdvanced = parsed.downloadedBytes > lastSeenBytes
                                    val postProcessing = parsed.stageText.contains("Combinando") ||
                                        parsed.stageText.contains("Finalizando") ||
                                        parsed.stageText.contains("Extrayendo")
                                    if (postProcessing) {
                                        isPostProcessingActive.set(true)
                                    }
                                    if (pctAdvanced || bytesAdvanced || postProcessing) {
                                        sawRealProgress.set(true)
                                        lastProgressMono.set(System.nanoTime())
                                    }
                                    if (parsed.percent != null && parsed.percent > 0f) {
                                        lastKnownPct = parsed.percent
                                    }
                                    if (parsed.downloadedBytes > lastSeenBytes) {
                                        lastSeenBytes = parsed.downloadedBytes
                                    }
                                    onProgress(parsed)
                                }
                            }
                        } finally {
                            watchCancel.interrupt()
                        }
                        stalledReason.get()?.let { reason ->
                            if (!isCancelled()) throw IOException(reason)
                        }
                    }

                    if (isCancelled()) throw CancellationException("Descarga cancelada")
                    val produced = outDir.listFiles()
                        ?.firstOrNull { f ->
                            f.isFile && f.name.startsWith(baseStamp) && f.length() > 0L &&
                                !f.name.endsWith(".part") && !f.name.endsWith(".ytdl")
                        }
                        ?: throw IOException("yt-dlp no generó un archivo de salida válido.")

                    if (destFile.exists()) destFile.delete()
                    if (!produced.renameTo(destFile)) {
                        produced.copyTo(destFile, overwrite = true)
                        produced.delete()
                    }
                    val finalExt = destFile.extension.ifBlank { wantedExt }
                    val finalMime = when (finalExt.lowercase(Locale.ROOT)) {
                        "m4a" -> "audio/mp4"
                        "mp3" -> "audio/mpeg"
                        "webm" -> if (isAudioOnly) "audio/webm" else "video/webm"
                        "mkv" -> "video/x-matroska"
                        else -> if (isAudioOnly) "audio/mp4" else "video/$finalExt"
                    }
                    return FastDownloadResult(
                        file = destFile,
                        filename = destFile.name,
                        mimeType = finalMime,
                        byteCount = destFile.length(),
                        usedMultiStream = true,
                        peakSpeedBytesPerSec = 0L
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    lastError = t
                } finally {
                    activeYtdlpProcessIds.remove(processId)
                    runCatching { cookieFile?.delete() }
                }
            }
            throw IOException(formatYtdlpFailureMessage(lastError))
        } finally {
            runCatching {
                outDir.listFiles()?.filter { it.name.startsWith(baseStamp) && it != destFile }?.forEach { it.delete() }
            }
        }
    }

    internal fun parseYtdlpProgressLine(
        rawProgress: Float,
        etaSec: Long,
        rawLine: String,
        previousTotalBytes: Long = -1L,
        previousPercent: Float? = null
    ): YtdlpProgressUpdate {
        val line = rawLine.trim()
        val pctFromRegex = Regex("""(\d+(?:\.\d+)?)%""").find(line)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        val fragMatch = Regex("""fragment\s+(\d+)\s+of\s+(\d+)""", RegexOption.IGNORE_CASE).find(line)
        val fragDone = fragMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        val fragTotal = fragMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
        val pctFromFrag = if (fragDone != null && fragTotal != null && fragTotal > 0 && fragDone >= 0) {
            ((fragDone.toFloat() / fragTotal.toFloat()) * 100f).coerceIn(0f, 100f)
        } else null
        val isPostProcessing = line.contains("[Merger]", ignoreCase = true) ||
            line.contains("Merging formats", ignoreCase = true) ||
            line.contains("[Fixup", ignoreCase = true) ||
            line.contains("[ExtractAudio]", ignoreCase = true) ||
            line.contains("Deleting original file", ignoreCase = true)

        val resolvedPct: Float? = when {
            isPostProcessing -> (previousPercent ?: 99f).coerceIn(99f, 100f)
            rawProgress > 0f && rawProgress <= 100f -> rawProgress
            pctFromRegex != null && pctFromRegex > 0f -> pctFromRegex.coerceIn(0f, 100f)
            pctFromFrag != null && pctFromFrag > 0f -> pctFromFrag
            else -> null
        }
        val totalBytesMatch = Regex("""\bof\s+~?\s*([\d.]+)\s*(GiB|GB|MiB|MB|KiB|KB|B)\b""", RegexOption.IGNORE_CASE)
            .find(line)
        val parsedTotal = totalBytesMatch?.let { m ->
            parseHumanSizeToBytes(m.groupValues[1], m.groupValues[2])
        } ?: previousTotalBytes
        val speedMatch = Regex("""\bat\s+~?\s*([\d.]+)\s*(GiB|GB|MiB|MB|KiB|KB|B)/s""", RegexOption.IGNORE_CASE)
            .find(line)
        val parsedSpeed = speedMatch?.let { m ->
            parseHumanSizeToBytes(m.groupValues[1], m.groupValues[2])
        } ?: 0L
        val computedDone = if (parsedTotal > 0L && resolvedPct != null) {
            ((resolvedPct / 100f) * parsedTotal).toLong().coerceIn(0L, parsedTotal)
        } else {
            0L
        }
        val stageText = when {
            line.contains("[Merger]", ignoreCase = true) || line.contains("Merging formats", ignoreCase = true) ->
                "Combinando vídeo y audio…"
            line.contains("[Fixup", ignoreCase = true) ->
                "Finalizando contenedor multimedia…"
            line.contains("[ExtractAudio]", ignoreCase = true) ->
                "Extrayendo pista de audio…"
            resolvedPct != null && etaSec > 0 ->
                "${resolvedPct.toInt()}% · ETA ${etaSec}s"
            resolvedPct != null ->
                "${resolvedPct.toInt()}%"
            fragDone != null && fragTotal != null && fragTotal > 0 ->
                "Fragmento $fragDone/$fragTotal…"
            line.contains("Destination:", ignoreCase = true) ->
                "Iniciando flujo de medios…"
            line.contains("[youtube]", ignoreCase = true) || line.contains("Extracting URL", ignoreCase = true) ->
                "Analizando formatos en YouTube…"
            line.contains("[info]", ignoreCase = true) ->
                "Seleccionando calidad óptima…"
            else -> ""
        }
        return YtdlpProgressUpdate(
            percent = resolvedPct,
            downloadedBytes = computedDone,
            totalBytes = parsedTotal,
            speedBytesPerSec = parsedSpeed,
            etaSec = etaSec,
            stageText = stageText
        )
    }

    private fun parseHumanSizeToBytes(numStr: String, unit: String): Long {
        val value = numStr.toDoubleOrNull() ?: return -1L
        val mult = when (unit.lowercase(Locale.ROOT)) {
            "gib" -> 1024.0 * 1024.0 * 1024.0
            "gb" -> 1000.0 * 1000.0 * 1000.0
            "mib" -> 1024.0 * 1024.0
            "mb" -> 1000.0 * 1000.0
            "kib" -> 1024.0
            "kb" -> 1000.0
            else -> 1.0
        }
        return (value * mult).toLong().coerceAtLeast(0L)
    }

    private fun formatYtdlpFailureMessage(err: Throwable?): String {
        val raw = err?.message.orEmpty()
        val errorLines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("WARNING: Your yt-dlp version") && !it.startsWith("It is strongly recommended") && !it.startsWith("Run \"yt-dlp") && !it.startsWith("To suppress this warning") }
            .toList()
        val core = errorLines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
            ?: errorLines.lastOrNull()
            ?: raw
        val lower = core.lowercase(Locale.ROOT)
        return when {
            lower.contains("403") ->
                "YouTube bloqueó la descarga temporalmente (HTTP 403). Intenta bajar un nivel de calidad (ej. 1080p) o reintenta de nuevo."
            lower.contains("sign in") || lower.contains("bot") || lower.contains("login_required") ->
                "YouTube exige verificación de sesión en este vídeo. Inicia sesión en YouTube dentro de la pestaña Web de Kuro y vuelve a intentarlo."
            core.isNotBlank() -> core.take(260)
            else -> "No se pudo descargar el vídeo de YouTube."
        }
    }

    private suspend fun parsePlayerJsonWithOptionalDecipher(
        context: Context,
        videoId: String,
        playerJson: String,
        watchHtml: String?,
        sourceUrl: String,
        userAgent: String,
        cookies: String,
        streamReferer: String = sourceUrl,
        poToken: String? = null
    ): Pair<ResolvedVideoSource?, String?> {
        val root = runCatching { json.parseToJsonElement(playerJson).asObj() }.getOrNull()
            ?: return null to null

        // Check if signatureCipher is present and decipher via WebView JS and/or NewPipe YoutubeJavaScriptPlayerManager
        val streaming = root["streamingData"].asObj()
        val allFormats = buildList {
            streaming?.get("formats").asArr()?.let { addAll(it) }
            streaming?.get("adaptiveFormats").asArr()?.let { addAll(it) }
        }
        val cipherStrings = allFormats.mapNotNull { el ->
            el.asObj()?.let { it.str("signatureCipher").ifBlank { it.str("cipher") } }
                ?.takeIf { it.isNotBlank() }
        }
        val directUrls = allFormats.mapNotNull { el ->
            el.asObj()?.str("url")?.trim()?.takeIf { it.startsWith("http") }
        }

        val decipheredMap = HashMap<String, String>()
        if (cipherStrings.isNotEmpty() && !watchHtml.isNullOrBlank()) {
            decipheredMap.putAll(decipherYoutubeCiphersViaWebView(context, watchHtml, cipherStrings))
        }
        if (cipherStrings.size > decipheredMap.size && videoId.isNotBlank()) {
            withTimeoutOrNull(3_800L) {
                withContext(Dispatchers.IO) {
                    jsDeobfMutex.withLock {
                        for (rawCipher in cipherStrings) {
                            if (decipheredMap.containsKey(rawCipher)) continue
                            val params = parseQueryParams(rawCipher)
                            val baseUrl = params["url"] ?: continue
                            val sig = params["s"] ?: continue
                            val sp = params["sp"] ?: "signature"
                            val decSig = runCatching {
                                YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, sig)
                            }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
                            val sep = if (baseUrl.contains('?')) '&' else '?'
                            val signedUrl = "$baseUrl${sep}$sp=${URLEncoder.encode(decSig, "UTF-8")}"
                            val cleanUrl = if (signedUrl.contains("googlevideo.com", true) &&
                                (signedUrl.contains("&n=", true) || signedUrl.contains("?n=", true))
                            ) {
                                runCatching {
                                    YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, signedUrl)
                                }.getOrDefault(signedUrl)
                            } else {
                                signedUrl
                            }
                            decipheredMap[rawCipher] = cleanUrl
                        }
                    }
                }
            }
        }
        // Deobfuscate throttling `n=` parameter on direct URLs from WEB/TVHTML5/MWEB formats so 403/speed throttling doesn't hit
        val throttledUrls = directUrls.filter {
            it.contains("googlevideo.com", true) &&
                (it.contains("&n=", true) || it.contains("?n=", true)) &&
                !it.contains("c=ANDROID", true) &&
                !it.contains("c=IOS", true)
        }
        if (throttledUrls.isNotEmpty() && videoId.isNotBlank()) {
            withTimeoutOrNull(3_200L) {
                withContext(Dispatchers.IO) {
                    jsDeobfMutex.withLock {
                        for (rawU in throttledUrls) {
                            if (decipheredMap.containsKey(rawU)) continue
                            val unthrottled = runCatching {
                                YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, rawU)
                            }.getOrNull()?.takeIf { it.startsWith("http") && it != rawU }
                            if (unthrottled != null) {
                                decipheredMap[rawU] = unthrottled
                            }
                        }
                    }
                }
            }
        }

        val resolved = parseYoutubeStreamingDataToSource(
            root = root,
            sourceUrl = sourceUrl,
            userAgent = userAgent,
            cookies = cookies,
            decipheredUrls = decipheredMap,
            streamReferer = streamReferer,
            poToken = poToken
        )
        if (resolved != null) return resolved to null

        val playability = root["playabilityStatus"].asObj()
        val status = playability.str("status")
        val reason = playability.str("reason").ifBlank {
            playability?.get("errorScreen").asObj()
                ?.get("playerErrorMessageRenderer").asObj()
                ?.get("reason").asObj()
                ?.get("simpleText")?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        val diag = when {
            reason.contains("bot", ignoreCase = true) || status.equals("LOGIN_REQUIRED", ignoreCase = true) ->
                "YouTube exige verificación anti-bot / PO Token o sesión activa ($status)."
            cipherStrings.isNotEmpty() ->
                "YouTube devolvió flujos cifrados con signatureCipher."
            reason.isNotBlank() ->
                "YouTube rechazó la reproducción ($status): $reason"
            else -> null
        }
        return null to diag
    }

    private suspend fun decipherYoutubeCiphersViaWebView(
        context: Context,
        watchHtml: String,
        cipherEntries: List<String>
    ): Map<String, String> {
        val jsPath = Regex("""["']jsUrl["']\s*:\s*["']([^"']+base\.js[^"']*)["']""")
            .find(watchHtml)?.groupValues?.getOrNull(1)
            ?: Regex("""(/s/player/[a-zA-Z0-9_-]+/[^"'\s]+base\.js)""").find(watchHtml)?.groupValues?.getOrNull(1)
            ?: return emptyMap()
        val playerJsUrl = if (jsPath.startsWith("http")) jsPath else "https://www.youtube.com$jsPath"
        val playerJs = withContext(Dispatchers.IO) {
            runCatching { HighSpeedDownloadEngine.fetchTextFast(playerJsUrl, userAgent = DESKTOP_UA) }.getOrNull()
        } ?: return emptyMap()

        // Extract signature helper name & body using standard yt player patterns
        val sigFnMatch = Regex(
            """(?:[a-zA-Z0-9_$]+\s*=\s*function\(([a-zA-Z0-9_$]+)\)\{\1=\1\.split\(""\);([^}]+);return \1\.join\(""\)\})""",
            RegexOption.DOT_MATCHES_ALL
        ).find(playerJs) ?: return emptyMap()

        val sigFnExpr = sigFnMatch.value
        val helperObjName = Regex("""([a-zA-Z0-9_$]+)\.[a-zA-Z0-9_$]+\(""").find(sigFnMatch.groupValues[2])
            ?.groupValues?.getOrNull(1)
            ?: return emptyMap()
        val helperDefRegex = Regex(
            """var\s+${Regex.escape(helperObjName)}\s*=\s*\{.*?\};""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        val helperDef = helperDefRegex.find(playerJs)?.value ?: return emptyMap()

        val parsedInputs = cipherEntries.mapNotNull { raw ->
            val params = parseQueryParams(raw)
            val baseUrl = params["url"] ?: return@mapNotNull null
            val sig = params["s"] ?: return@mapNotNull null
            val sp = params["sp"] ?: "signature"
            Triple(raw, Triple(baseUrl, sp, sig), Unit)
        }
        if (parsedInputs.isEmpty()) return emptyMap()

        val sigArrayJson = parsedInputs.joinToString(",", "[", "]") {
            "\"${it.second.third.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        }
        val evalJs = """
            (function(){
              try {
                $helperDef
                var _kuroSig = function(${sigFnExpr.substringAfter("function(")};
                var inputs = $sigArrayJson;
                return JSON.stringify(inputs.map(function(s){ return _kuroSig(s); }));
              } catch(e) { return '[]'; }
            })();
        """.trimIndent()

        val decipheredSigsRaw = withTimeoutOrNull(5_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<String?> { cont ->
                    val attached = runCatching { HiddenWebViewHost.createAndAttachWebView(context, allowImages = false) }.getOrNull()
                    if (attached == null) {
                        if (cont.isActive) cont.resume(null)
                        return@suspendCancellableCoroutine
                    }
                    attached.webView.evaluateJavascript(evalJs) { raw ->
                        Handler(Looper.getMainLooper()).post { runCatching { attached.cleanup() } }
                        if (cont.isActive) cont.resume(raw)
                    }
                }
            }
        } ?: return emptyMap()

        val unquoted = runCatching {
            val trimmed = decipheredSigsRaw.trim()
            val decoded = if (trimmed.startsWith("\"")) json.parseToJsonElement(trimmed).jsonPrimitive.content else trimmed
            json.parseToJsonElement(decoded).jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
        }.getOrNull() ?: return emptyMap()

        val result = HashMap<String, String>(parsedInputs.size)
        parsedInputs.forEachIndexed { idx, (rawCipher, tuple, _) ->
            val decSig = unquoted.getOrNull(idx) ?: return@forEachIndexed
            val (baseUrl, sp, _) = tuple
            val sep = if (baseUrl.contains('?')) '&' else '?'
            result[rawCipher] = "$baseUrl${sep}$sp=${java.net.URLEncoder.encode(decSig, "UTF-8")}"
        }
        return result
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                out[k] = v
            }
        }
        return out
    }

    private data class YtdlpAttempt(
        val playerClients: String,
        val useCookies: Boolean,
        val formatExpr: String,
        val clearCache: Boolean,
        val tryNightlyUpdateFirst: Boolean,
        val httpChunkSize: String? = null
    )

    private data class InnertubeClientSpec(
        val name: String,
        val version: String,
        val ua: String,
        val clientHeaderId: String = "",
        val extraClientFields: Map<String, Any> = emptyMap(),
        val isThirdPartyEmbed: Boolean = false,
        val isNativeAppClient: Boolean = false
    )

    private fun buildInnertubePayload(
        videoId: String,
        spec: InnertubeClientSpec,
        visitorData: String? = null,
        poTokenForPlayerRequest: String? = null,
        signatureTimestamp: Int? = null
    ): String =
        buildJsonObject {
            put("videoId", videoId)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", spec.name)
                    put("clientVersion", spec.version)
                    put("hl", "es")
                    put("gl", "US")
                    if (!visitorData.isNullOrBlank()) {
                        put("visitorData", visitorData)
                    }
                    spec.extraClientFields.forEach { (k, v) ->
                        when (v) {
                            is Int -> put(k, v)
                            is String -> put(k, v)
                        }
                    }
                })
                if (spec.isThirdPartyEmbed) {
                    put("thirdParty", buildJsonObject { put("embedUrl", "https://www.youtube.com/") })
                }
            })
            if (signatureTimestamp != null && signatureTimestamp > 0) {
                put("playbackContext", buildJsonObject {
                    put("contentPlaybackContext", buildJsonObject {
                        put("signatureTimestamp", signatureTimestamp)
                        put("html5Preference", "HTML5_PREF_WANTS")
                    })
                })
            }
            if (!poTokenForPlayerRequest.isNullOrBlank()) {
                put("serviceIntegrityDimensions", buildJsonObject {
                    put("poToken", poTokenForPlayerRequest)
                })
            }
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }.toString()

    private fun httpPostJson(
        targetUrl: String,
        jsonBody: String,
        userAgent: String,
        referer: String,
        cookies: String = "",
        clientHeaderId: String = "",
        clientVersion: String = "",
        visitorData: String = ""
    ): String? = runCatching {
        val builder = Request.Builder()
            .url(targetUrl)
            .post(jsonBody.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .header("User-Agent", userAgent)
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Accept", "application/json")
            .header("Origin", "https://www.youtube.com")
        if (clientHeaderId.isNotBlank()) builder.header("X-YouTube-Client-Name", clientHeaderId)
        if (clientVersion.isNotBlank()) builder.header("X-YouTube-Client-Version", clientVersion)
        if (visitorData.isNotBlank()) builder.header("X-Goog-Visitor-Id", visitorData)
        if (referer.isNotBlank()) builder.header("Referer", referer)
        if (cookies.isNotBlank()) builder.header("Cookie", cookies)

        youtubeProbeClient.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()
        }
    }.getOrNull()

    private fun extractBalancedJsonObject(text: String, marker: String): String? {
        val idx = text.indexOf(marker)
        if (idx < 0) return null
        val start = text.indexOf('{', idx)
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun writeNetscapeCookiesTempFile(context: Context, rawCookies: String, domain: String): File? {
        if (rawCookies.isBlank()) return null
        return runCatching {
            val f = File(context.cacheDir, "ytdlp_ck_${System.currentTimeMillis()}.txt")
            val sb = StringBuilder("# Netscape HTTP Cookie File\n")
            rawCookies.split(';').forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    val v = part.substring(eq + 1).trim()
                    if (k.isNotEmpty()) {
                        sb.append(domain).append("\tTRUE\t/\tTRUE\t0\t").append(k).append('\t').append(v).append('\n')
                    }
                }
            }
            f.writeText(sb.toString())
            f
        }.getOrNull()
    }

    private fun formatDurationSec(seconds: Long): String {
        val mins = seconds / 60L
        val secs = seconds % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
