package com.example

import com.example.data.model.CrawlTargetType
import com.example.data.model.DocumentTranslationProvider
import com.example.data.vault.PrivateVaultCrypto
import com.example.data.web.AdGuardDnsBlocker
import com.example.data.web.HiddenWebViewHost
import com.example.data.web.InvisibleDocumentWebTranslator
import com.example.data.web.KuroDownloadWorker
import com.example.data.web.WebSeriesCrawler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class UrlDownloaderAndVaultTransferTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizeChapterUrl_stripsFragmentsTrackingAndTrailingSlash() {
        val cleaned = WebSeriesCrawler.normalizeChapterUrl(
            "HTTPS://Example.COM:443/manga/solo-leveling/ch-10/?utm_source=x&page=1#comments"
        )
        assertEquals("https://example.com/manga/solo-leveling/ch-10?page=1", cleaned)
    }

    @Test
    fun parseGenericHtmlChaptersAndFallback_reversesDescendingMadaraListAndResolvesUrls() {
        val html = """
            <html>
              <head>
                <title>Test Manga - Leer Online</title>
                <meta property="og:title" content="Test Manga" />
                <meta name="author" content="Kuro Author" />
              </head>
              <body>
                <h1>Test Manga</h1>
                <div class="listing-chapters_wrap">
                  <ul>
                    <li class="wp-manga-chapter"><a href="/manga/test-manga/chapter-3/">Capítulo 3</a></li>
                    <li class="wp-manga-chapter"><a href="/manga/test-manga/chapter-2/">Capítulo 2</a></li>
                    <li class="wp-manga-chapter"><a href="/manga/test-manga/chapter-1/">Capítulo 1</a></li>
                  </ul>
                </div>
              </body>
            </html>
        """.trimIndent()

        val draft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            html = html,
            baseUrl = "https://scans.example.com/manga/test-manga/"
        )

        assertNotNull(draft)
        draft!!
        assertEquals("Test Manga", draft.seriesTitle)
        assertEquals(CrawlTargetType.MANGA, draft.suggestedType)
        assertEquals(3, draft.chapters.size)
        assertEquals("Capítulo 1", draft.chapters[0].title)
        assertEquals("https://scans.example.com/manga/test-manga/chapter-1/", draft.chapters[0].url)
        assertEquals("Capítulo 3", draft.chapters[2].title)
    }

    @Test
    fun parseGenericHtmlChaptersAndFallback_usesSingleChapterFallbackForDirectMangaChapterUrl() {
        val html = """
            <html>
              <body>
                <h1>One Shot Manga Cap 1</h1>
                <div class="reading-content">
                  <img data-original="//cdn.example.com/p1.jpg" src="/blank.gif" />
                  <img data-src="/pages/p2.webp" src="/loader.png" />
                  <img src="https://cdn.example.com/p3.png" />
                  <img src="https://cdn.example.com/site-logo.png" />
                </div>
              </body>
            </html>
        """.trimIndent()

        val draft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            html = html,
            baseUrl = "https://reader.example.com/manga/oneshot/cap-1/"
        )

        assertNotNull(draft)
        draft!!
        assertEquals(CrawlTargetType.MANGA, draft.suggestedType)
        assertEquals(1, draft.chapters.size)
        assertEquals("https://reader.example.com/manga/oneshot/cap-1/", draft.chapters.first().url)

        val imgs = WebSeriesCrawler.parseGenericHtmlMangaImages(
            html = html,
            baseUrl = "https://reader.example.com/manga/oneshot/cap-1/"
        )
        assertEquals(3, imgs.size)
        assertEquals("https://cdn.example.com/p1.jpg", imgs[0].url)
        assertEquals("https://reader.example.com/pages/p2.webp", imgs[1].url)
        assertEquals("https://cdn.example.com/p3.png", imgs[2].url)
    }

    @Test
    fun formatSpeedBytesPerSec_formatsUnitsProperly() {
        assertEquals("", KuroDownloadWorker.formatSpeedBytesPerSec(0L))
        assertEquals("1 KB/s", KuroDownloadWorker.formatSpeedBytesPerSec(512L))
        assertEquals("250 KB/s", KuroDownloadWorker.formatSpeedBytesPerSec(250L * 1024L))
        assertEquals(String.format("%.1f MB/s", 2.5), KuroDownloadWorker.formatSpeedBytesPerSec((2.5 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun folderMangaPackagingToCbz_encryptsAndRestoresValidCbzWithAllPages() {
        val mangaDir = tempFolder.newFolder("manga_folder_source")
        val ch1Dir = File(mangaDir, "ch1").apply { mkdirs() }
        val p1 = File(ch1Dir, "001.jpg").apply { writeBytes("JPG_PAGE_1".toByteArray()) }
        val p2 = File(ch1Dir, "002.jpg").apply { writeBytes("JPG_PAGE_2".toByteArray()) }

        val stagedCbz = tempFolder.newFile("staged.cbz")
        ZipOutputStream(FileOutputStream(stagedCbz)).use { zos ->
            listOf(p1, p2).forEach { file ->
                val rel = file.relativeTo(mangaDir).invariantSeparatorsPath
                zos.putNextEntry(ZipEntry(rel))
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }

        val (_, dek) = PrivateVaultCrypto.createVaultHeader("VaultPass#2026".toCharArray())
        val encVaultFile = tempFolder.newFile("item.cbz.enc")
        stagedCbz.inputStream().use { input ->
            PrivateVaultCrypto.encryptStreamToFile(input, encVaultFile, dek)
        }

        val restoredCbz = tempFolder.newFile("restored.cbz")
        FileOutputStream(restoredCbz).use { out ->
            PrivateVaultCrypto.decryptFileToStream(encVaultFile, out, dek)
        }

        ZipFile(restoredCbz).use { zf ->
            val names = zf.entries().asSequence().map { it.name }.sorted().toList()
            assertEquals(listOf("ch1/001.jpg", "ch1/002.jpg"), names)
            assertArrayEquals("JPG_PAGE_1".toByteArray(), zf.getInputStream(zf.getEntry("ch1/001.jpg")).readBytes())
            assertArrayEquals("JPG_PAGE_2".toByteArray(), zf.getInputStream(zf.getEntry("ch1/002.jpg")).readBytes())
        }
        assertTrue(encVaultFile.length() > 0L)
    }

    @Test
    fun hiddenWebViewHost_stripsWebViewMarkerMatchingManualBrowser() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UQ1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 Mobile Safari/537.36"
        val stripped = HiddenWebViewHost.stripWebViewToken(raw)
        assertFalse(stripped.contains("; wv"))
        assertTrue(stripped.contains("Pixel 8 Build/UQ1A)"))
        val fallbackUa = HiddenWebViewHost.resolveBrowserUserAgent(null)
        assertFalse(fallbackUa.contains("; wv"))
        assertTrue(fallbackUa.contains("AppleWebKit/537.36"))
    }

    @Test
    fun adGuardBlocker_catchesMaliciousSchemesAndAdPopups() {
        assertTrue(AdGuardDnsBlocker.isMaliciousRedirectScheme("intent://scan/#Intent;end"))
        assertTrue(AdGuardDnsBlocker.isMaliciousRedirectScheme("market://details?id=com.foo"))
        assertFalse(AdGuardDnsBlocker.isMaliciousRedirectScheme("https://mangadex.org/chapter/123"))
        assertTrue(AdGuardDnsBlocker.matchesLocalAdBlocklist("cdn.popads.net"))
        assertFalse(AdGuardDnsBlocker.matchesLocalAdBlocklist("cdn.mangareader.to"))
    }

    @Test
    fun parseGenericHtmlChapters_deduplicatesCanonicalUrlsAndPreservesOrder() {
        val html = """
            <html>
              <head><title>Demo Manga</title></head>
              <body>
                <h1>Demo Manga</h1>
                <div class="listing-chapters_wrap">
                  <ul>
                    <li class="wp-manga-chapter"><a href="https://scans.example.com/manga/demo/cap-1/">Cap 1</a></li>
                    <li class="wp-manga-chapter"><a href="https://scans.example.com/manga/demo/cap-1#comments">Cap 1 Dup</a></li>
                    <li class="wp-manga-chapter locked"><a href="https://scans.example.com/manga/demo/cap-2/">Cap 2</a></li>
                  </ul>
                </div>
              </body>
            </html>
        """.trimIndent()
        val draft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            html = html,
            baseUrl = "https://scans.example.com/manga/demo/"
        )
        assertNotNull(draft)
        draft!!
        assertEquals(CrawlTargetType.MANGA, draft.suggestedType)
        assertEquals(2, draft.chapters.size)
        assertEquals("Cap 1", draft.chapters[0].title)
        assertEquals("Cap 2", draft.chapters[1].title)
    }

    @Test
    fun documentTranslationProvider_fromIdMapsToOnlySupportedInvisiblePortals() {
        assertEquals(2, DocumentTranslationProvider.entries.size)
        assertEquals(DocumentTranslationProvider.GOOGLE_DOCS, DocumentTranslationProvider.fromId("google_docs"))
        assertEquals(DocumentTranslationProvider.WORDBRIDGE, DocumentTranslationProvider.fromId("wordbridge"))
        assertEquals(DocumentTranslationProvider.GOOGLE_DOCS, DocumentTranslationProvider.fromId("kuro_auto"))
        assertEquals(DocumentTranslationProvider.GOOGLE_DOCS, DocumentTranslationProvider.fromId("libretranslate"))
        assertEquals(DocumentTranslationProvider.GOOGLE_DOCS, DocumentTranslationProvider.fromId(null))
        assertEquals("https://translate.google.com/?op=docs", DocumentTranslationProvider.GOOGLE_DOCS.portalUrl)
        assertEquals("https://wordbridge-traduction.lovable.app", DocumentTranslationProvider.WORDBRIDGE.portalUrl)
    }

    @Test
    fun invisibleDocumentWebTranslator_detectExtensionFromMagicAndMetaIdentifiesPdfEpubDocxAndHtml() {
        val pdfExt = InvisibleDocumentWebTranslator.detectExtensionFromMagicAndMeta(
            bytes = "%PDF-1.7\n...".toByteArray(Charsets.ISO_8859_1),
            fileNameHint = "output.bin",
            mimeHint = "application/octet-stream",
            fallbackExt = "epub"
        )
        assertEquals("pdf", pdfExt)

        val htmlExt = InvisibleDocumentWebTranslator.detectExtensionFromMagicAndMeta(
            bytes = "<!DOCTYPE html><html><body>Error</body></html>".toByteArray(Charsets.ISO_8859_1),
            fileNameHint = "translated.pdf",
            mimeHint = "application/pdf",
            fallbackExt = "pdf"
        )
        assertEquals("html", htmlExt)

        val epubBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "mimetypeapplication/epub+zip".toByteArray(Charsets.ISO_8859_1)
        val epubExt = InvisibleDocumentWebTranslator.detectExtensionFromMagicAndMeta(
            bytes = epubBytes,
            fileNameHint = "book",
            mimeHint = "",
            fallbackExt = "docx"
        )
        assertEquals("epub", epubExt)

        val docxBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "[Content_Types].xmlword/document.xml".toByteArray(Charsets.ISO_8859_1)
        val docxExt = InvisibleDocumentWebTranslator.detectExtensionFromMagicAndMeta(
            bytes = docxBytes,
            fileNameHint = "translated",
            mimeHint = "",
            fallbackExt = "pdf"
        )
        assertEquals("docx", docxExt)
    }
}
