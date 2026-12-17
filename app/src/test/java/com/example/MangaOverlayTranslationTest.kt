package com.example

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.example.data.model.DEFAULT_TRANSLATION_PROVIDERS
import com.example.data.model.FREE_BUILTIN_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import com.example.data.reader.AdaptiveConcurrencyController
import com.example.data.reader.AdaptiveMangaImageProcessor
import com.example.data.reader.BlockExtraction
import com.example.data.reader.BubbleRegionAnalyzer
import com.example.data.reader.GeminiTranslationClient
import com.example.data.reader.LocalProsePromptCodec
import com.example.data.reader.LuminanceSampler
import com.example.data.reader.MangaBlockTranslationInput
import com.example.data.reader.MangaBox
import com.example.data.reader.MangaBubbleMergeMode
import com.example.data.reader.MangaOcrScript
import com.example.data.reader.MangaOverlayCollisionSolver
import com.example.data.reader.MangaTextRegionType
import com.example.data.reader.MangaTranslationCache
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.MangaTranslationTextUtils
import com.example.data.reader.MangaVisualBubbleSegmenter
import com.example.data.reader.OverlayLayoutRect
import com.example.data.reader.PageTranslationResult
import com.example.data.reader.PageTranslationStatus
import com.example.data.reader.RawTextLineCandidate
import com.example.data.reader.TileRegionSpec
import com.example.data.reader.TranslatedTextBlockOverlay
import com.example.data.reader.TranslationErrorCategory
import com.example.data.reader.TranslationFailureException
import com.example.data.reader.UnifiedTranslationClient
import com.example.ui.reader.computeRenderedImageBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun adaptiveImageProcessor_plansOverlappingTilesForLongWebtoonAndDeduplicatesSeamText() {
        val inspection = AdaptiveMangaImageProcessor.inspectAndPlanTiles(
            originalWidth = 1200,
            originalHeight = 9600
        )
        assertTrue(inspection.isExtremeLongStrip)
        assertTrue(inspection.needsTiling)
        assertTrue(inspection.tiles.size >= 4)
        // Adjacent vertical tiles must overlap so boundary text isn't clipped
        assertTrue(inspection.tiles[1].top < inspection.tiles[0].bottom)

        val tile1 = TileRegionSpec(index = 1, left = 0, top = 1600, right = 1200, bottom = 3600)
        val mapped = AdaptiveMangaImageProcessor.mapTileBoxToAnalysisSpace(
            boxInTile = MangaBox(100, 200, 400, 260),
            tile = tile1,
            analysisWidth = 1200,
            analysisHeight = 9600
        )
        assertEquals(MangaBox(100, 1800, 400, 1860), mapped)

        val seamCandidateShort = RawTextLineCandidate(
            box = MangaBox(200, 1780, 440, 1820),
            text = "¡Alto",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE,
            detectedLangCode = "es"
        )
        val seamCandidateFull = seamCandidateShort.copy(
            box = MangaBox(198, 1778, 470, 1824),
            text = "¡Alto ahí!"
        )
        val distinctCandidate = seamCandidateShort.copy(
            box = MangaBox(600, 1800, 820, 1840),
            text = "Corramos"
        )

        val deduped = AdaptiveMangaImageProcessor.deduplicateTileCandidates(
            listOf(seamCandidateShort, seamCandidateFull, distinctCandidate)
        )
        assertEquals(2, deduped.size)
        assertTrue(deduped.any { it.text == "¡Alto ahí!" })
        assertTrue(deduped.any { it.text == "Corramos" })
    }

    @Test
    fun unifiedClient_preservesFreeDelimitedIdsTokensManualModelIdAndOpenAiUrls() {
        val batch = listOf(
            UnifiedTranslationClient.SegmentEntry(id = "b0", text = "Hello!", tag = "DIALOGUE"),
            UnifiedTranslationClient.SegmentEntry(id = "b1", text = "Wait!", tag = "DIALOGUE")
        )
        val rawResponse = """
            [[KURO_SEG_0]]
            ¡Hola!
            [[KURO_SEG_1]]
            ¡Espera!
        """.trimIndent()
        val split = UnifiedTranslationClient.parseFreeDelimitedBatch(rawResponse, batch, restoreBookMarkers = false)
        assertNotNull(split)
        assertEquals("¡Hola!", split!!["b0"])
        assertEquals("¡Espera!", split["b1"])

        val encoded = UnifiedTranslationClient.encodeMarkersToTokens("She said [[i]]hello[[/i]] and [[b]]stop[[/b]][[br]]now")
        val decoded = UnifiedTranslationClient.restoreTokensToMarkers(encoded)
        assertTrue(decoded.contains("[[i]]hello[[/i]]"))
        assertTrue(decoded.contains("[[b]]stop[[/b]]"))
        assertTrue(decoded.contains("[[br]]"))

        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            UnifiedTranslationClient.resolveOpenAiChatEndpoint("https://api.openai.com/v1", "")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            UnifiedTranslationClient.resolveOpenAiChatEndpoint("https://openrouter.ai/api/v1", "/chat/completions")
        )

        val customProfile = TranslationProviderProfile(
            id = "custom_1",
            name = "Mi Endpoint",
            format = TranslationApiFormat.OPENAI_COMPATIBLE,
            baseUrl = "https://example.invalid/v1",
            modelId = "mi-modelo-exacto-2026"
        )
        assertEquals("mi-modelo-exacto-2026", UnifiedTranslationClient.effectiveModelId(customProfile, ""))
        assertEquals("override-manual-id", UnifiedTranslationClient.effectiveModelId(customProfile, "  override-manual-id  "))

        val defaultFree = DEFAULT_TRANSLATION_PROVIDERS.firstOrNull { it.id == FREE_BUILTIN_PROVIDER_ID }
        assertNotNull(defaultFree)
        assertFalse(defaultFree!!.requiresApiKey)
        assertFalse(defaultFree.requiresManualModelId)
    }

    @Test
    fun adaptiveConcurrencyController_scalesDownOnRateLimitAndUpAfterCleanStreak() {
        val controller = AdaptiveConcurrencyController(maxUpperBound = 3, initialWorkers = 3)
        assertEquals(3, controller.currentConcurrency())

        controller.recordFailure(
            TranslationFailureException(
                category = TranslationErrorCategory.RATE_LIMIT,
                userMessageEs = "429",
                retryable = true,
                suggestedRetryAfterMs = 2000L
            )
        )
        assertEquals(1, controller.currentConcurrency())

        controller.recordSuccess(1200L)
        controller.recordSuccess(1100L)
        controller.recordSuccess(950L)
        assertEquals(2, controller.currentConcurrency())
    }

    @Test
    fun bubbleRegionAnalyzer_mergesAllLinesInClosedBubbleIncludingCapsWordsAndSeparatesTouchingBubble() {
        // 800x800 page with two closed white bubbles separated by a dark border at x = 400..405
        val sampler = object : LuminanceSampler {
            override val width: Int = 800
            override val height: Int = 800
            override fun luminanceAt(x: Int, y: Int): Int {
                val inLeftBubble = x in 80..399 && y in 120..440
                val inRightBubble = x in 406..720 && y in 140..420
                return if (inLeftBubble || inRightBubble) 252 else 20
            }
        }

        val leftLines = listOf(
            RawTextLineCandidate(MangaBox(190, 160, 270, 186), "I CAN'T", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, mlBlockId = 0),
            RawTextLineCandidate(MangaBox(180, 198, 280, 224), "STAND", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, mlBlockId = 0),
            RawTextLineCandidate(MangaBox(130, 236, 330, 264), "HUMAN MEN!", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, mlBlockId = 0),
            RawTextLineCandidate(MangaBox(195, 278, 265, 304), "ROUGH", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, mlBlockId = 0),
            RawTextLineCandidate(MangaBox(185, 316, 275, 344), "EDGES!", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, mlBlockId = 0)
        )
        val rightBubbleLine = RawTextLineCandidate(
            MangaBox(460, 210, 660, 250),
            "PREDICAMENT.",
            0f,
            false,
            false,
            false,
            MangaTextRegionType.DIALOGUE_BUBBLE,
            mlBlockId = 1
        )

        val blocks = MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = leftLines + rightBubbleLine,
            pageWidth = 800,
            pageHeight = 800,
            sampler = sampler,
            strictBubbleSplit = true
        )

        assertEquals(2, blocks.size)
        val mergedLeft = blocks.firstOrNull { it.cleanedText.contains("STAND") }
        assertNotNull(mergedLeft)
        assertEquals("I CAN'T STAND HUMAN MEN! ROUGH EDGES!", mergedLeft!!.cleanedText)
        assertNotNull(mergedLeft.safeBubbleBox)
        assertTrue(mergedLeft.safeBubbleBox!!.right <= 402)
        assertTrue(blocks.any { it.cleanedText == "PREDICAMENT." })
    }

    @Test
    fun collisionSolver_eliminatesOverlapsCleanlyWithinContainerBounds() {
        val stacked = listOf(
            OverlayLayoutRect(100f, 100f, 300f, 190f),
            OverlayLayoutRect(110f, 165f, 310f, 250f),
            OverlayLayoutRect(105f, 225f, 305f, 310f)
        )
        val resolved = MangaOverlayCollisionSolver.resolveCollisions(
            desiredRects = stacked,
            containerLeft = 0f,
            containerTop = 0f,
            containerRight = 500f,
            containerBottom = 600f,
            minGapPx = 4f
        )

        assertEquals(3, resolved.size)
        for (i in resolved.indices) {
            assertTrue(resolved[i].left >= 0f && resolved[i].right <= 500f)
            assertTrue(resolved[i].top >= 0f && resolved[i].bottom <= 600f)
            for (j in i + 1 until resolved.size) {
                val a = resolved[i]
                val b = resolved[j]
                val overlapsX = a.left < b.right && b.left < a.right
                val overlapsY = a.top < b.bottom && b.top < a.bottom
                assertFalse("Resolved boxes $i and $j must not intersect", overlapsX && overlapsY)
            }
        }
    }

    @Test
    fun shortLatinWords_notFlaggedAsCjkAndMergeLtrWithRowJitter() {
        listOf("I", "NO", "OK", "HI").forEach { word ->
            assertFalse("'$word' must not be flagged as CJK", MangaTranslationTextUtils.hasCjkScript(word))
        }
        assertTrue(MangaTranslationTextUtils.hasCjkScript("何"))
        assertTrue(MangaTranslationTextUtils.hasCjkScript("잠깐"))

        val mergedShort = MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = listOf(
                RawTextLineCandidate(MangaBox(200, 100, 214, 130), "I", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE),
                RawTextLineCandidate(MangaBox(222, 100, 340, 130), "CAN'T GO", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE)
            ),
            pageWidth = 800,
            pageHeight = 1200,
            sampler = null,
            mergeMode = MangaBubbleMergeMode.BALANCED
        )
        assertEquals(1, mergedShort.size)
        assertEquals("I CAN'T GO", mergedShort.first().cleanedText)

        val jittered = MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = listOf(
                RawTextLineCandidate(MangaBox(280, 100, 410, 130), "A SECOND", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE),
                RawTextLineCandidate(MangaBox(200, 102, 270, 132), "WAIT", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE)
            ),
            pageWidth = 800,
            pageHeight = 1200,
            sampler = null,
            mergeMode = MangaBubbleMergeMode.BALANCED
        )
        assertEquals(1, jittered.size)
        assertEquals("WAIT A SECOND", jittered.first().cleanedText)
    }

    @Test
    fun sampleIsDarkBackground_usesOuterPerimeterSoBoldInkInsideWhiteBubbleStaysLight() {
        val box = MangaBox(120, 120, 260, 160)
        val whiteBubbleBoldInk = object : LuminanceSampler {
            override val width: Int = 500
            override val height: Int = 500
            override fun luminanceAt(x: Int, y: Int): Int {
                return if (x in box.left..box.right && y in box.top..box.bottom) 15 else 250
            }
        }
        assertFalse(MangaVisualBubbleSegmenter.sampleIsDarkBackground(whiteBubbleBoldInk, box))

        val darkBubbleWhiteInk = object : LuminanceSampler {
            override val width: Int = 500
            override val height: Int = 500
            override fun luminanceAt(x: Int, y: Int): Int {
                return if (x in box.left..box.right && y in box.top..box.bottom) 245 else 18
            }
        }
        assertTrue(MangaVisualBubbleSegmenter.sampleIsDarkBackground(darkBubbleWhiteInk, box))
    }

    @Test
    fun hasVisualBarrierBetween_detectsContinuousBorderAndIgnoresScatteredInk() {
        val left = MangaBox(100, 200, 260, 280)
        val right = MangaBox(300, 200, 460, 280)

        val borderSampler = object : LuminanceSampler {
            override val width: Int = 600
            override val height: Int = 500
            override fun luminanceAt(x: Int, y: Int): Int =
                if (x in 279..281 && y in 180..300) 15 else 250
        }
        assertTrue(MangaVisualBubbleSegmenter.hasVisualBarrierBetween(borderSampler, left, right, isDarkBackground = false))

        val twoDotsSampler = object : LuminanceSampler {
            override val width: Int = 600
            override val height: Int = 500
            override fun luminanceAt(x: Int, y: Int): Int =
                if ((x == 266 && y == 210) || (x == 292 && y == 260)) 15 else 250
        }
        assertFalse(MangaVisualBubbleSegmenter.hasVisualBarrierBetween(twoDotsSampler, left, right, isDarkBackground = false))

        val alternatingDots = setOf(266 to 200, 294 to 210, 266 to 220, 294 to 230, 266 to 240)
        val zigzagSampler = object : LuminanceSampler {
            override val width: Int = 600
            override val height: Int = 500
            override fun luminanceAt(x: Int, y: Int): Int =
                if ((x to y) in alternatingDots) 15 else 250
        }
        assertFalse(MangaVisualBubbleSegmenter.hasVisualBarrierBetween(zigzagSampler, left, right, isDarkBackground = false))
    }

    @Test
    fun hangulFragments_stayHorizontalLtrWithSpaces() {
        assertTrue(MangaTranslationTextUtils.isHangulDominant("잠깐 기다려!"))
        assertFalse(MangaTranslationTextUtils.isHangulDominant("ちょっと待って"))

        val blocks = MangaVisualBubbleSegmenter.segmentLineCandidates(
            candidates = listOf(
                RawTextLineCandidate(MangaBox(282, 150, 380, 182), "기다려!", 0f, true, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, "ko"),
                RawTextLineCandidate(MangaBox(200, 150, 270, 182), "잠깐", 0f, true, false, false, MangaTextRegionType.DIALOGUE_BUBBLE, "ko")
            ),
            pageWidth = 800,
            pageHeight = 1200,
            sampler = null,
            mergeMode = MangaBubbleMergeMode.BALANCED,
            isRtlReading = true
        )
        assertEquals(1, blocks.size)
        assertFalse(blocks.first().isVertical)
        assertEquals("잠깐 기다려!", blocks.first().cleanedText)
    }

    @Test
    fun continuationLinksAndBatchPlanner_keepLinkedHalvesTogether() {
        val indexed = listOf(
            "p1_b0" to BlockExtraction(MangaBox(100, 100, 260, 140), "Wait a second,", 0f, false),
            "p1_b1" to BlockExtraction(MangaBox(120, 180, 280, 220), "don't go yet!", 0f, false),
            "p1_b2" to BlockExtraction(MangaBox(520, 680, 680, 720), "Too late.", 0f, false)
        )
        val links = MangaVisualBubbleSegmenter.detectContinuationLinks(indexed, pageWidth = 800, pageHeight = 1200)
        assertEquals("p1_b0", links["p1_b1"]?.first)
        assertNull(links["p1_b2"])

        val linkedInputs = listOf(
            MangaBlockTranslationInput("b0", "Hey!", "DIALOGUE"),
            MangaBlockTranslationInput("b1", "Wait a second,", "DIALOGUE"),
            MangaBlockTranslationInput("b2", "don't go yet!", "DIALOGUE", continuesFromId = "b1", bubbleGroup = 1),
            MangaBlockTranslationInput("b3", "Too late.", "DIALOGUE")
        )
        val linkedBatches = MangaTranslationTextUtils.planMangaBatches(linkedInputs, maxBlocksPerBatch = 2)
        assertEquals(2, linkedBatches.size)
        assertEquals(listOf("b0", "b1", "b2"), linkedBatches[0].map { it.id })
        assertEquals(listOf("b3"), linkedBatches[1].map { it.id })

        val unlinkedInputs = (0 until 5).map { MangaBlockTranslationInput("u$it", "Line $it.", "DIALOGUE") }
        val unlinkedBatches = MangaTranslationTextUtils.planMangaBatches(unlinkedInputs, maxBlocksPerBatch = 2)
        assertEquals(listOf(2, 2, 1), unlinkedBatches.map { it.size })
    }

    @Test
    fun bubbleRegionAnalyzer_handlesTallWebtoonStripAndBandSeamBubbles() {
        val sampler = object : LuminanceSampler {
            override val width: Int = 800
            override val height: Int = 6000
            override fun luminanceAt(x: Int, y: Int): Int {
                val topBubble = x in 150..500 && y in 260..520
                val seamBubble = x in 200..560 && y in 1680..1940
                val bottomBubble = x in 180..540 && y in 5180..5440
                return if (topBubble || seamBubble || bottomBubble) 252 else 20
            }
        }
        val candidates = listOf(
            RawTextLineCandidate(MangaBox(220, 360, 420, 410), "Top line", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE),
            RawTextLineCandidate(MangaBox(260, 1780, 490, 1830), "Seam line", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE),
            RawTextLineCandidate(MangaBox(240, 5260, 460, 5310), "Bottom line 1", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE),
            RawTextLineCandidate(MangaBox(245, 5330, 455, 5375), "Bottom line 2", 0f, false, false, false, MangaTextRegionType.DIALOGUE_BUBBLE)
        )
        val result = BubbleRegionAnalyzer.analyzeBubbles(candidates, sampler)
        val topId = result.candidateBubbleIds[0]
        val seamId = result.candidateBubbleIds[1]
        val bottomId1 = result.candidateBubbleIds[2]
        val bottomId2 = result.candidateBubbleIds[3]

        assertTrue("Top bubble must get positive ID", topId > 0)
        assertTrue("Seam-straddling bubble must get positive ID", seamId > 0)
        assertTrue("Bottom bubble must get positive ID", bottomId1 > 0)
        assertEquals("Lines inside bottom bubble must share one ID", bottomId1, bottomId2)
        assertNotEquals(topId, seamId)
        assertNotEquals(topId, bottomId1)
        assertNotEquals(seamId, bottomId1)
        assertNotNull(result.components[topId]?.inscribedSafeBox)
        assertNotNull(result.components[seamId]?.inscribedSafeBox)
        assertNotNull(result.components[bottomId1]?.inscribedSafeBox)
    }

    @Test
    fun localProsePromptCodec_mangaModeIncludesContinuationLinksAndOmitsBookInlineMarkers() {
        val built = LocalProsePromptCodec.buildPrompt(
            sourceLangLabel = "Japanese",
            targetLangLabel = "Spanish",
            segments = listOf(
                "b1" to "待って、",
                "b2" to "行かないで！"
            ),
            contextWindow = null,
            preserveInlineMarkers = true,
            maxContextExcerptChars = 240,
            isMangaMode = true,
            linkedContinuationPairs = listOf(2 to 1)
        )
        assertTrue(built.userPrompt.contains("<<<2>>> continues <<<1>>>"))
        assertTrue(built.userPrompt.contains("<<<1>>>"))
        assertTrue(built.userPrompt.contains("<<<2>>>"))
        assertFalse(built.systemPrompt.contains("[[i]]"))
    }
}
