package com.example

import com.example.data.web.MangaCompressionPreset
import com.example.data.web.MangaStorageOptimizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaStorageOptimizerTest {

    @Test
    fun formatBytesReadableDisplaysHumanUnitsAcrossMbAndGb() {
        assertEquals("512 B", MangaStorageOptimizer.formatBytesReadable(512L))
        assertEquals("45 KB", MangaStorageOptimizer.formatBytesReadable(45L * 1024L))
        assertEquals("125.5 MB", MangaStorageOptimizer.formatBytesReadable((125.5 * 1024.0 * 1024.0).toLong()))
        assertEquals("7.85 GB", MangaStorageOptimizer.formatBytesReadable((7.85 * 1024.0 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun presetFromIdResolvesExpectedDefaults() {
        assertEquals(MangaCompressionPreset.HIGH_FIDELITY, MangaCompressionPreset.fromId(null))
        assertEquals(MangaCompressionPreset.HIGH_FIDELITY, MangaCompressionPreset.fromId("unknown"))
        assertEquals(MangaCompressionPreset.HIGH_FIDELITY, MangaCompressionPreset.fromId("high_fidelity"))
        assertEquals(MangaCompressionPreset.BALANCED, MangaCompressionPreset.fromId("balanced"))
        assertEquals(MangaCompressionPreset.LOSSLESS, MangaCompressionPreset.fromId("lossless"))
    }

    @Test
    fun shouldReplaceWithOptimizedRequiresMeaningfulSavingsAndPreventsBloat() {
        // Larger or equal -> never replace
        assertFalse(MangaStorageOptimizer.shouldReplaceWithOptimized(100_000, 100_500))
        assertFalse(MangaStorageOptimizer.shouldReplaceWithOptimized(100_000, 100_000))
        // Trivial (< 8% or < 512 bytes) -> do not replace
        assertFalse(MangaStorageOptimizer.shouldReplaceWithOptimized(100_000, 96_000))
        assertFalse(MangaStorageOptimizer.shouldReplaceWithOptimized(2_000, 1_700))
        // Meaningful savings (>= 8% and >= 512 bytes) -> replace
        assertTrue(MangaStorageOptimizer.shouldReplaceWithOptimized(1_000_000, 320_000))
        assertTrue(MangaStorageOptimizer.shouldReplaceWithOptimized(100_000, 90_000))
    }

    @Test
    fun remapZipEntryExtensionPreservesChapterDirectoryStructure() {
        assertEquals(
            "Cap_001/0001.webp",
            MangaStorageOptimizer.remapZipEntryExtension("Cap_001/0001.png", "webp")
        )
        assertEquals(
            "Volume 2/ch.012/page_004.jpg",
            MangaStorageOptimizer.remapZipEntryExtension("Volume 2/ch.012/page_004.PNG", ".jpg")
        )
        assertEquals(
            "0003.webp",
            MangaStorageOptimizer.remapZipEntryExtension("0003.jpeg", "webp")
        )
    }

    @Test
    fun isAnimatedOrGifProtectsGifHeadersAndExtensions() {
        val gif89a = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00)
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        assertTrue(MangaStorageOptimizer.isAnimatedOrGif(pngHeader, "gif"))
        assertTrue(MangaStorageOptimizer.isAnimatedOrGif(gif89a, "png"))
        assertFalse(MangaStorageOptimizer.isAnimatedOrGif(pngHeader, "png"))
    }
}
