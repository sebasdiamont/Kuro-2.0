package com.example

import com.example.data.model.SavedBatchChapterEntry
import com.example.data.model.SavedCrawlBatch
import com.example.data.repository.FailedOfflineItem
import com.example.data.repository.OfflineCompletenessRecord
import com.example.data.web.CrawlBatchStore
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrawlBatchAndOfflineTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun canonicalUrlAndNormalizeSourceKey_collapseTrailingSlashFragmentsAndCase() {
        val u1 = CrawlBatchStore.canonicalUrl("https://Example.COM/manga/my-series/chapter-1/#comments")
        val u2 = CrawlBatchStore.canonicalUrl("https://example.com/manga/my-series/chapter-1")
        assertEquals("example.com/manga/my-series/chapter-1", u1)
        assertEquals(u1, u2)

        val s1 = CrawlBatchStore.normalizeSourceKey("https://Site.org/novel/abc/?page=3#toc")
        val s2 = CrawlBatchStore.normalizeSourceKey("https://site.org/novel/abc")
        assertEquals("site.org/novel/abc", s1)
        assertEquals(s1, s2)
    }

    @Test
    fun savedCrawlBatch_supportsMoreThan400ChaptersWithoutTruncation() {
        val chapters = (1..525).map { idx ->
            val url = "https://example.org/series/ch-$idx/"
            SavedBatchChapterEntry(
                title = "Capítulo $idx",
                url = url,
                canonicalUrl = CrawlBatchStore.canonicalUrl(url),
                originalIndex = idx - 1,
                isLocked = idx <= 400
            )
        }
        val batch = SavedCrawlBatch(
            id = "batch-525",
            sourceUrl = "https://example.org/series/",
            seriesTitle = "Long Running Series",
            name = "Lote Completo 525",
            targetType = "MANGA",
            chapters = chapters
        )

        val encoded = json.encodeToString(listOf(batch))
        val decoded = json.decodeFromString<List<SavedCrawlBatch>>(encoded)
        assertEquals(1, decoded.size)
        assertEquals(525, decoded.first().chapters.size)
        assertEquals(524, decoded.first().chapters.last().originalIndex)
        assertTrue(decoded.first().chapters[399].isLocked)
        assertFalse(decoded.first().chapters[400].isLocked)
    }

    @Test
    fun offlineCompletenessRecord_preservesPartialStateAndFailedUnitsForExportGuard() {
        val partial = OfflineCompletenessRecord(
            mangaId = "manga_99",
            isComplete = false,
            downloadedCount = 410,
            expectedCount = 425,
            sourceUrl = "https://example.org/series/",
            lastError = "Timeout en 15 capítulos",
            failedItems = (411..425).map { idx ->
                FailedOfflineItem(
                    index = idx,
                    title = "Capítulo $idx",
                    url = "https://example.org/series/ch-$idx",
                    reason = "HTTP 504"
                )
            }
        )

        val serialized = json.encodeToString(partial)
        val restored = json.decodeFromString<OfflineCompletenessRecord>(serialized)
        assertFalse(restored.isComplete)
        assertEquals(410, restored.downloadedCount)
        assertEquals(425, restored.expectedCount)
        assertEquals(15, restored.failedItems.size)
        assertEquals("HTTP 504", restored.failedItems.first().reason)
    }
}
