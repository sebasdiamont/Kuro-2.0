package com.example

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.example.data.reader.GeminiTranslationClient
import com.example.data.reader.LuminanceSampler
import com.example.data.reader.MangaBox
import com.example.data.reader.MangaOcrScript
import com.example.data.reader.MangaTextRegionType
import com.example.data.reader.MangaTranslationCache
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.MangaTranslationTextUtils
import com.example.data.reader.MangaVisualBubbleSegmenter
import com.example.data.reader.PageTranslationResult
import com.example.data.reader.PageTranslationStatus
import com.example.data.reader.RawTextLineCandidate
import com.example.data.reader.TranslatedTextBlockOverlay
import com.example.ui.reader.computeRenderedImageBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class MangaOverlayTranslationTest {

    @Test
    fun computePagePriorityOrder_prioritizesCurrentAndNearbyChapterPagesOnly() {
        val order = MangaTranslationTextUtils.computePagePriorityOrder(15..22, anchorPage = 18)
        assertEquals(listOf(18, 19, 17, 20, 16, 21, 15, 22), order)
        assertTrue(order.all { it in 15..22 })

        assertTrue(MangaTranslationTextUtils.computePagePriorityOrder(10..5, anchorPage = 7).isEmpty())
    }

    @Test
    fun normalizeOcrBlockText_handlesLatinHyphenationAndCjkLineJoins() {
        assertEquals(
            "increíble historia de hoy",
            MangaTranslationTextUtils.normalizeOcrBlockText("incre-\níble\nhistoria   de hoy", isCjk = false)
        )
        assertEquals(
            "おはようございます",
            MangaTranslationTextUtils.normalizeOcrBlockText("おは\nよう\nござい\nます", isCjk = true)
        )
    }

    @Test
    fun containsMeaningfulTranslatableText_filtersNoiseAndPreservesIdeographs() {
        assertFalse(MangaTranslationTextUtils.containsMeaningfulTranslatableText(""))
        assertFalse(MangaTranslationTextUtils.containsMeaningfulTranslatableText("   ?!... "))
        assertFalse(MangaTranslationTextUtils.containsMeaningfulTranslatableText("24"))
        assertFalse(MangaTranslationTextUtils.containsMeaningfulTranslatableText("a"))
        assertTrue(MangaTranslationTextUtils.containsMeaningfulTranslatableText("何"))
        assertTrue(MangaTranslationTextUtils.containsMeaningfulTranslatableText("Hola!"))
    }

    @Test
    fun scriptDetectionAndScoring_distinguishJapaneseKoreanChineseAndLatin() {
        assertEquals(
            MangaOcrScript.JAPANESE,
            MangaTranslationTextUtils.detectScriptFromText("おはようございます！")
        )
        assertEquals(
            MangaOcrScript.KOREAN,
            MangaTranslationTextUtils.detectScriptFromText("안녕하세요 반갑습니다")
        )
        assertEquals(
            MangaOcrScript.CHINESE,
            MangaTranslationTextUtils.detectScriptFromText("今天天气真不错")
        )
        assertEquals(
            MangaOcrScript.LATIN,
            MangaTranslationTextUtils.detectScriptFromText("Welcome back to school")
        )

        val jaText = "ちょっと待ってください！"
        assertTrue(
            MangaTranslationTextUtils.scoreOcrCandidate(jaText, MangaOcrScript.JAPANESE) >
                MangaTranslationTextUtils.scoreOcrCandidate(jaText, MangaOcrScript.CHINESE)
        )
    }

    @Test
    fun translationCatalog_normalizesLanguageCodesAndScripts() {
        assertNull(MangaTranslationCatalog.normalizeMlKitCode("auto"))
        assertNull(MangaTranslationCatalog.normalizeMlKitCode("und"))
        assertNull(MangaTranslationCatalog.normalizeMlKitCode(""))
        assertEquals("zh", MangaTranslationCatalog.normalizeMlKitCode("zh-CN"))
        assertEquals("ja", MangaTranslationCatalog.normalizeMlKitCode("jp"))
        assertEquals("ko", MangaTranslationCatalog.normalizeMlKitCode("kr"))
        assertEquals("es", MangaTranslationCatalog.normalizeMlKitCode("es"))

        assertEquals(MangaOcrScript.JAPANESE, MangaTranslationCatalog.scriptForLanguageCode("ja"))
        assertEquals(MangaOcrScript.KOREAN, MangaTranslationCatalog.scriptForLanguageCode("ko"))
        assertEquals(MangaOcrScript.CHINESE, MangaTranslationCatalog.scriptForLanguageCode("zh-TW"))
        assertEquals(MangaOcrScript.LATIN, MangaTranslationCatalog.scriptForLanguageCode("en"))
        assertEquals("Español", MangaTranslationCatalog.labelForCode("es"))
        assertEquals("Detectar idioma (Auto)", MangaTranslationCatalog.labelForCode("auto"))
    }

    @Test
    fun computeRenderedImageBounds_mapsBitmapRectAccuratelyPerContentScale() {
        val fitBounds = computeRenderedImageBounds(
            containerSize = IntSize(1000, 2000),
            bitmapWidth = 1000,
            bitmapHeight = 1000,
            contentScale = ContentScale.Fit
        )
        assertNotNull(fitBounds)
        fitBounds!!
        assertEquals(0f, fitBounds.leftPx, 0.01f)
        assertEquals(500f, fitBounds.topPx, 0.01f)
        assertEquals(1000f, fitBounds.widthPx, 0.01f)
        assertEquals(1000f, fitBounds.heightPx, 0.01f)

        val insideBounds = computeRenderedImageBounds(
            containerSize = IntSize(1000, 1000),
            bitmapWidth = 400,
            bitmapHeight = 600,
            contentScale = ContentScale.Inside
        )
        assertNotNull(insideBounds)
        insideBounds!!
        assertEquals(300f, insideBounds.leftPx, 0.01f)
        assertEquals(200f, insideBounds.topPx, 0.01f)
        assertEquals(400f, insideBounds.widthPx, 0.01f)
        assertEquals(600f, insideBounds.heightPx, 0.01f)

        assertNull(computeRenderedImageBounds(IntSize(0, 100), 100, 100, ContentScale.Fit))
    }

    @Test
    fun visualBubbleSegmenter_separatesTouchingBubblesWithOutlineBarrierWhileMergingSameBubbleLines() {
        // Synthetic 1000x1000 page with a crisp black bubble border line at x = 500
        val sampler = object : LuminanceSampler {
            override val width: Int = 1000
            override val height: Int = 1000
            override fun luminanceAt(x: Int, y: Int): Int {
                return if (x in 497..503 && y in 120..400) 20 else 250
            }
        }

        val leftLine1 = RawTextLineCandidate(
            box = MangaBox(320, 180, 480, 210),
            text = "Wait right",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
            detectedLangCode = "en"
        )
        val leftLine2 = RawTextLineCandidate(
            box = MangaBox(325, 218, 482, 248),
            text = "there!",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
            detectedLangCode = "en"
        )
        val rightBubbleLine = RawTextLineCandidate(
            box = MangaBox(518, 190, 680, 225),
            text = "Never!",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
            detectedLangCode = "en"
        )

        val blocks = MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = listOf(leftLine1, leftLine2, rightBubbleLine),
            pageWidth = 1000,
            pageHeight = 1000,
            sampler = sampler,
            strictBubbleSplit = true
        )

        assertEquals(2, blocks.size)
        val texts = blocks.map { it.cleanedText }.toSet()
        assertTrue("Wait right there!" in texts)
        assertTrue("Never!" in texts)
    }

    @Test
    fun geminiClient_parsesStrictIdMappedJsonWithoutMergingIds() {
        val raw = """
            ```json
            {"translations":[
              {"id":"p3_b0","translatedText":"¡Espera ahí!"},
              {"id":"p3_b1","translatedText":"¡Jamás!"}
            ]}
            ```
        """.trimIndent()
        val parsed = GeminiTranslationClient.parseTranslationJsonResponse(raw, setOf("p3_b0", "p3_b1"))
        assertEquals(2, parsed.size)
        assertEquals("¡Espera ahí!", parsed["p3_b0"])
        assertEquals("¡Jamás!", parsed["p3_b1"])
    }

    @Test
    fun offlineCache_isolatesByLanguageAndDeletesCleanly() {
        val tmpRoot = Files.createTempDirectory("kuro_manga_cache_test").toFile()
        try {
            val cache = MangaTranslationCache(tmpRoot)
            val resultEs = PageTranslationResult(
                pageNumber = 4,
                status = PageTranslationStatus.DONE,
                blocks = listOf(
                    TranslatedTextBlockOverlay(
                        id = "p4_b0",
                        originalText = "Hello",
                        translatedText = "Hola",
                        detectedLanguageCode = "en",
                        normLeft = 0.1f,
                        normTop = 0.2f,
                        normRight = 0.4f,
                        normBottom = 0.3f,
                        regionType = MangaTextRegionType.DIALOGUE_BUBBLE
                    )
                ),
                detectedLanguageCode = "en",
                providerLabel = "Gemini"
            )
            val resultFr = resultEs.copy(
                blocks = resultEs.blocks.map { it.copy(translatedText = "Bonjour") }
            )

            cache.savePage("m1", "Manga Uno", "ch1", "Cap 1", "es", 20, resultEs)
            cache.savePage("m1", "Manga Uno", "ch1", "Cap 1", "fr", 20, resultFr)

            val loadedEs = cache.loadCachedPage("m1", "ch1", "es", 4)
            val loadedFr = cache.loadCachedPage("m1", "ch1", "fr", 4)
            assertEquals("Hola", loadedEs?.blocks?.firstOrNull()?.translatedText)
            assertEquals("Bonjour", loadedFr?.blocks?.firstOrNull()?.translatedText)

            val inv = cache.getCacheInventory()
            assertEquals(2, inv.totalChapters)
            assertEquals(2, inv.totalPages)

            cache.deleteChapterCache("m1", "ch1", "es")
            assertNull(cache.loadCachedPage("m1", "ch1", "es", 4))
            assertNotNull(cache.loadCachedPage("m1", "ch1", "fr", 4))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
