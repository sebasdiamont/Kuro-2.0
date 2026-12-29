package com.example

import com.example.data.model.CrawlTargetType
import com.example.data.model.ExtractedWebImage
import com.example.data.model.WebCaptureDraft
import com.example.data.web.OriginalQualityOracle
import com.example.data.web.WebInteractiveImageSelector
import com.example.data.web.WebMangaCreator
import com.example.data.web.WebPageImageScanner
import com.example.data.web.WebSeriesCrawler
import kotlinx.coroutines.runBlocking
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.zip.CRC32

class OriginalImageCaptureRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Generates a minimal, structurally valid PNG binary with exact IHDR dimensions (width x height)
     * and zero recompression ambiguity, suitable for verifying byte-for-byte HTTP download fidelity.
     */
    private fun buildValidPng(width: Int, height: Int, payloadByte: Byte = 0x2A): ByteArray {
        fun chunk(type: String, data: ByteArray): ByteArray {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply {
                update(typeBytes)
                update(data)
            }.value
            val out = ByteArrayOutputStream()
            DataOutputStream(out).use { dos ->
                dos.writeInt(data.size)
                dos.write(typeBytes)
                dos.write(data)
                dos.writeInt(crc.toInt())
            }
            return out.toByteArray()
        }

        val ihdr = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { dos ->
                dos.writeInt(width)
                dos.writeInt(height)
                dos.writeByte(8) // bit depth
                dos.writeByte(2) // RGB
                dos.writeByte(0) // compression
                dos.writeByte(0) // filter
                dos.writeByte(0) // interlace
            }
        }.toByteArray()

        val idatPayload = ByteArray(1024) { idx -> if (idx % 2 == 0) payloadByte else 0x55 }
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(chunk("IHDR", ihdr))
        out.write(chunk("IDAT", idatPayload))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    @Test
    fun thumbnailDetection_distinguishes200pxProxiesFromHighResNextAndCloudflareUrls() {
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/_next/image?url=%2Fp1.webp&w=256&q=75"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/cdn-cgi/image/width=200,quality=70/p1.jpg"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/img.jpg?resize=200x300"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/w200/page01.webp"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/page01_200x300.jpg"))

        // High-res proxy URLs (>= 600 px) must NOT be discarded as thumbnails
        assertFalse(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/_next/image?url=%2Fp1.webp&w=1600&q=90"))
        assertFalse(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.example.com/cdn-cgi/image/w=1200,format=auto/p1.jpg"))
    }

    @Test
    fun srcsetPicker_selects800wOr1600wOver200wThumbnail() {
        val picked800 = WebPageImageScanner.pickHighestResolutionFromSrcset(
            "https://cdn.example.com/200/01.jpg 200w, https://cdn.example.com/800/01.jpg 800w",
            "https://reader.example.com/ch1"
        )
        assertNotNull(picked800)
        assertEquals("https://cdn.example.com/800/01.jpg", picked800!!.first)
        assertEquals(800, picked800.second)

        val picked1600 = WebPageImageScanner.pickHighestResolutionFromSrcset(
            "/img/p1-200.webp 200w, /img/p1-1600.webp 1600w",
            "https://reader.example.com/series/ch1"
        )
        assertNotNull(picked1600)
        assertEquals("https://reader.example.com/img/p1-1600.webp", picked1600!!.first)
        assertEquals(1600, picked1600.second)
    }

    @Test
    fun parseGenericHtmlMangaImages_prefersPictureAndSrcsetHighResOver200pxImgSrc() {
        val html = """
            <html><body>
              <div class="reading-content">
                <picture>
                  <source data-srcset="https://cdn.example.com/ch1/01_200.jpg 200w, https://cdn.example.com/ch1/01_1600.jpg 1600w">
                  <img src="https://cdn.example.com/ch1/01_200.jpg" />
                </picture>
                <img src="https://cdn.example.com/ch1/02-200x300.jpg"
                     data-src="https://cdn.example.com/ch1/02-200x300.jpg"
                     srcset="https://cdn.example.com/ch1/02-200x300.jpg 200w, https://cdn.example.com/ch1/02-800.jpg 800w" />
              </div>
            </body></html>
        """.trimIndent()

        val imgs = WebSeriesCrawler.parseGenericHtmlMangaImages(html, "https://manga.example.com/ch-1")
        assertEquals(2, imgs.size)
        assertEquals("https://cdn.example.com/ch1/01_1600.jpg", imgs[0].url)
        assertEquals("https://cdn.example.com/ch1/02-800.jpg", imgs[1].url)
    }

    @Test
    fun extractBestViewerImageUrlFromHtml_skipsRelatedThumbnailAndSelectsOriginalViewerImage() {
        val viewerHtml = """
            <html><body>
              <aside class="related">
                <img data-src="/thumbs/related-200x300.jpg" width="200" height="300" />
              </aside>
              <main>
                <div class="viewer">
                  <img id="image"
                       src="/thumbs/main-200x300.jpg"
                       srcset="/thumbs/main-200x300.jpg 200w, /originals/page-01.png 1600w"
                       data-full="/originals/page-01.png" />
                </div>
              </main>
            </body></html>
        """.trimIndent()

        val resolved = WebMangaCreator.extractBestViewerImageUrlFromHtml(
            viewerHtml,
            "https://gallery.example.com/view/1"
        )
        assertEquals("https://gallery.example.com/originals/page-01.png", resolved)
    }

    @Test
    fun deriveFullResolutionCandidates_unwrapsResize200x300WhileProtectingSignedUrls() {
        val resizeCands = WebMangaCreator.deriveFullResolutionCandidates(
            "https://cdn.example.com/ch1/01.jpg?resize=200x300",
            includeSpeculative = false
        )
        assertTrue(resizeCands.contains("https://cdn.example.com/ch1/01.jpg"))

        val signed = "https://cdn.example.com/ch1/01.jpg?resize=200x300&Signature=SecretSig"
        val signedCands = WebMangaCreator.deriveFullResolutionCandidates(signed, includeSpeculative = false)
        assertTrue(signedCands.isEmpty())
    }

    @Test
    fun downloadImageToDiskStaged_selects1600x2400OriginalPreservingExactBytesAndWarnsWhenOnly200pxExists() {
        val thumbBytes = buildValidPng(width = 200, height = 300, payloadByte = 0x11)
        val origBytes = buildValidPng(width = 1600, height = 2400, payloadByte = 0x7E)
        val viewerHtml = """
            <html><body>
              <header><img data-src="/thumbs/nav_logo_200.png" width="200" height="200"></header>
              <div class="related"><img data-src="/thumb_200x300.png" width="200" height="300"></div>
              <div class="reader-stage">
                <img id="main-img" src="/thumb_200x300.png" data-full="/original_1600x2400.png" />
              </div>
            </body></html>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/thumb_200x300.png") { ex ->
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, thumbBytes.size.toLong())
            ex.responseBody.use { it.write(thumbBytes) }
        }
        server.createContext("/original_1600x2400.png") { ex ->
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, origBytes.size.toLong())
            ex.responseBody.use { it.write(origBytes) }
        }
        server.createContext("/only_200x300.png") { ex ->
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, thumbBytes.size.toLong())
            ex.responseBody.use { it.write(thumbBytes) }
        }
        server.createContext("/viewer/p1") { ex ->
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, viewerHtml.size.toLong())
            ex.responseBody.use { it.write(viewerHtml) }
        }
        server.start()

        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val outDir = tempFolder.newFolder("staged_downloads")

            // Case A: Candidate list contains 200x300 thumb + 1600x2400 original -> must download original untouched
            val resFromCandidates = WebMangaCreator.downloadImageToDiskStaged(
                image = ExtractedWebImage(
                    id = "case_a",
                    url = "$base/thumb_200x300.png",
                    width = 200,
                    height = 300,
                    candidateUrls = listOf("$base/thumb_200x300.png", "$base/original_1600x2400.png")
                ),
                baseFileWithoutExt = File(outDir, "page_a"),
                referer = "$base/ch1",
                userAgent = "KuroTest",
                cookies = ""
            )
            assertNullSafeError(resFromCandidates.error)
            assertEquals(1600, resFromCandidates.width)
            assertEquals(2400, resFromCandidates.height)
            assertFalse(resFromCandidates.isThumbnailWarning)
            assertEquals("$base/original_1600x2400.png", resFromCandidates.urlUsed)
            assertArrayEquals(origBytes, resFromCandidates.file!!.readBytes())

            // Case B: Thumbnail links to viewer page -> resolves real original despite earlier sidebar thumb
            val resFromViewer = WebMangaCreator.downloadImageToDiskStaged(
                image = ExtractedWebImage(
                    id = "case_b",
                    url = "$base/thumb_200x300.png",
                    width = 200,
                    height = 300,
                    viewerPageUrl = "$base/viewer/p1"
                ),
                baseFileWithoutExt = File(outDir, "page_b"),
                referer = "$base/ch1",
                userAgent = "KuroTest",
                cookies = ""
            )
            assertNullSafeError(resFromViewer.error)
            assertEquals(1600, resFromViewer.width)
            assertEquals(2400, resFromViewer.height)
            assertFalse(resFromViewer.isThumbnailWarning)
            assertArrayEquals(origBytes, resFromViewer.file!!.readBytes())

            // Case C: Source genuinely only serves 200x300 -> saved cleanly with honest thumbnail warning
            val resThumbOnly = WebMangaCreator.downloadImageToDiskStaged(
                image = ExtractedWebImage(
                    id = "case_c",
                    url = "$base/only_200x300.png",
                    width = 200,
                    height = 300
                ),
                baseFileWithoutExt = File(outDir, "page_c"),
                referer = "$base/ch1",
                userAgent = "KuroTest",
                cookies = ""
            )
            assertNullSafeError(resThumbOnly.error)
            assertEquals(200, resThumbOnly.width)
            assertEquals(300, resThumbOnly.height)
            assertTrue(resThumbOnly.isThumbnailWarning)
            assertArrayEquals(thumbBytes, resThumbOnly.file!!.readBytes())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun parseScannedImagesJson_prefersNonThumbnailCandidateOver200pxMainUrl() {
        val raw = """
            {
              "title": "Cap 1",
              "url": "https://reader.example.com/ch1",
              "ua": "KuroUA",
              "images": [
                {
                  "url": "https://cdn.example.com/ch1/page1-200x300.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 200,
                  "h": 300,
                  "alt": "Page 1",
                  "canvas": false,
                  "inNoise": false,
                  "candidates": [
                    "https://cdn.example.com/ch1/page1-200x300.jpg",
                    "https://cdn.example.com/ch1/page1-1200.jpg"
                  ]
                }
              ]
            }
        """.trimIndent()

        val draft = WebPageImageScanner.parseScannedImagesJson(
            raw = raw,
            fallbackUrl = "https://reader.example.com/ch1",
            fallbackTitle = "Cap 1",
            cookies = ""
        )
        assertNotNull(draft)
        val img = draft!!.images.single()
        assertEquals("https://cdn.example.com/ch1/page1-1200.jpg", img.highResUrl)
        assertFalse(img.isLowQuality)
        assertTrue(img.selected)
        assertEquals(2, img.candidateUrls.size)
    }

    @Test
    fun thumbnailDetection_catchesNhentaiAnd3HentaiNumberedThumbs() {
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://t3.nhentai.net/galleries/12345/1t.jpg"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://t.3hentai.net/d123/14t.png"))
        assertTrue(WebPageImageScanner.isLikelyThumbnailUrl("https://t.nhentai.net/galleries/99/2t.webp"))

        assertFalse(WebPageImageScanner.isLikelyThumbnailUrl("https://i3.nhentai.net/galleries/12345/1.jpg"))
        assertFalse(WebPageImageScanner.isLikelyThumbnailUrl("https://cdn.3hentai.net/d123/14.png"))
        assertFalse(WebPageImageScanner.isLikelyThumbnailUrl("https://i.nhentai.net/galleries/99/2.webp"))
    }

    @Test
    fun extractBestViewerImageUrlFromHtml_nhentaiAnd3HentaiViewerHtml_ignoresRelatedCovers() {
        val nhentaiViewerHtml = """
            <html><body>
              <header><a href="/g/555/cover.jpg"><img src="/img/logo.png"></a></header>
              <a href="https://t3.nhentai.net/galleries/999/cover.jpg">Portada</a>
              <section id="image-container">
                <a href="/g/555/2/"><img src="https://i3.nhentai.net/galleries/999/1.png" width="1280" height="1810" /></a>
              </section>
              <div id="related-container">
                <a href="/g/888/"><img data-src="https://t3.nhentai.net/galleries/888/thumb.jpg" width="250" height="350" /></a>
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://i3.nhentai.net/galleries/999/1.png",
            WebMangaCreator.extractBestViewerImageUrlFromHtml(nhentaiViewerHtml, "https://nhentai.net/g/555/1/")
        )

        val threeHentaiViewerHtml = """
            <html><body>
              <div class="related"><img src="https://t.3hentai.net/d888/cover.jpg" width="250" height="350" /></div>
              <div class="image-container">
                <a href="/d/777/3/"><img data-src="https://cdn.3hentai.net/d999/2.webp" /></a>
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://cdn.3hentai.net/d999/2.webp",
            WebMangaCreator.extractBestViewerImageUrlFromHtml(threeHentaiViewerHtml, "https://3hentai.net/d/777/2/")
        )
    }

    @Test
    fun applyViewerLinkResolutionsToDraft_upgradesGalleryThumbnailsAndDeduplicatesCover() {
        val draft = WebCaptureDraft(
            pageTitle = "Test Gallery",
            pageUrl = "https://nhentai.net/g/555/",
            userAgent = "KuroUA",
            cookies = "",
            images = listOf(
                ExtractedWebImage(
                    id = "cover",
                    url = "https://t3.nhentai.net/galleries/999/cover.jpg",
                    viewerPageUrl = "https://nhentai.net/g/555/1/",
                    width = 350,
                    height = 495,
                    alt = "cover"
                ),
                ExtractedWebImage(
                    id = "p1",
                    url = "https://t3.nhentai.net/galleries/999/1t.jpg",
                    viewerPageUrl = "https://nhentai.net/g/555/1/",
                    width = 200,
                    height = 283,
                    alt = "Page 1"
                ),
                ExtractedWebImage(
                    id = "p2",
                    url = "https://t3.nhentai.net/galleries/999/2t.png",
                    viewerPageUrl = "https://nhentai.net/g/555/2/",
                    width = 200,
                    height = 283,
                    alt = "Page 2"
                )
            )
        )
        val rawResolutionJson = """
            {
              "results": [
                {
                  "viewerPageUrl": "https://nhentai.net/g/555/1/",
                  "imageUrl": "https://i3.nhentai.net/galleries/999/1.jpg",
                  "w": 1280,
                  "h": 1810,
                  "candidates": ["https://i3.nhentai.net/galleries/999/1.jpg"],
                  "needsWebViewOpen": false
                },
                {
                  "viewerPageUrl": "https://nhentai.net/g/555/2/",
                  "imageUrl": "https://i3.nhentai.net/galleries/999/2.png",
                  "w": 1400,
                  "h": 2000,
                  "candidates": ["https://i3.nhentai.net/galleries/999/2.png"],
                  "needsWebViewOpen": false
                }
              ]
            }
        """.trimIndent()

        val parsedResolutions = WebPageImageScanner.parseViewerLinksResolutionJson(rawResolutionJson, draft.pageUrl)
        assertEquals(2, parsedResolutions.size)
        val upgraded = WebPageImageScanner.applyViewerLinkResolutionsToDraft(
            draft,
            parsedResolutions.associateBy { it.viewerPageUrl }
        )

        assertEquals(2, upgraded.images.size)
        assertEquals("https://i3.nhentai.net/galleries/999/1.jpg", upgraded.images[0].url)
        assertEquals("https://i3.nhentai.net/galleries/999/1.jpg", upgraded.images[0].highResUrl)
        assertEquals(1280, upgraded.images[0].width)
        assertEquals(1810, upgraded.images[0].height)
        assertFalse(upgraded.images[0].isLowQuality)
        assertTrue(upgraded.images[0].selected)

        assertEquals("https://i3.nhentai.net/galleries/999/2.png", upgraded.images[1].url)
        assertEquals(1400, upgraded.images[1].width)
        assertEquals(2000, upgraded.images[1].height)
    }

    @Test
    fun parseGenericHtmlChaptersAndFallback_nhentaiGalleryDetectedAsSingleMangaChapter() {
        val galleryHtml = """
            <html><head><title>Sample Gallery</title></head><body>
              <h1>Sample Doujin Gallery</h1>
              <div id="cover">
                <a href="/g/555/1/"><img src="https://t3.nhentai.net/galleries/999/cover.jpg" /></a>
              </div>
              <div id="thumbnail-container">
                <a class="gallerythumb" href="/g/555/1/"><img src="https://t3.nhentai.net/galleries/999/1t.jpg" /><span>1</span></a>
                <a class="gallerythumb" href="/g/555/2/"><img src="https://t3.nhentai.net/galleries/999/2t.jpg" /><span>2</span></a>
                <a class="gallerythumb" href="/g/555/3/"><img src="https://t3.nhentai.net/galleries/999/3t.jpg" /><span>3</span></a>
                <a class="gallerythumb" href="/g/555/4/"><img src="https://t3.nhentai.net/galleries/999/4t.jpg" /><span>4</span></a>
              </div>
              <div id="related-container">
                <a href="/g/999/"><img src="https://t3.nhentai.net/galleries/111/thumb.jpg" />Related</a>
              </div>
            </body></html>
        """.trimIndent()

        val crawlDraft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            galleryHtml,
            "https://nhentai.net/g/555/"
        )
        assertNotNull(crawlDraft)
        assertEquals(CrawlTargetType.MANGA, crawlDraft!!.suggestedType)
        assertEquals(1, crawlDraft.chapters.size)
        assertEquals("https://nhentai.net/g/555/", crawlDraft.chapters.single().url)
    }

    @Test
    fun filterRelevantMangaDraft_excludesForeign3HentaiThumbnailsWhilePreservingSmallChapterPages() {
        val draft = WebCaptureDraft(
            pageTitle = "Gallery 12345",
            pageUrl = "https://3hentai.net/d/12345/",
            userAgent = "KuroUA",
            cookies = "",
            images = listOf(
                ExtractedWebImage(
                    id = "p1",
                    url = "https://cdn.3hentai.net/d12345/1.jpg",
                    viewerPageUrl = "https://3hentai.net/d/12345/1/",
                    width = 1200,
                    height = 1700,
                    alt = "Page 1"
                ),
                ExtractedWebImage(
                    id = "p2_small",
                    url = "https://cdn.3hentai.net/d12345/2.jpg",
                    viewerPageUrl = "https://3hentai.net/d/12345/2/",
                    width = 180,
                    height = 260,
                    alt = "Page 2"
                ),
                ExtractedWebImage(
                    id = "foreign_related",
                    url = "https://t.3hentai.net/d99999/cover.jpg",
                    viewerPageUrl = "https://3hentai.net/d/99999/",
                    width = 250,
                    height = 350,
                    alt = "Recommended doujin"
                ),
                ExtractedWebImage(
                    id = "ad_banner",
                    url = "https://ads.example.net/banners/promo.jpg",
                    width = 300,
                    height = 250,
                    alt = "sponsor banner"
                )
            )
        )

        val filtered = WebPageImageScanner.filterRelevantMangaDraft(draft)
        val urls = filtered.images.map { it.url }
        assertEquals(
            listOf("https://cdn.3hentai.net/d12345/1.jpg", "https://cdn.3hentai.net/d12345/2.jpg"),
            urls
        )
    }

    @Test
    fun filterRelevantMangaDraft_deduplicatesIdenticalThumbAndFullGalleryPages() {
        val draft = WebCaptureDraft(
            pageTitle = "Gallery 555",
            pageUrl = "https://3hentai.net/d/555/",
            userAgent = "KuroUA",
            cookies = "",
            images = listOf(
                ExtractedWebImage(
                    id = "p1_thumb",
                    url = "https://t.3hentai.net/d555/1t.jpg",
                    viewerPageUrl = "https://3hentai.net/d/555/1/",
                    width = 200,
                    height = 280
                ),
                ExtractedWebImage(
                    id = "p1_full",
                    url = "https://cdn.3hentai.net/d555/1.jpg",
                    viewerPageUrl = "https://3hentai.net/d/555/1/",
                    width = 1280,
                    height = 1800
                ),
                ExtractedWebImage(
                    id = "p2_full",
                    url = "https://cdn.3hentai.net/d555/2.jpg",
                    viewerPageUrl = "https://3hentai.net/d/555/2/",
                    width = 1280,
                    height = 1800
                )
            )
        )

        val filtered = WebPageImageScanner.filterRelevantMangaDraft(draft)
        assertEquals(2, filtered.images.size)
        assertEquals("https://cdn.3hentai.net/d555/1.jpg", filtered.images[0].url)
        assertEquals("https://cdn.3hentai.net/d555/2.jpg", filtered.images[1].url)
    }

    @Test
    fun deriveFullResolutionCandidates_resolves3HentaiCdnVariantsAndPreservesValidQueryTokens() {
        val fromThumbSubdomain = WebMangaCreator.deriveFullResolutionCandidates(
            "https://t.3hentai.net/d12345/7t.jpg",
            includeSpeculative = false
        )
        assertTrue(fromThumbSubdomain.contains("https://cdn.3hentai.net/data12345/7.jpg"))
        assertTrue(fromThumbSubdomain.contains("https://cdn.3hentai.net/d12345/7.jpg"))

        val fromSlashDir = WebMangaCreator.deriveFullResolutionCandidates(
            "https://cdn.3hentai.net/d/98765/3t.webp",
            includeSpeculative = false
        )
        assertTrue(fromSlashDir.contains("https://cdn.3hentai.net/data/98765/3.webp"))
        assertTrue(fromSlashDir.contains("https://cdn.3hentai.net/d/98765/3.webp"))

        val tokenQuery = "https://cdn.example.com/page1.jpg?w=300&token=abc123"
        val unwrappedTokenCands = WebMangaCreator.deriveFullResolutionCandidates(
            tokenQuery,
            includeSpeculative = false
        )
        assertTrue(unwrappedTokenCands.contains("https://cdn.example.com/page1.jpg?token=abc123"))
    }

    @Test
    fun parseInteractiveItem_preservesRawDomUrlAsFallbackAndUnwrapsSignedTokenQuery() {
        val rawItemJson = """
            {
              "key": "k1",
              "url": "https://cdn.example.com/img1.jpg?w=300&token=xyz789",
              "highResUrl": "https://cdn.example.com/img1.jpg?token=xyz789",
              "viewerPageUrl": "",
              "w": 300,
              "h": 420,
              "alt": "Page 1",
              "isCanvas": false,
              "candidates": [
                "https://cdn.example.com/img1.jpg?token=xyz789",
                "https://cdn.example.com/img1.jpg?w=300&token=xyz789"
              ]
            }
        """.trimIndent()
        val parsed = WebInteractiveImageSelector.parseSingleItem(
            rawJson = rawItemJson,
            pageUrl = "https://reader.example.com/ch1",
            cookies = "",
            userAgent = "KuroUA"
        )
        assertNotNull(parsed)
        assertEquals("https://cdn.example.com/img1.jpg?w=300&token=xyz789", parsed!!.url)
        assertEquals("https://cdn.example.com/img1.jpg?token=xyz789", parsed.highResUrl)
        assertTrue(parsed.candidateUrls.contains("https://cdn.example.com/img1.jpg?w=300&token=xyz789"))
        assertTrue(parsed.candidateUrls.contains("https://cdn.example.com/img1.jpg?token=xyz789"))
    }

    @Test
    fun downloadImageToDiskStaged_doesNotStopAt480PreviewWhenOriginal1600IsAvailable() {
        val preview480 = buildValidPng(width = 480, height = 640, payloadByte = 0x21)
        val orig1600 = buildValidPng(width = 1600, height = 2400, payloadByte = 0x6F)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/preview_480.png") { ex ->
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, preview480.size.toLong())
            ex.responseBody.use { it.write(preview480) }
        }
        server.createContext("/full_1600.png") { ex ->
            ex.responseHeaders.add("Content-Type", "image/png")
            ex.sendResponseHeaders(200, orig1600.size.toLong())
            ex.responseBody.use { it.write(orig1600) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val outDir = tempFolder.newFolder("preview_upgrade")
            val result = WebMangaCreator.downloadImageToDiskStaged(
                image = ExtractedWebImage(
                    id = "preview_test",
                    url = "$base/preview_480.png",
                    width = 480,
                    height = 640,
                    candidateUrls = listOf("$base/preview_480.png", "$base/full_1600.png")
                ),
                baseFileWithoutExt = File(outDir, "page_1"),
                referer = "$base/reader",
                userAgent = "KuroTest",
                cookies = ""
            )
            assertNullSafeError(result.error)
            assertEquals(1600, result.width)
            assertEquals(2400, result.height)
            assertEquals("$base/full_1600.png", result.urlUsed)
            assertArrayEquals(orig1600, result.file!!.readBytes())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun probeDirectHighResCandidatesFast_verifiesValidCdnImageViaRangeFallback() = runBlocking {
        val fullBytes = ByteArray(16_384) { 0x42 }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/data/555/1.png") { ex ->
            if (ex.requestMethod.equals("HEAD", ignoreCase = true)) {
                ex.sendResponseHeaders(405, -1)
            } else {
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.responseHeaders.add("Content-Range", "bytes 0-63/${fullBytes.size}")
                ex.sendResponseHeaders(206, 64L)
                ex.responseBody.use { it.write(fullBytes.copyOfRange(0, 64)) }
            }
        }
        server.createContext("/data/555/1.jpg") { ex ->
            ex.sendResponseHeaders(404, -1)
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val verified = WebMangaCreator.probeDirectHighResCandidatesFast(
                context = null,
                items = listOf(
                    "img1" to listOf(
                        "$base/data/555/1.jpg",
                        "$base/data/555/1.png"
                    )
                ),
                pageReferer = "$base/d/555/",
                userAgent = "KuroTest",
                cookies = ""
            )
            assertEquals("$base/data/555/1.png", verified["img1"])
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun originalQualityOracle_learnsUnknownGalleryHostPathSuffixAndExtension() {
        OriginalQualityOracle.clearLearnedRules()
        try {
            OriginalQualityOracle.recordVerifiedPair(
                lowResUrl = "https://thumbs.unknown-manga.org/gal/10/1t.jpg",
                highResUrl = "https://img.unknown-manga.org/gal/10/1.png"
            )
            val predicted = OriginalQualityOracle.predictCandidates(
                "https://thumbs.unknown-manga.org/gal/10/2t.jpg"
            )
            assertTrue(
                "Expected learned original PNG candidate, got: $predicted",
                predicted.contains("https://img.unknown-manga.org/gal/10/2.png")
            )
            assertEquals(
                "https://img.unknown-manga.org/gal/10/2.jpg",
                predicted.firstOrNull()
            )
        } finally {
            OriginalQualityOracle.clearLearnedRules()
        }
    }

    @Test
    fun originalQualityOracle_learnsDynamicDirectoryPrefixDiff() {
        OriginalQualityOracle.clearLearnedRules()
        try {
            OriginalQualityOracle.recordVerifiedPair(
                lowResUrl = "https://t.site.net/d123/1t.jpg",
                highResUrl = "https://cdn.site.net/data123/1.webp"
            )
            val predicted = OriginalQualityOracle.predictCandidates(
                "https://t.site.net/d999/5t.jpg"
            )
            assertTrue(
                "Expected dynamic directory diff prediction, got: $predicted",
                predicted.contains("https://cdn.site.net/data999/5.webp")
            )
        } finally {
            OriginalQualityOracle.clearLearnedRules()
        }
    }

    @Test
    fun originalQualityOracle_learnsPrefixStripAcrossExtensionChange() {
        OriginalQualityOracle.clearLearnedRules()
        try {
            OriginalQualityOracle.recordVerifiedPair(
                lowResUrl = "https://cdn.example-gallery.com/pages/sample_10.jpg",
                highResUrl = "https://cdn.example-gallery.com/pages/10.png"
            )
            val predicted = OriginalQualityOracle.predictCandidates(
                "https://cdn.example-gallery.com/pages/sample_11.jpg"
            )
            assertTrue(
                "Expected prefix-strip PNG candidate, got: $predicted",
                predicted.contains("https://cdn.example-gallery.com/pages/11.png")
            )
        } finally {
            OriginalQualityOracle.clearLearnedRules()
        }
    }

    @Test
    fun originalQualityOracle_chapterBaselineFlagsThumbMidSizeAndOvercompressedOutliers() {
        val goodPeers = (1..5).map { idx ->
            OriginalQualityOracle.PageQualityMetric(
                id = "p$idx",
                width = 1400,
                height = 2000,
                byteSize = 320_000L,
                urlUsed = "https://cdn.example.com/data/100/$idx.jpg"
            )
        }
        val tinyThumb = OriginalQualityOracle.PageQualityMetric(
            id = "thumb",
            width = 200,
            height = 280,
            byteSize = 9_000L,
            urlUsed = "https://cdn.example.com/data/100/6t.jpg"
        )
        val midPreview = OriginalQualityOracle.PageQualityMetric(
            id = "mid",
            width = 600,
            height = 850,
            byteSize = 60_000L,
            urlUsed = "https://cdn.example.com/data/100/7.jpg"
        )
        val overcompressed = OriginalQualityOracle.PageQualityMetric(
            id = "blur",
            width = 1400,
            height = 2000,
            byteSize = 20_000L,
            urlUsed = "https://cdn.example.com/data/100/8.jpg"
        )
        val baseline = OriginalQualityOracle.computeChapterBaseline(
            goodPeers + listOf(tinyThumb, midPreview, overcompressed)
        )
        assertTrue(baseline.hasHighResConsensus)
        assertEquals(2000, baseline.medianLongSide)

        assertTrue(OriginalQualityOracle.evaluatePageQuality(tinyThumb, baseline).needsRescue)
        assertTrue(OriginalQualityOracle.evaluatePageQuality(midPreview, baseline).needsRescue)
        assertTrue(OriginalQualityOracle.evaluatePageQuality(overcompressed, baseline).needsRescue)
        assertFalse(OriginalQualityOracle.evaluatePageQuality(goodPeers.first(), baseline).needsRescue)
    }

    @Test
    fun originalQualityOracle_strictlyBetterComparatorRejectsFakeUpgrades() {
        val thumb = OriginalQualityOracle.PageQualityMetric("p", 300, 420, 18_000L, "https://t.site.com/1t.jpg")
        val realFull = OriginalQualityOracle.PageQualityMetric("p", 1400, 2000, 260_000L, "https://i.site.com/1.jpg")
        val richerSameRes = OriginalQualityOracle.PageQualityMetric("p", 1400, 2000, 390_000L, "https://i.site.com/1.png")
        val fakeHeader = OriginalQualityOracle.PageQualityMetric("p", 1600, 2400, 2_000L, "https://i.site.com/fake.jpg")

        assertTrue(OriginalQualityOracle.isStrictlyBetterCandidate(realFull, thumb))
        assertTrue(OriginalQualityOracle.isStrictlyBetterCandidate(richerSameRes, realFull))
        assertFalse(OriginalQualityOracle.isStrictlyBetterCandidate(thumb, realFull))
        assertFalse(OriginalQualityOracle.isStrictlyBetterCandidate(fakeHeader, thumb))
    }

    @Test
    fun originalQualityOracle_thumbSubdomainGuardAvoidsShardCdnFalsePositives() {
        assertTrue(OriginalQualityOracle.isThumbSubdomainUrl("https://t.3hentai.net/d/1/1t.jpg"))
        assertTrue(OriginalQualityOracle.isThumbSubdomainUrl("https://t3.nhentai.net/galleries/1/1t.jpg"))
        assertTrue(OriginalQualityOracle.isThumbSubdomainUrl("https://thumbs.example.com/1.jpg"))
        assertTrue(OriginalQualityOracle.isThumbSubdomainUrl("https://preview.site.org/1.jpg"))
        assertFalse(OriginalQualityOracle.isThumbSubdomainUrl("https://s1.mangadex.org/data/1.png"))
        assertFalse(OriginalQualityOracle.isThumbSubdomainUrl("https://s3.amazonaws.com/bucket/1.jpg"))
        assertFalse(OriginalQualityOracle.isThumbSubdomainUrl("https://cdn.3hentai.net/d/1/1.jpg"))
    }

    @Test
    fun parseSingleItem_includesLearnedOracleCandidatesAheadOfThumbnail() {
        OriginalQualityOracle.clearLearnedRules()
        try {
            OriginalQualityOracle.recordVerifiedPair(
                lowResUrl = "https://thumbs.mystery.org/ch/1/1t.jpg",
                highResUrl = "https://img.mystery.org/ch/1/1.jpg"
            )
            val rawItemJson = """
                {
                  "id": "oracle_item_1",
                  "url": "https://thumbs.mystery.org/ch/1/2t.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 220,
                  "h": 310,
                  "alt": "Page 2",
                  "isCanvas": false,
                  "candidates": [
                    "https://thumbs.mystery.org/ch/1/2t.jpg"
                  ]
                }
            """.trimIndent()
            val parsed = WebInteractiveImageSelector.parseSingleItem(
                rawJson = rawItemJson,
                pageUrl = "https://mystery.org/ch/1",
                cookies = "",
                userAgent = "KuroUA"
            )
            assertNotNull(parsed)
            assertTrue(
                "Expected learned oracle URL in candidateUrls, got: ${parsed!!.candidateUrls}",
                parsed.candidateUrls.contains("https://img.mystery.org/ch/1/2.jpg")
            )
            assertTrue(
                parsed.candidateUrls.indexOf("https://img.mystery.org/ch/1/2.jpg") <
                    parsed.candidateUrls.indexOf("https://thumbs.mystery.org/ch/1/2t.jpg")
            )
        } finally {
            OriginalQualityOracle.clearLearnedRules()
        }
    }

    private fun assertNullSafeError(err: String?) {
        assertTrue("Expected null error but got: $err", err == null)
    }
}
