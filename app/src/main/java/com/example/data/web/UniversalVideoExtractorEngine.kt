package com.example.data.web

import android.content.Context
import com.example.data.music.KuroNewPipeAudioResolver
import com.example.data.music.bitchord.BitChordPlayerClient
import com.example.data.music.bitchord.BitChordStreamResolver
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Multi-engine, self-healing video extraction & recovery engine for Kuro 2.0.
 *
 * Key capabilities (without touching X/Twitter, TikTok, or any unrelated module):
 * 1. True non-blocking coroutine racing (`firstNonNullFromRace`) so fast extraction clients
 *    never get discarded when a slower client stalls or times out.
 * 2. Pure JVM YouTube extraction via the already-bundled `NewPipeExtractor` (resolves ciphers,
 *    `n`-param, muxed progressive streams, adaptive DASH up to 4K/2160p, and audio tracks).
 * 3. Full JSON/HTML escape decoding + modern Instagram `embed/captioned/` `contextJSON` and
 *    outer-object Relay/ScheduledServerJS extraction.
 * 4. Universal `yt-dlp` resolution for Instagram, YouTube, Facebook, Reddit, and 1000+ other
 *    sites with automatic stale-binary refresh and cookie-domain awareness.
 * 5. Smart download recovery planner that avoids retrying dead URLs from the same expired CDN
 *    session and escalates promptly to `yt-dlp` + `FFmpeg`.
 */
object UniversalVideoExtractorEngine {

    private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }
    private val unicodeEscapeRegex = Regex("""\\u([0-9a-fA-F]{4})""")

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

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

    /**
     * Runs all [tasks] concurrently and returns the FIRST non-null result immediately,
     * cancelling every remaining slower task. Guarantees one hanging endpoint can NEVER
     * starve or discard a fast successful winner.
     */
    suspend fun <T : Any> firstNonNullFromRace(
        timeoutMs: Long,
        tasks: List<suspend () -> T?>
    ): T? {
        if (tasks.isEmpty()) return null
        return withTimeoutOrNull(timeoutMs) {
            coroutineScope {
                val results = Channel<T?>(capacity = tasks.size)
                val jobs = tasks.map { block ->
                    launch(Dispatchers.IO) {
                        val value = try {
                            block()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                        results.trySend(value)
                    }
                }
                var winner: T? = null
                repeat(tasks.size) {
                    val item = results.receive()
                    if (item != null) {
                        winner = item
                        jobs.forEach { it.cancel() }
                        return@coroutineScope winner
                    }
                }
                winner
            }
        }
    }

    /**
     * Fully decodes JSON/HTML escaped URLs (including `\u002F`, `\u0026`, `\u003D`, `\u003F`,
     * `\u0025`, `\/`, `&amp;`, and generic `\uXXXX` sequences) commonly used by Instagram/Meta.
     */
    fun unescapeJsonUrl(raw: String): String {
        if (raw.isEmpty()) return ""
        val slashesFixed = raw
            .replace("\\/", "/")
            .replace("\\\\/", "/")
            .replace("\\\"", "\"")
        val unicodeFixed = unicodeEscapeRegex.replace(slashesFixed) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 0x20..0x7E) code.toChar().toString() else match.value
        }
        return unicodeFixed
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .trim()
    }

    /**
     * Given a JSON/JS string and a property key like `"xdt_shortcode_media"`, walks backward
     * to find the smallest balanced `{ ... }` object that actually contains `"key": ...`
     * (fixing the bug where slicing from the nearest `{` skipped into a nested child object).
     */
    fun extractOuterJsonObjectContaining(text: String, keyLiteral: String): String? {
        val keyIdx = text.indexOf(keyLiteral)
        if (keyIdx < 0) return null
        var searchPos = keyIdx - 1
        var tried = 0
        while (searchPos >= 0 && tried < 6) {
            val openIdx = text.lastIndexOf('{', searchPos)
            if (openIdx < 0) return null
            val candidate = sliceBalancedObjectAt(text, openIdx)
            if (candidate != null && keyIdx < openIdx + candidate.length) {
                return candidate
            }
            searchPos = openIdx - 1
            tried++
        }
        return null
    }

    private fun sliceBalancedObjectAt(text: String, start: Int): String? {
        if (start < 0 || start >= text.length || text[start] != '{') return null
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

    /**
     * Parses modern Instagram `embed/captioned/` HTML pages where Meta stores the full post
     * JSON inside a double-encoded JS string assigned to `"contextJSON"`.
     */
    fun parseInstagramEmbedContextJson(
        html: String,
        sourceUrl: String,
        cookies: String,
        userAgent: String
    ): ResolvedVideoSource? {
        if (!html.contains("contextJSON", ignoreCase = true)) return null
        val match = Regex("\"contextJSON\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            .find(html) ?: return null
        val escapedPayload = match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        val unescapedJson = runCatching {
            lenientJson.parseToJsonElement("\"$escapedPayload\"").jsonPrimitive.content
        }.getOrElse {
            escapedPayload
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\/", "/")
        }
        val root = runCatching { lenientJson.parseToJsonElement(unescapedJson).asObj() }.getOrNull()
            ?: return null
        val gql = root["gql_data"].asObj() ?: root
        val mediaNode = gql["shortcode_media"].asObj()
            ?: gql["xdt_shortcode_media"].asObj()
            ?: gql["media"].asObj()
            ?: return null

        val owner = mediaNode["owner"].asObj()?.str("username").orEmpty()
        val caption = mediaNode["edge_media_to_caption"].asObj()
            ?.get("edges").asArr()?.firstOrNull().asObj()
            ?.get("node").asObj()?.str("text").orEmpty().trim()
        val baseTitle = when {
            caption.isNotBlank() && owner.isNotBlank() -> "@$owner: $caption"
            caption.isNotBlank() -> caption
            owner.isNotBlank() -> "Instagram de @$owner"
            else -> "Vídeo de Instagram"
        }.take(120)

        val videos = mutableListOf<DetectedWebVideoItem>()
        fun absorbNode(node: JsonObject, id: String, title: String) {
            val opts = mutableListOf<VideoQualityOption>()
            val directVideoUrl = unescapeJsonUrl(node.str("video_url"))
            if (directVideoUrl.startsWith("http")) {
                val (qLabel, resText, _) = WebPageVideoScanner.inferQualityMeta(directVideoUrl)
                opts.add(
                    VideoQualityOption(
                        id = "${id}_mp4",
                        label = if (qLabel != "Original") "$qLabel · MP4" else "HD · MP4",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = "mp4",
                        mimeType = "video/mp4",
                        downloadUrl = directVideoUrl,
                        referer = "https://www.instagram.com/",
                        userAgent = userAgent,
                        cookies = cookies,
                        ytdlpSourceUrl = sourceUrl
                    )
                )
            }
            val thumb = unescapeJsonUrl(
                node.str("display_url").ifBlank { node.str("thumbnail_src") }
            )
            if (opts.isNotEmpty()) {
                videos.add(
                    DetectedWebVideoItem(
                        id = id,
                        title = title,
                        sourcePageUrl = sourceUrl,
                        thumbnailUrl = thumb,
                        options = opts
                    )
                )
            }
        }

        val sidecar = mediaNode["edge_sidecar_to_children"].asObj()?.get("edges").asArr()
        if (sidecar != null && sidecar.isNotEmpty()) {
            sidecar.forEachIndexed { idx, el ->
                val child = el.asObj()?.get("node").asObj() ?: return@forEachIndexed
                val t = if (sidecar.size > 1) "$baseTitle (${idx + 1})".take(120) else baseTitle
                absorbNode(child, "ig_emb_$idx", t)
            }
        } else {
            absorbNode(mediaNode, "ig_emb_0", baseTitle)
        }

        if (videos.isEmpty()) return null
        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = baseTitle,
            platform = "Instagram",
            thumbnailUrl = videos.first().thumbnailUrl,
            videos = videos,
            serviceUsed = "Instagram Embed directo"
        )
    }

    /**
     * Pure-JVM YouTube extraction using the already-bundled `NewPipeExtractor`.
     * Resolves progressive MP4, adaptive DASH video+audio (up to 4K/2160p), HLS, and audio-only
     * tracks with built-in cipher/`n`-parameter deobfuscation — no WebView or Python overhead.
     */
    suspend fun resolveYoutubeWithNewPipe(
        cleanUrl: String,
        timeoutMs: Long = 9_500L,
        context: Context? = null
    ): ResolvedVideoSource? = withTimeoutOrNull(timeoutMs) {
        withContext(Dispatchers.IO) {
            runCatching {
                if (context != null) {
                    runCatching { BitChordStreamResolver.installEarly(context.applicationContext) }
                }
                KuroNewPipeAudioResolver.init()
                val info = StreamInfo.getInfo(ServiceList.YouTube, cleanUrl)
                mapNewPipeStreamInfoToResolved(info, cleanUrl)
            }.getOrNull()
        }
    }

    internal fun mapNewPipeStreamInfoToResolved(
        info: StreamInfo,
        sourceUrl: String
    ): ResolvedVideoSource? {
        val candidates = ArrayList<YoutubeHybridExtractor.StreamCandidate>()

        info.videoStreams.orEmpty().forEachIndexed { idx, vs ->
            val dlUrl = vs.content?.trim().orEmpty()
            if (!dlUrl.startsWith("http")) return@forEachIndexed
            val mime = vs.format?.mimeType?.takeIf { it.isNotBlank() } ?: "video/mp4"
            val qLabel = vs.resolution.takeIf { it.isNotBlank() }
                ?: if (vs.height > 0) "${vs.height}p" else "SD"
            val clientHdrs = if (dlUrl.contains("googlevideo.com", true)) {
                BitChordPlayerClient.forStreamUrl(dlUrl).mediaHeaders()
            } else emptyMap()
            candidates.add(
                YoutubeHybridExtractor.StreamCandidate(
                    id = "np_mux_$idx",
                    url = dlUrl,
                    mimeType = mime,
                    codecs = if (mime.contains("webm", true)) "vp9" else "avc1",
                    width = vs.width.coerceAtLeast(0),
                    height = vs.height.coerceAtLeast(0),
                    fps = vs.fps.coerceAtLeast(30),
                    bitrate = vs.bitrate.coerceAtLeast(0),
                    contentLength = vs.itagItem?.contentLength ?: -1L,
                    qualityLabel = qLabel,
                    isMuxed = true,
                    isVideo = true,
                    isAudio = true,
                    headers = clientHdrs,
                    formatId = vs.itag.takeIf { it > 0 }?.toString().orEmpty()
                )
            )
        }

        info.videoOnlyStreams.orEmpty().forEachIndexed { idx, vs ->
            val dlUrl = vs.content?.trim().orEmpty()
            if (!dlUrl.startsWith("http")) return@forEachIndexed
            val mime = vs.format?.mimeType?.takeIf { it.isNotBlank() } ?: "video/mp4"
            val qLabel = vs.resolution.takeIf { it.isNotBlank() }
                ?: if (vs.height > 0) "${vs.height}p" else "HD"
            val codecHint = when {
                mime.contains("webm", true) -> "vp9"
                else -> vs.itagItem?.codec?.takeIf { it.isNotBlank() } ?: "avc1"
            }
            val clientHdrs = if (dlUrl.contains("googlevideo.com", true)) {
                BitChordPlayerClient.forStreamUrl(dlUrl).mediaHeaders()
            } else emptyMap()
            candidates.add(
                YoutubeHybridExtractor.StreamCandidate(
                    id = "np_vo_$idx",
                    url = dlUrl,
                    mimeType = mime,
                    codecs = codecHint,
                    width = vs.width.coerceAtLeast(0),
                    height = vs.height.coerceAtLeast(0),
                    fps = vs.fps.coerceAtLeast(30),
                    bitrate = vs.bitrate.coerceAtLeast(0),
                    contentLength = vs.itagItem?.contentLength ?: -1L,
                    qualityLabel = qLabel,
                    isMuxed = false,
                    isVideo = true,
                    isAudio = false,
                    headers = clientHdrs,
                    formatId = vs.itag.takeIf { it > 0 }?.toString().orEmpty()
                )
            )
        }

        info.audioStreams.orEmpty().forEachIndexed { idx, aud ->
            val dlUrl = aud.content?.trim().orEmpty()
            if (!dlUrl.startsWith("http")) return@forEachIndexed
            val mime = aud.format?.mimeType?.takeIf { it.isNotBlank() } ?: "audio/mp4"
            val bps = if (aud.averageBitrate > 0) aud.averageBitrate * 1000 else aud.bitrate.coerceAtLeast(0)
            val clientHdrs = if (dlUrl.contains("googlevideo.com", true)) {
                BitChordPlayerClient.forStreamUrl(dlUrl).mediaHeaders()
            } else emptyMap()
            candidates.add(
                YoutubeHybridExtractor.StreamCandidate(
                    id = "np_aud_$idx",
                    url = dlUrl,
                    mimeType = mime,
                    codecs = if (mime.contains("mp4", true)) "mp4a" else "opus",
                    width = 0,
                    height = 0,
                    fps = 0,
                    bitrate = bps,
                    contentLength = aud.itagItem?.contentLength ?: -1L,
                    qualityLabel = "Audio",
                    isMuxed = false,
                    isVideo = false,
                    isAudio = true,
                    headers = clientHdrs,
                    formatId = aud.itag.takeIf { it > 0 }?.toString().orEmpty()
                )
            )
        }

        val ytVid = OnlineVideoDownloaderService.extractYoutubeVideoId(sourceUrl).orEmpty()
        if (ytVid.isNotBlank() && candidates.isNotEmpty()) {
            YoutubeHybridExtractor.cacheCandidatesForVideo(ytVid, candidates)
        }
        val options = YoutubeHybridExtractor.buildCombinedYoutubeOptions(
            candidates = candidates,
            hlsManifestUrl = info.hlsUrl.orEmpty().trim(),
            sourceUrl = sourceUrl,
            userAgent = DESKTOP_UA,
            cookies = "",
            ytdlpSourceUrl = sourceUrl,
            preferYtdlpDownload = false,
            streamReferer = ""
        )
        if (options.isEmpty()) return null

        val title = info.name.orEmpty().trim().ifBlank { "Vídeo de YouTube" }.take(120)
        val thumb = info.thumbnails.orEmpty()
            .maxByOrNull { it.width.coerceAtLeast(0) * it.height.coerceAtLeast(0) }?.url.orEmpty()
        val durText = if (info.duration > 0L) formatDurationSec(info.duration) else ""
        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = "YouTube",
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "yt_np_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durText,
                    options = options
                )
            ),
            serviceUsed = "Motor YouTube (NewPipe)"
        )
    }

    /**
     * Resolves ANY supported web URL (Instagram Reels/Posts/Stories, Facebook, Reddit, Twitch,
     * Vimeo, Dailymotion, Pinterest, TikTok, X, YouTube, etc.) using the bundled `yt-dlp` engine.
     *
     * Tries the cached binary first for instant startup; if that fails, automatically refreshes
     * `yt-dlp` and retries (optionally using WebView session cookies for gated content).
     */
    suspend fun resolveUniversalWithYtdlp(
        context: Context,
        cleanUrl: String,
        platform: String,
        cookies: String = "",
        preferYtdlpDownload: Boolean = true,
        onStatus: (String) -> Unit = {}
    ): ResolvedVideoSource? {
        onStatus("Iniciando motor universal ($platform)…")
        if (!YoutubeHybridExtractor.ensureYtdlpInitialized(context)) return null

        val cookieDomain = cookieDomainForUrl(cleanUrl)
        val isYoutube = cookieDomain == ".youtube.com"
        val isInstagram = cookieDomain == ".instagram.com"

        data class ResolveStrategy(
            val useCookies: Boolean,
            val refreshBinaryFirst: Boolean,
            val extraYoutubeClients: String? = null
        )

        val strategies = buildList {
            if (isYoutube) {
                add(ResolveStrategy(useCookies = false, refreshBinaryFirst = false, extraYoutubeClients = "tv,android_vr,ios"))
                add(ResolveStrategy(useCookies = false, refreshBinaryFirst = false, extraYoutubeClients = "android_vr,ios,mweb"))
                add(ResolveStrategy(useCookies = false, refreshBinaryFirst = true, extraYoutubeClients = null))
                if (cookies.isNotBlank()) {
                    add(ResolveStrategy(useCookies = true, refreshBinaryFirst = false, extraYoutubeClients = "tv,web_safari,web"))
                }
            } else if (isInstagram) {
                add(ResolveStrategy(useCookies = cookies.isNotBlank(), refreshBinaryFirst = false))
                if (cookies.isNotBlank()) {
                    add(ResolveStrategy(useCookies = false, refreshBinaryFirst = false))
                }
                add(ResolveStrategy(useCookies = cookies.isNotBlank(), refreshBinaryFirst = true))
            } else {
                add(ResolveStrategy(useCookies = false, refreshBinaryFirst = false))
                if (cookies.isNotBlank()) {
                    add(ResolveStrategy(useCookies = true, refreshBinaryFirst = false))
                }
                add(ResolveStrategy(useCookies = cookies.isNotBlank(), refreshBinaryFirst = true))
            }
        }

        val ytPoBundle = if (isYoutube) {
            val vid = OnlineVideoDownloaderService.extractYoutubeVideoId(cleanUrl).orEmpty()
            if (vid.isNotBlank()) YoutubeHybridExtractor.resolvePoTokenAndVisitor(context, vid, timeoutMs = 3_500L) else null
        } else null

        for (strategy in strategies) {
            if (strategy.refreshBinaryFirst) {
                onStatus("Actualizando motor universal ($platform)…")
                YoutubeHybridExtractor.ensureYtdlpUpdated(context, forceNightly = isYoutube)
            }
            val cookieFile = if (strategy.useCookies && cookies.isNotBlank()) {
                writeNetscapeCookiesTemp(context, cookies, cookieDomain)
            } else null
            try {
                val info: VideoInfo? = withTimeoutOrNull(25_000L) {
                    withContext(Dispatchers.IO) {
                        val req = YoutubeDLRequest(cleanUrl).apply {
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--no-update")
                            addOption("--force-ipv4")
                            addOption("--socket-timeout", "10")
                            addOption("--geo-bypass")
                            if (isYoutube) {
                                val extArgs = YoutubeHybridExtractor.buildYoutubeExtractorArgs(
                                    strategy.extraYoutubeClients.orEmpty(),
                                    ytPoBundle
                                )
                                if (!extArgs.isNullOrBlank()) {
                                    addOption("--extractor-args", extArgs)
                                }
                            } else if (!strategy.extraYoutubeClients.isNullOrBlank()) {
                                addOption("--extractor-args", "youtube:player_client=${strategy.extraYoutubeClients}")
                            }
                            if (cookieFile != null) {
                                addOption("--cookies", cookieFile.absolutePath)
                            }
                        }
                        YoutubeDL.getInstance().getInfo(req)
                    }
                }
                if (info != null) {
                    val mapped = mapUniversalYtdlpInfoToResolved(
                        info = info,
                        sourceUrl = cleanUrl,
                        platform = platform,
                        cookies = if (strategy.useCookies) cookies else "",
                        preferYtdlpDownload = if (isYoutube) false else preferYtdlpDownload
                    )
                    if (mapped != null) return mapped
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Move to next strategy
            } finally {
                runCatching { cookieFile?.delete() }
            }
        }
        return null
    }

    internal fun mapUniversalYtdlpInfoToResolved(
        info: VideoInfo,
        sourceUrl: String,
        platform: String,
        cookies: String,
        preferYtdlpDownload: Boolean
    ): ResolvedVideoSource? {
        val rawFormats = info.formats.orEmpty()
        val directFallbackUrl = info.url?.trim().orEmpty()
        if (rawFormats.isEmpty() && !directFallbackUrl.startsWith("http") && info.manifestUrl.isNullOrBlank()) {
            return null
        }

        val candidates = ArrayList<YoutubeHybridExtractor.StreamCandidate>(rawFormats.size + 1)
        for ((idx, fmt) in rawFormats.withIndex()) {
            val dlUrl = fmt.url?.trim().orEmpty()
            if (!dlUrl.startsWith("http")) continue
            val vcodec = fmt.vcodec?.trim().orEmpty().lowercase(Locale.ROOT)
            val acodec = fmt.acodec?.trim().orEmpty().lowercase(Locale.ROOT)
            val ext = fmt.ext?.trim().orEmpty().lowercase(Locale.ROOT)
            // Some non-YouTube extractors (e.g. Instagram/Facebook/X) omit vcodec/acodec on progressive MP4s
            val codecsUnknown = vcodec.isBlank() && acodec.isBlank()
            val hasVideo = (vcodec.isNotBlank() && vcodec != "none") ||
                (codecsUnknown && ext in setOf("mp4", "webm", "mkv", "mov", "m3u8"))
            val hasAudio = (acodec.isNotBlank() && acodec != "none") ||
                (codecsUnknown && ext in setOf("mp4", "webm", "mkv", "mov", "m4a", "mp3", "opus"))
            if (!hasVideo && !hasAudio) continue
            val isM3u8 = dlUrl.contains(".m3u8", ignoreCase = true) || ext == "m3u8"
            if (isM3u8 && !hasVideo) continue
            val mime = when {
                isM3u8 -> "application/x-mpegURL"
                !hasVideo && ext == "webm" -> "audio/webm"
                !hasVideo && ext == "mp3" -> "audio/mpeg"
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
                ?: if (fmt.height > 0) "${fmt.height}p" else if (!hasVideo) "Audio" else "HD"
            candidates.add(
                YoutubeHybridExtractor.StreamCandidate(
                    id = fmt.formatId?.ifBlank { "u_$idx" } ?: "u_$idx",
                    url = dlUrl,
                    mimeType = mime,
                    codecs = listOf(vcodec, acodec).filter { it.isNotBlank() && it != "none" }.joinToString(","),
                    width = fmt.width.coerceAtLeast(0),
                    height = fmt.height.coerceAtLeast(0),
                    fps = fmt.fps.coerceAtLeast(30),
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

        if (candidates.isEmpty() && directFallbackUrl.startsWith("http")) {
            candidates.add(
                YoutubeHybridExtractor.StreamCandidate(
                    id = "u_direct_0",
                    url = directFallbackUrl,
                    mimeType = "video/mp4",
                    codecs = "avc1,mp4a",
                    width = 0,
                    height = 0,
                    fps = 30,
                    bitrate = 0,
                    contentLength = -1L,
                    qualityLabel = "Original",
                    isMuxed = true,
                    isVideo = true,
                    isAudio = true,
                    headers = info.httpHeaders.orEmpty(),
                    formatId = ""
                )
            )
        }

        val defaultUa = info.httpHeaders?.entries
            ?.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: DESKTOP_UA

        if (platform.equals("YouTube", ignoreCase = true) && candidates.isNotEmpty()) {
            val ytVid = OnlineVideoDownloaderService.extractYoutubeVideoId(sourceUrl).orEmpty()
            if (ytVid.isNotBlank()) {
                YoutubeHybridExtractor.cacheCandidatesForVideo(ytVid, candidates)
            }
        }
        val options = YoutubeHybridExtractor.buildCombinedYoutubeOptions(
            candidates = candidates,
            hlsManifestUrl = info.manifestUrl?.trim().orEmpty(),
            sourceUrl = sourceUrl,
            userAgent = defaultUa,
            cookies = cookies,
            ytdlpSourceUrl = sourceUrl,
            preferYtdlpDownload = preferYtdlpDownload,
            streamReferer = sourceUrl
        ).map { opt ->
            // Clean platform-agnostic option IDs so non-YouTube downloads don't get treated as yt_* special cases
            if (platform.equals("YouTube", ignoreCase = true)) opt
            else opt.copy(id = opt.id.replaceFirst("yt_", "uni_"))
        }
        if (options.isEmpty()) return null

        val title = info.title?.trim().orEmpty().ifBlank { "Vídeo de $platform" }.take(120)
        val durationText = if (info.duration > 0) formatDurationSec(info.duration.toLong()) else ""
        val thumb = info.thumbnail.orEmpty()

        return ResolvedVideoSource(
            pageUrl = sourceUrl,
            title = title,
            platform = platform,
            thumbnailUrl = thumb,
            videos = listOf(
                DetectedWebVideoItem(
                    id = "uni_vid_0",
                    title = title,
                    sourcePageUrl = sourceUrl,
                    thumbnailUrl = thumb,
                    durationText = durationText,
                    options = options
                )
            ),
            serviceUsed = "Motor Universal Kuro ($platform)"
        )
    }

    /**
     * Returns the Netscape cookie domain for any URL so `yt-dlp` receives session cookies
     * for Instagram, YouTube, Facebook, X, TikTok, etc. without mislabeling them.
     */
    fun cookieDomainForUrl(urlStr: String): String {
        val host = runCatching { URL(urlStr).host }.getOrNull().orEmpty()
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")
        return when {
            host.endsWith("youtube.com") || host == "youtu.be" -> ".youtube.com"
            host.endsWith("instagram.com") || host == "instagr.am" -> ".instagram.com"
            host.endsWith("facebook.com") || host == "fb.watch" || host == "fb.com" -> ".facebook.com"
            host.endsWith("tiktok.com") -> ".tiktok.com"
            host.endsWith("twitter.com") || host == "x.com" -> ".x.com"
            host.endsWith("reddit.com") -> ".reddit.com"
            host.contains('.') -> ".${host.substringAfterLast('.', missingDelimiterValue = host).let { tld ->
                val prefix = host.substringBeforeLast('.')
                val main = prefix.substringAfterLast('.')
                "$main.$tld"
            }}"
            else -> ".youtube.com"
        }
    }

    /**
     * Chooses at most 1 meaningfully distinct fallback direct/HLS option before escalating
     * to the self-healing `yt-dlp` + `FFmpeg` engine — eliminating long stalls caused by
     * retrying multiple broken URLs from the exact same expired CDN session.
     */
    fun planDownloadRecoverySequence(
        primary: VideoQualityOption,
        allOptions: List<VideoQualityOption>
    ): List<VideoQualityOption> {
        val primaryHost = runCatching { URL(primary.downloadUrl).host.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        val eligible = allOptions.filter { cand ->
            cand.id != primary.id &&
                cand.downloadUrl != primary.downloadUrl &&
                cand.isAudioOnly == primary.isAudioOnly &&
                !cand.preferYtdlpDownload &&
                cand.downloadUrl.isNotBlank()
        }
        if (eligible.isEmpty()) return emptyList()

        // Prefer a different host or delivery type (e.g. progressive MP4 instead of DASH pair)
        val distinct = eligible.firstOrNull { cand ->
            val candHost = runCatching { URL(cand.downloadUrl).host.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
            (cand.isDashMuxedPair != primary.isDashMuxedPair) ||
                (cand.isHls != primary.isHls) ||
                (primaryHost.isNotBlank() && candHost != primaryHost)
        }
        return if (distinct != null) listOf(distinct) else listOf(eligible.first())
    }

    private fun writeNetscapeCookiesTemp(context: Context, rawCookies: String, domain: String): File? {
        if (rawCookies.isBlank()) return null
        return runCatching {
            val f = File(context.cacheDir, "kuro_uni_ck_${System.currentTimeMillis()}.txt")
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
