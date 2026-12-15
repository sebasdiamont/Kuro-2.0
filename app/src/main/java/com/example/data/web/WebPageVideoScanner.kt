package com.example.data.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URL
import java.util.Locale

data class VideoQualityOption(
    val id: String,
    val label: String,
    val qualityLabel: String,
    val resolutionText: String = "",
    val ext: String = "mp4",
    val mimeType: String = "video/mp4",
    val downloadUrl: String,
    val referer: String = "",
    val userAgent: String = "",
    val cookies: String = "",
    val headers: Map<String, String> = emptyMap(),
    val fileSizeBytes: Long = -1L,
    val isHls: Boolean = false,
    val isAudioOnly: Boolean = false,
    val auxiliaryAudioUrl: String = "",
    val auxiliaryAudioMimeType: String = "",
    val auxiliaryAudioHeaders: Map<String, String> = emptyMap(),
    val auxiliaryAudioSizeBytes: Long = -1L,
    val ytdlpSourceUrl: String = "",
    val ytdlpFormatSelector: String = "",
    val preferYtdlpDownload: Boolean = false
) {
    val isDashMuxedPair: Boolean
        get() = auxiliaryAudioUrl.isNotBlank() && !isAudioOnly
}

data class DetectedWebVideoItem(
    val id: String,
    val title: String,
    val sourcePageUrl: String,
    val thumbnailUrl: String = "",
    val durationText: String = "",
    val options: List<VideoQualityOption>
)

data class ResolvedVideoSource(
    val pageUrl: String,
    val title: String,
    val author: String = "",
    val platform: String = "",
    val thumbnailUrl: String = "",
    val videos: List<DetectedWebVideoItem>,
    val serviceUsed: String = ""
)

data class SniffedVideoStream(
    val url: String,
    val referer: String = "",
    val userAgent: String = "",
    val mimeHint: String = ""
)

object WebPageVideoScanner {

    private val MEDIA_URL_REGEX = Regex(
        """\.(mp4|m4v|webm|mov|mkv|m3u8|mpd)(\?|$|#)""",
        RegexOption.IGNORE_CASE
    )

    private val STREAM_PATH_REGEX = Regex(
        """/(?:hls|dash|stream|video|manifest|playlist|master|player)[^?#]*\.(?:m3u8|mp4|webm|mpd|json)""",
        RegexOption.IGNORE_CASE
    )

    fun isLikelyVideoStreamUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val lower = clean.lowercase(Locale.ROOT)
        if (lower.contains(".ts?") || lower.endsWith(".ts") || lower.contains(".m4s") || lower.contains("init.mp4")) {
            // Skip individual HLS/DASH transport chunks; keep full files or .m3u8 playlists
            return false
        }
        if (lower.contains("googlevideo.com") && lower.contains("range=")) {
            // Skip partial DASH MSE segments
            return false
        }
        if (lower.contains("doubleclick") || lower.contains("googlesyndication") || lower.contains("adsystem") ||
            lower.contains("/ads/") || lower.contains("analytics") || lower.contains("pixel.") ||
            lower.contains("telemetry") || lower.contains("/beacon")
        ) {
            return false
        }
        if (MEDIA_URL_REGEX.containsMatchIn(lower)) return true
        if (STREAM_PATH_REGEX.containsMatchIn(lower)) return true
        if (lower.contains("mime=video") || lower.contains("mime_type=video") || lower.contains("content_type=video") ||
            lower.contains("format=mp4") || lower.contains("format=m3u8") || lower.contains("m3u8=true")
        ) {
            return true
        }
        return false
    }

    val VIDEO_SCANNER_JS = """
        (function() {
          try {
            var curUrl = window.location.href || '';
            var pageTitle = (document.title || '').replace(/\s+/g, ' ').trim();
            var ogTitleMeta = document.querySelector('meta[property="og:title"], meta[name="twitter:title"]');
            if (ogTitleMeta && ogTitleMeta.getAttribute('content')) {
              pageTitle = ogTitleMeta.getAttribute('content').trim() || pageTitle;
            }
            function absUrl(u) {
              if (!u) return '';
              u = ('' + u).trim();
              if (!u || u.indexOf('blob:') === 0 || u.indexOf('data:') === 0 || u.indexOf('javascript:') === 0) return '';
              try { return new URL(u, curUrl).href; } catch (e) { return ''; }
            }
            function metaContent(sel) {
              var m = document.querySelector(sel);
              return m ? (m.getAttribute('content') || '').trim() : '';
            }
            function fmtDur(sec) {
              if (!sec || !isFinite(sec) || sec <= 0) return '';
              var s = Math.floor(sec);
              var h = Math.floor(s / 3600);
              var m = Math.floor((s % 3600) / 60);
              var r = s % 60;
              var mm = (m < 10 && h > 0 ? '0' : '') + m;
              var rr = (r < 10 ? '0' : '') + r;
              return h > 0 ? (h + ':' + mm + ':' + rr) : (mm + ':' + rr);
            }
            var defaultThumb = absUrl(metaContent('meta[property="og:image"], meta[name="twitter:image"]'));
            var results = [];

            // 1. Scan all <video> elements in DOM
            var vidEls = document.querySelectorAll('video');
            for (var i = 0; i < vidEls.length; i++) {
              var v = vidEls[i];
              var poster = absUrl(v.getAttribute('poster')) || defaultThumb;
              var dur = fmtDur(v.duration);
              var vw = v.videoWidth || 0;
              var vh = v.videoHeight || 0;
              var resHint = (vw > 0 && vh > 0) ? (vw + 'x' + vh) : '';
              var sources = [];
              var seenSrc = {};
              function pushSrc(u, lbl, mime) {
                var a = absUrl(u);
                if (!a || seenSrc[a]) return;
                seenSrc[a] = true;
                sources.push({ url: a, label: (lbl || '').trim(), mime: (mime || '').trim(), res: resHint });
              }
              var srcEls = v.querySelectorAll('source');
              for (var j = 0; j < srcEls.length; j++) {
                var se = srcEls[j];
                var qLbl = se.getAttribute('label') || se.getAttribute('data-quality') || se.getAttribute('res') || se.getAttribute('size') || '';
                if (/^\d{3,4}$/.test(qLbl)) qLbl = qLbl + 'p';
                pushSrc(se.getAttribute('src') || se.getAttribute('data-src'), qLbl, se.getAttribute('type'));
              }
              pushSrc(v.currentSrc, resHint || '', '');
              pushSrc(v.getAttribute('src'), resHint || '', '');
              pushSrc(v.getAttribute('data-src') || v.getAttribute('data-video-url'), '', '');

              if (sources.length > 0) {
                var vTitle = v.getAttribute('title') || v.getAttribute('aria-label') || '';
                if (!vTitle) {
                  var parentCard = v.closest('article, figure, [data-title], .video-card, .post');
                  if (parentCard) {
                    var h = parentCard.querySelector('h1, h2, h3, figcaption');
                    if (h) vTitle = (h.innerText || h.textContent || '').trim();
                  }
                }
                results.push({
                  title: (vTitle || pageTitle || ('Vídeo ' + (results.length + 1))).slice(0, 120),
                  thumbnail: poster,
                  duration: dur,
                  sources: sources
                });
              }
            }

            // 2. Scan OpenGraph / Twitter / Schema.org / download links / inline player configs
            var extraSources = [];
            var extraSeen = {};
            function addExtra(u, lbl, mime) {
              var a = absUrl(u);
              if (!a || extraSeen[a]) return;
              if (/\.(png|jpe?g|webp|gif|svg|css|js)(\?|$)/i.test(a)) return;
              extraSeen[a] = true;
              extraSources.push({ url: a, label: lbl || '', mime: mime || '', res: '' });
            }
            var metaVids = document.querySelectorAll(
              'meta[property="og:video"], meta[property="og:video:url"], meta[property="og:video:secure_url"], ' +
              'meta[name="twitter:player:stream"], link[itemprop="contentUrl"]'
            );
            for (var m = 0; m < metaVids.length; m++) {
              var mv = metaVids[m].getAttribute('content') || metaVids[m].getAttribute('href') || '';
              if (/\.(mp4|m4v|webm|mov|m3u8)(\?|$)/i.test(mv) || /video/i.test(metaVids[m].getAttribute('type') || '')) {
                addExtra(mv, 'Meta', '');
              }
            }
            var ldScripts = document.querySelectorAll('script[type="application/ld+json"]');
            for (var l = 0; l < ldScripts.length; l++) {
              try {
                var txt = ldScripts[l].textContent || '';
                var urlRe = /"(?:contentUrl|url)"\s*:\s*"(https?:[^"]+\.(?:mp4|webm|mov|m3u8)[^"]*)"/gi;
                var match;
                while ((match = urlRe.exec(txt)) !== null) {
                  addExtra(match[1].replace(/\\\//g, '/'), '', '');
                }
              } catch (eLd) {}
            }
            var dlLinks = document.querySelectorAll('a[href*=".mp4"], a[href*=".webm"], a[href*=".m3u8"], a[href*=".mov"], [data-video-src], [data-mp4]');
            for (var d = 0; d < dlLinks.length && d < 25; d++) {
              var el = dlLinks[d];
              var u = el.getAttribute('href') || el.getAttribute('data-video-src') || el.getAttribute('data-mp4') || '';
              var t = (el.innerText || el.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
              addExtra(u, t.slice(0, 32), '');
            }

            // Scan iframes and embed elements for video players or direct stream embeds
            var iframes = document.querySelectorAll('iframe[src], embed[src]');
            for (var f = 0; f < iframes.length && f < 20; f++) {
              var fEl = iframes[f];
              var fSrc = fEl.getAttribute('src') || '';
              if (!fSrc || fSrc.indexOf('about:') === 0 || fSrc.indexOf('javascript:') === 0) continue;
              var fLow = fSrc.toLowerCase();
              if (/\.(mp4|m3u8|webm|mov|mpd)(\?|$)/i.test(fLow)) {
                addExtra(fSrc, 'Stream Embebido', '');
              } else if (/(?:embed|player|video|watch|stream|play|v\/)/i.test(fLow) && !/(?:recaptcha|google|facebook|twitter|ad|banner|analytics)/i.test(fLow)) {
                addExtra(fSrc, 'Reproductor Embebido', '');
              }
            }

            // Scan global player instances if available (JWPlayer, Video.js, etc.)
            try {
              if (window.jwplayer && typeof window.jwplayer === 'function') {
                for (var jwIdx = 0; jwIdx < 5; jwIdx++) {
                  try {
                    var jwP = window.jwplayer(jwIdx);
                    if (jwP && jwP.getPlaylist) {
                      var jwPl = jwP.getPlaylist() || [];
                      for (var jwI = 0; jwI < jwPl.length; jwI++) {
                        var jwSources = jwPl[jwI].sources || [];
                        for (var jwS = 0; jwS < jwSources.length; jwS++) {
                          if (jwSources[jwS].file) addExtra(jwSources[jwS].file, jwSources[jwS].label || 'JWPlayer', jwSources[jwS].type || '');
                        }
                      }
                    }
                  } catch (eJwP) {}
                }
              }
            } catch (eGlob) {}

            // Scan inline scripts and JSON blobs (Instagram Relay/Hydration, JWPlayer, Video.js, MSE pages)
            var isInstagramHost = /instagram\.com/i.test(window.location.hostname || '');
            var hasBlobVideo = !!document.querySelector('video[src^="blob:"]');
            var maxScriptLen = (isInstagramHost || hasBlobVideo) ? 1000000 : 250000;
            var scripts = document.querySelectorAll('script:not([src]), script[type="application/json"]');
            for (var s = 0; s < scripts.length && s < 45; s++) {
              var sc = scripts[s].textContent || '';
              if (!sc || sc.length > maxScriptLen) continue;

              // 1. Direct absolute media URLs (including escaped \/ and \u0026)
              var mediaMatches = sc.match(/https?:\\?\/\\?\/[^"'\s<>\\]+\.(?:mp4|m3u8|webm|mov|mpd)(?:(?:\?|\\u0026)[^"'\s<>\\]*)?/gi);
              if (mediaMatches) {
                for (var mmIdx = 0; mmIdx < mediaMatches.length && mmIdx < 24; mmIdx++) {
                  var cleaned = mediaMatches[mmIdx]
                    .replace(/\\\//g, '/')
                    .replace(/\\u0026/gi, '&')
                    .replace(/&amp;/gi, '&');
                  addExtra(cleaned, '', '');
                }
              }

              // 2. Relative media URLs
              var relMatches = sc.match(/["'](\/(?:[^"'\s<>]+\/)*[^"'\s<>]+\.(?:mp4|m3u8|webm)(?:\?[^"'\s<>]*)?)["']/gi);
              if (relMatches) {
                for (var rmIdx = 0; rmIdx < relMatches.length && rmIdx < 8; rmIdx++) {
                  var relClean = relMatches[rmIdx].replace(/^["']|["']$/g, '');
                  addExtra(relClean, '', '');
                }
              }

              // 3. Player / Instagram JSON fields (video_url, playable_url_quality_hd, playback_url, video_versions, contentUrl)
              var fieldMatches = sc.match(/(?:"?(?:file|source|src|video_url|stream_url|hls_url|playback_url|playable_url|playable_url_quality_hd|contentUrl)"?\s*:\s*["'](https?:[^"']+)["']|"video_versions"\s*:\s*\[[^\]]*?"url"\s*:\s*["'](https?:[^"']+)["'])/gi);
              if (fieldMatches) {
                for (var fmIdx = 0; fmIdx < fieldMatches.length && fmIdx < 16; fmIdx++) {
                  var valM = fieldMatches[fmIdx].match(/["'](https?:[^"']+)["']/i);
                  if (valM && valM[1]) {
                    var valClean = valM[1]
                      .replace(/\\\//g, '/')
                      .replace(/\\u0026/gi, '&')
                      .replace(/&amp;/gi, '&');
                    if (/\.(mp4|m3u8|webm|mov|mkv)(\?|$)/i.test(valClean) || /(?:hls|dash|stream|video|cdninstagram|fbcdn)/i.test(valClean)) {
                      addExtra(valClean, isInstagramHost ? 'Instagram Stream' : 'Player Config', '');
                    }
                  }
                }
              }
            }

            if (extraSources.length > 0) {
              if (results.length === 0) {
                results.push({
                  title: pageTitle || 'Vídeo de la página',
                  thumbnail: defaultThumb,
                  duration: '',
                  sources: extraSources
                });
              } else {
                // Append unseen extra sources onto first video or as separate item if distinct host/path
                var existingUrls = {};
                for (var r = 0; r < results.length; r++) {
                  for (var ss = 0; ss < results[r].sources.length; ss++) {
                    existingUrls[results[r].sources[ss].url] = true;
                  }
                }
                var leftovers = [];
                for (var ex = 0; ex < extraSources.length; ex++) {
                  if (!existingUrls[extraSources[ex].url]) leftovers.push(extraSources[ex]);
                }
                if (leftovers.length > 0) {
                  results.push({
                    title: (pageTitle ? pageTitle + ' · Flujos detectados' : 'Flujos detectados'),
                    thumbnail: defaultThumb,
                    duration: '',
                    sources: leftovers
                  });
                }
              }
            }

            return JSON.stringify({
              pageUrl: curUrl,
              pageTitle: pageTitle,
              thumbnail: defaultThumb,
              videos: results
            });
          } catch (err) {
            return JSON.stringify({ pageUrl: window.location.href || '', pageTitle: document.title || '', videos: [], error: String(err) });
          }
        })();
    """.trimIndent()

    internal fun inferQualityMeta(rawUrl: String, labelHint: String = "", resHint: String = ""): Triple<String, String, Int> {
        val combined = "$labelHint $resHint $rawUrl".lowercase(Locale.ROOT)
        val resMatch = Regex("""(\d{3,4})\s*[x×]\s*(\d{3,4})""").find(combined)
        val heightFromDims = resMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
        val pMatch = Regex("""(?:^|[^0-9])(2160|1440|1080|720|540|480|360|240|144)p?(?:[^0-9]|$)""").find(combined)
        val heightFromP = pMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
        val rankHeight = heightFromDims ?: heightFromP ?: when {
            combined.contains("4k") || combined.contains("uhd") -> 2160
            combined.contains("fhd") || combined.contains("fullhd") -> 1080
            combined.contains("hd") -> 720
            combined.contains("sd") -> 480
            else -> 0
        }
        val cleanQuality = when {
            labelHint.isNotBlank() && !labelHint.startsWith("http") -> labelHint.take(28)
            rankHeight >= 2160 -> "2160p (4K)"
            rankHeight > 0 -> "${rankHeight}p"
            rawUrl.contains(".m3u8", ignoreCase = true) -> "HLS Adaptativo"
            else -> "Calidad original"
        }
        val cleanRes = resMatch?.let { "${it.groupValues[1]}×${it.groupValues[2]}" }
            ?: if (rankHeight > 0) "${rankHeight}p" else ""
        return Triple(cleanQuality, cleanRes, rankHeight)
    }

    internal fun inferExtAndMime(url: String, mimeHint: String = ""): Pair<String, String> {
        val lowerUrl = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val lowerMime = mimeHint.lowercase(Locale.ROOT)
        return when {
            lowerUrl.endsWith(".m3u8") || lowerMime.contains("mpegurl") -> "mp4" to "application/x-mpegURL"
            lowerUrl.endsWith(".mpd") || lowerMime.contains("dash") -> "mp4" to "application/dash+xml"
            lowerUrl.endsWith(".webm") || lowerMime.contains("webm") -> "webm" to "video/webm"
            lowerUrl.endsWith(".mov") || lowerMime.contains("quicktime") -> "mov" to "video/quicktime"
            lowerUrl.endsWith(".mkv") || lowerMime.contains("matroska") -> "mkv" to "video/x-matroska"
            lowerUrl.endsWith(".m4a") || lowerUrl.endsWith(".mp3") || lowerMime.startsWith("audio/") -> {
                val aExt = if (lowerUrl.endsWith(".mp3") || lowerMime.contains("mpeg")) "mp3" else "m4a"
                aExt to (mimeHint.ifBlank { "audio/$aExt" })
            }
            else -> "mp4" to (mimeHint.ifBlank { "video/mp4" })
        }
    }

    fun parseScannedVideosJson(
        rawEvalResult: String?,
        pageUrl: String,
        pageTitle: String,
        sniffedStreams: List<SniffedVideoStream> = emptyList(),
        cookies: String = "",
        userAgent: String = ""
    ): List<DetectedWebVideoItem> {
        val items = mutableListOf<DetectedWebVideoItem>()
        val seenUrls = HashSet<String>()
        var fallbackThumb = ""
        var resolvedPageTitle = pageTitle.trim().ifBlank { "Vídeo web" }

        val unwrapped = unwrapEvaluateJsString(rawEvalResult)
        if (!unwrapped.isNullOrBlank()) {
            runCatching {
                val root = Json.parseToJsonElement(unwrapped).jsonObject
                val jsTitle = root["pageTitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (jsTitle.isNotBlank()) resolvedPageTitle = jsTitle
                fallbackThumb = root["thumbnail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

                val arr = root["videos"] as? JsonArray ?: JsonArray(emptyList())
                for (i in 0 until arr.size) {
                    val vObj = arr[i] as? JsonObject ?: continue
                    val vTitle = vObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank {
                        if (arr.size > 1) "$resolvedPageTitle #${i + 1}" else resolvedPageTitle
                    }
                    val vThumb = vObj["thumbnail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { fallbackThumb }
                    val vDur = vObj["duration"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val srcArr = vObj["sources"] as? JsonArray ?: JsonArray(emptyList())
                    val options = mutableListOf<Pair<Int, VideoQualityOption>>()

                    for (j in 0 until srcArr.size) {
                        val sObj = srcArr[j] as? JsonObject ?: continue
                        val url = sObj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                            continue
                        }
                        if (!seenUrls.add(url)) continue
                        val lbl = sObj["label"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val mime = sObj["mime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val res = sObj["res"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val isHls = url.contains(".m3u8", ignoreCase = true) || mime.contains("mpegurl", ignoreCase = true)
                        val (qLabel, resText, rank) = inferQualityMeta(url, lbl, res)
                        val (ext, cleanMime) = inferExtAndMime(url, mime)
                        val tag = if (isHls) "HLS" else ext.uppercase(Locale.ROOT)
                        options.add(
                            rank to VideoQualityOption(
                                id = "opt_${items.size}_${options.size}",
                                label = "$qLabel · $tag",
                                qualityLabel = qLabel,
                                resolutionText = resText,
                                ext = ext,
                                mimeType = cleanMime,
                                downloadUrl = url,
                                referer = pageUrl,
                                userAgent = userAgent,
                                cookies = cookies,
                                isHls = isHls
                            )
                        )
                    }
                    if (options.isNotEmpty()) {
                        items.add(
                            DetectedWebVideoItem(
                                id = "web_vid_${items.size}",
                                title = vTitle,
                                sourcePageUrl = pageUrl,
                                thumbnailUrl = vThumb,
                                durationText = vDur,
                                options = options.sortedByDescending { it.first }.map { it.second }
                            )
                        )
                    }
                }
            }
        }

        // Merge network-sniffed media URLs that weren't directly visible in DOM
        val extraSniffed = sniffedStreams
            .filter { s -> isLikelyVideoStreamUrl(s.url) && seenUrls.add(s.url) }
        if (extraSniffed.isNotEmpty()) {
            val m3u8Urls = extraSniffed.filter { it.url.contains(".m3u8", ignoreCase = true) }
            val directUrls = extraSniffed.filterNot { it.url.contains(".m3u8", ignoreCase = true) }

            if (directUrls.isNotEmpty()) {
                val directOpts = directUrls.mapIndexed { idx, s ->
                    val (qLabel, resText, rank) = inferQualityMeta(s.url)
                    val (ext, cleanMime) = inferExtAndMime(s.url, s.mimeHint)
                    rank to VideoQualityOption(
                        id = "sniff_dir_$idx",
                        label = "$qLabel · ${ext.uppercase(Locale.ROOT)}",
                        qualityLabel = qLabel,
                        resolutionText = resText,
                        ext = ext,
                        mimeType = cleanMime,
                        downloadUrl = s.url,
                        referer = s.referer.ifBlank { pageUrl },
                        userAgent = s.userAgent.ifBlank { userAgent },
                        cookies = cookies,
                        isHls = false
                    )
                }.sortedByDescending { it.first }.map { it.second }

                // If multiple distinct MP4s look like separate videos rather than quality variants, expose them cleanly
                items.add(
                    DetectedWebVideoItem(
                        id = "sniff_direct_group",
                        title = if (items.isEmpty()) resolvedPageTitle else "$resolvedPageTitle · Vídeo capturado en red",
                        sourcePageUrl = pageUrl,
                        thumbnailUrl = fallbackThumb,
                        options = directOpts
                    )
                )
            }

            m3u8Urls.forEachIndexed { idx, s ->
                items.add(
                    DetectedWebVideoItem(
                        id = "sniff_hls_$idx",
                        title = if (items.isEmpty() && idx == 0) resolvedPageTitle else "$resolvedPageTitle · Stream HLS #${idx + 1}",
                        sourcePageUrl = pageUrl,
                        thumbnailUrl = fallbackThumb,
                        options = listOf(
                            VideoQualityOption(
                                id = "hls_master_$idx",
                                label = "HLS Adaptativo · MP4",
                                qualityLabel = "HLS Adaptativo",
                                ext = "mp4",
                                mimeType = "application/x-mpegURL",
                                downloadUrl = s.url,
                                referer = s.referer.ifBlank { pageUrl },
                                userAgent = s.userAgent.ifBlank { userAgent },
                                cookies = cookies,
                                isHls = true
                            )
                        )
                    )
                )
            }
        }

        return items
    }

    fun parseMasterM3u8Variants(
        playlistText: String,
        playlistUrl: String,
        referer: String = "",
        userAgent: String = "",
        cookies: String = ""
    ): List<VideoQualityOption> {
        val base = runCatching { URL(playlistUrl) }.getOrNull() ?: return emptyList()
        val lines = playlistText.lineSequence().map { it.trim() }.toList()
        val variants = mutableListOf<Pair<Long, VideoQualityOption>>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val bandwidth = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                val resolution = Regex("""RESOLUTION=(\d+x\d+)""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1).orEmpty()
                val nameAttr = Regex("""NAME=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(line)?.groupValues?.getOrNull(1).orEmpty()

                var nextUri = ""
                var j = i + 1
                while (j < lines.size) {
                    val cand = lines[j]
                    if (cand.isNotBlank() && !cand.startsWith("#")) {
                        nextUri = cand
                        break
                    }
                    j++
                }
                if (nextUri.isNotBlank()) {
                    val abs = runCatching { URL(base, nextUri).toString() }.getOrNull()
                    if (!abs.isNullOrBlank()) {
                        val height = resolution.substringAfter('x', "").toIntOrNull() ?: 0
                        val qLabel = when {
                            nameAttr.isNotBlank() -> nameAttr
                            height >= 2160 -> "2160p (4K)"
                            height > 0 -> "${height}p"
                            bandwidth >= 3_500_000L -> "Alta (${bandwidth / 1000} kbps)"
                            bandwidth >= 1_200_000L -> "Media (${bandwidth / 1000} kbps)"
                            bandwidth > 0L -> "Ligera (${bandwidth / 1000} kbps)"
                            else -> "HLS Stream"
                        }
                        val score = (height.toLong() * 10_000_000L) + bandwidth
                        variants.add(
                            score to VideoQualityOption(
                                id = "hls_v_${variants.size}",
                                label = "$qLabel · HLS",
                                qualityLabel = qLabel,
                                resolutionText = resolution,
                                ext = "mp4",
                                mimeType = "application/x-mpegURL",
                                downloadUrl = abs,
                                referer = referer.ifBlank { playlistUrl },
                                userAgent = userAgent,
                                cookies = cookies,
                                isHls = true
                            )
                        )
                    }
                }
                i = j + 1
            } else {
                i++
            }
        }

        return variants
            .sortedByDescending { it.first }
            .distinctBy { it.second.downloadUrl }
            .map { it.second }
    }

    suspend fun expandHlsVariants(
        items: List<DetectedWebVideoItem>,
        referer: String = "",
        userAgent: String = "",
        cookies: String = ""
    ): List<DetectedWebVideoItem> = withContext(Dispatchers.IO) {
        items.map { item ->
            val expandedOptions = mutableListOf<VideoQualityOption>()
            val seen = HashSet<String>()
            item.options.forEach { opt ->
                if (opt.isHls) {
                    val txt = runCatching {
                        HighSpeedDownloadEngine.fetchTextFast(
                            urlStr = opt.downloadUrl,
                            referer = opt.referer.ifBlank { referer },
                            userAgent = opt.userAgent.ifBlank { userAgent },
                            cookies = opt.cookies.ifBlank { cookies }
                        )
                    }.getOrNull()
                    if (!txt.isNullOrBlank() && txt.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                        val subVariants = parseMasterM3u8Variants(
                            playlistText = txt,
                            playlistUrl = opt.downloadUrl,
                            referer = opt.referer.ifBlank { referer },
                            userAgent = opt.userAgent.ifBlank { userAgent },
                            cookies = opt.cookies.ifBlank { cookies }
                        )
                        if (subVariants.isNotEmpty()) {
                            subVariants.forEach { v ->
                                if (seen.add(v.downloadUrl)) expandedOptions.add(v)
                            }
                            return@forEach
                        }
                    }
                }
                if (seen.add(opt.downloadUrl)) {
                    expandedOptions.add(opt)
                }
            }
            item.copy(options = expandedOptions)
        }
    }

    private fun unwrapEvaluateJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val trimmed = raw.trim()
        return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            runCatching { Json.parseToJsonElement(trimmed).jsonPrimitive.contentOrNull }.getOrNull()
        } else {
            trimmed
        }
    }
}
