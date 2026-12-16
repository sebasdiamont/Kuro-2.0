package com.example

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.example.data.reader.MangaOcrScript
import com.example.data.reader.MangaTranslationCatalog
import com.example.data.reader.MangaTranslationTextUtils
import com.example.ui.reader.computeRenderedImageBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
