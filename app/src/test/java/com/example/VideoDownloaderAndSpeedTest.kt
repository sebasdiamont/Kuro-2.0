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
}
