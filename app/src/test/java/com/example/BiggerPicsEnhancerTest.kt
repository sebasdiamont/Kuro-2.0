package com.example

import com.example.data.web.BiggerPicsConfig
import com.example.data.web.BiggerPicsPixelCore
import com.example.data.web.DenoiseStrength
import com.example.data.web.EnhancementPreset
import com.example.data.web.EnhancementScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BiggerPicsEnhancerTest {

    @Test
    fun lowQualityDetectionFlagsThumbnailsAndAcceptsHdPages() {
        assertTrue(BiggerPicsPixelCore.isLowQualityMetrics(420, 620, 45_000L))
        assertTrue(BiggerPicsPixelCore.isLowQualityMetrics(800, 1200, 150_000L))
        assertTrue(BiggerPicsPixelCore.isLowQualityMetrics(1000, 1450, 50_000L))

        assertFalse(BiggerPicsPixelCore.isLowQualityMetrics(1200, 1800, 320_000L))
        assertFalse(BiggerPicsPixelCore.isLowQualityMetrics(1600, 2400, 680_000L))
    }

    @Test
    fun safeOutputDimensionsScaleAndRespectCaps() {
        assertEquals(960 to 1440, BiggerPicsPixelCore.computeSafeOutputDimensions(480, 720, 2))
        assertEquals(1600 to 2400, BiggerPicsPixelCore.computeSafeOutputDimensions(400, 600, 4))

        val (cappedW, cappedH) = BiggerPicsPixelCore.computeSafeOutputDimensions(
            srcWidth = 1500,
            srcHeight = 2000,
            requestedScale = 4,
            maxDimension = 3840,
            maxPixels = 10_000_000L
        )
        assertTrue(cappedW <= 3840 && cappedH <= 3840)
        assertTrue(cappedW.toLong() * cappedH.toLong() <= 10_000_000L)
        val srcRatio = 1500.0 / 2000.0
        val outRatio = cappedW.toDouble() / cappedH.toDouble()
        assertTrue(abs(srcRatio - outRatio) < 0.02)
    }

    @Test
    fun enhanceArgb2xAnd4xPreservesLineartInkAndCleanPaper() {
        val w = 32
        val h = 32
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            // Clean off-white scan paper with a diagonal dark ink stroke
            if (abs(x - y) <= 1) 0xFF141414.toInt() else 0xFFFBFBFB.toInt()
        }

        val out2x = BiggerPicsPixelCore.enhanceArgb(
            srcPixels = pixels,
            srcWidth = w,
            srcHeight = h,
            config = BiggerPicsConfig(
                preset = EnhancementPreset.MANGA_LINEART,
                scale = EnhancementScale.UPSCALE_2X,
                denoise = DenoiseStrength.MEDIUM
            )
        )
        assertEquals(64, out2x.width)
        assertEquals(64, out2x.height)
        assertEquals(64 * 64, out2x.pixels.size)

        // Corner away from stroke should be bright white, center diagonal should remain dark ink
        val corner = out2x.pixels[0 * 64 + 60]
        val cornerR = (corner ushr 16) and 0xFF
        val center = out2x.pixels[32 * 64 + 32]
        val centerR = (center ushr 16) and 0xFF
        assertTrue("Expected bright paper corner, got $cornerR", cornerR >= 245)
        assertTrue("Expected dark ink stroke, got $centerR", centerR <= 45)

        val out4x = BiggerPicsPixelCore.enhanceArgb(
            srcPixels = pixels,
            srcWidth = w,
            srcHeight = h,
            config = BiggerPicsConfig(
                preset = EnhancementPreset.WEBTOON_COLOR,
                scale = EnhancementScale.UPSCALE_4X,
                denoise = DenoiseStrength.STRONG
            )
        )
        assertEquals(128, out4x.width)
        assertEquals(128, out4x.height)
        assertEquals(128 * 128, out4x.pixels.size)
    }

    @Test
    fun restore1xSmoothsCompressionNoiseWithoutDestroyingEdges() {
        val w = 24
        val h = 24
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x < 12) {
                // Flat blue sky with mild JPEG compression ripple (+/- 6)
                val jitter = if ((x + y) % 2 == 0) 6 else -6
                val b = (210 + jitter).coerceIn(0, 255)
                (0xFF shl 24) or (90 shl 16) or (140 shl 8) or b
            } else {
                // High-contrast orange block
                0xFFFF7A18.toInt()
            }
        }

        val restored = BiggerPicsPixelCore.enhanceArgb(
            srcPixels = pixels,
            srcWidth = w,
            srcHeight = h,
            config = BiggerPicsConfig(
                preset = EnhancementPreset.PHOTO_DETAIL,
                scale = EnhancementScale.RESTORE_1X,
                denoise = DenoiseStrength.STRONG
            )
        )
        assertEquals(w, restored.width)
        assertEquals(h, restored.height)

        // Interior noise amplitude in left region (x=3..8) should be reduced
        val p1 = restored.pixels[5 * w + 4] and 0xFF
        val p2 = restored.pixels[5 * w + 5] and 0xFF
        assertTrue("Expected smoothed flat region delta <= 6, got ${abs(p1 - p2)}", abs(p1 - p2) <= 6)

        // Right orange edge should stay vibrant orange
        val orange = restored.pixels[12 * w + 18]
        val oR = (orange ushr 16) and 0xFF
        val oB = orange and 0xFF
        assertTrue(oR > 220 && oB < 50)
    }

    @Test
    fun neuralModelAssetIsBundledAndValid() {
        val candidates = listOf(
            java.io.File("src/main/assets/realesr-general-x4v3.onnx"),
            java.io.File("app/src/main/assets/realesr-general-x4v3.onnx")
        )
        val modelFile = candidates.firstOrNull { it.exists() }
        assertTrue("Expected Real-ESRGAN ONNX asset to exist in assets/", modelFile != null)
        assertTrue("Expected ONNX model file > 1 MB, got ${modelFile!!.length()}", modelFile.length() > 1_000_000L)
    }
}

