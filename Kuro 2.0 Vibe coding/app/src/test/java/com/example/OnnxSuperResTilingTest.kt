package com.example

import com.example.data.ai.AiDeviceCompatibilityGrade
import com.example.data.ai.AiDeviceHardwareInfo
import com.example.data.ai.AiDeviceProfiler
import com.example.data.ai.AiModelCatalog
import com.example.data.ai.AiModelMeasuredBenchmark
import com.example.data.ai.AiOutputScale
import com.example.data.ai.AiRamBudgetManager
import com.example.data.ai.AiTileQualityMode
import com.example.data.ai.LocalAiModelManager
import com.example.data.ai.TiledInferencePlanner
import com.example.data.model.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        val ids = AiModelCatalog.MODELS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(
            ids.containsAll(
                listOf(
                    "realesr_animevideo_v3_x4",
                    "upscayl_lite_4x",
                    "realesrgan_anime_4b",
                    "realesrgan_anime_6b"
                )
            )
        )

        val compatible = AiModelCatalog.MODELS.filter { it.isCompatible }
        val incompatible = AiModelCatalog.MODELS.filter { !it.isCompatible }
        assertTrue("Expected broad compatible catalog (>=25)", compatible.size >= 25)
        assertTrue("Expected incompatible reference entries (>=4)", incompatible.size >= 4)

        val shaRegex = Regex("^[0-9a-f]{64}$")
        compatible.forEach { spec ->
            assertTrue("${spec.id} must use HTTPS", spec.downloadUrl.startsWith("https://"))
            assertTrue("${spec.id} repo must use HTTPS", spec.repoUrl.startsWith("https://"))
            assertTrue("${spec.id} must end with .onnx", spec.fileName.endsWith(".onnx"))
            assertTrue("${spec.id} byte size must be > 1MB", spec.expectedBytes > 1_000_000L)
            assertTrue("${spec.id} SHA-256 must be 64 hex chars", shaRegex.matches(spec.sha256))
            assertTrue("${spec.id} scale must be 1..4", spec.nativeScaleFactor in setOf(1, 2, 3, 4))
            assertTrue("${spec.id} padMultiple must be >= 1", spec.padMultiple >= 1)
            assertTrue("${spec.id} must have specialties", spec.specialties.isNotEmpty())
            assertTrue("${spec.id} must declare license", spec.licenseName.isNotBlank())
        }

        incompatible.forEach { spec ->
            assertTrue("${spec.id} must explain incompatibility", spec.incompatibilityReason.isNotBlank())
            assertTrue("${spec.id} repo must use HTTPS", spec.repoUrl.startsWith("https://"))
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

    @Test
    fun aiDeviceProfiler_gradesCompatibilityAndSeparatesMeasuredBenchmarks() {
        val midRangePhone = AiDeviceHardwareInfo(
            manufacturer = "TestOEM",
            model = "MidPhone",
            androidSdk = 34,
            androidRelease = "14",
            supportedAbis = listOf("arm64-v8a"),
            primaryAbi = "arm64-v8a",
            cpuCores = 8,
            totalRamMb = 4096L,
            availableRamMb = 1800L,
            isLowRamDevice = false,
            freeStorageMb = 8192L,
            gpuRenderer = "Adreno",
            glVersion = "OpenGL ES 3.2",
            nnapiAvailable = true,
            activeRuntimes = listOf("ONNX Runtime CPU XNNPACK"),
            missingRuntimes = listOf("PyTorch Mobile", "TFLite")
        )

        val fastModel = AiModelCatalog.findById("span_2x_ch48")
        val heavyHat = AiModelCatalog.findById("hat_gan_x4")
        val gfpgan = AiModelCatalog.findById("incompat_gfpgan_v1_4")

        val fastAssess = AiDeviceProfiler.evaluateModelCompatibility(fastModel, midRangePhone, 1536, null)
        assertEquals(AiDeviceCompatibilityGrade.EXCELENTE, fastAssess.grade)
        assertNull(fastAssess.measuredBenchmark)
        assertTrue(fastAssess.estimatedSpeedEs.startsWith("Estimado"))

        val heavyAssess = AiDeviceProfiler.evaluateModelCompatibility(heavyHat, midRangePhone, 1536, null)
        assertEquals(AiDeviceCompatibilityGrade.NO_RECOMENDADA, heavyAssess.grade)

        val incompatAssess = AiDeviceProfiler.evaluateModelCompatibility(gfpgan, midRangePhone, 1536, null)
        assertEquals(AiDeviceCompatibilityGrade.INCOMPATIBLE, incompatAssess.grade)

        val realBench = AiModelMeasuredBenchmark(
            modelId = fastModel.id,
            msPerMegapixel = 1450.0,
            lastDurationMs = 1450L,
            lastInputMegapixels = 1.0,
            providerLabel = "CPU Optimizado",
            sampleRuns = 1,
            updatedAtMs = 1L
        )
        val measuredAssess = AiDeviceProfiler.evaluateModelCompatibility(fastModel, midRangePhone, 1536, realBench)
        assertEquals(1450.0, measuredAssess.measuredBenchmark!!.msPerMegapixel, 0.01)
    }

    @Test
    fun aiModelCatalog_supportedScalesCover1x2x3x4Cleanly() {
        assertEquals(listOf(AiOutputScale.RESTORE_1X), AiModelCatalog.findById("span_superscale_1x").supportedScales)
        assertEquals(listOf(AiOutputScale.X2_FROM_4X), AiModelCatalog.findById("span_2x_ch48").supportedScales)
        assertEquals(listOf(AiOutputScale.X3_NATIVE), AiModelCatalog.findById("swinir_s_x3").supportedScales)
        assertEquals(
            listOf(AiOutputScale.X2_FROM_4X, AiOutputScale.X4_NATIVE),
            AiModelCatalog.findById("realesr_animevideo_v3_x4").supportedScales
        )

        val (fit1w, fit1h) = TiledInferencePlanner.computePreInferenceFitDimensions(
            srcWidth = 1200,
            srcHeight = 1800,
            requestedOutputScale = 1,
            maxOutputDimension = 4400,
            maxOutputPixels = 18_000_000L
        )
        assertEquals(1200, fit1w)
        assertEquals(1800, fit1h)
    }
}
