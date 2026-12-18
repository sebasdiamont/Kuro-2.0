package com.example

import com.example.data.reader.CoherentMangaBlockEngine
import com.example.data.reader.ExperimentalMangaVisionEngine
import com.example.data.reader.LuminanceSampler
import com.example.data.reader.MangaBlockTranslationInput
import com.example.data.reader.MangaBox
import com.example.data.reader.MangaTextRegionType
import com.example.data.reader.RawTextLineCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExperimentalMangaVisionEngineTest {

    private class SyntheticLuminanceCanvas(
        override val width: Int,
        override val height: Int,
        fillLum: Int = 110
    ) : LuminanceSampler {
        private val pixels = IntArray(width * height) { fillLum.coerceIn(0, 255) }

        override fun luminanceAt(x: Int, y: Int): Int {
            val cx = x.coerceIn(0, width - 1)
            val cy = y.coerceIn(0, height - 1)
            return pixels[cy * width + cx]
        }

        fun fillRect(l: Int, t: Int, r: Int, b: Int, lum: Int) {
            val v = lum.coerceIn(0, 255)
            for (y in t.coerceIn(0, height - 1) until b.coerceIn(0, height)) {
                val off = y * width
                for (x in l.coerceIn(0, width - 1) until r.coerceIn(0, width)) {
                    pixels[off + x] = v
                }
            }
        }

        fun drawBorderedBox(l: Int, t: Int, r: Int, b: Int, interiorLum: Int, borderLum: Int, thickness: Int = 4) {
            fillRect(l, t, r, b, borderLum)
            fillRect(l + thickness, t + thickness, r - thickness, b - thickness, interiorLum)
        }

        fun drawFakeTextStrokes(l: Int, t: Int, r: Int, b: Int, inkLum: Int) {
            val boxH = (b - t).coerceAtLeast(1)
            val rowStep = (boxH / 3).coerceAtLeast(8)
            var y = t + 10
            while (y + 5 < b - 6) {
                var x = l + 12
                while (x + 8 < r - 10) {
                    fillRect(x, y, x + 6, y + 6, inkLum)
                    x += 14
                }
                y += rowStep
            }
        }
    }

    @Test
    fun findMissedBubbleRegions_detectsUnclaimedLightAndDarkTextBoxesWhileIgnoringEmptyAndCovered() {
        val canvas = SyntheticLuminanceCanvas(800, 1100, fillLum = 128)

        // 1. Unclaimed light speech bubble with dark text strokes
        canvas.drawBorderedBox(60, 80, 280, 240, interiorLum = 250, borderLum = 20)
        canvas.drawFakeTextStrokes(78, 100, 260, 220, inkLum = 15)

        // 2. Unclaimed dark narration box with bright text strokes
        canvas.drawBorderedBox(460, 420, 740, 580, interiorLum = 18, borderLum = 240)
        canvas.drawFakeTextStrokes(480, 440, 720, 560, inkLum = 245)

        // 3. Empty blank white bubble (must NOT be flagged as missed text!)
        canvas.drawBorderedBox(60, 680, 260, 830, interiorLum = 252, borderLum = 15)

        // 4. Already-covered light speech bubble (Pass-1 OCR already got it)
        canvas.drawBorderedBox(460, 80, 700, 240, interiorLum = 250, borderLum = 20)
        canvas.drawFakeTextStrokes(480, 100, 680, 220, inkLum = 15)

        val alreadyDetected = listOf(
            RawTextLineCandidate(
                box = MangaBox(480, 100, 680, 220),
                text = "Already detected!",
                angleDeg = 0f,
                isCjk = false,
                isVerticalLine = false,
                isDarkBackground = false,
                regionType = MangaTextRegionType.DIALOGUE_BUBBLE
            )
        )

        val missed = ExperimentalMangaVisionEngine.findMissedBubbleRegions(
            sampler = canvas,
            existingCandidates = alreadyDetected,
            maxRegions = 10
        )

        val foundLight = missed.any { !it.isDarkInterior && it.cropBox.centerX in 80..260 && it.cropBox.centerY in 100..220 }
        val foundDark = missed.any { it.isDarkInterior && it.cropBox.centerX in 480..720 && it.cropBox.centerY in 440..560 }
        val falseEmpty = missed.any { it.cropBox.centerX in 70..250 && it.cropBox.centerY in 690..820 }
        val reCroppedCovered = missed.any { it.cropBox.centerX in 480..680 && it.cropBox.centerY in 100..220 }

        assertTrue("Expected unclaimed light bubble to be detected, got: $missed", foundLight)
        assertTrue("Expected unclaimed dark box to be detected, got: $missed", foundDark)
        assertTrue("Empty white bubble should not be flagged, got: $missed", !falseEmpty)
        assertTrue("Already covered bubble should not be re-cropped, got: $missed", !reCroppedCovered)
    }

    @Test
    fun findMissedBubbleRegions_detectsMidtoneFramedCaptionBox() {
        val canvas = SyntheticLuminanceCanvas(800, 1000, fillLum = 35)
        // Framed gray mid-tone caption box (lum 155) with dark border (lum 10) and dark text (lum 15)
        canvas.drawBorderedBox(180, 320, 600, 480, interiorLum = 155, borderLum = 10, thickness = 5)
        canvas.drawFakeTextStrokes(210, 345, 570, 455, inkLum = 15)

        val missed = ExperimentalMangaVisionEngine.findMissedBubbleRegions(
            sampler = canvas,
            existingCandidates = emptyList(),
            maxRegions = 6
        )
        assertTrue(
            "Expected framed mid-tone caption box to be detected, got: $missed",
            missed.any { it.isFramedBox && it.cropBox.centerX in 220..560 && it.cropBox.centerY in 340..460 }
        )
    }

    @Test
    fun findMissedBubbleRegions_scansTallWebtoonStripInBands() {
        val canvas = SyntheticLuminanceCanvas(800, 3600, fillLum = 120)
        // Place a missed bubble near the very bottom of a tall webtoon strip
        canvas.drawBorderedBox(200, 3150, 580, 3360, interiorLum = 250, borderLum = 18)
        canvas.drawFakeTextStrokes(225, 3175, 555, 3335, inkLum = 15)

        val missed = ExperimentalMangaVisionEngine.findMissedBubbleRegions(
            sampler = canvas,
            existingCandidates = emptyList(),
            maxRegions = 8
        )
        assertTrue(
            "Expected missed bubble near bottom of webtoon strip, got: $missed",
            missed.any { it.cropBox.centerY in 3160..3350 && !it.isDarkInterior }
        )
    }

    @Test
    fun fuseMultiPassCandidates_preservesNewBoxesAndUpgradesWeakOverlaps() {
        val weakPrimary = RawTextLineCandidate(
            box = MangaBox(100, 100, 260, 180),
            text = "A!",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE
        )
        val strongRescue = RawTextLineCandidate(
            box = MangaBox(98, 98, 264, 182),
            text = "Watch out!",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = false,
            regionType = MangaTextRegionType.DIALOGUE_BUBBLE
        )
        val brandNewBox = RawTextLineCandidate(
            box = MangaBox(500, 400, 680, 520),
            text = "Meanwhile...",
            angleDeg = 0f,
            isCjk = false,
            isVerticalLine = false,
            isDarkBackground = true,
            regionType = MangaTextRegionType.NARRATION_BOX
        )

        val fused = ExperimentalMangaVisionEngine.fuseMultiPassCandidates(
            primary = listOf(weakPrimary),
            rescued = listOf(strongRescue, brandNewBox)
        )
        assertEquals(2, fused.size)
        assertTrue(fused.any { it.text == "Watch out!" })
        assertTrue(fused.any { it.text == "Meanwhile..." })
    }

    @Test
    fun mapCropBoxToAnalysisSpace_rescalesUpscaledCropCoordinatesAccurately() {
        val cropRegion = MangaBox(100, 200, 200, 300) // 100x100
        // Suppose bitmap was upscaled 2x -> 200x200
        val mapped = ExperimentalMangaVisionEngine.mapCropBoxToAnalysisSpace(
            boxInCrop = MangaBox(20, 40, 120, 140),
            cropRegion = cropRegion,
            cropBitmapWidth = 200,
            cropBitmapHeight = 200,
            analysisWidth = 1000,
            analysisHeight = 1400
        )
        assertEquals(MangaBox(110, 220, 160, 270), mapped)
    }

    @Test
    fun isSafeForGlobalPhraseCache_blocksAmbiguousAndLinkedBlocksButAllowsStandaloneLines() {
        val dialogue = MangaTextRegionType.DIALOGUE_BUBBLE.name
        assertFalse(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("1", "it", dialogue)))
        assertFalse(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("2", "no", dialogue)))
        assertFalse(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("3", "you", dialogue)))
        assertFalse(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("4", "Wait...", dialogue)))
        assertFalse(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("5", "I know", dialogue)))
        assertFalse(
            CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(
                MangaBlockTranslationInput("6", "Congratulations!", dialogue, continuesFromId = "5")
            )
        )
        assertFalse(
            CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(
                MangaBlockTranslationInput("7", "Congratulations!", dialogue, bubbleGroup = 2)
            )
        )

        assertTrue(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("8", "Congratulations!", dialogue)))
        assertTrue(CoherentMangaBlockEngine.isSafeForGlobalPhraseCache(MangaBlockTranslationInput("9", "ありがとう", dialogue)))
    }

    @Test
    fun coherentChains_joinsLinkedBlocksAndSplitsPipeDelimitedTranslationExactly() {
        val dialogue = MangaTextRegionType.DIALOGUE_BUBBLE.name
        val b1 = MangaBlockTranslationInput("b1", "I didn't think", dialogue, bubbleGroup = 10)
        val b2 = MangaBlockTranslationInput("b2", "you would actually come.", dialogue, continuesFromId = "b1", bubbleGroup = 10)
        val sfx = MangaBlockTranslationInput("sfx1", "BAM", MangaTextRegionType.SFX_ONOMATOPOEIA.name)
        val b3 = MangaBlockTranslationInput("b3", "Let's go!", dialogue)

        val chains = CoherentMangaBlockEngine.groupCoherentChains(listOf(b1, b2, sfx, b3))
        assertEquals(3, chains.size)
        assertTrue(chains[0].isLinkedChain)
        assertEquals(listOf("b1", "b2"), chains[0].items.map { it.id })
        assertFalse(chains[1].isLinkedChain)
        assertFalse(chains[2].isLinkedChain)

        val prompt = CoherentMangaBlockEngine.buildJoinedChainPrompt(chains[0])
        assertEquals("I didn't think | you would actually come.", prompt)

        val split = CoherentMangaBlockEngine.splitTranslatedChain(
            "No pensé que | realmente vendrías.",
            chains[0]
        )
        assertEquals("No pensé que", split["b1"])
        assertEquals("realmente vendrías.", split["b2"])
    }

    @Test
    fun splitTranslatedChain_fallsBackToNaturalPunctuationBoundaryWhenPipesDropped() {
        val dialogue = MangaTextRegionType.DIALOGUE_BUBBLE.name
        val chain = CoherentMangaBlockEngine.CoherentDialogueChain(
            items = listOf(
                MangaBlockTranslationInput("a", "If you leave now", dialogue, bubbleGroup = 1),
                MangaBlockTranslationInput("b", "you won't make it back tonight.", dialogue, continuesFromId = "a", bubbleGroup = 1)
            ),
            isLinkedChain = true
        )

        val split = CoherentMangaBlockEngine.splitTranslatedChain(
            "Si te vas ahora, no lograrás volver esta noche.",
            chain
        )
        assertEquals("Si te vas ahora,", split["a"])
        assertEquals("no lograrás volver esta noche.", split["b"])
    }

    @Test
    fun buildMiniConsistencyGlossary_extractsNamesAndCjkTermsWhileFilteringSentencesAndIdenticalPairs() {
        val glossary = CoherentMangaBlockEngine.buildMiniConsistencyGlossary(
            completedPairs = listOf(
                "Akira" to "Akira",
                "Guildmaster" to "Maestro del gremio",
                "先輩" to "Senpai",
                "Guildmaster" to "Maestro del gremio",
                "これはとても長い会話文です。" to "Esta es una frase de diálogo muy larga."
            ),
            maxEntries = 12
        )
        assertEquals("Maestro del gremio", glossary["Guildmaster"])
        assertEquals("Senpai", glossary["先輩"])
        assertFalse(glossary.containsKey("Akira"))
        assertFalse(glossary.containsKey("これはとても長い会話文です。"))
    }
}
