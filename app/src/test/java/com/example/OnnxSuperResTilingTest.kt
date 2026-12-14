package com.example

import com.example.data.ai.AiModelCatalog
import com.example.data.ai.LocalAiModelManager
import com.example.data.ai.TiledInferencePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

class OnnxSuperResTilingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun catalog_allModelsHaveVerifiedHttpsUrlsAndSha256() {
        assertEquals(4, AiModelCatalog.MODELS.size)
        val ids = AiModelCatalog.MODELS.map { it.id }.toSet()
        assertEquals(4, ids.size)

        val shaRegex = Regex("^[0-9a-f]{64}$")
        AiModelCatalog.MODELS.forEach { spec ->
            assertTrue("${spec.id} must use HTTPS", spec.downloadUrl.startsWith("https://"))
            assertTrue("${spec.id} must end with .onnx", spec.fileName.endsWith(".onnx"))
            assertTrue("${spec.id} byte size must be > 1MB", spec.expectedBytes > 1_000_000L)
            assertTrue("${spec.id} SHA-256 must be 64 hex chars", shaRegex.matches(spec.sha256))
            assertEquals(4, spec.nativeScaleFactor)
        }
    }

    @Test
    fun planTiles_coversEveryPixelForArbitraryImageSizes() {
        val cases = listOf(
            96 to 112,
            192 to 192,
            813 to 1247,
            1440 to 2560
        )
        for ((w, h) in cases) {
            val tiles = TiledInferencePlanner.planTiles(
                imageWidth = w,
                imageHeight = h,
                tileSize = 192,
                overlap = 16
            )
            assertTrue("Expected at least 1 tile for ${w}x$h", tiles.isNotEmpty())
            val covered = Array(h) { BooleanArray(w) }
            tiles.forEachIndexed { idx, tile ->
                assertEquals(idx, tile.index)
                assertEquals(tiles.size, tile.totalTiles)
                assertTrue(tile.srcX >= 0 && tile.srcY >= 0)
                assertTrue(tile.srcX + tile.width <= w)
                assertTrue(tile.srcY + tile.height <= h)
                for (y in tile.srcY until (tile.srcY + tile.height)) {
                    for (x in tile.srcX until (tile.srcX + tile.width)) {
                        covered[y][x] = true
                    }
                }
            }
            for (y in 0 until h) {
                for (x in 0 until w) {
                    assertTrue("Pixel ($x,$y) uncovered in ${w}x$h", covered[y][x])
                }
            }
        }
    }

    @Test
    fun computeFeatherWeight_preservesOuterBordersAndBlendsOverlaps() {
        val edgeWeight = TiledInferencePlanner.computeFeatherWeight(
            localX = 0,
            localY = 0,
            tileOutWidth = 384,
            tileOutHeight = 384,
            overlapOut = 32,
            hasLeftNeighbor = false,
            hasTopNeighbor = false,
            hasRightNeighbor = true,
            hasBottomNeighbor = true
        )
        assertEquals(1.0f, edgeWeight, 0.0001f)

        val overlapLeft = TiledInferencePlanner.computeFeatherWeight(
            localX = 4,
            localY = 100,
            tileOutWidth = 384,
            tileOutHeight = 384,
            overlapOut = 32,
            hasLeftNeighbor = true,
            hasTopNeighbor = false,
            hasRightNeighbor = false,
            hasBottomNeighbor = false
        )
        val overlapRight = TiledInferencePlanner.computeFeatherWeight(
            localX = 384 - 32 + 4,
            localY = 100,
            tileOutWidth = 384,
            tileOutHeight = 384,
            overlapOut = 32,
            hasLeftNeighbor = false,
            hasTopNeighbor = false,
            hasRightNeighbor = true,
            hasBottomNeighbor = false
        )
        assertEquals(1.0f, overlapLeft + overlapRight, 0.001f)
    }

    @Test
    fun computePreInferenceFitDimensions_preservesAspectRatioUnderCaps() {
        val (fitW, fitH) = TiledInferencePlanner.computePreInferenceFitDimensions(
            srcWidth = 1600,
            srcHeight = 2400,
            requestedOutputScale = 4,
            maxOutputDimension = 4400,
            maxOutputPixels = 18_000_000L
        )
        assertTrue(fitW * 4 <= 4400)
        assertTrue(fitH * 4 <= 4400)
        assertTrue(fitW.toLong() * 4L * fitH.toLong() * 4L <= 18_000_000L)
        val origRatio = 1600.0 / 2400.0
        val newRatio = fitW.toDouble() / fitH.toDouble()
        assertTrue("Aspect ratio drifted: $origRatio vs $newRatio", abs(origRatio - newRatio) < 0.01)
    }

    @Test
    fun verifyFileSha256_validatesExactChecksumAndRejectsTamperedFile() {
        val payload = "kuro-onnx-checksum-test-bytes".toByteArray()
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(payload)
            .joinToString("") { "%02x".format(it) }

        val f = File(tempFolder.newFolder("sha"), "test.onnx")
        f.writeBytes(payload)

        assertTrue(LocalAiModelManager.verifyFileSha256(f, expectedSha))
        assertFalse(LocalAiModelManager.verifyFileSha256(f, "0".repeat(64)))
    }
}
