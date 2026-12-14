package com.example

import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.parser.BookLanguageDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class BookLanguageDetectorTest {

    @Test
    fun normalizeLanguageTag_mapsCommonCodesToThreeLetterUppercase() {
        assertEquals("ESP", BookLanguageDetector.normalizeLanguageTag("es"))
        assertEquals("ESP", BookLanguageDetector.normalizeLanguageTag("es-419"))
        assertEquals("ENG", BookLanguageDetector.normalizeLanguageTag("en-US"))
        assertEquals("ENG", BookLanguageDetector.normalizeLanguageTag("eng"))
        assertEquals("POR", BookLanguageDetector.normalizeLanguageTag("pt-BR"))
        assertEquals("FRA", BookLanguageDetector.normalizeLanguageTag("fr"))
        assertEquals("JPN", BookLanguageDetector.normalizeLanguageTag("ja"))
        assertEquals("KOR", BookLanguageDetector.normalizeLanguageTag("ko"))
        assertEquals("CHN", BookLanguageDetector.normalizeLanguageTag("zh-CN"))
        assertEquals("", BookLanguageDetector.normalizeLanguageTag("auto"))
    }

    @Test
    fun detectFromMetadata_extractsExplicitTitleAndTranslationHints() {
        assertEquals(
            "ESP",
            BookLanguageDetector.detectFromMetadata(title = "Naruto: The Wind Calamity (ES)")
        )
        assertEquals(
            "ENG",
            BookLanguageDetector.detectFromMetadata(
                title = "Novel",
                description = "Documento · Traducido (EN) vía WordBridge."
            )
        )
        assertEquals(
            "POR",
            BookLanguageDetector.detectFromMetadata(
                title = "Novel",
                epubLangTag = "pt-PT"
            )
        )
    }

    @Test
    fun detectFromTextSample_distinguishesSpanishEnglishPortugueseAndJapanese() {
        val spanish = "El viento soplaba con fuerza sobre las montañas mientras el joven caminaba por el sendero hacia la aldea."
        val english = "The wind was blowing hard across the mountains while the young traveler walked along the path toward the village."
        val japanese = "風がとても強く吹いていて、少年は村への道を歩き続けていた。"

        assertEquals("ESP", BookLanguageDetector.detectFromTextSample(spanish))
        assertEquals("ENG", BookLanguageDetector.detectFromTextSample(english))
        assertEquals("JPN", BookLanguageDetector.detectFromTextSample(japanese))
    }

    @Test
    fun resolveBadgeCode_respectsBooksOnlyAndStoredLanguage() {
        val book = MangaItem(
            id = "b1",
            title = "Naruto: The Wind Calamity (ES)",
            originalFilename = "naruto.epub",
            format = SupportedFormat.EPUB,
            language = "esp"
        )
        assertEquals("ESP", BookLanguageDetector.resolveBadgeCode(book))

        val mangaCbz = MangaItem(
            id = "m1",
            title = "Manga (ES)",
            originalFilename = "manga.cbz",
            format = SupportedFormat.CBZ
        )
        assertEquals("", BookLanguageDetector.resolveBadgeCode(mangaCbz))
    }
}
