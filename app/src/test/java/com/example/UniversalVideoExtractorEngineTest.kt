package com.example

import com.example.data.web.UniversalVideoExtractorEngine
import com.example.data.web.VideoQualityOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalVideoExtractorEngineTest {

    @Test
    fun firstNonNullFromRace_returnsFastWinnerEvenWhenAnotherTaskHangs() = runBlocking {
        val startMs = System.currentTimeMillis()
        val winner = UniversalVideoExtractorEngine.firstNonNullFromRace(
            timeoutMs = 2_000L,
            tasks = listOf(
                {
                    delay(5_000L) // simulates hung endpoint
                    "slow_hung"
                },
                {
                    delay(40L)
                    null // fast failure must NOT end the race
                },
                {
                    delay(90L)
                    "fast_winner"
                }
            )
        )
        val elapsed = System.currentTimeMillis() - startMs
        assertEquals("fast_winner", winner)
        assertTrue("Expected race to return fast winner without waiting for hung task, took ${elapsed}ms", elapsed < 1_000L)
    }

    @Test
    fun firstNonNullFromRace_returnsNullWhenAllTasksFail() = runBlocking {
        val winner = UniversalVideoExtractorEngine.firstNonNullFromRace<String>(
            timeoutMs = 1_000L,
            tasks = listOf(
                { null },
                { error("boom") }
            )
        )
        assertNull(winner)
    }

    @Test
    fun unescapeJsonUrl_decodesUnicodeAndHtmlEntitiesUsedByInstagram() {
        val raw = """https:\/\/scontent.cdninstagram.com\/v\/t50\/video.mp4?_nc_ht=ig\u0026oh=abc\u003D1\u003Fmode\u003Dhd&amp;oe=99"""
        val decoded = UniversalVideoExtractorEngine.unescapeJsonUrl(raw)
        assertEquals(
            "https://scontent.cdninstagram.com/v/t50/video.mp4?_nc_ht=ig&oh=abc=1?mode=hd&oe=99",
            decoded
        )
    }

    @Test
    fun extractOuterJsonObjectContaining_returnsEnclosingObjectInsteadOfNestedChild() {
        val blob = """var x = {"status":"ok","data":{"xdt_shortcode_media":{"id":"123","video_url":"https://cdn.example/v.mp4"}}};"""
        val sliced = UniversalVideoExtractorEngine.extractOuterJsonObjectContaining(blob, "\"xdt_shortcode_media\"")
        assertNotNull(sliced)
        assertTrue(sliced!!.startsWith("{\"xdt_shortcode_media\""))
        assertTrue(sliced.endsWith("}}"))
        assertTrue(sliced.contains("https://cdn.example/v.mp4"))
    }

    @Test
    fun parseInstagramEmbedContextJson_extractsReelVideoFromDoubleEncodedPayload() {
        val innerJson = """{"gql_data":{"shortcode_media":{"owner":{"username":"kuro_fan"},"edge_media_to_caption":{"edges":[{"node":{"text":"Test reel"}}]},"display_url":"https:\/\/scontent.cdninstagram.com\/thumb.jpg","video_url":"https:\/\/scontent.cdninstagram.com\/reel.mp4?_nc_cat=1\u0026oh=xyz"}}}"""
        val escaped = innerJson.replace("\\", "\\\\").replace("\"", "\\\"")
        val html = """<html><script>window.__additional = {"contextJSON":"$escaped"};</script></html>"""

        val resolved = UniversalVideoExtractorEngine.parseInstagramEmbedContextJson(
            html = html,
            sourceUrl = "https://www.instagram.com/reel/ABC123/",
            cookies = "",
            userAgent = "Mozilla/5.0"
        )
        assertNotNull(resolved)
        assertEquals("Instagram", resolved!!.platform)
        assertEquals("@kuro_fan: Test reel", resolved.title)
        assertEquals(
            "https://scontent.cdninstagram.com/reel.mp4?_nc_cat=1&oh=xyz",
            resolved.videos.first().options.first().downloadUrl
        )
    }

    @Test
    fun cookieDomainForUrl_mapsMajorPlatformsAccurately() {
        assertEquals(".youtube.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(".instagram.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://www.instagram.com/reel/XYZ/"))
        assertEquals(".facebook.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://fb.watch/abc/"))
        assertEquals(".x.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://x.com/user/status/123"))
        assertEquals(".tiktok.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://vm.tiktok.com/ZM123/"))
        assertEquals(".reddit.com", UniversalVideoExtractorEngine.cookieDomainForUrl("https://www.reddit.com/r/pics/comments/1/a/"))
    }

    @Test
    fun planDownloadRecoverySequence_prefersDistinctHostOrFormatAndCapsAtOneBeforeYtdlp() {
        val primary = VideoQualityOption(
            id = "p1",
            label = "1080p",
            qualityLabel = "1080p",
            downloadUrl = "https://rr1.googlevideo.com/videoplayback?itag=137",
            auxiliaryAudioUrl = "https://rr1.googlevideo.com/videoplayback?itag=140"
        )
        val sameCdn = VideoQualityOption(
            id = "p2",
            label = "720p DASH",
            qualityLabel = "720p",
            downloadUrl = "https://rr1.googlevideo.com/videoplayback?itag=136",
            auxiliaryAudioUrl = "https://rr1.googlevideo.com/videoplayback?itag=140"
        )
        val progressiveAlt = VideoQualityOption(
            id = "p3",
            label = "360p MP4",
            qualityLabel = "360p",
            downloadUrl = "https://rr2.googlevideo.com/videoplayback?itag=18"
        )

        val plan = UniversalVideoExtractorEngine.planDownloadRecoverySequence(
            primary = primary,
            allOptions = listOf(primary, sameCdn, progressiveAlt)
        )
        assertEquals(1, plan.size)
        assertEquals("p3", plan.first().id)
    }
}
