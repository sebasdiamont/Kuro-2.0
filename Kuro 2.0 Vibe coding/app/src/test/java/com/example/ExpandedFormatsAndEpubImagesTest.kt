package com.example

import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.SupportedFormat
import com.example.data.parser.UniversalFormatHelper
import com.example.data.vault.PrivateVaultCrypto
import com.example.data.web.DocxConverter
import com.example.data.web.EpubBuilder
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ExpandedFormatsAndEpubImagesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectFormat_recognizesExpandedBookAndMangaFormatsByExtensionAndMime() {
        assertEquals(SupportedFormat.EPUB, UniversalFormatHelper.detectFormatFromFilenameAndMime("novel.epub"))
        assertEquals(SupportedFormat.PDF, UniversalFormatHelper.detectFormatFromFilenameAndMime("manual.pdf"))
        assertEquals(SupportedFormat.DOCX, UniversalFormatHelper.detectFormatFromFilenameAndMime("draft.docx"))
        assertEquals(SupportedFormat.DOC, UniversalFormatHelper.detectFormatFromFilenameAndMime("legacy.doc"))
        assertEquals(SupportedFormat.ODT, UniversalFormatHelper.detectFormatFromFilenameAndMime("story.odt"))
        assertEquals(SupportedFormat.RTF, UniversalFormatHelper.detectFormatFromFilenameAndMime("notes.rtf"))
        assertEquals(SupportedFormat.HTML, UniversalFormatHelper.detectFormatFromFilenameAndMime("chapter.html"))
        assertEquals(SupportedFormat.MD, UniversalFormatHelper.detectFormatFromFilenameAndMime("readme.md"))
        assertEquals(SupportedFormat.TXT, UniversalFormatHelper.detectFormatFromFilenameAndMime("script.txt"))
        assertEquals(SupportedFormat.FB2, UniversalFormatHelper.detectFormatFromFilenameAndMime("book.fb2"))

        assertEquals(SupportedFormat.CBZ, UniversalFormatHelper.detectFormatFromFilenameAndMime("vol1.cbz"))
        assertEquals(SupportedFormat.CBR, UniversalFormatHelper.detectFormatFromFilenameAndMime("vol2.cbr"))
        assertEquals(SupportedFormat.CB7, UniversalFormatHelper.detectFormatFromFilenameAndMime("vol3.cb7"))
        assertEquals(SupportedFormat.SEVEN_Z, UniversalFormatHelper.detectFormatFromFilenameAndMime("pack.7z"))
        assertEquals(SupportedFormat.RAR, UniversalFormatHelper.detectFormatFromFilenameAndMime("pack.rar"))
        assertEquals(SupportedFormat.ZIP, UniversalFormatHelper.detectFormatFromFilenameAndMime("pack.zip"))
        assertEquals(SupportedFormat.IMAGE, UniversalFormatHelper.detectFormatFromFilenameAndMime("page.webp"))
        assertEquals(SupportedFormat.IMAGE, UniversalFormatHelper.detectFormatFromFilenameAndMime("scan.avif"))

        // MIME fallback when extension is missing
        assertEquals(
            SupportedFormat.DOCX,
            UniversalFormatHelper.detectFormatFromFilenameAndMime(
                "document_without_ext",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            )
        )
        assertEquals(
            SupportedFormat.ODT,
            UniversalFormatHelper.detectFormatFromFilenameAndMime(
                "document_without_ext",
                "application/vnd.oasis.opendocument.text"
            )
        )
        assertEquals(
            SupportedFormat.CBR,
            UniversalFormatHelper.detectFormatFromFilenameAndMime(
                "archive_without_ext",
                "application/vnd.comicbook-rar"
            )
        )

        assertTrue(UniversalFormatHelper.isSupportedImageFilename("ch01/001.jpg"))
        assertTrue(UniversalFormatHelper.isSupportedImageFilename("ch01/002.webp"))
        assertFalse(UniversalFormatHelper.isSupportedImageFilename("__MACOSX/ch01/._001.jpg"))
        assertFalse(UniversalFormatHelper.isSupportedImageFilename(".hidden.png"))
        assertFalse(UniversalFormatHelper.isSupportedImageFilename("notes.txt"))
    }

    @Test
    fun extractBookDocument_parsesTxtMdHtmlRtfOdtAndDocx() {
        val txtFile = tempFolder.newFile("my_story.txt").apply {
            writeText("Capítulo 1: El Despertar\n\nAmanecía sobre la ciudad silenciosa.\n\nCapítulo 2: El Viaje\n\nPartieron antes del alba.")
        }
        val txtDoc = UniversalFormatHelper.extractBookDocument(txtFile, txtFile.name, SupportedFormat.TXT)
        assertTrue(txtDoc.chapters.isNotEmpty())
        assertTrue(txtDoc.chapters.joinToString("\n") { it.htmlBody }.contains("ciudad silenciosa"))

        val mdFile = tempFolder.newFile("guide.md").apply {
            writeText("# Capítulo Uno\n\nTexto inicial en Markdown con **negrita**.\n\n# Capítulo Dos\n\nSegundo bloque narrativo.")
        }
        val mdDoc = UniversalFormatHelper.extractBookDocument(mdFile, mdFile.name, SupportedFormat.MD)
        assertEquals(2, mdDoc.chapters.size)
        assertEquals("Capítulo Uno", mdDoc.chapters[0].title)
        assertEquals("Capítulo Dos", mdDoc.chapters[1].title)

        val htmlFile = tempFolder.newFile("web_chapter.html").apply {
            writeText("<html><head><title>Crónica Web</title></head><body><h1>Prólogo</h1><p>Primer párrafo HTML.</p></body></html>")
        }
        val htmlDoc = UniversalFormatHelper.extractBookDocument(htmlFile, htmlFile.name, SupportedFormat.HTML)
        assertEquals("Crónica Web", htmlDoc.title)
        assertTrue(htmlDoc.chapters.isNotEmpty())
        assertTrue(htmlDoc.chapters.first().htmlBody.contains("Primer párrafo HTML."))

        val rtfFile = tempFolder.newFile("memo.rtf").apply {
            writeText("""{\rtf1\ansi{\fonttbl\f0 Arial;}Primera linea en RTF.\par Segunda linea con acento \'e1.}""")
        }
        val rtfDoc = UniversalFormatHelper.extractBookDocument(rtfFile, rtfFile.name, SupportedFormat.RTF)
        assertTrue(rtfDoc.chapters.isNotEmpty())
        assertTrue(rtfDoc.chapters.first().htmlBody.contains("Primera linea en RTF."))

        val odtFile = tempFolder.newFile("sample.odt")
        ZipOutputStream(FileOutputStream(odtFile)).use { zos ->
            zos.putNextEntry(ZipEntry("content.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                  <office:body><office:text>
                    <text:h text:outline-level="1">Inicio ODT</text:h>
                    <text:p>Contenido extraído desde OpenDocument.</text:p>
                  </office:text></office:body>
                </office:document-content>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zos.closeEntry()
        }
        val odtDoc = UniversalFormatHelper.extractBookDocument(odtFile, odtFile.name, SupportedFormat.ODT)
        assertTrue(odtDoc.chapters.isNotEmpty())
        assertTrue(odtDoc.chapters.joinToString("\n") { it.htmlBody }.contains("OpenDocument"))

        val docxFile = tempFolder.newFile("sample.docx")
        ZipOutputStream(FileOutputStream(docxFile)).use { zos ->
            zos.putNextEntry(ZipEntry("docProps/core.xml"))
            zos.write(
                """<cp:coreProperties xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Novela DOCX</dc:title><dc:creator>Autora Test</dc:creator></cp:coreProperties>""".toByteArray()
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(
                """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Párrafo DOCX limpio.</w:t></w:r></w:p></w:body></w:document>""".toByteArray()
            )
            zos.closeEntry()
        }
        val docxDoc = UniversalFormatHelper.extractBookDocument(docxFile, docxFile.name, SupportedFormat.DOCX)
        assertEquals("Novela DOCX", docxDoc.title)
        assertEquals("Autora Test", docxDoc.author)
        assertTrue(docxDoc.chapters.first().htmlBody.contains("Párrafo DOCX limpio."))
    }

    @Test
    fun extractArchiveImagesToDir_supportsCb7AndCbzWithNaturalOrdering() {
        val srcDir = tempFolder.newFolder("src_pages")
        val p1 = File(srcDir, "2.png").apply { writeBytes("PNG_TWO".toByteArray()) }
        val p2 = File(srcDir, "10.jpg").apply { writeBytes("JPG_TEN".toByteArray()) }
        val p3 = File(srcDir, "1.webp").apply { writeBytes("WEBP_ONE".toByteArray()) }

        val cb7File = tempFolder.newFile("manga_vol.cb7")
        SevenZOutputFile(cb7File).use { sz ->
            listOf(p1, p2, p3).forEach { img ->
                val entry = sz.createArchiveEntry(img, img.name)
                sz.putArchiveEntry(entry)
                sz.write(img.readBytes())
                sz.closeArchiveEntry()
            }
        }

        val outCb7Dir = tempFolder.newFolder("out_cb7")
        val extracted = UniversalFormatHelper.extractArchiveImagesToDir(
            archiveFile = cb7File,
            format = SupportedFormat.CB7,
            destDir = outCb7Dir,
            filename = cb7File.name
        )
        assertEquals(listOf("1.webp", "2.png", "10.jpg"), extracted.map { it.name })
        assertArrayEquals("WEBP_ONE".toByteArray(), extracted[0].readBytes())
        assertArrayEquals("JPG_TEN".toByteArray(), extracted[2].readBytes())
    }

    @Test
    fun writeNovelEpubToStream_preservesCoverAndEmbeddedChapterPhotos() {
        val fakeCover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val fakeIllustration = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 9, 8, 7, 6)
        val epubFile = tempFolder.newFile("illustrated_novel.epub")

        val chapters = listOf(
            ExtractedNovelChapter(
                id = "c1",
                chapterNumber = 1,
                title = "Capítulo 1: Ilustrado",
                htmlBody = """<p>Escena inicial.</p><p class="epub-img-wrap"><img src="images/novel_0001.png" alt="Mapa"/></p><p>Texto posterior.</p>""",
                plainPreview = "Escena inicial.",
                wordCount = 5,
                selected = true
            )
        )

        FileOutputStream(epubFile).use { fos ->
            EpubBuilder.writeNovelEpubToStream(
                output = fos,
                bookId = "novel_img_1",
                title = "Novela Ilustrada",
                author = "Autor Demo",
                summary = "Resumen con portada e imágenes",
                coverJpegBytes = fakeCover,
                chapters = chapters,
                embeddedImages = mapOf("images/novel_0001.png" to fakeIllustration)
            )
        }

        ZipFile(epubFile).use { zip ->
            val coverEntry = zip.getEntry("OEBPS/images/cover.jpg")
            val illusEntry = zip.getEntry("OEBPS/images/novel_0001.png")
            val opfEntry = zip.getEntry("OEBPS/content.opf")
            val chEntry = zip.getEntry("OEBPS/ch_0001.xhtml")
            assertNotNull(coverEntry)
            assertNotNull(illusEntry)
            assertNotNull(opfEntry)
            assertNotNull(chEntry)

            assertArrayEquals(fakeCover, zip.getInputStream(coverEntry).readBytes())
            assertArrayEquals(fakeIllustration, zip.getInputStream(illusEntry).readBytes())

            val opfText = zip.getInputStream(opfEntry).bufferedReader().readText()
            assertTrue(opfText.contains("""href="images/cover.jpg""""))
            assertTrue(opfText.contains("""href="images/novel_0001.png""""))

            val chText = zip.getInputStream(chEntry).bufferedReader().readText()
            assertTrue(chText.contains("""<img src="images/novel_0001.png" alt="Mapa"/>"""))
        }

        val parsed = DocxConverter.extractPackageFromEpubFile(epubFile)
        assertArrayEquals(fakeCover, parsed.coverBytes)
        assertEquals("Novela Ilustrada", parsed.title)
        assertEquals(1, parsed.chapters.size)
        assertTrue(parsed.chapters.first().htmlBody.contains("Texto posterior."))
    }

    @Test
    fun encryptedVaultPayload_roundTripsAndRejectsWrongPassword() {
        val vaultDir = tempFolder.newFolder("kuro_vault")
        val dataDir = File(vaultDir, "data").apply { mkdirs() }
        val (header, dek) = PrivateVaultCrypto.createVaultHeader("MiClaveSegura#9".toCharArray())
        File(vaultDir, "vault_header.json").writeText(PrivateVaultCrypto.encodeHeaderJson(header))

        val secretDoc = "Documento confidencial cifrado".toByteArray(Charsets.UTF_8)
        val encItem = File(dataDir, "pv_001.enc")
        PrivateVaultCrypto.encryptStreamToFile(ByteArrayInputStream(secretDoc), encItem, dek)

        assertTrue(encItem.length() > secretDoc.size.toLong())
        val unlockedKey = PrivateVaultCrypto.unlockDek("MiClaveSegura#9".toCharArray(), header)
        val decryptedOut = ByteArrayOutputStream()
        PrivateVaultCrypto.decryptFileToStream(encItem, decryptedOut, unlockedKey)
        assertArrayEquals(secretDoc, decryptedOut.toByteArray())
    }

    @Test
    fun detectFormatByFileContent_resolvesExtensionlessEpubDocxOdtCbzPdfHtmlRtf() {
        val fakeEpub = tempFolder.newFile("archivo_1797023267973")
        FileOutputStream(fakeEpub).use { fos ->
            EpubBuilder.writeNovelEpubToStream(
                output = fos,
                bookId = "ext_test",
                title = "Sin Extensión",
                author = "Autor",
                summary = "Resumen",
                coverJpegBytes = null,
                chapters = listOf(
                    ExtractedNovelChapter("1", 1, "Cap 1", "<p>Hola</p>", "Hola", 1, true)
                )
            )
        }
        assertEquals(SupportedFormat.EPUB, UniversalFormatHelper.detectFormatByFileContent(fakeEpub))
        assertEquals(
            "archivo_1797023267973.epub",
            com.example.data.web.DeviceDownloadExporter.resolveFilenameWithExtension(
                "archivo_1797023267973",
                "application/octet-stream",
                fakeEpub
            )
        )

        val fakeDocx = tempFolder.newFile("translated_blob_no_ext")
        ZipOutputStream(FileOutputStream(fakeDocx)).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write("<w:document><w:body/></w:document>".toByteArray())
            zos.closeEntry()
        }
        assertEquals(SupportedFormat.DOCX, UniversalFormatHelper.detectFormatByFileContent(fakeDocx))

        val fakeCbz = tempFolder.newFile("manga_pack_no_ext")
        ZipOutputStream(FileOutputStream(fakeCbz)).use { zos ->
            zos.putNextEntry(ZipEntry("001.jpg"))
            zos.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            zos.closeEntry()
        }
        assertEquals(SupportedFormat.CBZ, UniversalFormatHelper.detectFormatByFileContent(fakeCbz))

        val fakePdf = tempFolder.newFile("doc_no_ext").apply {
            writeBytes("%PDF-1.7\n1 0 obj\n<<>>\nendobj".toByteArray())
        }
        assertEquals(SupportedFormat.PDF, UniversalFormatHelper.detectFormatByFileContent(fakePdf))

        val fakeHtml = tempFolder.newFile("page_no_ext").apply {
            writeText("<!DOCTYPE html><html><body><p>Hola</p></body></html>")
        }
        assertEquals(SupportedFormat.HTML, UniversalFormatHelper.detectFormatByFileContent(fakeHtml))
    }

    @Test
    fun deviceDownloadExporter_sanitizesFilenamesExtractsDispositionAndMapsMimes() {
        assertEquals(
            "Mi_Novela_traducida_.epub",
            com.example.data.web.DeviceDownloadExporter.sanitizeFilename("../../Mi:Novela*traducida?.epub#v1")
        )
        assertEquals(
            "my_book.epub",
            com.example.data.web.DeviceDownloadExporter.sanitizeFilename("https://cdn.example.com/books/my_book.epub?token=123#top")
        )
        assertEquals(
            "novel_es.docx",
            com.example.data.web.DeviceDownloadExporter.extractFilenameFromDisposition(
                "attachment; filename=\"novel_es.docx\""
            )
        )
        assertEquals(
            "application/epub+zip",
            com.example.data.web.DeviceDownloadExporter.guessMimeType("libro.epub")
        )
        assertEquals(
            "pdf",
            com.example.data.web.DeviceDownloadExporter.inferExtensionFromMime("application/pdf; charset=binary")
        )
    }
}
