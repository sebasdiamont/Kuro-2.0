package com.example

import com.example.data.model.AppSettings
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.KuroFeatureFlags
import com.example.data.system.KuroDiagnostics
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.WebSeriesCrawler
import com.example.data.web.WpDownloaderService
import com.example.ui.theme.EnglishKuroStrings
import com.example.ui.theme.SpanishKuroStrings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebUrlReliabilityTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun timeoutsAndConcurrency_useIncreasedLimitsAndSafeClamping() {
        assertFalse(KuroFeatureFlags.ENABLE_AUTO_MANGA_URL)
        assertEquals(90_000L, WebSeriesCrawler.OFFSCREEN_SCRIPT_TIMEOUT_MS)
        assertEquals(85_000L, WebSeriesCrawler.OFFSCREEN_BATCH_TIMEOUT_MS)
        assertEquals(20_000L, WebSeriesCrawler.BLOB_RESOLUTION_TIMEOUT_MS)
        assertEquals(90_000L, WpDownloaderService.WPD_TIMEOUT_MS)
        assertEquals(3, WpDownloaderService.WPD_MAX_ATTEMPTS)

        assertEquals(4, AppSettings().offscreenWebViewConcurrency)
        val legacy = json.decodeFromString<AppSettings>("""{"adGuardDnsEnabled":true}""")
        assertEquals(4, legacy.offscreenWebViewConcurrency)

        try {
            WebSeriesCrawler.configureOffscreenConcurrency(10)
            assertEquals(6, WebSeriesCrawler.configuredMaxConcurrency)
            WebSeriesCrawler.configureOffscreenConcurrency(0)
            assertEquals(1, WebSeriesCrawler.configuredMaxConcurrency)
        } finally {
            WebSeriesCrawler.configureOffscreenConcurrency(4)
        }
    }

    @Test
    fun cloudflareChallengeDetection_detectsMarkersAndAvoidsFalsePositives() {
        assertTrue(WebSeriesCrawler.isCloudflareChallengeText("Just a moment... Checking your browser before accessing"))
        assertTrue(WebSeriesCrawler.isCloudflareChallengeText("<div id=\"cf-browser-verification\"></div>"))
        assertTrue(WebSeriesCrawler.isCloudflareChallengeText("window._cf_chl_opt = {}; __cf_chl_tk=abc"))
        assertFalse(WebSeriesCrawler.isCloudflareChallengeText("Chapter 42 - The Beginning of the Journey"))
        assertFalse(WebSeriesCrawler.isCloudflareChallengeText(""))
        assertFalse(WebSeriesCrawler.isCloudflareChallengeText(null))
        assertTrue(WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR.contains("navegador interno de Kuro"))
    }

    @Test
    fun wpDownloader_isEpubPackageAcceptable_rejectsStubAndTruncatedEpubs() {
        assertFalse(WpDownloaderService.isEpubPackageAcceptable(emptyList(), expectedHint = 0))

        val errorStub = listOf(
            ExtractedNovelChapter(
                id = "1",
                chapterNumber = 1,
                title = "Error",
                htmlBody = "<p>Cloudflare error captcha failed</p>",
                plainPreview = "Cloudflare error captcha failed",
                wordCount = 4
            )
        )
        assertFalse(WpDownloaderService.isEpubPackageAcceptable(errorStub, expectedHint = 1))

        val truncated = (1..3).map { idx ->
            ExtractedNovelChapter(
                id = "$idx",
                chapterNumber = idx,
                title = "Chapter $idx",
                htmlBody = "<p>" + "word ".repeat(120) + "</p>",
                plainPreview = "word ".repeat(20),
                wordCount = 120
            )
        }
        assertFalse(WpDownloaderService.isEpubPackageAcceptable(truncated, expectedHint = 20))

        val completeEnough = (1..10).map { idx ->
            ExtractedNovelChapter(
                id = "$idx",
                chapterNumber = idx,
                title = "Chapter $idx",
                htmlBody = "<p>" + "word ".repeat(120) + "</p>",
                plainPreview = "word ".repeat(20),
                wordCount = 120
            )
        }
        assertTrue(WpDownloaderService.isEpubPackageAcceptable(completeEnough, expectedHint = 12))
    }

    @Test
    fun kuroDiagnostics_preservesActionableCloudflareAndWpdMessages() {
        val cfCat = KuroDiagnostics.classifyError(IllegalStateException(WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR))
        assertEquals(WebSeriesCrawler.CLOUDFLARE_ACTIONABLE_ERROR, cfCat.userMessage)

        val wpdMsg = "WP Downloader (wpd.my) devolvió un timeout después de 3 intentos y Extractor Nativo encontró Cloudflare."
        val wpdCat = KuroDiagnostics.classifyError(IllegalStateException(wpdMsg))
        assertEquals(wpdMsg, wpdCat.userMessage)
    }

    @Test
    fun adGuardBypassAndOnboardingTipStrings_areConfiguredForEsAndEn() {
        assertFalse(AdGuardDnsBlocker.isHostBlocked("challenges.cloudflare.com", useAdGuardDns = true, allowRemoteDoH = false))
        assertFalse(AdGuardDnsBlocker.isHostBlocked("cdn.mangadex.org", useAdGuardDns = true, allowRemoteDoH = false))
        assertFalse(AdGuardDnsBlocker.isHostBlocked("swebtoon-phinf.pstatic.net", useAdGuardDns = true, allowRemoteDoH = false))
        assertTrue(AdGuardDnsBlocker.isHostBlocked("doubleclick.net", useAdGuardDns = true, allowRemoteDoH = false))

        assertTrue(SpanishKuroStrings.slide2AdGuardTipBody.contains("AdGuard", ignoreCase = true))
        assertTrue(SpanishKuroStrings.slide2AdGuardTipBody.contains("URL", ignoreCase = true))
        assertTrue(EnglishKuroStrings.slide2AdGuardTipBody.contains("AdGuard", ignoreCase = true))
        assertTrue(EnglishKuroStrings.slide2AdGuardTipBody.contains("URL", ignoreCase = true))
    }
}
