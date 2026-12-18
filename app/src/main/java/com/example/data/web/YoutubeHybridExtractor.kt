package com.example.data.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Hybrid YouTube extraction & download helper:
 * - Tier 1 (Zero overhead): Pure Kotlin Innertube clients (ANDROID_VR, IOS, ANDROID, TVHTML5) +
 *   watch-page HTML & WebView JS cipher/n-param deciphering, pairing adaptive DASH video + audio up to 4K/2160p.
 * - Tier 2 (Lazy fallback): Initializes `youtubedl-android` (`yt-dlp`) + `FFmpeg` strictly on demand
 *   only if Tier 1 is blocked by PO Token, updated signatureCipher, or age/bot checks.
 */
object YoutubeHybridExtractor {

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    private const val VR_UA =
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val VR_UA_ALT =
        "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    private const val TV_UA =
        "Mozilla/5.0 (SMART-TV; LINUX; Tizen 7.0) AppleWebKit/537.36 (KHTML, like Gecko) 94.0.4606.31/7.0 TV Safari/537.36"

    private const val YTDLP_PREFS = "kuro_ytdlp_prefs"
    private const val KEY_LAST_YTDLP_UPDATE_MS = "last_ytdlp_update_ms"
    private const val YTDLP_UPDATE_INTERVAL_MS = 12L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val activeYtdlpProcessIds = java.util.Collections.synchronizedSet(HashSet<String>())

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
            withTimeoutOrNull(25_000L) {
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

    suspend fun resolveYoutubeHybridWithDiagnostic(
        context: Context,
        cleanUrl: String,
        videoId: String,
        hasReachableMediaOption: (ResolvedVideoSource) -> Boolean,
        onStatus: (String) -> Unit
    ): Pair<ResolvedVideoSource?, String?> {
        var diagnosticReason: String? = null
        val ytCookies = HiddenWebViewHost.getCookiesForUrl("https://www.youtube.com/")

        // 1. Tier 1A: Fast Innertube clients (native app clients MUST stay cookie-free to avoid SABR/403)
        // Race clients that pass a real 10 MB mid-stream probe so PO-token 403-cutoff streams never win.
        val clients = listOf(
            InnertubeClientSpec(
                name = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                version = "2.0",
                clientHeaderId = "85",
                ua = TV_UA,
                isThirdPartyEmbed = true,
                isNativeAppClient = false
            ),
            InnertubeClientSpec(
                name = "ANDROID",
                version = "20.10.38",
                clientHeaderId = "3",
                ua = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
                extraClientFields = mapOf("androidSdkVersion" to 34),
                isNativeAppClient = true
            ),
            InnertubeClientSpec(
                name = "IOS",
                version = "20.10.4",
                clientHeaderId = "5",
                ua = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                isNativeAppClient = true
            ),
            InnertubeClientSpec(
                name = "ANDROID_VR",
                version = "1.65.10",
                clientHeaderId = "28",
                ua = VR_UA,
                extraClientFields = mapOf(
                    "deviceMake" to "Oculus",
                    "deviceModel" to "Quest 3",
                    "osName" to "Android",
                    "osVersion" to "12L",
                    "androidSdkVersion" to 32
                ),
                isNativeAppClient = true
            )
        )

        // Race Innertube clients + NewPipeExtractor in parallel — return the FIRST valid reachable winner
        // that is NOT blocked at the 10 MB PO-token boundary.
        val capturedDiag = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val raceTasks = buildList<suspend () -> ResolvedVideoSource?> {
            clients.forEach { spec ->
                add {
                    val clientCookies = if (spec.isNativeAppClient) "" else ytCookies
                    val clientReferer = if (spec.isNativeAppClient) "" else "https://www.youtube.com/watch?v=$videoId"
                    val payload = buildInnertubePayload(videoId, spec)
                    val resp = httpPostJson(
                        targetUrl = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
                        jsonBody = payload,
                        userAgent = spec.ua,
                        referer = clientReferer,
                        cookies = clientCookies,
                        clientHeaderId = spec.clientHeaderId,
                        clientVersion = spec.version
                    ) ?: return@add null

                    val (resolved, reason) = parsePlayerJsonWithOptionalDecipher(
                        context = context,
                        playerJson = resp,
                        watchHtml = null,
                        sourceUrl = cleanUrl,
                        streamReferer = clientReferer,
                        userAgent = spec.ua,
                        cookies = clientCookies
                    )
                    if (reason != null) capturedDiag.compareAndSet(null, reason)
                    if (resolved != null && hasReachableMediaOption(resolved) && passesYoutubeMidStreamCheck(resolved)) {
                        resolved
                    } else null
                }
            }
            // Tier 1B: Pure-JVM NewPipeExtractor races right alongside Innertube!
            add {
                val npResolved = UniversalVideoExtractorEngine.resolveYoutubeWithNewPipe(cleanUrl, timeoutMs = 9_000L)
                if (npResolved != null && hasReachableMediaOption(npResolved) && passesYoutubeMidStreamCheck(npResolved)) {
                    npResolved
                } else null
            }
        }
        val racedWinner = UniversalVideoExtractorEngine.firstNonNullFromRace(
            timeoutMs = 10_000L,
            tasks = raceTasks
        )
        if (racedWinner != null) {
            return racedWinner to null
        }
        diagnosticReason = capturedDiag.get()

        // 2. Tier 1C: Watch page HTML ytInitialPlayerResponse + WebView JS deciphering for signatureCipher
        val watchHtml = withContext(Dispatchers.IO) {
            runCatching {
                HighSpeedDownloadEngine.fetchTextFast(
                    urlStr = "https://www.youtube.com/watch?v=$videoId&bpctr=9999999999&has_verified=1",
                    userAgent = DESKTOP_UA,
                    cookies = ytCookies,
                    connectTimeoutMs = 5_000,
                    readTimeoutMs = 6_500
                )
            }.getOrNull()
        }
        if (!watchHtml.isNullOrBlank()) {
            val playerJson = extractBalancedJsonObject(watchHtml, "ytInitialPlayerResponse")
            if (!playerJson.isNullOrBlank()) {
                val (resolved, reason) = parsePlayerJsonWithOptionalDecipher(
                    context = context,
                    playerJson = playerJson,
                    watchHtml = watchHtml,
                    sourceUrl = cleanUrl,
                    streamReferer = cleanUrl,
                    userAgent = DESKTOP_UA,
                    cookies = ytCookies
                )
                if (resolved != null && hasReachableMediaOption(resolved)) {
                    return resolved to null
                }
                if (diagnosticReason == null && !reason.isNullOrBlank()) {
                    diagnosticReason = reason
                }
            }
        }

        // 3. Tier 2: Lazy yt-dlp + FFmpeg fallback (auto-updates if stale & marks options preferYtdlpDownload=true)
        onStatus("Iniciando motor avanzado YouTube (yt-dlp)…")
        val ytdlpResolved = resolveWithYtdlpInfo(
            context = context,
            cleanUrl = cleanUrl,
            ytCookies = ytCookies,
            onStatus = onStatus
        )
        if (ytdlpResolved != null) {
            return ytdlpResolved to null
        }

        return null to diagnosticReason
    }

    /**
     * Probes 1 byte past the 10 MB mark on large googlevideo.com video streams so PO-token-gated
     * clients (which serve bytes 0..4-9 MB then return HTTP 403) are rejected immediately during
     * extraction instead of stalling mid-download.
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
        val probeOffset = when {
            estVideoSize > 14L * 1024L * 1024L -> 10L * 1024L * 1024L
            estVideoSize > 6L * 1024L * 1024L -> 5L * 1024L * 1024L
            else -> return true
        }
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 2_500
                readTimeout = 2_500
                requestMethod = "GET"
                setRequestProperty("User-Agent", topOpt.userAgent.ifBlank { DESKTOP_UA })
                if (topOpt.referer.isNotBlank()) setRequestProperty("Referer", topOpt.referer)
                if (topOpt.cookies.isNotBlank()) setRequestProperty("Cookie", topOpt.cookies)
                topOpt.headers.forEach { (k, v) ->
                    if (k.isNotBlank() && v.isNotBlank()) setRequestProperty(k, v)
                }
                setRequestProperty("Range", "bytes=$probeOffset-$probeOffset")
            }
            try {
                val code = conn.responseCode
                // Reject strictly on 401/403/429 (PO-token cutoff); allow 200/206/timeouts gracefully
                !(code == 401 || code == 403 || code == 429)
            } finally {
                runCatching { conn.disconnect() }
            }
        }.getOrDefault(true)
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
            playerJson = playerJson,
            watchHtml = watchHtml,
            sourceUrl = cleanUrl,
            streamReferer = cleanUrl,
            userAgent = DESKTOP_UA,
            cookies = ytCookies
        )
        return resolved
    }

    private suspend fun resolveWithYtdlpInfo(
        context: Context,
        cleanUrl: String,
        ytCookies: String,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        if (!ensureYtdlpInitialized(context)) return null
        val attempts = buildList {
            add(Triple("tv,web_safari,mweb", false, false))
            add(Triple("web_embedded,mweb,tv", false, false))
            add(Triple("", false, true))
            if (ytCookies.isNotBlank()) {
                add(Triple("tv_simply,web_safari,web", true, false))
            }
        }
        for ((playerClients, useCookies, tryUpdateFirst) in attempts) {
            if (tryUpdateFirst) {
                onStatus("Actualizando motor YouTube (yt-dlp)…")
                ensureYtdlpUpdated(context, forceNightly = true)
            }
            val cookieFile = if (useCookies) writeNetscapeCookiesTempFile(context, ytCookies, ".youtube.com") else null
            try {
                val info: VideoInfo? = withTimeoutOrNull(22_000L) {
                    withContext(Dispatchers.IO) {
                        val req = YoutubeDLRequest(cleanUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--no-update")
                            addOption("--force-ipv4")
                            addOption("--socket-timeout", "10")
                            if (playerClients.isNotBlank()) {
                                addOption("--extractor-args", "youtube:player_client=$playerClients")
                            }
                            if (cookieFile != null) addOption("--cookies", cookieFile.absolutePath)
                        }
                        YoutubeDL.getInstance().getInfo(req)
                    }
                }
                if (info != null) {
                    val mapped = mapYtdlpVideoInfoToResolved(
                        info = info,
                        sourceUrl = cleanUrl,
                        cookies = if (useCookies) ytCookies else "",
                        preferYtdlpDownload = true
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
        streamReferer: String = sourceUrl
    ): ResolvedVideoSource? {
        val streaming = root["streamingData"].asObj() ?: return null
        val details = root["videoDetails"].asObj()
        val title = details.str("title").ifBlank { "Vídeo de YouTube" }
        val durationSec = details.longVal("lengthSeconds", 0L)
        val durationText = if (durationSec > 0L) formatDurationSec(durationSec) else ""
        val thumb = details?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.str("url").orEmpty()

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
                val resolvedUrl = decipheredUrls[rawUrl]?.takeIf { it.startsWith("http") } ?: rawUrl
                if (!resolvedUrl.startsWith("http")) continue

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
                        formatId = itag
                    )
                )
            }
        }

        absorb(streaming["formats"].asArr(), muxed = true)
        absorb(streaming["adaptiveFormats"].asArr(), muxed = false)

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
        if (!ensureYtdlpInitialized(context)) {
            throw IOException("No se pudo inicializar el motor yt-dlp en este dispositivo.")
        }
        val isYoutube = videoUrl.contains("youtube.com", ignoreCase = true) ||
            videoUrl.contains("youtu.be", ignoreCase = true)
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
                // Prioritize non-PO-token clients streaming continuously (no --http-chunk-size cutoff at 4-9 MB)
                add(YtdlpAttempt("tv,web_safari,mweb", useCookies = false, primaryFormat, clearCache = false, tryNightlyUpdateFirst = false))
                add(YtdlpAttempt("web_embedded,mweb,tv", useCookies = false, relaxedFormat, clearCache = true, tryNightlyUpdateFirst = false))
                // Empty playerClients lets updated nightly yt-dlp choose its own best default client
                add(YtdlpAttempt("", useCookies = false, relaxedFormat, clearCache = true, tryNightlyUpdateFirst = true))
                // Last-resort progressive / ios+mweb rescue so even restricted videos still download
                add(YtdlpAttempt("ios,mweb", useCookies = false, universalFinalFormat, clearCache = true, tryNightlyUpdateFirst = false))
                if (siteCookies.isNotBlank()) {
                    add(YtdlpAttempt("tv_simply,web_safari,web", useCookies = true, relaxedFormat, clearCache = true, tryNightlyUpdateFirst = false))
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
                    val stalledReason = java.util.concurrent.atomic.AtomicReference<String?>(null)
                    val initialNoProgressTimeoutMs = if (isYoutube) 20_000L else 24_000L
                    val midDownloadStallTimeoutMs = if (isYoutube) 18_000L else 40_000L
                    withContext(Dispatchers.IO) {
                        val req = YoutubeDLRequest(videoUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-update")
                            addOption("--no-warnings")
                            addOption("--no-mtime")
                            addOption("--no-color")
                            addOption("--progress")
                            addOption("--geo-bypass")
                            addOption("--newline")
                            addOption("--force-ipv4")
                            addOption("--socket-timeout", "10")
                            // Stream continuously for YouTube (no --http-chunk-size to avoid chunk-2 HTTP 403 cutoffs)
                            addOption("--concurrent-fragments", if (isYoutube) "1" else if (idx == 0) "2" else "1")
                            addOption("--retries", "2")
                            addOption("--fragment-retries", "2")
                            addOption("--buffer-size", "16k")
                            if (attempt.clearCache) {
                                addOption("--rm-cache-dir")
                            }
                            if (attempt.playerClients.isNotBlank()) {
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

                        val watchCancel = Thread {
                            while (!Thread.currentThread().isInterrupted) {
                                if (isCancelled()) {
                                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                    break
                                }
                                val nowNano = System.nanoTime()
                                val silenceMs = (nowNano - lastCallbackMono.get()) / 1_000_000L
                                val noProgressMs = (nowNano - lastProgressMono.get()) / 1_000_000L
                                if (!sawRealProgress.get() && noProgressMs > initialNoProgressTimeoutMs) {
                                    stalledReason.compareAndSet(null, "Sin progreso inicial en yt-dlp (timeout ${initialNoProgressTimeoutMs / 1000L}s)")
                                    runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
                                    break
                                }
                                // Check real progress advancement (not just stdout heartbeats/retries) so 6-9 MB freezes always rotate!
                                if (sawRealProgress.get() && (noProgressMs > midDownloadStallTimeoutMs || silenceMs > 30_000L)) {
                                    stalledReason.compareAndSet(null, "La descarga dejó de avanzar en yt-dlp")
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
                "Preparando descarga…"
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
        playerJson: String,
        watchHtml: String?,
        sourceUrl: String,
        userAgent: String,
        cookies: String,
        streamReferer: String = sourceUrl
    ): Pair<ResolvedVideoSource?, String?> {
        val root = runCatching { json.parseToJsonElement(playerJson).asObj() }.getOrNull()
            ?: return null to null

        // Check if signatureCipher is present and decipher via WebView JS if watchHtml gives us base.js
        val streaming = root["streamingData"].asObj()
        val allFormats = buildList {
            streaming?.get("formats").asArr()?.let { addAll(it) }
            streaming?.get("adaptiveFormats").asArr()?.let { addAll(it) }
        }
        val cipherStrings = allFormats.mapNotNull { el ->
            el.asObj()?.let { it.str("signatureCipher").ifBlank { it.str("cipher") } }
                ?.takeIf { it.isNotBlank() }
        }
        val decipheredMap = if (cipherStrings.isNotEmpty() && !watchHtml.isNullOrBlank()) {
            decipherYoutubeCiphersViaWebView(context, watchHtml, cipherStrings)
        } else {
            emptyMap()
        }

        val resolved = parseYoutubeStreamingDataToSource(
            root = root,
            sourceUrl = sourceUrl,
            userAgent = userAgent,
            cookies = cookies,
            decipheredUrls = decipheredMap,
            streamReferer = streamReferer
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
        val tryNightlyUpdateFirst: Boolean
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

    private fun buildInnertubePayload(videoId: String, spec: InnertubeClientSpec): String =
        buildJsonObject {
            put("videoId", videoId)
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", spec.name)
                    put("clientVersion", spec.version)
                    put("hl", "es")
                    put("gl", "US")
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
        clientVersion: String = ""
    ): String? = runCatching {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 4_500
            readTimeout = 6_000
            doOutput = true
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Origin", "https://www.youtube.com")
            if (clientHeaderId.isNotBlank()) setRequestProperty("X-YouTube-Client-Name", clientHeaderId)
            if (clientVersion.isNotBlank()) setRequestProperty("X-YouTube-Client-Version", clientVersion)
            if (referer.isNotBlank()) setRequestProperty("Referer", referer)
            if (cookies.isNotBlank()) setRequestProperty("Cookie", cookies)
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@runCatching null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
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
