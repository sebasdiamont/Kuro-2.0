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
    fun youtubeOnlineResolvers_extractVideoIdsAndParseAllServices() {
        val yt = com.example.data.web.YouTubeOnlineResolvers
        assertEquals("dQw4w9WgXcQ", yt.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s"))
        assertEquals("dQw4w9WgXcQ", yt.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", yt.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share"))
        assertEquals("dQw4w9WgXcQ", yt.extractYouTubeVideoId("https://m.youtube.com/live/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", yt.extractYouTubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))

        val innerTubeJson = """
            {
              "playabilityStatus": { "status": "OK" },
              "videoDetails": {
                "title": "Test YouTube Clip",
                "author": "Kuro Channel",
                "lengthSeconds": "125",
                "thumbnail": { "thumbnails": [ { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq.jpg" } ] }
              },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/master.m3u8",
                "formats": [
                  { "url": "https://rr1.googlevideo.com/videoplayback?itag=22", "mimeType": "video/mp4; codecs=\"avc1\"", "qualityLabel": "720p", "width": 1280, "height": 720, "contentLength": "12000000" },
                  { "signatureCipher": "s=encrypted", "mimeType": "video/mp4", "qualityLabel": "360p", "height": 360 }
                ],
                "adaptiveFormats": [
                  { "url": "https://rr1.googlevideo.com/videoplayback?itag=140", "mimeType": "audio/mp4; codecs=\"mp4a\"", "bitrate": 128000, "contentLength": "2000000" }
                ]
              }
            }
        """.trimIndent()
        val itParsed = yt.parseInnerTubePlayerJson(innerTubeJson, "https://www.youtube.com/watch?v=dQw4w9WgXcQ")!!
        assertEquals("Test YouTube Clip", itParsed.title)
        assertEquals("02:05", itParsed.videos.first().durationText)
        assertEquals(3, itParsed.videos.first().options.size)
        assertTrue(itParsed.videos.first().options.first().isHls)
        assertTrue(itParsed.videos.first().options.any { it.qualityLabel == "720p" })
        assertTrue(itParsed.videos.first().options.any { it.isAudioOnly })

        val pipedJson = """
            {
              "title": "Piped Video",
              "uploader": "Creator",
              "thumbnailUrl": "https://pipedproxy.example/thumb.jpg",
              "duration": 65,
              "hls": "https://pipedproxy.example/master.m3u8",
              "videoStreams": [
                { "url": "https://pipedproxy.example/videoonly.mp4", "videoOnly": true, "quality": "1080p", "format": "MPEG_4" },
                { "url": "https://pipedproxy.example/muxed720.mp4", "videoOnly": false, "quality": "720p", "format": "MPEG_4" }
              ],
              "audioStreams": [
                { "url": "https://pipedproxy.example/audio.m4a", "bitrate": 131000, "format": "M4A" }
              ]
            }
        """.trimIndent()
        val pipedParsed = yt.parsePipedStreamsJson(pipedJson, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://pipedapi.kavin.rocks")!!
        assertFalse(pipedParsed.videos.first().options.any { it.downloadUrl.contains("videoonly.mp4") })
        assertTrue(pipedParsed.videos.first().options.any { it.downloadUrl.contains("muxed720.mp4") })

        val invJson = """
            {
              "title": "Invidious Video",
              "author": "Inv Author",
              "lengthSeconds": 90,
              "videoThumbnails": [ { "url": "/vi/dQw4w9WgXcQ/maxres.jpg" } ],
              "hlsUrl": "/api/manifest/hls_variant/id/dQw4w9WgXcQ/master.m3u8?local=true",
              "formatStreams": [
                { "url": "/latest_version?id=dQw4w9WgXcQ&itag=22&local=true", "qualityLabel": "720p", "resolution": "720p", "container": "mp4", "type": "video/mp4" }
              ]
            }
        """.trimIndent()
        val invParsed = yt.parseInvidiousVideoJson(invJson, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://inv.nadeko.net")!!
        assertTrue(invParsed.videos.first().options.any { it.downloadUrl.startsWith("https://inv.nadeko.net/latest_version") })

        val startJson = """{"success":true,"id":"job_999","info":{"title":"Cloud Clip","image":"https://img.example/a.jpg"}}"""
        val startParsed = yt.parseOceanSaverStartJson(startJson)!!
        assertEquals("job_999", startParsed.first)
        val progParsed = yt.parseOceanSaverProgressJson("""{"success":1,"progress":1000,"download_url":"https://cdn.oceansaver.in/dl/123.mp4"}""")!!
        assertEquals("https://cdn.oceansaver.in/dl/123.mp4", progParsed.first)
        assertFalse(progParsed.second)

        val watchHtml = """<script>var ytInitialPlayerResponse = {"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"Embedded YT"}};</script>"""
        val extracted = yt.extractYtInitialPlayerResponseJson(watchHtml)!!
        assertTrue(extracted.contains("\"Embedded YT\""))
    }

    @Test
    fun socialVideoResolvers_parseInstagramTwitterFacebookVimeoAndDailymotion() {
        val soc = com.example.data.web.SocialVideoResolvers
        assertEquals("CxAbC123_xy", soc.extractInstagramShortcode("https://www.instagram.com/reel/CxAbC123_xy/?igsh=123"))

        val igHtml = """<script>window.__additionalDataLoaded({"video_url":"https:\/\/cdninstagram.com\/v\/reel.mp4?a=1\u0026b=2","caption":"IG Reel"});</script>"""
        val igParsed = soc.parseInstagramEmbedHtml(igHtml, "https://www.instagram.com/reel/CxAbC123_xy/")!!
        assertEquals("https://cdninstagram.com/v/reel.mp4?a=1&b=2", igParsed.videos.first().options.first().downloadUrl)

        val twPath = soc.extractTwitterStatusPath("https://x.com/kurodev/status/180011223344/video/1?s=20")!!
        assertEquals("kurodev/status/180011223344" to "180011223344", twPath)

        val synJson = """
            {
              "text": "Syndication Clip",
              "user": { "name": "Kuro" },
              "mediaDetails": [
                {
                  "media_url_https": "https://pbs.twimg.com/thumb.jpg",
                  "video_info": {
                    "variants": [
                      { "content_type": "video/mp4", "bitrate": 832000, "url": "https://video.twimg.com/ext/vid/640x360/a.mp4" },
                      { "content_type": "video/mp4", "bitrate": 2176000, "url": "https://video.twimg.com/ext/vid/1280x720/a.mp4" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val twParsed = soc.parseTwitterSyndicationJson(synJson, "https://x.com/kurodev/status/180011223344")!!
        assertEquals("720p", twParsed.videos.first().options.first().qualityLabel)

        val fbHtml = """<script>{"browser_native_hd_url":"https:\/\/video.fbcdn.net\/hd.mp4?k=1","browser_native_sd_url":"https:\/\/video.fbcdn.net\/sd.mp4"}</script>"""
        val fbParsed = soc.parseFacebookHtml(fbHtml, "https://www.facebook.com/watch/?v=123")!!
        assertEquals(2, fbParsed.videos.first().options.size)

        val vimeoJson = """{"video":{"title":"Vimeo Short"},"request":{"files":{"progressive":[{"url":"https://vod.vimeo.com/720.mp4","quality":"720p","width":1280,"height":720}]}}}"""
        val vmParsed = soc.parseVimeoConfigJson(vimeoJson, "https://vimeo.com/12345")!!
        assertEquals("720p", vmParsed.videos.first().options.first().qualityLabel)

        val dmJson = """{"title":"DM Clip","qualities":{"720":[{"type":"video/mp4","url":"https://cdn.dm.com/720.mp4"}],"auto":[{"type":"application/x-mpegURL","url":"https://cdn.dm.com/master.m3u8"}]}}"""
        val dmParsed = soc.parseDailymotionMetaJson(dmJson, "https://www.dailymotion.com/video/x8abc")!!
        assertEquals(2, dmParsed.videos.first().options.size)
    }

    @Test
    fun networkErrorsAndShareText_neverThrowUncaughtExceptions() {
        // Unreachable / invalid domain must return null rather than throwing UnknownHostException
        val deadText = HighSpeedDownloadEngine.fetchTextFast("https://nonexistent.invalid.kuro.example/reel/abc")
        assertEquals(null, deadText)
        assertEquals(null, HighSpeedDownloadEngine.fetchBytesFast("not-a-valid-url"))

        // Share text with caption around URL should extract clean link
        val extractedIg = com.example.data.web.OnlineVideoDownloaderService.normalizeInputUrl(
            "Mira este reel en Instagram https://www.instagram.com/reel/CxAbC123_xy/?igsh=123 brutal!"
        )
        assertEquals("https://www.instagram.com/reel/CxAbC123_xy/?igsh=123", extractedIg)

        // Non-primitive JSON fields must not throw IllegalArgumentException
        val ytErrorObj = """{"error":{"code":403,"message":"blocked"},"playabilityStatus":{"status":"ERROR"}}"""
        assertEquals(null, com.example.data.web.YouTubeOnlineResolvers.parseInvidiousVideoJson(ytErrorObj, "https://youtu.be/dQw4w9WgXcQ", "https://inv.nadeko.net"))
        assertEquals(null, com.example.data.web.SocialVideoResolvers.parseDailymotionMetaJson("""{"title":{"nested":true},"qualities":{"bad":"not_array"}}""", "https://www.dailymotion.com/video/x8abc"))
    }
}
