package com.example

import com.example.data.web.KuroNovelParsers
import com.example.data.web.KuroNovelPlatform
import com.example.data.web.NovelAcquisitionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KuroNovelEngineTest {

    @Test
    fun detectPlatformAndNormalize_supportsMajorBookAndNovelSites() {
        assertEquals(KuroNovelPlatform.WEBNOVEL, KuroNovelParsers.detectPlatform("https://www.webnovel.com/book/shadow-slave_22196546206090805"))
        assertEquals(KuroNovelPlatform.AO3, KuroNovelParsers.detectPlatform("https://archiveofourown.org/works/123456/chapters/789"))
        assertEquals(KuroNovelPlatform.AO3, KuroNovelParsers.detectPlatform("https://archive.transformativeworks.org/works/123456"))
        assertEquals(KuroNovelPlatform.WATTPAD, KuroNovelParsers.detectPlatform("https://www.wattpad.com/story/987654321-my-story"))
        assertEquals(KuroNovelPlatform.WATTPAD, KuroNovelParsers.detectPlatform("https://w.tt/3AbCdEf"))
        assertEquals(KuroNovelPlatform.ROYALROAD, KuroNovelParsers.detectPlatform("https://www.royalroad.com/fiction/21220/mother-of-learning"))
        assertEquals(KuroNovelPlatform.SCRIBBLEHUB, KuroNovelParsers.detectPlatform("https://www.scribblehub.com/series/12345/demo/"))
        assertEquals(KuroNovelPlatform.FANFICTION, KuroNovelParsers.detectPlatform("https://www.fanfiction.net/s/111111/1/Title"))
        assertEquals(KuroNovelPlatform.SYOSETU, KuroNovelParsers.detectPlatform("https://ncode.syosetu.com/n9669bk/"))
        assertEquals(KuroNovelPlatform.KAKUYOMU, KuroNovelParsers.detectPlatform("https://kakuyomu.jp/works/1177354054887277844"))
        assertEquals(KuroNovelPlatform.GUTENBERG, KuroNovelParsers.detectPlatform("https://www.gutenberg.org/ebooks/1342"))
        assertEquals(KuroNovelPlatform.STANDARD_EBOOKS, KuroNovelParsers.detectPlatform("https://standardebooks.org/ebooks/jane-austen/pride-and-prejudice"))

        assertEquals(
            "https://www.wattpad.com/story/12345",
            KuroNovelParsers.normalizeInputUrl("m.wattpad.com/story/12345#comments")
        )
        assertEquals(
            "https://www.webnovel.com/book/demo_12345",
            KuroNovelParsers.normalizeInputUrl("https://m.webnovel.com/book/demo_12345")
        )
        assertTrue(KuroNovelParsers.isShortenerHost("https://w.tt/xyz123"))
    }

    @Test
    fun inferParentBookUrl_mapsChapterLinksToBookRoot() {
        assertEquals(
            "https://www.webnovel.com/book/22196546206090805",
            KuroNovelParsers.inferParentBookUrl("https://www.webnovel.com/book/shadow-slave_22196546206090805/nightmare-begins_59611695817374252")
        )
        assertEquals(
            "https://archiveofourown.org/works/555123?view_adult=true",
            KuroNovelParsers.inferParentBookUrl("https://archiveofourown.org/works/555123/chapters/999888")
        )
        assertEquals(
            "https://www.royalroad.com/fiction/21220/mother-of-learning",
            KuroNovelParsers.inferParentBookUrl("https://www.royalroad.com/fiction/21220/mother-of-learning/chapter/239895/1-good-morning-brother")
        )
        assertEquals(
            "https://www.scribblehub.com/series/4567/my-novel/",
            KuroNovelParsers.inferParentBookUrl("https://www.scribblehub.com/read/4567-my-novel/chapter/8910/")
        )
        assertEquals(
            "https://www.fanfiction.net/s/777888/1/Story-Name",
            KuroNovelParsers.inferParentBookUrl("https://www.fanfiction.net/s/777888/14/Story-Name")
        )
        assertEquals(
            "https://ncode.syosetu.com/n9669bk/",
            KuroNovelParsers.inferParentBookUrl("https://ncode.syosetu.com/n9669bk/42/")
        )
        assertEquals(
            "https://kakuyomu.jp/works/1177354054887",
            KuroNovelParsers.inferParentBookUrl("https://kakuyomu.jp/works/1177354054887/episodes/99887766")
        )
    }

    @Test
    fun webNovelPcmAndNextDataParsers_extractChaptersAndVipStatus() {
        val pcmJson = """
            {
              "code": 0,
              "data": {
                "bookInfo": {
                  "bookName": "Chronicles of Kuro",
                  "authorName": "Aria Vance",
                  "description": "An epic web novel journey."
                },
                "volumeItems": [
                  {
                    "volumeId": 1,
                    "chapterItems": [
                      {"chapterId": "1001", "chapterName": "Awakening", "chapterIndex": 1, "chapterLevel": 0, "isAuth": 1},
                      {"chapterId": "1002", "chapterName": "First Trial", "chapterIndex": 2, "chapterLevel": 0, "isAuth": 1},
                      {"chapterId": "1003", "chapterName": "Secret Vault", "chapterIndex": 3, "chapterLevel": 1, "isAuth": 0}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val draft = KuroNovelParsers.parseWebNovelPcmChapterListJson(
            rawJson = pcmJson,
            bookId = "999000",
            bookSlug = "chronicles-of-kuro"
        )
        assertNotNull(draft)
        assertEquals("Chronicles of Kuro", draft!!.seriesTitle)
        assertEquals("Aria Vance", draft.author)
        assertEquals(3, draft.chapters.size)
        assertFalse(draft.chapters[0].isLocked)
        assertFalse(draft.chapters[1].isLocked)
        assertTrue(draft.chapters[2].isLocked)
        assertEquals("https://www.webnovel.com/book/chronicles-of-kuro_999000/1002", draft.chapters[1].url)

        val chapterHtmlWithNextData = """
            <html><body>
              <script id="__NEXT_DATA__" type="application/json">
                {
                  "props": {
                    "pageProps": {
                      "chapterInfo": {
                        "chapterName": "Chapter 1: Awakening",
                        "vipStatus": 0,
                        "isAuth": 1,
                        "contents": [
                          {"content": "Rain fell across the obsidian rooftops as Kael checked his blade."},
                          {"content": "Every echo carried the weight of a forgotten oath &amp; destiny."}
                        ]
                      }
                    }
                  }
                }
              </script>
            </body></html>
        """.trimIndent()
        val parsedChapter = KuroNovelParsers.parseWebNovelChapterHtmlOrNextData(
            html = chapterHtmlWithNextData,
            chapterIndex = 1,
            fallbackTitle = "Ch 1",
            baseUrl = "https://www.webnovel.com/book/999000/1001"
        )
        assertNotNull(parsedChapter?.chapter)
        assertEquals("Chapter 1: Awakening", parsedChapter!!.chapter!!.title)
        assertTrue(parsedChapter.chapter!!.htmlBody.contains("obsidian rooftops"))
        assertTrue(parsedChapter.chapter!!.htmlBody.contains("oath &amp; destiny"))
    }

    @Test
    fun ao3FullWorkParser_splitsMultiChapterHtmlCleanly() {
        val ao3Html = """
            <html>
              <head><title>Starlight Archive - Chapter 1</title></head>
              <body>
                <h2 class="title heading">Starlight Archive</h2>
                <a rel="author" href="/users/sky">SkyWriter</a>
                <div class="summary module"><blockquote class="userstuff"><p>Two travelers cross the galaxy.</p></blockquote></div>
                <div id="chapters">
                  <div id="chapter-1" class="chapter">
                    <h3 class="title">Chapter 1: Departure</h3>
                    <div class="userstuff module">
                      <h3 class="landmark heading">Chapter Text</h3>
                      <p>The engines hummed beneath their boots as the docking clamps released cleanly.</p>
                      <p>Outside the viewport, a spiral nebula bloomed in violet and silver.</p>
                    </div>
                  </div>
                  <div id="chapter-2" class="chapter">
                    <h3 class="title">Chapter 2: Orbit</h3>
                    <div class="userstuff module">
                      <h3 class="landmark heading">Chapter Text</h3>
                      <p>Orbit stabilized right on schedule despite the solar storm sweeping the outer relay.</p>
                      <p>They decoded the beacon coordinates before dawn broke across the planet.</p>
                    </div>
                  </div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val result = KuroNovelParsers.parseAo3FullWorkHtml(ao3Html, workId = "555123")
        assertNotNull(result)
        val (draft, chapters) = result!!
        assertEquals("Starlight Archive", draft.seriesTitle)
        assertEquals("SkyWriter", draft.author)
        assertEquals(2, chapters.size)
        assertEquals("Chapter 1: Departure", chapters[0].title)
        assertEquals("Chapter 2: Orbit", chapters[1].title)
        assertFalse(chapters[0].htmlBody.contains("Chapter Text"))
        assertTrue(chapters[1].htmlBody.contains("beacon coordinates"))
    }

    @Test
    fun wattpadApiAndPrefetchedParsers_extractPartsCoverAndGroupId() {
        val storyJson = """
            {
              "id": "12345678",
              "title": "El Último Faro",
              "description": "Misterio costero en tres actos.",
              "cover": "https://img.wattpad.com/cover/12345678-256-k.jpg",
              "user": { "name": "Lucía Mar", "username": "luciamar" },
              "parts": [
                {"id": 111111, "title": "Prólogo", "url": "https://www.wattpad.com/111111-prologo", "isPaywalled": false},
                {"id": 222222, "title": "Marea Alta", "url": "https://www.wattpad.com/222222-marea-alta", "isPaywalled": false},
                {"id": 333333, "title": "Epílogo Bonus", "url": "https://www.wattpad.com/333333-epilogo", "isPaywalled": true}
              ]
            }
        """.trimIndent()

        val draft = KuroNovelParsers.parseWattpadStoryJson(storyJson, "https://www.wattpad.com/story/12345678")
        assertNotNull(draft)
        assertEquals("El Último Faro", draft!!.seriesTitle)
        assertEquals("Lucía Mar", draft.author)
        assertEquals(3, draft.chapters.size)
        assertFalse(draft.chapters[0].isLocked)
        assertTrue(draft.chapters[2].isLocked)

        val partHtml = """
            <html><head></head><body>
              <script>window.prefetched = {"story.12345678": {"data": $storyJson}};</script>
              <script>{"groupId":12345678}</script>
            </body></html>
        """.trimIndent()
        assertEquals("12345678", KuroNovelParsers.extractWattpadGroupIdFromHtml(partHtml))
        val prefetched = KuroNovelParsers.parseWattpadPrefetchedHtml(partHtml, "https://www.wattpad.com/111111-prologo")
        assertNotNull(prefetched)
        assertEquals(3, prefetched!!.chapters.size)
    }

    @Test
    fun royalRoadFanFictionKakuyomuAndDescendingGenericToc_parseCorrectly() {
        val rrHtml = """
            <html><body>
              <h1>Mother of Learning</h1>
              <a href="/profile/123/nobody103">nobody103</a>
              <script>window.chapters = [{"title":"1. Good Morning","url":"/fiction/21220/mol/chapter/100/ch1"},{"title":"2. Day Two","url":"/fiction/21220/mol/chapter/101/ch2"}];</script>
            </body></html>
        """.trimIndent()
        val rrDraft = KuroNovelParsers.parseRoyalRoadBookHtml(rrHtml, "https://www.royalroad.com/fiction/21220/mol")
        assertNotNull(rrDraft)
        assertEquals(2, rrDraft!!.chapters.size)
        assertEquals("https://www.royalroad.com/fiction/21220/mol/chapter/100/ch1", rrDraft.chapters[0].url)

        val ffHtml = """
            <html><body>
              <b class="xcontrast_txt">Echoes of Silver</b>
              <a href="/u/9988/author">SilverPen</a>
              <select id="chap_select">
                <option value="1">1. Sparks</option>
                <option value="2">2. Flames</option>
              </select>
            </body></html>
        """.trimIndent()
        val ffDraft = KuroNovelParsers.parseFanFictionBookHtml(ffHtml, "https://www.fanfiction.net/s/777888/1/Echoes")
        assertNotNull(ffDraft)
        assertEquals(2, ffDraft!!.chapters.size)
        assertEquals("https://www.fanfiction.net/s/777888/2", ffDraft.chapters[1].url)

        // Descending generic TOC should automatically reverse to ascending Chapter 1 -> Chapter 3
        val descHtml = """
            <html><body>
              <h1>Reign of Iron</h1>
              <div class="list-chapter">
                <a href="/book/reign/chapter-3">Chapter 3: Victory</a>
                <a href="/book/reign/chapter-2">Chapter 2: Siege</a>
                <a href="/book/reign/chapter-1">Chapter 1: Spark</a>
              </div>
              <a href="/book/reign?page=2" class="next">Next</a>
            </body></html>
        """.trimIndent()
        val genericDraft = KuroNovelParsers.parseGenericNovelHtml(descHtml, "https://example-novel.org/book/reign")
        assertNotNull(genericDraft)
        assertEquals(3, genericDraft!!.chapters.size)
        assertEquals("Chapter 1: Spark", genericDraft.chapters[0].title)
        assertEquals("Chapter 3: Victory", genericDraft.chapters[2].title)
        assertEquals(
            "https://example-novel.org/book/reign?page=2",
            KuroNovelParsers.extractNextTocPageUrl(descHtml, "https://example-novel.org/book/reign")
        )
    }

    @Test
    fun readabilityExtractor_preservesIllustrationsAndNextChapterChain() {
        val chapterPage = """
            <html><body>
              <div id="chapter-content">
                <p>The snow blanketed the ancient courtyard in utter silence &amp; stillness.</p>
                <img data-src="/media/map-01.jpg" alt="Courtyard Map" />
                <img src="https://ads.example.com/1x1-pixel.gif" />
                <p>She opened the brass lantern and stepped down into the vaulted library below.</p>
              </div>
              <a rel="next" href="/book/winter/chapter-2">Next Chapter</a>
            </body></html>
        """.trimIndent()

        val frag = KuroNovelParsers.extractReadableNovelFragment(chapterPage)
        assertNotNull(frag)
        val ch = KuroNovelParsers.buildChapterFromRawHtmlFragment(
            fragmentHtml = frag!!,
            chapterIndex = 1,
            chapterTitle = "Chapter 1 &mdash; Courtyard",
            minWords = 10,
            baseUrl = "https://example.org/book/winter/chapter-1"
        )
        assertNotNull(ch)
        assertEquals("Chapter 1 — Courtyard", ch!!.title)
        assertTrue(ch.htmlBody.contains("https://example.org/media/map-01.jpg"))
        assertFalse(ch.htmlBody.contains("1x1-pixel.gif"))
        assertEquals(
            "https://example.org/book/winter/chapter-2",
            KuroNovelParsers.extractNextChapterUrl(chapterPage, "https://example.org/book/winter/chapter-1")
        )
    }

    @Test
    fun embeddedEpubDiscovery_andLegacySourceMapping_workDeterministically() {
        val gutenbergHtml = """
            <html><body>
              <a href="/ebooks/1342.epub3.images">EPUB3 (with images)</a>
              <a href="/ebooks/1342.epub.noimages">EPUB (no images)</a>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://www.gutenberg.org/ebooks/1342.epub3.images",
            KuroNovelParsers.findEmbeddedEpubUrl(gutenbergHtml, "https://www.gutenberg.org/ebooks/1342")
        )
        assertEquals(NovelAcquisitionSource.KURO_UNIVERSAL, NovelAcquisitionSource.fromId("wpd"))
        assertEquals(NovelAcquisitionSource.KURO_UNIVERSAL, NovelAcquisitionSource.fromId("auto"))
        assertEquals(NovelAcquisitionSource.KURO_HTTP_FAST, NovelAcquisitionSource.fromId("fast"))
        assertNull(KuroNovelParsers.inferParentBookUrl("https://unknown-blog.example/post/hello"))
    }
}
