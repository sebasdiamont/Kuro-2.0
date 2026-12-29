package com.example

import com.example.data.model.ExtractedNovelChapter
import com.example.data.web.DocxConverter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class DocxConverterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun generateAndParseDocx_preservesChaptersAndStructuralMarkers() {
        val chapters = listOf(
            ExtractedNovelChapter(
                id = "c1",
                chapterNumber = 1,
                title = "Dawn of the Tower",
                htmlBody = "<p>First paragraph line one.</p><p>Second paragraph with &amp; special &lt;xml&gt; chars.</p>",
                plainPreview = "First paragraph",
                wordCount = 12,
                selected = true
            ),
            ExtractedNovelChapter(
                id = "c2",
                chapterNumber = 2,
                title = "The Hidden Gate",
                htmlBody = "<p>Chapter two begins calmly.</p><p>And ends with a twist.</p>",
                plainPreview = "Chapter two",
                wordCount = 10,
                selected = true
            )
        )

        val workDir = tempFolder.newFolder("docx_single")
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = "tower_novel",
            title = "Tower Novel",
            author = "A. Author",
            summary = "Test summary",
            coverBytes = byteArrayOf(1, 2, 3),
            chapters = chapters
        )

        assertFalse(batch.wasSplitBySizeLimit)
        assertEquals(1, batch.docxFiles.size)
        assertTrue(DocxConverter.validateDocxFile(batch.docxFiles.first()))

        val parsed = DocxConverter.parseTranslatedDocxFilesToChapters(batch.docxFiles, expectedChapterCount = 2)
        assertEquals(2, parsed.size)
        assertEquals("Dawn of the Tower", parsed[0].title)
        assertTrue(parsed[0].htmlBody.contains("First paragraph line one."))
        assertTrue(parsed[0].htmlBody.contains("&amp; special &lt;xml&gt;"))
        assertEquals("The Hidden Gate", parsed[1].title)
        assertTrue(parsed[1].htmlBody.contains("And ends with a twist."))
    }

    @Test
    fun generateDocxBatches_splitsCleanlyOnChapterBoundariesWhenSizeBudgetExceeded() {
        val chapters = (1..5).map { idx ->
            val body = "<p>${"Sentence $idx repeated for size estimation. ".repeat(12)}</p>"
            ExtractedNovelChapter(
                id = "ch_$idx",
                chapterNumber = idx,
                title = "Chapter $idx Title",
                htmlBody = body,
                plainPreview = "Sentence $idx",
                wordCount = 60,
                selected = true
            )
        }

        val workDir = tempFolder.newFolder("docx_split")
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = "long_novel",
            title = "Long Novel",
            author = "Author",
            summary = "",
            coverBytes = null,
            chapters = chapters,
            maxRawXmlBytesPerDocx = 1_600L
        )

        assertTrue(batch.wasSplitBySizeLimit)
        assertTrue(batch.docxFiles.size >= 3)
        batch.docxFiles.forEach { file ->
            assertTrue("Expected valid DOCX part: ${file.name}", DocxConverter.validateDocxFile(file))
        }

        val reconstructed = DocxConverter.parseTranslatedDocxFilesToChapters(batch.docxFiles, expectedChapterCount = 5)
        assertEquals(5, reconstructed.size)
        assertEquals("Chapter 1 Title", reconstructed[0].title)
        assertEquals("Chapter 5 Title", reconstructed[4].title)
    }

    @Test
    fun parseTranslatedDocx_recoversWhenTranslatorInsertsSpacesInMarkersOrStripsMarkers() {
        val spacedDocx = tempFolder.newFile("spaced_markers.docx")
        writeMinimalDocx(
            dest = spacedDocx,
            paragraphs = listOf(
                "[ [ [ KCH _ 0001 _ S ] ] ]",
                "[ [ [ KT _ 0001 ] ] ] Amanecer de Acero",
                "[ [ [ KB _ 0001 ] ] ]",
                "El viento soplaba sobre las murallas.",
                "[ [ [ KCH _ 0001 _ E ] ] ]",
                "[ [ [ KCH _ 0002 _ S ] ] ]",
                "[ [ [ KT _ 0002 ] ] ] La Puerta Oculta",
                "[ [ [ KB _ 0002 ] ] ]",
                "Nadie había cruzado aquel umbral en siglos.",
                "[ [ [ KCH _ 0002 _ E ] ] ]"
            )
        )
        val parsedSpaced = DocxConverter.parseTranslatedDocxFilesToChapters(listOf(spacedDocx))
        assertEquals(2, parsedSpaced.size)
        assertEquals("Amanecer de Acero", parsedSpaced[0].title)
        assertTrue(parsedSpaced[0].htmlBody.contains("El viento soplaba"))
        assertEquals("La Puerta Oculta", parsedSpaced[1].title)

        // Secondary fuzzy recovery: markers removed completely, leaving Capítulo headings
        val strippedDocx = tempFolder.newFile("stripped_markers.docx")
        writeMinimalDocx(
            dest = strippedDocx,
            paragraphs = listOf(
                "Capítulo 1: El Comienzo",
                "Primer párrafo recuperado sin marcadores.",
                "Capítulo 2: El Regreso",
                "Segundo párrafo recuperado tras pérdida de corchetes."
            )
        )
        val parsedStripped = DocxConverter.parseTranslatedDocxFilesToChapters(listOf(strippedDocx))
        assertEquals(2, parsedStripped.size)
        assertTrue(parsedStripped[0].title.startsWith("Capítulo 1"))
        assertTrue(parsedStripped[1].title.startsWith("Capítulo 2"))
        assertTrue(parsedStripped[1].htmlBody.contains("Segundo párrafo recuperado"))
    }

    @Test
    fun extractPackageFromEpubFile_readsMetadataCoverAndSpineChapters() {
        val epub = tempFolder.newFile("sample_novel.epub")
        val fakeCover = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 10, 20, 30)
        ZipOutputStream(FileOutputStream(epub)).use { zos ->
            zos.putNextEntry(ZipEntry("META-INF/container.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles>
                    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                  </rootfiles>
                </container>
                """.trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Chronicles of Kuro</dc:title>
                    <dc:creator>Elena Vance</dc:creator>
                    <dc:description>Un viaje por bibliotecas perdidas.</dc:description>
                    <meta name="cover" content="cover-img"/>
                  </metadata>
                  <manifest>
                    <item id="cover-img" href="images/cover.png" media-type="image/png"/>
                    <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="ch1"/>
                    <itemref idref="ch2"/>
                  </spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/images/cover.png"))
            zos.write(fakeCover)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/text/ch1.xhtml"))
            zos.write("<html><body><h1>Prologue</h1><p>First chapter body text.</p></body></html>".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("OEBPS/text/ch2.xhtml"))
            zos.write("<html><body><h2>Arrival</h2><p>Second chapter body text.</p></body></html>".toByteArray())
            zos.closeEntry()
        }

        val pkg = DocxConverter.extractPackageFromEpubFile(epub)
        assertEquals("Chronicles of Kuro", pkg.title)
        assertEquals("Elena Vance", pkg.author)
        assertEquals("Un viaje por bibliotecas perdidas.", pkg.summary)
        assertArrayEquals(fakeCover, pkg.coverBytes)
        assertEquals(2, pkg.chapters.size)
        assertEquals("Prologue", pkg.chapters[0].title)
        assertEquals("Arrival", pkg.chapters[1].title)
    }

    @Test
    fun wordBridgeNeverSplits_evenWhenAboveOneMillionWordsAndByteBudget() {
        val chapters = (1..4).map { idx ->
            ExtractedNovelChapter(
                id = "wb_$idx",
                chapterNumber = idx,
                title = "Libro Parte $idx",
                htmlBody = "<p>Texto de ejemplo largo para el capítulo $idx.</p>",
                plainPreview = "Texto de ejemplo",
                wordCount = 350_000,
                selected = true
            )
        }
        val workDir = tempFolder.newFolder("docx_wb_nosplit")
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = "mega_novela_wb",
            title = "Mega Novela",
            author = "Autor",
            summary = "",
            coverBytes = null,
            chapters = chapters,
            maxRawXmlBytesPerDocx = 500L,
            allowSplitting = false,
            splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
        )

        assertFalse(batch.wasSplitBySizeLimit)
        assertEquals(1, batch.docxFiles.size)
        assertTrue(DocxConverter.validateDocxFile(batch.docxFiles.first()))
        val reconstructed = DocxConverter.parseTranslatedDocxFilesToChapters(batch.docxFiles, expectedChapterCount = 4)
        assertEquals(4, reconstructed.size)
    }

    @Test
    fun googleDocsDoesNotSplitAtOrBelowOneMillionWords_evenWhenXmlBytesExceedCap() {
        val chapters = (1..4).map { idx ->
            ExtractedNovelChapter(
                id = "gd_under_$idx",
                chapterNumber = idx,
                title = "Capítulo $idx",
                htmlBody = "<p>Contenido de prueba suficientemente extenso para superar el límite previo en bytes.</p>",
                plainPreview = "Contenido",
                wordCount = 240_000, // 960,000 total <= 1,000,000
                selected = true
            )
        }
        val workDir = tempFolder.newFolder("docx_gd_under_1m")
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = "novela_960k",
            title = "Novela 960k",
            author = "Autor",
            summary = "",
            coverBytes = null,
            chapters = chapters,
            maxRawXmlBytesPerDocx = 400L,
            allowSplitting = true,
            splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
        )

        assertFalse(batch.wasSplitBySizeLimit)
        assertEquals(1, batch.docxFiles.size)
        val reconstructed = DocxConverter.parseTranslatedDocxFilesToChapters(batch.docxFiles, expectedChapterCount = 4)
        assertEquals(4, reconstructed.size)
    }

    @Test
    fun googleDocsSplitsOnChapterBoundariesOnlyAboveOneMillionWords() {
        val chapters = (1..4).map { idx ->
            ExtractedNovelChapter(
                id = "gd_over_$idx",
                chapterNumber = idx,
                title = "Arco $idx",
                htmlBody = "<p>Párrafo representativo del arco número $idx.</p>",
                plainPreview = "Párrafo",
                wordCount = 350_000, // 1,400,000 total > 1,000,000
                selected = true
            )
        }
        val workDir = tempFolder.newFolder("docx_gd_over_1m")
        val batch = DocxConverter.generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = "novela_1400k",
            title = "Novela 1.4M",
            author = "Autor",
            summary = "",
            coverBytes = null,
            chapters = chapters,
            allowSplitting = true,
            splitOnlyIfWordsExceed = DocxConverter.GOOGLE_DOCS_SPLIT_WORD_THRESHOLD
        )

        assertTrue(batch.wasSplitBySizeLimit)
        assertEquals(2, batch.docxFiles.size) // [350k+350k=700k], [350k+350k=700k]
        batch.docxFiles.forEach { assertTrue(DocxConverter.validateDocxFile(it)) }
        val reconstructed = DocxConverter.parseTranslatedDocxFilesToChapters(batch.docxFiles, expectedChapterCount = 4)
        assertEquals(4, reconstructed.size)
        assertEquals("Arco 1", reconstructed[0].title)
        assertEquals("Arco 4", reconstructed[3].title)
    }

    @Test
    fun countWordsInDocxFile_countsParagraphWordsAccurately() {
        val docx = tempFolder.newFile("word_count_sample.docx")
        writeMinimalDocx(
            dest = docx,
            paragraphs = listOf(
                "Uno dos tres cuatro",
                "Cinco seis   siete"
            )
        )
        assertEquals(7L, DocxConverter.countWordsInDocxFile(docx))
    }

    private fun writeMinimalDocx(dest: File, paragraphs: List<String>) {
        ZipOutputStream(FileOutputStream(dest)).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
                """.trimIndent().toByteArray()
            )
            zos.closeEntry()

            val body = paragraphs.joinToString("") { p ->
                "<w:p><w:r><w:t>${escapeXml(p)}</w:t></w:r></w:p>"
            }
            val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr/></w:body></w:document>"""
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
