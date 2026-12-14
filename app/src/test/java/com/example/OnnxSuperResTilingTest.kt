package com.example

import com.example.data.ai.AiModelCatalog
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelManager
import com.example.data.ai.TiledInferencePlanner
import com.example.data.model.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    @Test
    fun featherAxisWeightsLut_matchesPerPixelComputeFeatherWeightExactly() {
        val tileOutW = 512
        val tileOutH = 384
        val overlapOut = 64
        val neighborFlags = listOf(
            listOf(false, false, true, true),
            listOf(true, true, true, true),
            listOf(true, false, false, true)
        )
        for ((hasL, hasT, hasR, hasB) in neighborFlags.map { Tuple4(it[0], it[1], it[2], it[3]) }) {
            val wx = TiledInferencePlanner.computeFeatherAxisWeights(tileOutW, overlapOut, hasL, hasR)
            val wy = TiledInferencePlanner.computeFeatherAxisWeights(tileOutH, overlapOut, hasT, hasB)
            val sampleCoords = listOf(0, 1, 15, 63, 64, 192, tileOutW - 65, tileOutW - 64, tileOutW - 1)
            val sampleYCoords = listOf(0, 1, 31, 63, 64, 200, tileOutH - 64, tileOutH - 1)
            for (y in sampleYCoords) {
                for (x in sampleCoords) {
                    val expected = TiledInferencePlanner.computeFeatherWeight(
                        localX = x,
                        localY = y,
                        tileOutWidth = tileOutW,
                        tileOutHeight = tileOutH,
                        overlapOut = overlapOut,
                        hasLeftNeighbor = hasL,
                        hasTopNeighbor = hasT,
                        hasRightNeighbor = hasR,
                        hasBottomNeighbor = hasB
                    )
                    assertEquals(expected, wy[y] * wx[x], 0.0001f)
                }
            }
        }
    }

    private data class Tuple4(val a: Boolean, val b: Boolean, val c: Boolean, val d: Boolean)

    @Test
    fun aiRamBudgetManager_higherRamUnlocksLargerTilesDualWorkersAndPreload() {
        val saverProfile = AiRamBudgetManager.resolveProfile(
            configuredRamMb = 512,
            deviceTotalRamMb = 8192L,
            deviceAvailableRamMb = 4096L,
            cpuCores = 8,
            isLowRamDevice = false,
            tileMode = AiTileQualityMode.BALANCED
        )
        val fastProfile = AiRamBudgetManager.resolveProfile(
            configuredRamMb = 2048,
            deviceTotalRamMb = 8192L,
            deviceAvailableRamMb = 4096L,
            cpuCores = 8,
            isLowRamDevice = false,
            tileMode = AiTileQualityMode.BALANCED
        )
        val ultraProfile = AiRamBudgetManager.resolveProfile(
            configuredRamMb = 4096,
            deviceTotalRamMb = 8192L,
            deviceAvailableRamMb = 4096L,
            cpuCores = 8,
            isLowRamDevice = false,
            tileMode = AiTileQualityMode.HIGH
        )

        assertTrue(fastProfile.tileSize > saverProfile.tileSize)
        assertTrue(ultraProfile.tileSize >= fastProfile.tileSize)
        assertEquals(1, saverProfile.parallelSessionWorkers)
        assertEquals(2, fastProfile.parallelSessionWorkers)
        assertTrue(ultraProfile.pagePreloadAhead > saverProfile.pagePreloadAhead)
        assertTrue(ultraProfile.maxOutputPixels > saverProfile.maxOutputPixels)

        val smallDevicePresets = AiRamBudgetManager.availableRamPresets(2048L).map { it.mb }
        assertTrue(smallDevicePresets.contains(0))
        assertTrue(smallDevicePresets.contains(512))
        assertFalse(smallDevicePresets.contains(4096))

        val largeDevicePresets = AiRamBudgetManager.availableRamPresets(8192L).map { it.mb }
        assertTrue(largeDevicePresets.containsAll(listOf(0, 512, 1024, 2048, 3072, 4096, 6144)))
    }

    @Test
    fun appSettings_aiMaxRamMbDefaultsAndRoundTripsCleanly() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyDecoded = json.decodeFromString<AppSettings>("""{"language":"es"}""")
        assertEquals(0, legacyDecoded.aiMaxRamMb)

        val custom = legacyDecoded.copy(aiMaxRamMb = 3072)
        val encoded = json.encodeToString(custom)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(3072, decoded.aiMaxRamMb)
    }
}
