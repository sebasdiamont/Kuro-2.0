package com.example.data.web

import java.util.concurrent.Callable
import java.util.concurrent.ForkJoinPool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class EnhancementPreset(
    val id: String,
    val labelEs: String,
    val shortDescEs: String
) {
    MANGA_LINEART(
        id = "manga_lineart",
        labelEs = "Manga / Lineart",
        shortDescEs = "Trazos de tinta nítidos, globos limpios y tramas sin halos"
    ),
    WEBTOON_COLOR(
        id = "webtoon_color",
        labelEs = "Webtoon / Color",
        shortDescEs = "Color limpio sin ruido cromático y contornos definidos"
    ),
    PHOTO_DETAIL(
        id = "photo_detail",
        labelEs = "Ilustración / Foto",
        shortDescEs = "Texturas naturales, portadas y detalle fino"
    )
}

enum class EnhancementScale(
    val factor: Int,
    val labelEs: String
) {
    RESTORE_1X(1, "1× Restaurar"),
    UPSCALE_2X(2, "2× HD"),
    UPSCALE_4X(4, "4× Ultra")
}

enum class DenoiseStrength(
    val id: String,
    val labelEs: String,
    val thresholdScale: Float
) {
    LIGHT("light", "Suave", 0.65f),
    MEDIUM("medium", "Medio", 1.0f),
    STRONG("strong", "Fuerte", 1.55f)
}

data class BiggerPicsConfig(
    val preset: EnhancementPreset = EnhancementPreset.MANGA_LINEART,
    val scale: EnhancementScale = EnhancementScale.UPSCALE_2X,
    val denoise: DenoiseStrength = DenoiseStrength.MEDIUM,
    val sharpenBoost: Float = 1.0f
)

data class EnhancedArgbBuffer(
    val pixels: IntArray,
    val width: Int,
    val height: Int
)

/**
 * Pure-Kotlin Super-Resolution & Image Restoration core modeled on modern
 * AI upscaling workflows (bigger.pics / Real-ESRGAN anime & photo pipelines):
 * 1) Edge-preserving bilateral deblocking & JPEG artifact suppression
 * 2) Progressive 2x / 4x Lanczos-3 + directional edge-guided super-resolution
 * 3) Content-aware luminance detail reconstruction & ink/tone restoration
 */
object BiggerPicsPixelCore {

    const val LOW_QUALITY_MAX_DIM_THRESHOLD = 1350
    const val LOW_QUALITY_MIN_WIDTH_THRESHOLD = 950
    const val LOW_QUALITY_SMALL_BYTES_THRESHOLD = 95L * 1024L

    fun isLowQualityMetrics(width: Int, height: Int, byteSize: Long): Boolean {
        if (width <= 0 || height <= 0) return false
        val maxDim = max(width, height)
        val minDim = min(width, height)
        if (maxDim < LOW_QUALITY_MAX_DIM_THRESHOLD) return true
        if (minDim < LOW_QUALITY_MIN_WIDTH_THRESHOLD && maxDim < 1800) return true
        if (byteSize in 1L until LOW_QUALITY_SMALL_BYTES_THRESHOLD && maxDim < 1800) return true
        return false
    }

    fun computeSafeOutputDimensions(
        srcWidth: Int,
        srcHeight: Int,
        requestedScale: Int,
        maxDimension: Int = 3840,
        maxPixels: Long = 14_000_000L
    ): Pair<Int, Int> {
        val w = srcWidth.coerceAtLeast(1)
        val h = srcHeight.coerceAtLeast(1)
        val factor = requestedScale.coerceIn(1, 4)
        var targetW = w * factor
        var targetH = h * factor

        val maxSide = max(targetW, targetH)
        if (maxSide > maxDimension) {
            val ratio = maxDimension.toDouble() / maxSide.toDouble()
            targetW = (targetW * ratio).toInt().coerceAtLeast(1)
            targetH = (targetH * ratio).toInt().coerceAtLeast(1)
        }

        val totalPx = targetW.toLong() * targetH.toLong()
        if (totalPx > maxPixels) {
            val areaRatio = sqrt(maxPixels.toDouble() / totalPx.toDouble())
            targetW = (targetW * areaRatio).toInt().coerceAtLeast(1)
            targetH = (targetH * areaRatio).toInt().coerceAtLeast(1)
        }
        return targetW to targetH
    }

    fun enhanceArgb(
        srcPixels: IntArray,
        srcWidth: Int,
        srcHeight: Int,
        config: BiggerPicsConfig,
        maxDimension: Int = 3840,
        maxPixels: Long = 14_000_000L
    ): EnhancedArgbBuffer {
        require(srcWidth > 0 && srcHeight > 0) { "Invalid dimensions: ${srcWidth}x$srcHeight" }
        require(srcPixels.size >= srcWidth * srcHeight) { "Pixel buffer smaller than ${srcWidth}x$srcHeight" }

        val (finalW, finalH) = computeSafeOutputDimensions(
            srcWidth = srcWidth,
            srcHeight = srcHeight,
            requestedScale = config.scale.factor,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )

        // Stage 1: Edge-preserving deblocking & JPEG noise suppression on source resolution
        val denoised = bilateralDeblockPass(
            pixels = srcPixels,
            width = srcWidth,
            height = srcHeight,
            preset = config.preset,
            strength = config.denoise
        )

        // Stage 2: Progressive Super-Resolution (2x -> 2x when targeting >2x)
        var curPixels = denoised
        var curW = srcWidth
        var curH = srcHeight

        if (finalW != curW || finalH != curH) {
            val needsTwoStage = (finalW > curW * 2 + 8) || (finalH > curH * 2 + 8)
            if (needsTwoStage) {
                val midW = ((curW * 2).coerceAtMost(finalW)).coerceAtLeast(curW)
                val midH = ((curH * 2).coerceAtMost(finalH)).coerceAtLeast(curH)
                val mid = upscaleLanczos3(curPixels, curW, curH, midW, midH)
                curPixels = refineDiagonalEdges(mid, midW, midH, config.preset)
                curW = midW
                curH = midH
            }
            if (curW != finalW || curH != finalH) {
                val up = upscaleLanczos3(curPixels, curW, curH, finalW, finalH)
                curPixels = refineDiagonalEdges(up, finalW, finalH, config.preset)
                curW = finalW
                curH = finalH
            }
        }

        // Stage 3: Content-aware detail reconstruction & ink/contrast sharpening
        val reconstructed = reconstructDetails(
            pixels = curPixels,
            width = curW,
            height = curH,
            preset = config.preset,
            sharpenBoost = config.sharpenBoost
        )

        return EnhancedArgbBuffer(
            pixels = reconstructed,
            width = curW,
            height = curH
        )
    }

    /**
     * Fast 3x3 edge-preserving bilateral filter tuned for JPEG compression blocks & mosquito noise.
     * Strong contours (high delta) receive near-zero blur so ink lines and text stay crisp.
     */
    internal fun bilateralDeblockPass(
        pixels: IntArray,
        width: Int,
        height: Int,
        preset: EnhancementPreset,
        strength: DenoiseStrength
    ): IntArray {
        if (width < 3 || height < 3) return pixels.copyOf()
        val out = IntArray(width * height)

        val baseSigmaLuma = when (preset) {
            EnhancementPreset.MANGA_LINEART -> 22f
            EnhancementPreset.WEBTOON_COLOR -> 26f
            EnhancementPreset.PHOTO_DETAIL -> 18f
        } * strength.thresholdScale
        val invTwoSigmaSq = 1f / (2f * baseSigmaLuma * baseSigmaLuma + 1e-4f)

        // Precompute integer LUT for luma distance weight (0..255 -> 0..256)
        val rangeLut = IntArray(256) { d ->
            val w = kotlin.math.exp(-(d * d).toFloat() * invTwoSigmaSq)
            (w * 256f).roundToInt().coerceIn(0, 256)
        }

        // 3x3 spatial weights: center=4, cardinal=2, diagonal=1
        val spatialWeights = intArrayOf(
            1, 2, 1,
            2, 4, 2,
            1, 2, 1
        )

        runParallelRows(startY = 0, endY = height, totalPixels = width * height) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val y0 = max(0, y - 1)
                val y2 = min(height - 1, y + 1)
                val rowOffset = y * width
                for (x in 0 until width) {
                    val idx = rowOffset + x
                    val c = pixels[idx]
                    val ca = (c ushr 24) and 0xFF
                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF
                    val cLuma = (cr * 77 + cg * 150 + cb * 29) ushr 8

                    var sumR = 0
                    var sumG = 0
                    var sumB = 0
                    var sumW = 0

                    var k = 0
                    for (ny in y0..y2) {
                        val nyOff = ny * width
                        for (nx in max(0, x - 1)..min(width - 1, x + 1)) {
                            val spW = spatialWeights[k++]
                            val n = pixels[nyOff + nx]
                            val nr = (n ushr 16) and 0xFF
                            val ng = (n ushr 8) and 0xFF
                            val nb = n and 0xFF
                            val nLuma = (nr * 77 + ng * 150 + nb * 29) ushr 8
                            val diff = abs(nLuma - cLuma).coerceIn(0, 255)
                            val w = (spW * rangeLut[diff]) ushr 4
                            if (w > 0) {
                                sumR += nr * w
                                sumG += ng * w
                                sumB += nb * w
                                sumW += w
                            }
                        }
                    }
                    if (sumW <= 0) {
                        out[idx] = c
                    } else {
                        val r = (sumR / sumW).coerceIn(0, 255)
                        val g = (sumG / sumW).coerceIn(0, 255)
                        val b = (sumB / sumW).coerceIn(0, 255)
                        out[idx] = (ca shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
        }
        return out
    }

    /**
     * Separable 6-tap Lanczos-3 resampler in fixed-point integer math with negative-lobe clamping
     * to prevent halo ringing around high-contrast manga ink borders.
     */
    internal fun upscaleLanczos3(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): IntArray {
        if (srcW == dstW && srcH == dstH) return src.copyOf()

        val xTaps = buildLanczos3Taps(srcW, dstW)
        val yTaps = buildLanczos3Taps(srcH, dstH)

        // Horizontal pass: srcW x srcH -> dstW x srcH (parallelized across rows)
        val horiz = IntArray(dstW * srcH)
        runParallelRows(startY = 0, endY = srcH, totalPixels = dstW * srcH) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val srcRow = y * srcW
                val dstRow = y * dstW
                for (dx in 0 until dstW) {
                    val baseTap = dx * 6
                    var aSum = 0
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    var minR = 255
                    var maxR = 0
                    var minG = 255
                    var maxG = 0
                    var minB = 255
                    var maxB = 0

                    for (t in 0 until 6) {
                        val sx = xTaps.indices[baseTap + t]
                        val w = xTaps.weights[baseTap + t]
                        val p = src[srcRow + sx]
                        val pa = (p ushr 24) and 0xFF
                        val pr = (p ushr 16) and 0xFF
                        val pg = (p ushr 8) and 0xFF
                        val pb = p and 0xFF
                        if (t in 2..3) {
                            if (pr < minR) minR = pr
                            if (pr > maxR) maxR = pr
                            if (pg < minG) minG = pg
                            if (pg > maxG) maxG = pg
                            if (pb < minB) minB = pb
                            if (pb > maxB) maxB = pb
                        }
                        aSum += pa * w
                        rSum += pr * w
                        gSum += pg * w
                        bSum += pb * w
                    }
                    val a = ((aSum + 512) shr 10).coerceIn(0, 255)
                    // Anti-ringing clamp against immediate neighboring source extrema
                    val r = ((rSum + 512) shr 10).coerceIn(minR, maxR).coerceIn(0, 255)
                    val g = ((gSum + 512) shr 10).coerceIn(minG, maxG).coerceIn(0, 255)
                    val b = ((bSum + 512) shr 10).coerceIn(minB, maxB).coerceIn(0, 255)
                    horiz[dstRow + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        // Vertical pass: dstW x srcH -> dstW x dstH (parallelized across rows)
        val out = IntArray(dstW * dstH)
        runParallelRows(startY = 0, endY = dstH, totalPixels = dstW * dstH) { yFrom, yTo ->
            for (dy in yFrom until yTo) {
                val baseTap = dy * 6
                val dstRow = dy * dstW
                val sy0 = yTaps.indices[baseTap]
                val sy1 = yTaps.indices[baseTap + 1]
                val sy2 = yTaps.indices[baseTap + 2]
                val sy3 = yTaps.indices[baseTap + 3]
                val sy4 = yTaps.indices[baseTap + 4]
                val sy5 = yTaps.indices[baseTap + 5]
                val w0 = yTaps.weights[baseTap]
                val w1 = yTaps.weights[baseTap + 1]
                val w2 = yTaps.weights[baseTap + 2]
                val w3 = yTaps.weights[baseTap + 3]
                val w4 = yTaps.weights[baseTap + 4]
                val w5 = yTaps.weights[baseTap + 5]

                val r0 = sy0 * dstW
                val r1 = sy1 * dstW
                val r2 = sy2 * dstW
                val r3 = sy3 * dstW
                val r4 = sy4 * dstW
                val r5 = sy5 * dstW

                for (dx in 0 until dstW) {
                    val p0 = horiz[r0 + dx]
                    val p1 = horiz[r1 + dx]
                    val p2 = horiz[r2 + dx]
                    val p3 = horiz[r3 + dx]
                    val p4 = horiz[r4 + dx]
                    val p5 = horiz[r5 + dx]

                    val a = (((((p0 ushr 24) and 0xFF) * w0 +
                        ((p1 ushr 24) and 0xFF) * w1 +
                        ((p2 ushr 24) and 0xFF) * w2 +
                        ((p3 ushr 24) and 0xFF) * w3 +
                        ((p4 ushr 24) and 0xFF) * w4 +
                        ((p5 ushr 24) and 0xFF) * w5) + 512) shr 10).coerceIn(0, 255)

                    val p2r = (p2 ushr 16) and 0xFF
                    val p3r = (p3 ushr 16) and 0xFF
                    val r = (((((p0 ushr 16) and 0xFF) * w0 +
                        ((p1 ushr 16) and 0xFF) * w1 +
                        p2r * w2 +
                        p3r * w3 +
                        ((p4 ushr 16) and 0xFF) * w4 +
                        ((p5 ushr 16) and 0xFF) * w5) + 512) shr 10)
                        .coerceIn(min(p2r, p3r), max(p2r, p3r))
                        .coerceIn(0, 255)

                    val p2g = (p2 ushr 8) and 0xFF
                    val p3g = (p3 ushr 8) and 0xFF
                    val g = (((((p0 ushr 8) and 0xFF) * w0 +
                        ((p1 ushr 8) and 0xFF) * w1 +
                        p2g * w2 +
                        p3g * w3 +
                        ((p4 ushr 8) and 0xFF) * w4 +
                        ((p5 ushr 8) and 0xFF) * w5) + 512) shr 10)
                        .coerceIn(min(p2g, p3g), max(p2g, p3g))
                        .coerceIn(0, 255)

                    val p2b = p2 and 0xFF
                    val p3b = p3 and 0xFF
                    val b = (((((p0 and 0xFF) * w0 +
                        (p1 and 0xFF) * w1 +
                        p2b * w2 +
                        p3b * w3 +
                        (p4 and 0xFF) * w4 +
                        (p5 and 0xFF) * w5) + 512) shr 10))
                        .coerceIn(min(p2b, p3b), max(p2b, p3b))
                        .coerceIn(0, 255)

                    out[dstRow + dx] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        return out
    }

    /**
     * Anime4K-inspired Gradient-Push Edge Reconstruction + Tangential Refinement:
     * 1) Computes Sobel edge magnitude per pixel and pushes blurry edge transitions toward
     *    crisp stroke cores along the local gradient normal.
     * 2) Aligns diagonal/axial stair-step contours along their cleanest tangent.
     */
    internal fun refineDiagonalEdges(
        pixels: IntArray,
        width: Int,
        height: Int,
        preset: EnhancementPreset
    ): IntArray {
        if (width < 4 || height < 4) return pixels
        val total = width * height
        val lumaBuf = IntArray(total)
        val gradBuf = IntArray(total)
        runParallelRows(startY = 0, endY = height, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                for (x in 0 until width) {
                    lumaBuf[row + x] = luma(pixels[row + x])
                }
            }
        }
        runParallelRows(startY = 1, endY = height - 1, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                val prev = row - width
                val next = row + width
                for (x in 1 until width - 1) {
                    val tl = lumaBuf[prev + x - 1]
                    val t = lumaBuf[prev + x]
                    val tr = lumaBuf[prev + x + 1]
                    val l = lumaBuf[row + x - 1]
                    val r = lumaBuf[row + x + 1]
                    val bl = lumaBuf[next + x - 1]
                    val b = lumaBuf[next + x]
                    val br = lumaBuf[next + x + 1]
                    val gx = (tr + 2 * r + br) - (tl + 2 * l + bl)
                    val gy = (bl + 2 * b + br) - (tl + 2 * t + tr)
                    gradBuf[row + x] = (abs(gx) + abs(gy)) shr 2
                }
            }
        }

        val pushPct = when (preset) {
            EnhancementPreset.MANGA_LINEART -> 52
            EnhancementPreset.WEBTOON_COLOR -> 42
            EnhancementPreset.PHOTO_DETAIL -> 24
        }
        val tangentPct = when (preset) {
            EnhancementPreset.MANGA_LINEART -> 40
            EnhancementPreset.WEBTOON_COLOR -> 32
            EnhancementPreset.PHOTO_DETAIL -> 18
        }
        val out = pixels.copyOf()
        runParallelRows(startY = 1, endY = height - 1, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                val prevRow = row - width
                val nextRow = row + width
                for (x in 1 until width - 1) {
                    val cIdx = row + x
                    var cur = pixels[cIdx]
                    val gC = gradBuf[cIdx]

                    // Anime4K Gradient-Push: warp pixel toward sharper gradient peak across opposite side
                    val gTL = gradBuf[prevRow + x - 1]
                    val gT = gradBuf[prevRow + x]
                    val gTR = gradBuf[prevRow + x + 1]
                    val gL = gradBuf[row + x - 1]
                    val gR = gradBuf[row + x + 1]
                    val gBL = gradBuf[nextRow + x - 1]
                    val gB = gradBuf[nextRow + x]
                    val gBR = gradBuf[nextRow + x + 1]

                    var bestGrad = gC
                    var pushTarget = cur
                    if (minOf(gTL, gT, gTR) > maxOf(gBL, gB, gBR)) {
                        val candIdx = when (maxOf(gTL, gT, gTR)) {
                            gT -> prevRow + x
                            gTL -> prevRow + x - 1
                            else -> prevRow + x + 1
                        }
                        if (gradBuf[candIdx] > bestGrad) { bestGrad = gradBuf[candIdx]; pushTarget = pixels[candIdx] }
                    }
                    if (minOf(gBL, gB, gBR) > maxOf(gTL, gT, gTR)) {
                        val candIdx = when (maxOf(gBL, gB, gBR)) {
                            gB -> nextRow + x
                            gBL -> nextRow + x - 1
                            else -> nextRow + x + 1
                        }
                        if (gradBuf[candIdx] > bestGrad) { bestGrad = gradBuf[candIdx]; pushTarget = pixels[candIdx] }
                    }
                    if (minOf(gTL, gL, gBL) > maxOf(gTR, gR, gBR)) {
                        val candIdx = when (maxOf(gTL, gL, gBL)) {
                            gL -> row + x - 1
                            gTL -> prevRow + x - 1
                            else -> nextRow + x - 1
                        }
                        if (gradBuf[candIdx] > bestGrad) { bestGrad = gradBuf[candIdx]; pushTarget = pixels[candIdx] }
                    }
                    if (minOf(gTR, gR, gBR) > maxOf(gTL, gL, gBL)) {
                        val candIdx = when (maxOf(gTR, gR, gBR)) {
                            gR -> row + x + 1
                            gTR -> prevRow + x + 1
                            else -> nextRow + x + 1
                        }
                        if (gradBuf[candIdx] > bestGrad) { bestGrad = gradBuf[candIdx]; pushTarget = pixels[candIdx] }
                    }

                    if (bestGrad > gC && bestGrad > 24) {
                        val wPush = ((bestGrad * pushPct) / 140).coerceIn(0, pushPct)
                        if (wPush > 0) {
                            val keep = 100 - wPush
                            val ca = (cur ushr 24) and 0xFF
                            val nr = ((((cur ushr 16) and 0xFF) * keep + ((pushTarget ushr 16) and 0xFF) * wPush) / 100).coerceIn(0, 255)
                            val ng = ((((cur ushr 8) and 0xFF) * keep + ((pushTarget ushr 8) and 0xFF) * wPush) / 100).coerceIn(0, 255)
                            val nb = (((cur and 0xFF) * keep + (pushTarget and 0xFF) * wPush) / 100).coerceIn(0, 255)
                            cur = (ca shl 24) or (nr shl 16) or (ng shl 8) or nb
                        }
                    }

                    // Directional tangential anti-stair-step refinement
                    val lNW = lumaBuf[prevRow + x - 1]
                    val lN = lumaBuf[prevRow + x]
                    val lNE = lumaBuf[prevRow + x + 1]
                    val lW = lumaBuf[row + x - 1]
                    val lE = lumaBuf[row + x + 1]
                    val lSW = lumaBuf[nextRow + x - 1]
                    val lS = lumaBuf[nextRow + x]
                    val lSE = lumaBuf[nextRow + x + 1]

                    val minN = min(min(lNW, lNE), min(lSW, lSE)).coerceAtMost(min(min(lN, lS), min(lW, lE)))
                    val maxN = max(max(lNW, lNE), max(lSW, lSE)).coerceAtLeast(max(max(lN, lS), max(lW, lE)))
                    if (maxN - minN >= 28) {
                        val dH = abs(lW - lE)
                        val dV = abs(lN - lS)
                        val dDiag1 = abs(lNW - lSE)
                        val dDiag2 = abs(lNE - lSW)
                        val minGrad = min(min(dH, dV), min(dDiag1, dDiag2))
                        val maxGrad = max(max(dH, dV), max(dDiag1, dDiag2))
                        if (maxGrad >= minGrad * 2 + 16) {
                            val (pA, pB, lA, lB) = when (minGrad) {
                                dDiag1 -> QuadPixel(pixels[prevRow + x - 1], pixels[nextRow + x + 1], lNW, lSE)
                                dDiag2 -> QuadPixel(pixels[prevRow + x + 1], pixels[nextRow + x - 1], lNE, lSW)
                                dH -> QuadPixel(pixels[row + x - 1], pixels[row + x + 1], lW, lE)
                                else -> QuadPixel(pixels[prevRow + x], pixels[nextRow + x], lN, lS)
                            }
                            val avgTangent = (lA + lB) shr 1
                            if (abs(lumaBuf[cIdx] - avgTangent) >= 6) {
                                val ca = (cur ushr 24) and 0xFF
                                val cr = (cur ushr 16) and 0xFF
                                val cg = (cur ushr 8) and 0xFF
                                val cb = cur and 0xFF
                                val tr = (((pA ushr 16) and 0xFF) + ((pB ushr 16) and 0xFF)) shr 1
                                val tg = (((pA ushr 8) and 0xFF) + ((pB ushr 8) and 0xFF)) shr 1
                                val tb = ((pA and 0xFF) + (pB and 0xFF)) shr 1
                                val keepPct = 100 - tangentPct
                                val nr = ((cr * keepPct + tr * tangentPct) / 100).coerceIn(0, 255)
                                val ng = ((cg * keepPct + tg * tangentPct) / 100).coerceIn(0, 255)
                                val nb = ((cb * keepPct + tb * tangentPct) / 100).coerceIn(0, 255)
                                cur = (ca shl 24) or (nr shl 16) or (ng shl 8) or nb
                            }
                        }
                    }
                    out[cIdx] = cur
                }
            }
        }
        return out
    }

    /**
     * Stage 3: Luminance-guided Unsharp Mask & Ink/Contrast refinement.
     * Enhances micro-contrast on edges without color fringing or noise amplification.
     */
    internal fun reconstructDetails(
        pixels: IntArray,
        width: Int,
        height: Int,
        preset: EnhancementPreset,
        sharpenBoost: Float
    ): IntArray {
        if (width < 3 || height < 3) return pixels.copyOf()
        val total = width * height
        val lumaArr = IntArray(total)
        runParallelRows(startY = 0, endY = height, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                for (x in 0 until width) {
                    lumaArr[row + x] = luma(pixels[row + x])
                }
            }
        }

        // Separable 3-tap Gaussian blur [1, 2, 1] / 4 on luminance only
        val blurH = IntArray(total)
        runParallelRows(startY = 0, endY = height, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                blurH[row] = (lumaArr[row] * 3 + lumaArr[row + 1]) shr 2
                for (x in 1 until width - 1) {
                    val idx = row + x
                    blurH[idx] = (lumaArr[idx - 1] + (lumaArr[idx] shl 1) + lumaArr[idx + 1]) shr 2
                }
                val last = row + width - 1
                blurH[last] = (lumaArr[last - 1] + lumaArr[last] * 3) shr 2
            }
        }

        val blurV = IntArray(total)
        for (x in 0 until width) {
            blurV[x] = (blurH[x] * 3 + blurH[x + width]) shr 2
        }
        runParallelRows(startY = 1, endY = height - 1, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                val prev = row - width
                val next = row + width
                for (x in 0 until width) {
                    blurV[row + x] = (blurH[prev + x] + (blurH[row + x] shl 1) + blurH[next + x]) shr 2
                }
            }
        }
        val lastRow = (height - 1) * width
        for (x in 0 until width) {
            blurV[lastRow + x] = (blurH[lastRow - width + x] + blurH[lastRow + x] * 3) shr 2
        }

        val baseAmount = when (preset) {
            EnhancementPreset.MANGA_LINEART -> 0.85f
            EnhancementPreset.WEBTOON_COLOR -> 0.65f
            EnhancementPreset.PHOTO_DETAIL -> 0.55f
        } * sharpenBoost.coerceIn(0.2f, 2.0f)

        val coringThreshold = when (preset) {
            EnhancementPreset.MANGA_LINEART -> 4
            EnhancementPreset.WEBTOON_COLOR -> 5
            EnhancementPreset.PHOTO_DETAIL -> 7
        }

        val out = IntArray(total)
        runParallelRows(startY = 0, endY = height, totalPixels = total) { yFrom, yTo ->
            for (y in yFrom until yTo) {
                val row = y * width
                for (x in 0 until width) {
                    val i = row + x
                    val c = pixels[i]
                    val a = (c ushr 24) and 0xFF
                    var r = (c ushr 16) and 0xFF
                    var g = (c ushr 8) and 0xFF
                    var b = c and 0xFF

                    val yVal = lumaArr[i]
                    val diff = yVal - blurV[i]
                    val absDiff = abs(diff)

                    if (absDiff > coringThreshold) {
                        val weight = if (absDiff > 42) baseAmount * 0.65f else baseAmount
                        val delta = ((diff - if (diff > 0) coringThreshold else -coringThreshold) * weight).roundToInt()
                            .coerceIn(-48, 48)
                        r = (r + delta).coerceIn(0, 255)
                        g = (g + delta).coerceIn(0, 255)
                        b = (b + delta).coerceIn(0, 255)
                    }

                    if (preset == EnhancementPreset.MANGA_LINEART) {
                        val lumNow = (r * 77 + g * 150 + b * 29) ushr 8
                        val maxCh = max(r, max(g, b))
                        val minCh = min(r, min(g, b))
                        val isNearGray = (maxCh - minCh) <= 18
                        if (isNearGray) {
                            if (lumNow >= 243) {
                                val lift = ((lumNow - 242) * 2).coerceAtMost(255 - lumNow)
                                r = (r + lift).coerceAtMost(255)
                                g = (g + lift).coerceAtMost(255)
                                b = (b + lift).coerceAtMost(255)
                            } else if (lumNow <= 32) {
                                val sink = ((33 - lumNow) / 3).coerceAtMost(lumNow)
                                r = (r - sink).coerceAtLeast(0)
                                g = (g - sink).coerceAtLeast(0)
                                b = (b - sink).coerceAtLeast(0)
                            }
                        }
                    }

                    out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return out
    }

    private fun runParallelRows(
        startY: Int,
        endY: Int,
        totalPixels: Int,
        block: (yFrom: Int, yTo: Int) -> Unit
    ) {
        val count = endY - startY
        if (count <= 0) return
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(1, 6)
        if (workers <= 1 || totalPixels < 90_000 || count < workers * 4) {
            block(startY, endY)
            return
        }
        val chunk = (count + workers - 1) / workers
        val tasks = mutableListOf<Callable<Unit>>()
        var y = startY
        while (y < endY) {
            val from = y
            val to = min(endY, y + chunk)
            tasks.add(Callable { block(from, to) })
            y = to
        }
        ForkJoinPool.commonPool().invokeAll(tasks)
    }

    private data class QuadPixel(
        val pA: Int,
        val pB: Int,
        val lA: Int,
        val lB: Int
    )

    private class TapTable(
        val indices: IntArray,
        val weights: IntArray
    )

    private fun buildLanczos3Taps(srcLen: Int, dstLen: Int): TapTable {
        val indices = IntArray(dstLen * 6)
        val weights = IntArray(dstLen * 6)
        val scale = srcLen.toDouble() / dstLen.toDouble()
        val raw = DoubleArray(6)

        for (d in 0 until dstLen) {
            val center = (d + 0.5) * scale - 0.5
            val start = floor(center).toInt() - 2
            var sum = 0.0
            for (t in 0 until 6) {
                val s = (start + t).coerceIn(0, srcLen - 1)
                indices[d * 6 + t] = s
                val w = lanczos3Kernel(center - (start + t))
                raw[t] = w
                sum += w
            }
            val base = d * 6
            if (abs(sum) < 1e-8) {
                weights[base + 2] = 1024
            } else {
                var intSum = 0
                for (t in 0 until 6) {
                    val q = ((raw[t] / sum) * 1024.0).roundToInt()
                    weights[base + t] = q
                    intSum += q
                }
                // Keep exact sum == 1024 so uniform colors never drift
                weights[base + 2] += (1024 - intSum)
            }
        }
        return TapTable(indices, weights)
    }

    private fun lanczos3Kernel(x: Double): Double {
        val ax = abs(x)
        if (ax < 1e-6) return 1.0
        if (ax >= 3.0) return 0.0
        val pix = PI * ax
        val pix3 = pix / 3.0
        return (sin(pix) / pix) * (sin(pix3) / pix3)
    }

    private fun luma(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }
}
