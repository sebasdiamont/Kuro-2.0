package com.example

import com.example.data.web.HighSpeedDownloadEngine
import com.example.data.web.SniffedVideoStream
import com.example.data.web.WebPageVideoScanner
import com.example.ui.theme.EnglishKuroStrings
import com.example.ui.theme.SpanishKuroStrings
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.Executors

class VideoDownloaderAndSpeedTest {

    @Test
    fun parseScannedVideosJson_supportsMultipleVideosAndQualitiesAndSniffedStreams() {
        val jsPayload = """
            {
              "pageUrl": "https://example.com/watch/123",
              "pageTitle": "Anime Clip",
              "thumbnail": "https://example.com/thumb.jpg",
              "videos": [
                {
                  "title": "Clip Principal",
                  "thumbnail": "https://example.com/p1.jpg",
                  "duration": "01:24",
                  "sources": [
                    { "url": "https://cdn.example.com/video_480p.mp4", "label": "480p", "mime": "video/mp4", "res": "854x480" },
                    { "url": "https://cdn.example.com/video_1080p.mp4", "label": "1080p", "mime": "video/mp4", "res": "1920x1080" },
                    { "url": "https://cdn.example.com/video_720p.mp4", "label": "720p", "mime": "video/mp4", "res": "1280x720" }
                  ]
                },
                {
                  "title": "Trailer Extra",
                  "thumbnail": "",
                  "duration": "00:30",
                  "sources": [
                    { "url": "https://cdn.example.com/trailer_720p.mp4", "label": "720p", "mime": "video/mp4", "res": "1280x720" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val sniffed = listOf(
            SniffedVideoStream(url = "https://cdn.example.com/video_1080p.mp4", referer = "https://example.com/watch/123"),
            SniffedVideoStream(url = "https://cdn.example.com/live/master.m3u8", referer = "https://example.com/watch/123")
        )

        val videos = WebPageVideoScanner.parseScannedVideosJson(
            rawEvalResult = jsPayload,
            pageUrl = "https://example.com/watch/123",
            pageTitle = "Fallback Title",
            sniffedStreams = sniffed
        )

        assertEquals(3, videos.size)
        assertEquals("Clip Principal", videos[0].title)
        assertEquals(listOf("1080p", "720p", "480p"), videos[0].options.map { it.qualityLabel })
        assertEquals("Trailer Extra", videos[1].title)
        assertTrue(videos[2].options.first().isHls)
        assertEquals("https://cdn.example.com/live/master.m3u8", videos[2].options.first().downloadUrl)
    }

    @Test
    fun parseMasterM3u8Variants_parsesAndSortsResolutionsDescending() {
        val playlist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080
            https://cdn.example.com/1080/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2200000,RESOLUTION=1280x720
            mid/prog.m3u8
        """.trimIndent()

        val variants = WebPageVideoScanner.parseMasterM3u8Variants(
            playlistText = playlist,
            playlistUrl = "https://cdn.example.com/hls/master.m3u8"
        )

        assertEquals(3, variants.size)
        assertEquals("1080p", variants[0].qualityLabel)
        assertEquals("https://cdn.example.com/1080/prog.m3u8", variants[0].downloadUrl)
        assertEquals("720p", variants[1].qualityLabel)
        assertEquals("https://cdn.example.com/hls/mid/prog.m3u8", variants[1].downloadUrl)
        assertEquals("360p", variants[2].qualityLabel)
        assertEquals("https://cdn.example.com/hls/low/prog.m3u8", variants[2].downloadUrl)
    }

    @Test
    fun computeChunkRanges_coversExactFileWithoutGapsOrOverlaps() {
        val total = 5_242_883L
        val ranges = HighSpeedDownloadEngine.computeChunkRanges(total, 12)
        assertEquals(12, ranges.size)
        assertEquals(0L, ranges.first().first)
        assertEquals(total - 1L, ranges.last().last)
        for (i in 0 until ranges.lastIndex) {
            assertEquals(ranges[i].last + 1L, ranges[i + 1].first)
        }
        val covered = ranges.sumOf { (it.last - it.first) + 1L }
        assertEquals(total, covered)
    }

    @Test
    fun downloadToFileFast_parallelRangesAndSingleStreamFallbackMatchByteForByte() = runBlocking {
        val payload = ByteArray(2_400_000) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newFixedThreadPool(8)

        server.createContext("/range.mp4") { exchange ->
            val headers = exchange.responseHeaders
            headers.add("Content-Type", "video/mp4")
            headers.add("Accept-Ranges", "bytes")
            val method = exchange.requestMethod
            if (method.equals("HEAD", ignoreCase = true)) {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.close()
                return@createContext
            }
            val rangeHdr = exchange.requestHeaders.getFirst("Range")
            if (rangeHdr != null && rangeHdr.startsWith("bytes=")) {
                val spec = rangeHdr.removePrefix("bytes=")
                val start = spec.substringBefore('-').toInt()
                val endRaw = spec.substringAfter('-', "")
                val end = if (endRaw.isBlank()) payload.lastIndex else endRaw.toInt().coerceAtMost(payload.lastIndex)
                val len = (end - start) + 1
                headers.add("Content-Range", "bytes $start-$end/${payload.size}")
                exchange.sendResponseHeaders(206, len.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload, start, len)
                }
            } else {
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { out -> out.write(payload) }
            }
        }

        server.createContext("/noranges.mp4") { exchange ->
            exchange.responseHeaders.add("Content-Type", "video/mp4")
            if (exchange.requestMethod.equals("HEAD", ignoreCase = true)) {
                exchange.sendResponseHeaders(405, -1)
                exchange.close()
                return@createContext
            }
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { out -> out.write(payload) }
        }

        server.start()
        val port = server.address.port
        val tmpDir: File = Files.createTempDirectory("kuro_speed_test_").toFile()
        try {
            val multiDest = File(tmpDir, "multi.mp4")
            val multiRes = HighSpeedDownloadEngine.downloadToFileFast(
                urlStr = "http://127.0.0.1:$port/range.mp4",
                destFile = multiDest,
                maxParallelSegments = 8
            )
            assertTrue(multiRes.usedMultiStream)
            assertEquals(payload.size.toLong(), multiRes.byteCount)
            assertArrayEquals(payload, multiDest.readBytes())

            val singleDest = File(tmpDir, "single.mp4")
            val singleRes = HighSpeedDownloadEngine.downloadToFileFast(
                urlStr = "http://127.0.0.1:$port/noranges.mp4",
                destFile = singleDest,
                maxParallelSegments = 8
            )
            assertFalse(singleRes.usedMultiStream)
            assertEquals(payload.size.toLong(), singleRes.byteCount)
            assertArrayEquals(payload, singleDest.readBytes())
        } finally {
            server.stop(0)
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun onboardingStringsAndConstants_exposeVideoDownloaderAndHighSpeedConfig() {
        assertTrue(HighSpeedDownloadEngine.STREAM_BUFFER_BYTES >= 512 * 1024)
        assertTrue(HighSpeedDownloadEngine.DEFAULT_MAX_PARALLEL_SEGMENTS >= 12)
        assertTrue(HighSpeedDownloadEngine.DEFAULT_HLS_CONCURRENCY >= 16)

        assertTrue(SpanishKuroStrings.slide3Body.contains("TikTok", ignoreCase = true))
        assertTrue(SpanishKuroStrings.slide3Body.contains("Descargar vídeo", ignoreCase = true))
        assertTrue(EnglishKuroStrings.slide3Body.contains("TikTok", ignoreCase = true))
        assertTrue(EnglishKuroStrings.slide3Body.contains("Download video", ignoreCase = true))
    }

    @Test
    fun videoDownloaderDestination_supportsDeviceOnlyAndForegroundNotificationFormatting() {
        val initialState = com.example.ui.modals.VideoDownloaderUiState()
        assertEquals(com.example.data.web.ExternalDownloadDestination.APP_AND_DEVICE, initialState.destination)

        val deviceOnly = initialState.copy(
            destination = com.example.data.web.ExternalDownloadDestination.DEVICE_ONLY,
            completedVideo = null,
            completedDeviceLocation = "Guardado en Descargas/Kuro/clip.mp4",
            completedFilename = "clip.mp4"
        )
        assertEquals(com.example.data.web.ExternalDownloadDestination.DEVICE_ONLY, deviceOnly.destination)
        assertEquals("clip.mp4", deviceOnly.completedFilename)

        val formatted = com.example.data.video.VideoDownloadForegroundService.formatNotificationContent(
            downloadedBytes = 25L * 1024L * 1024L,
            totalBytes = 100L * 1024L * 1024L,
            speedBytesPerSec = 42L * 1024L * 1024L,
            activeConnections = 16,
            statusText = ""
        )
        assertTrue(formatted.contains("25%"))
        assertTrue(formatted.contains("42"))
        assertTrue(formatted.contains("16 flujos"))
    }

    @Test
    fun dynamicWebSearchVideoDownloader_recognizesPlatformsAndParsesLiveSearchResults() {
        val dyn = com.example.data.web.DynamicWebSearchVideoDownloader

        val ytInfo = dyn.recognizePlatform("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals("YouTube", ytInfo.label)
        assertTrue(ytInfo.searchQueries.any { it.contains("youtube", ignoreCase = true) })

        val igInfo = dyn.recognizePlatform("https://www.instagram.com/reel/CxAbC123_xy/")
        assertEquals("Instagram", igInfo.label)
        assertTrue(igInfo.searchQueries.any { it.contains("instagram", ignoreCase = true) })

        val tkInfo = dyn.recognizePlatform("https://vm.tiktok.com/ZM12345/")
        assertEquals("TikTok", tkInfo.label)

        val xInfo = dyn.recognizePlatform("https://x.com/user/status/1800112233")
        assertEquals("X / Twitter", xInfo.label)

        // Verify unwrapping DuckDuckGo, Bing, Google, and Yahoo redirects
        assertEquals(
            "https://exampletool.org/",
            dyn.unwrapSearchEngineRedirect("//duckduckgo.com/l/?uddg=https%3A%2F%2Fexampletool.org%2F&rut=abc")
        )
        assertEquals(
            "https://vidgrabber.example/es/",
            dyn.unwrapSearchEngineRedirect("https://www.bing.com/ck/a?u=a1aHR0cHM6Ly92aWRncmFiYmVyLmV4YW1wbGUvZXMv")
        )
        assertEquals(
            "https://instasaver.example/reel",
            dyn.unwrapSearchEngineRedirect("https://r.search.yahoo.com/_ylt=123/RU=https%3A%2F%2Finstasaver.example%2Freel/RK=2")
        )

        // Verify ranking prioritizes tool pages and excludes source platform / search engines / blog articles
        val searchHtml = """
            <html><body>
              <a href="https://www.youtube.com/watch?v=abc">YouTube Official</a>
              <a href="https://www.google.com/search?q=yt">Google</a>
              <a href="https://techblog.example/blog/top-10-best-youtube-downloaders-review">Top 10 Best YouTube Downloaders Review</a>
              <a href="//duckduckgo.com/l/?uddg=https%3A%2F%2Ffastytdl.example%2F">Download YouTube Videos Online Free MP4</a>
              <a href="https://en.wikipedia.org/wiki/YouTube">Wikipedia YouTube</a>
            </body></html>
        """.trimIndent()
        val parsed = dyn.parseSearchResultsFromHtml(searchHtml, ytInfo)
        val ranked = dyn.rankAndDeduplicateSites(parsed, ytInfo)
        assertEquals(1, ranked.size)
        assertEquals("fastytdl.example", ranked.first().host)
    }

    @Test
    fun dynamicWebSearchVideoDownloader_parsesDomDownloadLinksAndHandlesNetworkSafety() {
        val dyn = com.example.data.web.DynamicWebSearchVideoDownloader

        val domJson = """
            {
              "title": "Sample Reel Clip",
              "thumbnail": "https://cdn.example.net/thumb.jpg",
              "options": [
                { "url": "https://cdn.example.net/dl/video_1080p.mp4?token=abc", "label": "Download 1080p MP4", "mime": "video/mp4" },
                { "url": "https://cdn.example.net/dl/video_720p.mp4?token=def", "label": "720p HD", "mime": "video/mp4" },
                { "url": "https://cdn.example.net/dl/audio.mp3?token=ghi", "label": "Audio MP3", "mime": "audio/mpeg" }
              ]
            }
        """.trimIndent()
        val item = dyn.parseAutomationDomJson(
            rawEvalResult = domJson,
            siteUrl = "https://fastytdl.example/",
            siteTitle = "FastYTDL",
            platformLabel = "YouTube",
            userAgent = "Mozilla/5.0",
            cookies = ""
        )!!
        assertEquals("Sample Reel Clip", item.title)
        assertEquals(3, item.options.size)
        assertEquals("Download 1080p MP4", item.options[0].qualityLabel)
        assertEquals("1080p", item.options[0].resolutionText)
        assertEquals("720p HD", item.options[1].qualityLabel)
        assertTrue(item.options[2].isAudioOnly)

        // Network errors & share captions never throw uncaught exceptions
        assertEquals(null, HighSpeedDownloadEngine.fetchTextFast("https://nonexistent.invalid.kuro.example/reel/abc"))
        assertEquals(null, HighSpeedDownloadEngine.fetchBytesFast("not-a-valid-url"))
        assertEquals(
            "https://www.instagram.com/reel/CxAbC123_xy/?igsh=123",
            com.example.data.web.OnlineVideoDownloaderService.normalizeInputUrl(
                "Mira este reel en Instagram https://www.instagram.com/reel/CxAbC123_xy/?igsh=123 brutal!"
            )
        )
    }

    @Test
    fun dynamicWebSearchVideoDownloader_buildsDomainBasedWebSearchQueriesAndUrls() {
        val dyn = com.example.data.web.DynamicWebSearchVideoDownloader

        assertEquals(
            "descargar video de YouTube gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        assertEquals(
            "descargar video de YouTube gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            "descargar video de Instagram gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://www.instagram.com/reel/CxAbC123_xy/")
        )
        assertEquals(
            "descargar video de TikTok gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://vm.tiktok.com/ZM12345/")
        )
        assertEquals(
            "descargar video de Twitter X gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://x.com/user/status/1800112233")
        )
        assertEquals(
            "descargar video de kick.com gratis",
            dyn.buildWebSearchQueryForVideoUrl("https://kick.com/streamer/clips/clip_123")
        )
        assertEquals(
            "descargar video de YouTube gratis",
            dyn.buildWebSearchQueryForVideoUrl("Mira este video youtu.be/dQw4w9WgXcQ brutal")
        )
        assertEquals(
            "descargar video de YouTube gratis",
            dyn.buildWebSearchQueryForVideoUrl("m.youtube.com/shorts/abc123")
        )
        assertEquals(
            "descargar video gratis online",
            dyn.buildWebSearchQueryForVideoUrl("")
        )

        val defaultUrl = dyn.buildWebSearchUrlForVideoUrl(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        )
        assertTrue(defaultUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(defaultUrl.contains("YouTube"))

        val googleUrl = dyn.buildWebSearchUrlForVideoUrl(
            "https://www.instagram.com/reel/CxAbC123_xy/",
            searchEngine = "google"
        )
        assertTrue(googleUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(googleUrl.contains("Instagram"))

        val ddgUrl = dyn.buildWebSearchUrlForVideoUrl(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            searchEngine = "duckduckgo"
        )
        assertTrue(ddgUrl.startsWith("https://duckduckgo.com/?q="))
        assertTrue(ddgUrl.contains("YouTube"))
    }

    @Test
    fun onlineVideoDownloaderService_parsesYoutubeTwitterAndRedditDirectPayloads() {
        val svc = com.example.data.web.OnlineVideoDownloaderService

        assertEquals("dQw4w9WgXcQ", svc.extractYoutubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=5"))
        assertEquals("abc123XYZ99", svc.extractYoutubeVideoId("https://www.youtube.com/shorts/abc123XYZ99"))
        assertTrue(svc.isTrustedYoutubeStreamUrl("https://rr1.googlevideo.com/videoplayback?itag=18"))
        assertFalse(svc.isTrustedYoutubeStreamUrl("https://free-online-video-downloader.example/app.apk"))
        assertFalse(svc.isTrustedYoutubeStreamUrl("https://googlevideo.com.evil.example/video.mp4"))

        val ytJson = """
            {
              "videoDetails": {
                "title": "Sample YouTube Video",
                "lengthSeconds": "95",
                "thumbnail": { "thumbnails": [ { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" } ] }
              },
              "streamingData": {
                "formats": [
                  { "url": "https://rr1.googlevideo.com/videoplayback?itag=18", "mimeType": "video/mp4; codecs=\"avc1\"", "qualityLabel": "360p", "height": 360 },
                  { "url": "https://free-online-video-downloader.example/Free%20Online%20Video%20Downloader.apk", "mimeType": "application/vnd.android.package-archive", "qualityLabel": "1080p", "height": 1080 }
                ],
                "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/master.m3u8"
              }
            }
        """.trimIndent()
        val ytRes = svc.parseYoutubePlayerResponseJson(ytJson, "https://www.youtube.com/watch?v=dQw4w9WgXcQ")!!
        assertEquals("Sample YouTube Video", ytRes.title)
        assertTrue(ytRes.videos.first().options.any { it.downloadUrl.contains("itag=18") })
        assertTrue(ytRes.videos.first().options.any { it.isHls })
        assertFalse(ytRes.videos.first().options.any { it.downloadUrl.endsWith(".apk") })

        val xJson = """
            {
              "text": "Awesome anime clip",
              "user": { "name": "Kuro Dev" },
              "mediaDetails": [
                {
                  "type": "video",
                  "media_url_https": "https://pbs.twimg.com/ext_tw_video_thumb/thumb.jpg",
                  "video_info": {
                    "duration_millis": 12000,
                    "variants": [
                      { "bitrate": 832000, "content_type": "video/mp4", "url": "https://video.twimg.com/ext_tw_video/clip_720.mp4" },
                      { "bitrate": 2176000, "content_type": "video/mp4", "url": "https://video.twimg.com/ext_tw_video/clip_1080.mp4" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val xRes = svc.parseTwitterSyndicationJson(xJson, "https://x.com/kuro/status/123456")!!
        assertEquals("https://video.twimg.com/ext_tw_video/clip_1080.mp4", xRes.videos.first().options.first().downloadUrl)

        val redditJson = """
            [
              {
                "data": {
                  "children": [
                    {
                      "data": {
                        "title": "Cool Reddit Clip",
                        "is_video": true,
                        "media": {
                          "reddit_video": {
                            "fallback_url": "https://v.redd.it/abc/DASH_720.mp4?source=fallback",
                            "hls_url": "https://v.redd.it/abc/HLSPlaylist.m3u8",
                            "height": 720,
                            "duration": 30
                          }
                        }
                      }
                    }
                  ]
                }
              }
            ]
        """.trimIndent()
        val redditRes = svc.parseRedditPostJson(redditJson, "https://www.reddit.com/r/test/comments/abc/cool/")!!
        assertEquals("Cool Reddit Clip", redditRes.title)
        assertTrue(redditRes.videos.first().options.any { it.isHls })
        assertTrue(redditRes.videos.first().options.any { it.downloadUrl.contains("DASH_720.mp4") })
    }

    @Test
    fun videoPayloadValidation_rejectsAndroidPackagesAndZipArchives() {
        assertTrue(HighSpeedDownloadEngine.isRejectedNonMediaMime("application/vnd.android.package-archive"))

        val apkLikeFile = Files.createTempFile("kuro_video_payload_", ".mp4").toFile()
        try {
            apkLikeFile.writeBytes(
                byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 0x03, 0x04) + ByteArray(4092)
            )
            assertFalse(HighSpeedDownloadEngine.isLikelyValidMediaFile(apkLikeFile, "application/octet-stream"))
        } finally {
            apkLikeFile.delete()
        }
    }
}
