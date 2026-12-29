package com.example

import com.example.data.reader.BookChapterTranslator
import com.example.data.reader.BookChunkStatus
import com.example.data.reader.BookChunkWorkItem
import com.example.data.reader.BookOriginalBackupManager
import com.example.data.reader.BookPartialTranslationState
import com.example.data.reader.BookSegmentTranslationInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class BookTranslationAndBackupTest {

    @Test
    fun extractAndReconstruct_preservesHeadingsImagesSceneBreaksAndInlineFormatting() {
        val sampleHtml = """
            <?xml version="1.0" encoding="utf-8"?>
            <html>
              <head><title>Chapter 1</title></head>
              <body>
                <h1 class="title">Chapter One</h1>
                <p>She looked at <em>him</em> and whispered, <strong>"Wait!"</strong></p>
                <hr class="scene-break"/>
                <figure><img src="images/scene1.jpg" alt="art"/></figure>
                <p>* * *</p>
                <p>Everything changed after dawn.</p>
              </body>
            </html>
        """.trimIndent()

        val parsed = BookChapterTranslator.extractTranslatableBlocks(sampleHtml)
        // Expected translatable blocks: h1 + 2 real paragraphs ("* * *" skipped as scene break, img kept untouched)
        assertEquals(3, parsed.blocks.size)
        assertEquals(1, parsed.originalImageCount)
        assertTrue(parsed.blocks[1].plainWithInlineMarkers.contains("[[i]]him[[/i]]"))
        assertTrue(parsed.blocks[1].plainWithInlineMarkers.contains("[[b]]\"Wait!\"[[/b]]"))

        val translations = mapOf(
            parsed.blocks[0].id to "Capítulo Uno",
            parsed.blocks[1].id to "Ella lo miró a [[i]]él[[/i]] y susurró: [[b]]«¡Espera!»[[/b]]",
            parsed.blocks[2].id to "Todo cambió después del amanecer."
        )
        val rebuilt = BookChapterTranslator.reconstructTranslatedHtml(parsed, translations)
        val validation = BookChapterTranslator.validateTranslatedXhtml(rebuilt, parsed.originalImageCount)

        assertTrue(validation.isValid)
        assertTrue(rebuilt.contains("<h1 class=\"title\">Capítulo Uno</h1>"))
        assertTrue(rebuilt.contains("<em>él</em>"))
        assertTrue(rebuilt.contains("<strong>«¡Espera!»</strong>"))
        assertTrue(rebuilt.contains("<hr class=\"scene-break\"/>"))
        assertTrue(rebuilt.contains("<img src=\"images/scene1.jpg\" alt=\"art\"/>"))
        assertTrue(rebuilt.contains("<p>* * *</p>"))
    }

    @Test
    fun splitLongParagraph_cutsOnlyOnSentenceBoundariesWithoutTruncation() {
        val longText = "First sentence ends here. Second sentence follows cleanly! Third sentence asks why? Fourth sentence closes the scene."
        val parts = BookChapterTranslator.splitLongParagraphOnSentenceBoundaries(longText, maxChars = 60)
        assertTrue(parts.size >= 2)
        parts.forEach { part ->
            assertTrue(part.endsWith(".") || part.endsWith("!") || part.endsWith("?"))
        }
        assertEquals(longText, parts.joinToString(" "))
    }

    @Test
    fun buildTranslationChunks_respectsProviderMaxSegmentsAndCharsWithoutLosingBlocks() {
        val html = buildString {
            append("<html><body>")
            repeat(10) { i ->
                append("<p>Paragraph number $i contains enough sample English prose to test chunking boundaries cleanly.</p>")
            }
            append("</body></html>")
        }
        val parsed = BookChapterTranslator.extractTranslatableBlocks(html)
        assertEquals(10, parsed.blocks.size)

        val chunks = BookChapterTranslator.buildTranslationChunks(
            blocks = parsed.blocks,
            maxChunkChars = 900,
            maxSegmentsPerChunk = 3
        )
        assertTrue(chunks.size >= 4)
        chunks.forEach { chunk -> assertTrue(chunk.size <= 3) }
        assertEquals(parsed.blocks.map { it.id }, chunks.flatten().map { it.id })
    }

    @Test
    fun finalizePartialTranslation_preservesCompletedChunksAndFallsBackCleanlyForFailedChunks() {
        val html = """
            <html><body>
              <h1>Title One</h1>
              <p>First translated paragraph.</p>
              <p>Second paragraph remains original on failure.</p>
            </body></html>
        """.trimIndent()
        val parsed = BookChapterTranslator.extractTranslatableBlocks(html)
        assertEquals(3, parsed.blocks.size)

        val chunkDone = BookChunkWorkItem(
            chunkIndex = 0,
            segments = listOf(
                BookSegmentTranslationInput(parsed.blocks[0].id, parsed.blocks[0].plainWithInlineMarkers, parsed.blocks[0].tag),
                BookSegmentTranslationInput(parsed.blocks[1].id, parsed.blocks[1].plainWithInlineMarkers, parsed.blocks[1].tag)
            ),
            status = BookChunkStatus.DONE,
            translatedMap = mapOf(
                parsed.blocks[0].id to "Título Uno",
                parsed.blocks[1].id to "Primer párrafo traducido."
            )
        )
        val chunkFailed = BookChunkWorkItem(
            chunkIndex = 1,
            segments = listOf(
                BookSegmentTranslationInput(parsed.blocks[2].id, parsed.blocks[2].plainWithInlineMarkers, parsed.blocks[2].tag)
            ),
            status = BookChunkStatus.FAILED,
            errorMessage = "Timeout"
        )

        val partialState = BookPartialTranslationState(
            parsed = parsed,
            chunks = listOf(chunkDone, chunkFailed),
            providerName = "Servicio gratuito de Kuro",
            effectiveModel = "Integrado"
        )

        val finalized = BookChapterTranslator.finalizePartialTranslation(partialState)
        assertTrue(finalized.isSuccess)
        val outcome = finalized.getOrThrow()
        assertEquals(2, outcome.translatedSegmentsCount)
        assertEquals(3, outcome.totalSegmentsCount)
        assertTrue(outcome.translatedHtml.contains("<h1>Título Uno</h1>"))
        assertTrue(outcome.translatedHtml.contains("<p>Primer párrafo traducido.</p>"))
        assertTrue(outcome.translatedHtml.contains("<p>Second paragraph remains original on failure.</p>"))
    }

    @Test
    fun backupManager_keepsTrueOriginalAcrossMultipleReplacementsAndRestoresPerChapterOnly() {
        val tmpRoot = Files.createTempDirectory("kuro_book_backup_test").toFile()
        try {
            val mgr = BookOriginalBackupManager(tmpRoot)
            val originalCh0 = "<html><body><p>Original English chapter.</p></body></html>"
            val translatedEs = "<html><body><p>Capítulo original en español.</p></body></html>"
            val translatedFr = "<html><body><p>Chapitre original en français.</p></body></html>"

            assertTrue(mgr.saveOriginalBackupIfAbsent("book1", 0, originalCh0))
            // Repeating backup before second translation must preserve first true original!
            assertFalse(mgr.saveOriginalBackupIfAbsent("book1", 0, translatedEs))

            mgr.saveChapterReplacement("book1", 0, translatedEs, "es", "gemini-2.5-flash", "Cap 1")
            mgr.saveChapterReplacement("book1", 0, translatedFr, "fr", "gemini-2.5-flash", "Cap 1")
            mgr.saveChapterReplacement("book1", 2, "<html><body><p>Cap 3</p></body></html>", "es", "gemini-2.5-flash", "Cap 3")

            assertEquals(setOf(0, 2), mgr.getReplacedChapterIndices("book1"))
            assertEquals(originalCh0, mgr.readOriginalBackup("book1", 0))
            assertEquals(translatedFr, mgr.readChapterReplacement("book1", 0))

            val restored = mgr.restoreOriginalAndClearReplacement("book1", 0)
            assertEquals(originalCh0, restored)
            assertNull(mgr.readChapterReplacement("book1", 0))
            assertEquals(setOf(2), mgr.getReplacedChapterIndices("book1"))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
