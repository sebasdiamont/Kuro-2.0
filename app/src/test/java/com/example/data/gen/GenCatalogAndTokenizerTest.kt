package com.example.data.gen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenCatalogAndTokenizerTest {

    @Test
    fun catalog_allCompatibleModelsHaveCompleteFilesChecksumsAndValidMetadata() {
        val models = GenModelCatalog.curatedModels
        val ids = models.map { it.id }
        assertEquals("Catalog IDs must be unique", ids.size, ids.toSet().size)

        val compatible = models.filter { it.isCompatible }
        val incompatible = models.filter { !it.isCompatible }
        assertTrue("Expected broad compatible ONNX catalog (>=15)", compatible.size >= 15)
        assertTrue("Expected explicit incompatible reference entries (>=4)", incompatible.size >= 4)

        val shaRegex = Regex("^[0-9a-f]{64}$")
        val requiredPaths = listOf(
            "tokenizer/vocab.json",
            "tokenizer/merges.txt",
            "text_encoder/model.onnx",
            "unet/model.onnx",
            "vae_decoder/model.onnx"
        )

        compatible.forEach { spec ->
            assertTrue("${spec.id} must declare supported engine", spec.engineType.isSupportedOnAndroid)
            assertTrue("${spec.id} repoUrl must be HTTPS", spec.sourceUrl.startsWith("https://"))
            assertTrue("${spec.id} must declare license", spec.licenseName.isNotBlank())
            assertTrue("${spec.id} must declare specialties", spec.specialties.isNotEmpty())
            assertTrue("${spec.id} totalSizeBytes must be positive", spec.totalSizeBytes > 500_000_000L)

            val filePaths = spec.files.map { it.relativePath }.toSet()
            requiredPaths.forEach { req ->
                assertTrue("${spec.id} missing required component $req", req in filePaths)
            }
            spec.files.forEach { f ->
                assertTrue("${spec.id}/${f.relativePath} URL must use HTTPS", f.downloadUrl.startsWith("https://"))
                assertTrue("${spec.id}/${f.relativePath} size must be > 0", f.sizeBytes > 0L)
                if (f.sha256.isNotBlank()) {
                    assertTrue(
                        "${spec.id}/${f.relativePath} SHA-256 invalid format",
                        shaRegex.matches(f.sha256)
                    )
                }
            }
            assertEquals(spec.files.sumOf { it.sizeBytes }, spec.totalSizeBytes)
        }

        val incompatibleArches = incompatible.map { it.architecture }.toSet()
        assertTrue(GenArchitecture.SDXL in incompatibleArches)
        assertTrue(GenArchitecture.FLUX in incompatibleArches)
        assertTrue(GenArchitecture.Z_IMAGE in incompatibleArches)
        assertTrue(GenArchitecture.SAFETENSORS_RAW in incompatibleArches)
        incompatible.forEach { spec ->
            assertFalse(spec.engineType.isSupportedOnAndroid)
            assertTrue("${spec.id} must explain why it cannot run", spec.incompatibilityReason.isNotBlank())
        }
    }

    @Test
    fun clipBpeTokenizer_encodesWithBosEosPaddingLength77() {
        val vocabJson = """
            {
              "<|startoftext|>": 49406,
              "<|endoftext|>": 49407,
              "c": 66,
              "a": 64,
              "t</w>": 2368,
              "ca": 1020,
              "cat</w>": 2369,
              "d": 67,
              "o": 78,
              "g</w>": 1929,
              "dog</w>": 1930
            }
        """.trimIndent()
        val mergesText = """
            #version: 0.2
            c a
            ca t</w>
            d o
            do g</w>
        """.trimIndent()

        val tokenizer = ClipBpeTokenizer.fromText(vocabJson, mergesText)

        val emptyTokens = tokenizer.encode("")
        assertEquals(77, emptyTokens.size)
        assertEquals(49406, emptyTokens[0])
        for (i in 1 until 77) {
            assertEquals(49407, emptyTokens[i])
        }

        val catTokens = tokenizer.encode("  Cat  ")
        assertEquals(77, catTokens.size)
        assertEquals(49406, catTokens[0])
        assertEquals(2369, catTokens[1])
        assertEquals(49407, catTokens[2])
        assertEquals(49407, catTokens[76])

        val twoWords = tokenizer.encode("cat dog")
        assertEquals(49406, twoWords[0])
        assertEquals(2369, twoWords[1])
        assertEquals(67, twoWords[2]) // 'd'
        assertEquals(78, twoWords[3]) // 'o'
        assertEquals(1929, twoWords[4]) // 'g</w>' (since 'd o' wasn't chained to 'do g</w>' via 'do')
        assertEquals(49407, twoWords[5])
    }

    @Test
    fun deviceProfiler_ratesCompatibilityAndSortsRecommendedFirst() {
        val lowRamDevice = fakeDevice(totalRamMb = 3500L, freeDiskBytes = 4L * 1024L * 1024L * 1024L)
        val highRamDevice = fakeDevice(totalRamMb = 12288L, freeDiskBytes = 64L * 1024L * 1024L * 1024L)

        val tinySd = GenModelCatalog.curatedModels.first { it.id == "tiny_sd_fp16" }
        val fp32Heavy = GenModelCatalog.curatedModels.first { it.precision == GenPrecision.FP32 && it.isCompatible }
        val sdxl = GenModelCatalog.curatedModels.first { it.architecture == GenArchitecture.SDXL }

        val tinyOnLow = GenDeviceProfiler.evaluateModel(tinySd, lowRamDevice)
        val fp32OnLow = GenDeviceProfiler.evaluateModel(fp32Heavy, lowRamDevice)
        val sdxlOnHigh = GenDeviceProfiler.evaluateModel(sdxl, highRamDevice)
        val tinyOnHigh = GenDeviceProfiler.evaluateModel(tinySd, highRamDevice)

        assertEquals(GenCompatibilityTier.EXCELENTE, tinyOnHigh.tier)
        assertTrue(tinyOnLow.tier != GenCompatibilityTier.NO_RECOMENDADO)
        assertEquals(GenCompatibilityTier.NO_RECOMENDADO, fp32OnLow.tier)
        assertEquals(GenCompatibilityTier.NO_RECOMENDADO, sdxlOnHigh.tier)
        assertFalse(sdxlOnHigh.hasEnoughRamToRun)
        assertTrue(tinyOnHigh.estimate.estimatedGenerationSecondsMax >= tinyOnHigh.estimate.estimatedGenerationSecondsMin)

        val sortedLow = GenDeviceProfiler.sortRecommendedFirst(
            models = GenModelCatalog.curatedModels,
            device = lowRamDevice,
            downloadedIds = setOf("tiny_sd_fp16")
        )
        assertEquals("tiny_sd_fp16", sortedLow.first().id)
        assertFalse(sortedLow.last().isCompatible)
    }

    private fun fakeDevice(totalRamMb: Long, freeDiskBytes: Long) = GenDeviceCapabilities(
        manufacturer = "TestOEM",
        modelName = "TestPhone",
        socOrHardware = "Snapdragon Test",
        primaryAbi = "arm64-v8a",
        supportedAbis = listOf("arm64-v8a"),
        gpuRenderer = "Adreno 740",
        cpuCores = 8,
        totalRamMb = totalRamMb,
        availableRamMb = totalRamMb / 2,
        freeDiskBytes = freeDiskBytes,
        totalDiskBytes = freeDiskBytes * 2,
        thermalStatusLabel = "Óptima",
        isThermalThrottled = false,
        batteryTempCelsius = 31.0f,
        activeEngines = listOf("ONNX Runtime 1.22.0"),
        unavailableEngines = listOf("TFLite"),
        androidApiLevel = 34
    )
}
