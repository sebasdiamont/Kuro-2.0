package com.example

import com.example.data.model.CrawlTargetType
import com.example.data.model.DiscoveredChapterLink
import com.example.data.model.ExtractedWebImage
import com.example.data.model.ReadingDirection
import com.example.data.model.StagedWebChapter
import com.example.data.web.ManualMangaStagingStore
import com.example.data.web.WebMangaCreator
import com.example.data.web.WebPageImageScanner
import com.example.data.web.WebSeriesCrawler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI
import java.util.Base64

class MangaUrlAndManualStagingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun manualMangaStagingStore_persistsChaptersAcrossNewInstanceAndMaterializesDataUris() {
        val stagingRoot = tempFolder.newFolder("kuro_manual_staging")
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)
        val dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngBytes)

        val writerStore = ManualMangaStagingStore(stagingRoot)
        val chapters = listOf(
            StagedWebChapter(
                id = "ch_1",
                chapterNumber = 1,
                title = "Capítulo 1",
                pageUrl = "https://manga.example.com/obra/cap-1",
                userAgent = "KuroAgent",
                cookies = "cf=ok",
                images = listOf(
                    ExtractedWebImage(id = "img_1", url = dataUri, width = 800, height = 1200, isCanvasDataUri = true),
                    ExtractedWebImage(id = "img_2", url = "https://cdn.example.com/p2.jpg", width = 800, height = 1200)
                )
            ),
            StagedWebChapter(
                id = "ch_2",
                chapterNumber = 2,
                title = "Capítulo 2",
                pageUrl = "https://manga.example.com/obra/cap-2",
                userAgent = "KuroAgent",
                cookies = "",
                images = listOf(
                    ExtractedWebImage(id = "img_3", url = "https://cdn.example.com/c2_p1.webp", width = 800, height = 1200)
                )
            )
        )

        writerStore.save(
            title = "Obra Persistente",
            author = "Mangaka Test",
            direction = ReadingDirection.WEBTOON,
            seriesId = "series_abc",
            chapters = chapters
        )

        // Simulate app restart with a brand-new store instance
        val readerStore = ManualMangaStagingStore(stagingRoot)
        val restored = readerStore.load()
        assertNotNull(restored)
        restored!!
        assertEquals("Obra Persistente", restored.title)
        assertEquals("Mangaka Test", restored.author)
        assertEquals(ReadingDirection.WEBTOON, restored.direction)
        assertEquals("series_abc", restored.seriesId)
        assertEquals(2, restored.chapters.size)
        assertEquals("Capítulo 1", restored.chapters[0].title)
        assertEquals("Capítulo 2", restored.chapters[1].title)

        val materializedUri = restored.chapters[0].images[0].url
        assertTrue(materializedUri.startsWith("file://"))
        val materializedFile = File(URI(materializedUri))
        assertTrue(materializedFile.exists())
        assertEquals(pngBytes.size, materializedFile.length().toInt())

        // Removing chapter 1 and re-saving prunes orphaned image file from disk
        readerStore.save(
            title = "Obra Persistente",
            author = "Mangaka Test",
            direction = ReadingDirection.WEBTOON,
            seriesId = "series_abc",
            chapters = listOf(restored.chapters[1])
        )
        assertFalse(materializedFile.exists())
        val afterRemove = ManualMangaStagingStore(stagingRoot).load()
        assertNotNull(afterRemove)
        assertEquals(1, afterRemove!!.chapters.size)
        assertEquals("Capítulo 2", afterRemove.chapters.first().title)

        // Clear removes everything cleanly
        readerStore.clear()
        assertNull(ManualMangaStagingStore(stagingRoot).load())
    }

    @Test
    fun webMangaCreator_normalizeFetchUrlAndCandidates_preserveLocalFileUris() {
        val localUri = "file:///data/user/0/com.example/files/kuro_manual_staging/images/ch_1_0_main.png"
        assertEquals(localUri, WebMangaCreator.normalizeFetchUrl(localUri, "https://example.com"))
        val candidates = WebMangaCreator.deriveFullResolutionCandidates(localUri)
        assertTrue(candidates.isEmpty())
    }

    @Test
    fun parseGenericHtmlChaptersAndFallback_extractsMangaChaptersWithOrderAndMetadata() {
        val html = """
            <html>
              <head>
                <title>Solo Dungeon - TMO</title>
                <meta property="og:title" content="Solo Dungeon" />
                <meta name="author" content="Scan Team" />
              </head>
              <body>
                <h1>Solo Dungeon</h1>
                <div id="chapterlist">
                  <ul>
                    <li><a href="/manga/solo-dungeon/chapter-10/">Capítulo 10</a></li>
                    <li><a href="/manga/solo-dungeon/chapter-9/">Capítulo 9</a></li>
                    <li><a href="/manga/solo-dungeon/chapter-1/">Capítulo 1</a></li>
                  </ul>
                </div>
              </body>
            </html>
        """.trimIndent()

        val draft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            html = html,
            baseUrl = "https://scans.example.com/manga/solo-dungeon/"
        )

        assertNotNull(draft)
        draft!!
        assertEquals(CrawlTargetType.MANGA, draft.suggestedType)
        assertEquals("Solo Dungeon", draft.seriesTitle)
        assertEquals(3, draft.chapters.size)
        assertTrue(draft.chapters.all { it.selected })
        assertEquals("Capítulo 1", draft.chapters.first().title)
        assertEquals("Capítulo 10", draft.chapters.last().title)
    }

    @Test
    fun parseWebtoonsEpisodeList_usesEpisodeApiLinksInReadingOrder() {
        val json = """
            {
              "result": {
                "episodeList": [
                  {"episodeNo": 2, "episodeTitle": "Capítulo 2", "viewerLink": "/es/fantasy/series/episode/viewer?title_no=7948&episode_no=2"},
                  {"episodeNo": 1, "episodeTitle": "Capítulo 1", "viewerLink": "/es/fantasy/series/episode/viewer?title_no=7948&episode_no=1"}
                ]
              }
            }
        """.trimIndent()

        val chapters = WebSeriesCrawler.parseWebtoonsEpisodeList(
            rawJson = json,
            sourceUrl = "https://m.webtoons.com/es/fantasy/series/list?title_no=7948"
        )

        assertEquals(2, chapters.size)
        assertEquals("Capítulo 1", chapters.first().title)
        assertEquals("https://m.webtoons.com/es/fantasy/series/episode/viewer?title_no=7948&episode_no=1", chapters.first().url)
        assertTrue(chapters.all { it.selected })
    }

    @Test
    fun parseWebtoonsChapterImages_usesImageDataUrlsAndDeduplicates() {
        val html = """
            <div id="_imageList">
              <img data-url="//webtoon-phinf.pstatic.net/page-1.jpg?type=q90" class="_images" />
              <img class="_images" data-url="https://webtoon-phinf.pstatic.net/page-2.jpg" />
              <img class="_images" data-url="https://webtoon-phinf.pstatic.net/page-1.jpg?type=q90" />
            </div>
        """.trimIndent()

        val images = WebSeriesCrawler.parseWebtoonsChapterImages(
            html = html,
            chapterUrl = "https://www.webtoons.com/es/fantasy/series/episode/viewer?title_no=7948&episode_no=1"
        )

        assertEquals(2, images.size)
        assertEquals("https://webtoon-phinf.pstatic.net/page-1.jpg?type=q90", images.first().url)
        assertTrue(images.all { it.selected })
    }

    @Test
    fun parseWebtoonsChapterImages_ignoresCssStyleMentionsAndExtractsPanels() {
        val html = """
            <html>
              <head>
                <style>
                  #_imageList { max-width: 800px; margin: 0 auto; }
                  .viewer_img img { display: block; }
                </style>
              </head>
              <body>
                <div class="viewer_img" id="_imageList">
                  <div>
                    <img src="https://webtoon-phinf.pstatic.net/bg_transparency.png" data-url="https://webtoon-phinf.pstatic.net/001.jpg?type=q90&amp;sig=ok" class="_images" />
                    <img data-url="https://webtoon-phinf.pstatic.net/002.jpg?type=q90" class="_images" />
                  </div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val images = WebSeriesCrawler.parseWebtoonsChapterImages(
            html = html,
            chapterUrl = "https://www.webtoons.com/es/fantasy/series/episode/viewer?title_no=7948&episode_no=5"
        )

        assertEquals(2, images.size)
        assertEquals("https://webtoon-phinf.pstatic.net/001.jpg?type=q90&sig=ok", images[0].url)
        assertEquals("https://webtoon-phinf.pstatic.net/002.jpg?type=q90", images[1].url)
    }

    @Test
    fun parseGenericHtmlMangaImages_ignoresStyleTrapsAndDecodesEntities() {
        val html = """
            <html>
              <head>
                <style>.reading-content { width: 100%; }</style>
              </head>
              <body>
                <div class="reading-content">
                  <img data-src="https://cdn.example.com/ch10/01.webp?w=1200&amp;token=abc" />
                  <img data-original="https://cdn.example.com/ch10/02.jpg" src="https://cdn.example.com/blank.gif" />
                </div>
              </body>
            </html>
        """.trimIndent()

        val images = WebSeriesCrawler.parseGenericHtmlMangaImages(
            html = html,
            baseUrl = "https://scans.example.com/manga/obra/cap-10/"
        )

        assertEquals(2, images.size)
        assertEquals("https://cdn.example.com/ch10/01.webp?w=1200&token=abc", images[0].url)
        assertEquals("https://cdn.example.com/ch10/02.jpg", images[1].url)
    }

    @Test
    fun mangaGoogleSearchHelpersAndSingleChapterHtmlFallback_workAccurately() {
        assertEquals(
            "descargar manga de MangaDex gratis",
            WebSeriesCrawler.buildWebSearchQueryForMangaUrl("https://mangadex.org/title/abc-123/solo-leveling")
        )
        assertEquals(
            "descargar manga de TMO gratis",
            WebSeriesCrawler.buildWebSearchQueryForMangaUrl("https://zonatmo.com/library/manga/1234/obra")
        )
        assertEquals(
            "descargar manga Chainsaw Man gratis",
            WebSeriesCrawler.buildWebSearchQueryForMangaUrl("Chainsaw Man")
        )
        assertEquals(
            "descargar manga gratis online",
            WebSeriesCrawler.buildWebSearchQueryForMangaUrl("")
        )

        val googleSearchUrl = WebSeriesCrawler.buildWebSearchUrlForMangaUrl("https://mangadex.org/title/abc-123")
        assertTrue(googleSearchUrl.startsWith("https://www.google.com/search?q="))
        assertTrue(googleSearchUrl.contains("MangaDex"))

        val singleChapterHtml = """
            <html>
              <head><title>Capítulo 42 - Obra Demo</title></head>
              <body>
                <div class="reading-content">
                  <img data-src="https://cdn.example.com/ch42/01.jpg" />
                  <img data-src="https://cdn.example.com/ch42/02.jpg" />
                  <img data-src="https://cdn.example.com/ch42/03.jpg" />
                </div>
              </body>
            </html>
        """.trimIndent()
        val singleDraft = WebSeriesCrawler.parseGenericHtmlChaptersAndFallback(
            html = singleChapterHtml,
            baseUrl = "https://scans.example.com/manga/obra-demo/chapter-42/"
        )
        assertNotNull(singleDraft)
        assertEquals(CrawlTargetType.MANGA, singleDraft!!.suggestedType)
        assertEquals(1, singleDraft.chapters.size)
        assertEquals("https://scans.example.com/manga/obra-demo/chapter-42/", singleDraft.chapters.first().url)
    }

    @Test
    fun chapterOrderingAndUrlOverrides_preserveExactUserOrderInDownloadQueue() {
        val chapters = listOf(
            DiscoveredChapterLink(
                id = "c1",
                index = 1,
                discoveryOrder = 1,
                title = "Capítulo 1",
                url = "https://manga.example.com/cap-1",
                canonicalUrl = "https://manga.example.com/cap-1",
                selected = true
            ),
            DiscoveredChapterLink(
                id = "c2",
                index = 2,
                discoveryOrder = 2,
                title = "Capítulo 2",
                url = "https://manga.example.com/cap-2",
                canonicalUrl = "https://manga.example.com/cap-2",
                selected = true
            ),
            DiscoveredChapterLink(
                id = "c3",
                index = 3,
                discoveryOrder = 3,
                title = "Capítulo 3",
                url = "https://manga.example.com/cap-3",
                canonicalUrl = "https://manga.example.com/cap-3",
                selected = true,
                isLocked = true
            )
        )

        val moved = WebSeriesCrawler.moveChapterOrderUp(chapters, "https://manga.example.com/cap-2")
        assertEquals(listOf("Capítulo 2", "Capítulo 1", "Capítulo 3"), moved.map { it.title })

        val selected = setOf("https://manga.example.com/cap-1", "https://manga.example.com/cap-2", "https://manga.example.com/cap-3")
        val (updated, updatedSel) = WebSeriesCrawler.updateChapterUrlInOrder(
            chapters = moved,
            selectedKeys = selected,
            oldCanonicalUrl = "https://manga.example.com/cap-1",
            newRawUrl = "mirror.example.com/cap-1-hd"
        )
        assertTrue(updated[1].url.startsWith("https://mirror.example.com/cap-1-hd"))
        assertTrue(updated[1].canonicalUrl in updatedSel)
        assertFalse("https://manga.example.com/cap-1" in updatedSel)

        val queue = WebSeriesCrawler.buildOrderedDownloadQueue(updated, updatedSel)
        assertEquals(2, queue.size) // VIP locked chapter 3 excluded
        assertEquals("Capítulo 2", queue[0].title)
        assertEquals(1, queue[0].index)
        assertEquals("Capítulo 1", queue[1].title)
        assertEquals(2, queue[1].index)
        assertEquals("https://mirror.example.com/cap-1-hd", queue[1].url)
    }

    @Test
    fun webPageImageScanner_assessImageQuality_flagsThumbnailsAndPreservesValidPages() {
        val lowResThumb = WebPageImageScanner.assessImageQuality(
            url = "https://cdn.example.com/ch1/page-1.jpg",
            width = 240,
            height = 340,
            isCanvas = false,
            highResUrl = null,
            viewerPageUrl = null,
            inNoiseContainer = false
        )
        assertTrue(lowResThumb.isLowQuality)
        assertTrue(lowResThumb.reason.contains("240"))

        val thumbUrl = WebPageImageScanner.assessImageQuality(
            url = "https://cdn.example.com/thumbs/page-1.jpg",
            width = 0,
            height = 0,
            isCanvas = false,
            highResUrl = null,
            viewerPageUrl = null,
            inNoiseContainer = false
        )
        assertTrue(thumbUrl.isLowQuality)

        val sidebarPromo = WebPageImageScanner.assessImageQuality(
            url = "https://cdn.example.com/recommended/series.jpg",
            width = 720,
            height = 1080,
            isCanvas = false,
            highResUrl = null,
            viewerPageUrl = null,
            inNoiseContainer = true
        )
        assertTrue(sidebarPromo.isLowQuality)

        val validMangaPage = WebPageImageScanner.assessImageQuality(
            url = "https://cdn.example.com/ch1/001.webp",
            width = 720,
            height = 1080,
            isCanvas = false,
            highResUrl = null,
            viewerPageUrl = null,
            inNoiseContainer = false
        )
        assertFalse(validMangaPage.isLowQuality)

        val validWebtoonStrip = WebPageImageScanner.assessImageQuality(
            url = "https://cdn.example.com/ch1/strip_03.jpg",
            width = 800,
            height = 340,
            isCanvas = false,
            highResUrl = null,
            viewerPageUrl = null,
            inNoiseContainer = false
        )
        assertFalse(validWebtoonStrip.isLowQuality)
    }

    @Test
    fun manualMangaStagingStore_preservesLowQualityFlagAndDisabledSelection() {
        val stagingRoot = tempFolder.newFolder("kuro_staging_lq")
        val store = ManualMangaStagingStore(stagingRoot)
        val ch = StagedWebChapter(
            id = "ch_lq",
            chapterNumber = 1,
            title = "Cap 1",
            pageUrl = "https://manga.example.com/c1",
            userAgent = "UA",
            cookies = "",
            images = listOf(
                ExtractedWebImage(
                    id = "valid_1",
                    url = "https://cdn.example.com/01.jpg",
                    width = 800,
                    height = 1200,
                    selected = true,
                    isLowQuality = false
                ),
                ExtractedWebImage(
                    id = "thumb_2",
                    url = "https://cdn.example.com/thumb/02.jpg",
                    width = 240,
                    height = 320,
                    selected = false,
                    isLowQuality = true,
                    qualityReason = "Baja resolución (240×320 px)"
                )
            )
        )
        store.save("Obra LQ", "Autor", ReadingDirection.WEBTOON, null, listOf(ch))
        val restored = ManualMangaStagingStore(stagingRoot).load()
        assertNotNull(restored)
        val imgs = restored!!.chapters.first().images
        assertEquals(2, imgs.size)
        assertTrue(imgs[0].selected)
        assertFalse(imgs[0].isLowQuality)
        assertFalse(imgs[1].selected)
        assertTrue(imgs[1].isLowQuality)
        assertEquals("Baja resolución (240×320 px)", imgs[1].qualityReason)
    }

    @Test
    fun deriveFullResolutionCandidates_unwrapsCdnProxiesAndSmallThumbnails() {
        val nextCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://reader.example.com/_next/image?url=https%3A%2F%2Fcdn.example.com%2Fch1%2F01.webp&w=384&q=75",
            includeSpeculative = false
        )
        assertTrue(nextCandidates.contains("https://cdn.example.com/ch1/01.webp"))

        val cfCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://manga.example.com/cdn-cgi/image/width=400,quality=75,format=auto/uploads/ch1/02.jpg",
            includeSpeculative = false
        )
        assertTrue(cfCandidates.contains("https://manga.example.com/uploads/ch1/02.jpg"))

        val twitterCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://pbs.twimg.com/media/ABC123DEF?format=jpg&name=small",
            includeSpeculative = false
        )
        assertTrue(twitterCandidates.any { it.contains("name=orig") })

        val redditCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://preview.redd.it/manga-page-v0-xyz.png?width=320&auto=webp",
            includeSpeculative = false
        )
        assertTrue(redditCandidates.contains("https://i.redd.it/manga-page-v0-xyz.png"))

        val bloggerCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://1.bp.blogspot.com/-abc/def/ghi/w320-h480/page01.jpg",
            includeSpeculative = false
        )
        assertTrue(bloggerCandidates.any { it.contains("/s0/") })

        val wpCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://scans.example.com/wp-content/uploads/2025/01/03-300x450.jpg?resize=300%2C450",
            includeSpeculative = true
        )
        assertTrue(wpCandidates.any { it.startsWith("https://scans.example.com/wp-content/uploads/2025/01/03.jpg") })

        val fandomCandidates = WebMangaCreator.deriveFullResolutionCandidates(
            "https://static.wikia.nocookie.net/demo/images/a/ab/Page.png/revision/latest/scale-to-width-down/400?cb=123",
            includeSpeculative = false
        )
        assertTrue(fandomCandidates.any { !it.contains("scale-to-width-down") })
    }

    @Test
    fun parseScannedImagesJson_derivesHighResAndPreservesSelectableThumbnailsWithUpgrades() {
        val json = """
            {
              "title": "Cap 12",
              "url": "https://scans.example.com/cap-12",
              "ua": "KuroUA",
              "images": [
                {
                  "url": "https://scans.example.com/cdn-cgi/image/width=320,quality=70/ch12/01.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 320,
                  "h": 460,
                  "alt": "Page 1",
                  "canvas": false,
                  "inNoise": false
                },
                {
                  "url": "https://scans.example.com/thumbs/02.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "https://scans.example.com/view/02",
                  "w": 300,
                  "h": 420,
                  "alt": "Page 2",
                  "canvas": false,
                  "inNoise": false
                },
                {
                  "url": "https://scans.example.com/ads/promo-300x400.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 300,
                  "h": 400,
                  "alt": "Ad",
                  "canvas": false,
                  "inNoise": true
                },
                {
                  "url": "https://scans.example.com/icons/home.png",
                  "highResUrl": "",
                  "viewerPageUrl": "https://scans.example.com/",
                  "w": 48,
                  "h": 48,
                  "alt": "Home",
                  "canvas": false,
                  "inNoise": false
                }
              ]
            }
        """.trimIndent()

        val draft = WebPageImageScanner.parseScannedImagesJson(
            raw = json,
            fallbackUrl = "https://scans.example.com/cap-12",
            fallbackTitle = "Cap 12",
            cookies = ""
        )
        assertNotNull(draft)
        val imgs = draft!!.images
        assertEquals(4, imgs.size)

        // 1. Proxy thumbnail automatically gets highResUrl and stays selected
        assertEquals("https://scans.example.com/ch12/01.jpg", imgs[0].highResUrl)
        assertFalse(imgs[0].isLowQuality)
        assertTrue(imgs[0].selected)

        // 2. Thumbnail linking to a viewer page stays selected as an Original target
        assertEquals("https://scans.example.com/view/02", imgs[1].viewerPageUrl)
        assertFalse(imgs[1].isLowQuality)
        assertTrue(imgs[1].selected)

        // 3. Noise container promo remains flagged and deselected
        assertTrue(imgs[2].isLowQuality)
        assertFalse(imgs[2].selected)

        // 4. Tiny 48x48 icon inside an anchor stays flagged and deselected
        assertTrue(imgs[3].isLowQuality)
        assertFalse(imgs[3].selected)
    }

    @Test
    fun directExtraction_defaultsAutoScrollOff_enrichesCandidates_andNeverFlagsQualityError() {
        assertFalse(com.example.data.model.AppSettings().webCaptureAutoScrollEnabled)

        val scanned = """
            {
              "title": "Gallery",
              "url": "https://gallery.example.com/p/1",
              "ua": "KuroUA",
              "images": [
                {
                  "url": "https://gallery.example.com/cdn-cgi/image/width=320,quality=70/full/01.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 320,
                  "h": 480,
                  "alt": "Art 1",
                  "canvas": false,
                  "inNoise": false
                }
              ]
            }
        """.trimIndent()
        val enriched = WebPageImageScanner.buildEnrichedExtractorInputJson(scanned, "https://gallery.example.com/p/1")
        assertTrue(enriched.contains("\"candidates\""))
        assertTrue(enriched.contains("https://gallery.example.com/full/01.jpg"))

        val directExtractedFile = File(tempFolder.newFolder("direct_ext"), "ext_1.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4))
        }
        val directFileUri = "file://${directExtractedFile.absolutePath}"
        val extractedJson = """
            {
              "title": "Gallery",
              "url": "https://gallery.example.com/p/1",
              "ua": "KuroUA",
              "images": [
                {
                  "url": "$directFileUri",
                  "highResUrl": "$directFileUri",
                  "viewerPageUrl": "",
                  "w": 320,
                  "h": 480,
                  "alt": "Art 1",
                  "canvas": false,
                  "inNoise": false,
                  "directExtracted": true
                }
              ]
            }
        """.trimIndent()
        val draft = WebPageImageScanner.parseScannedImagesJson(extractedJson, "https://gallery.example.com/p/1", "Gallery", "")
        assertNotNull(draft)
        val img = draft!!.images.single()
        assertFalse(img.isLowQuality)
        assertEquals("", img.qualityReason)
        assertTrue(img.selected)
        assertEquals(directFileUri, img.url)

        val stagingRoot = tempFolder.newFolder("kuro_staging_direct_file")
        val store = ManualMangaStagingStore(stagingRoot)
        store.save(
            title = "Direct Extract Test",
            author = "Autor",
            direction = ReadingDirection.WEBTOON,
            seriesId = null,
            chapters = listOf(
                StagedWebChapter(
                    id = "ch_dir",
                    chapterNumber = 1,
                    title = "Cap 1",
                    pageUrl = "https://gallery.example.com/p/1",
                    userAgent = "KuroUA",
                    cookies = "",
                    images = listOf(img)
                )
            )
        )
        directExtractedFile.delete()
        val restored = ManualMangaStagingStore(stagingRoot).load()
        assertNotNull(restored)
        val copiedUri = restored!!.chapters.single().images.single().url
        assertTrue(copiedUri.startsWith("file://"))
        assertTrue(File(URI(copiedUri)).exists())
    }

    @Test
    fun deriveFullResolutionCandidates_protectsSignedUrlsAndScannerAvoidsSpeculativeDirectoryGuesses() {
        val signedUrl = "https://cdn.example.com/media/page01.jpg?w=400&Expires=1799999999&Signature=AbCdEf12345"
        val signedCandidates = WebMangaCreator.deriveFullResolutionCandidates(signedUrl, includeSpeculative = false)
        assertTrue("Signed URL parameters must never be stripped", signedCandidates.isEmpty())

        val json = """
            {
              "title": "Gallery",
              "url": "https://scans.example.com/p/1",
              "ua": "KuroUA",
              "images": [
                {
                  "url": "https://scans.example.com/thumbs/page-01.jpg",
                  "highResUrl": "",
                  "viewerPageUrl": "",
                  "w": 300,
                  "h": 420,
                  "alt": "Page 1",
                  "canvas": false,
                  "inNoise": false
                }
              ]
            }
        """.trimIndent()
        val draft = WebPageImageScanner.parseScannedImagesJson(json, "https://scans.example.com/p/1", "Gallery", "")
        assertNotNull(draft)
        val item = draft!!.images.single()
        assertNull("Unverified /original/ directory guess must not be invented", item.highResUrl)
        assertTrue(item.isLowQuality)
    }
}

