package com.example.data.web

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.example.data.parser.FileParserService
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class NeuralEnhancementOutput(
    val bitmap: Bitmap,
    val usedNeuralOnnx: Boolean,
    val engineLabel: String
)

/**
 * Real on-device AI Super-Resolution engine powered by ONNX Runtime and the
 * pre-trained Real-ESRGAN SRVGGNetCompact (`realesr-general-x4v3.onnx`) neural network.
 *
 * Uses memory-safe overlapping tiled inference so arbitrary manga/photo resolutions
 * can be restored & upscaled cleanly without OOM or visible tile seams.
 */
object BiggerPicsNeuralEngine {

    private const val MODEL_ASSET_NAME = "realesr-general-x4v3.onnx"
    private const val MODEL_SCALE = 4
    private const val TILE_PAD = 12

    private val sessionLock = Any()
    @Volatile
    private var cachedEnv: OrtEnvironment? = null
    @Volatile
    private var cachedSession: OrtSession? = null
    @Volatile
    private var cachedInputName: String = "input"
    @Volatile
    private var onnxUnavailable: Boolean = false

    fun isModelAssetAvailable(context: Context): Boolean = runCatching {
        context.assets.open(MODEL_ASSET_NAME).use { true }
    }.getOrDefault(false)

    private fun getOrCreateSession(context: Context): Pair<OrtEnvironment, OrtSession>? {
        if (onnxUnavailable) return null
        cachedSession?.let { sess ->
            cachedEnv?.let { env -> return env to sess }
        }
        return synchronized(sessionLock) {
            if (onnxUnavailable) return@synchronized null
            cachedSession?.let { sess ->
                cachedEnv?.let { env -> return@synchronized env to sess }
            }
            runCatching {
                val modelDir = File(context.cacheDir, "kuro_models").apply { mkdirs() }
                val modelFile = File(modelDir, MODEL_ASSET_NAME)
                if (!modelFile.exists() || modelFile.length() < 100_000L) {
                    val tmp = File(modelDir, "$MODEL_ASSET_NAME.tmp")
                    context.assets.open(MODEL_ASSET_NAME).use { inp ->
                        FileOutputStream(tmp).use { out -> inp.copyTo(out) }
                    }
                    if (modelFile.exists()) modelFile.delete()
                    if (!tmp.renameTo(modelFile)) {
                        tmp.copyTo(modelFile, overwrite = true)
                        tmp.delete()
                    }
                }

                val env = OrtEnvironment.getEnvironment()
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads)
                    setInterOpNumThreads(1)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                val session = env.createSession(modelFile.absolutePath, opts)
                cachedInputName = session.inputNames.firstOrNull() ?: "input"
                cachedEnv = env
                cachedSession = session
                env to session
            }.onFailure {
                onnxUnavailable = true
            }.getOrNull()
        }
    }

    suspend fun enhanceBitmapNeural(
        context: Context,
        src: Bitmap,
        config: BiggerPicsConfig,
        maxDimension: Int = 3840,
        maxPixels: Long = 14_000_000L,
        onTileProgress: ((Float) -> Unit)? = null
    ): NeuralEnhancementOutput {
        val softwareSrc = if (src.config != Bitmap.Config.ARGB_8888 ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE)
        ) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }

        val srcW = softwareSrc.width.coerceAtLeast(1)
        val srcH = softwareSrc.height.coerceAtLeast(1)
        val srcPixels = IntArray(srcW * srcH)
        softwareSrc.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
        if (softwareSrc !== src && !softwareSrc.isRecycled) {
            softwareSrc.recycle()
        }

        val (dstW, dstH) = BiggerPicsPixelCore.computeSafeOutputDimensions(
            srcWidth = srcW,
            srcHeight = srcH,
            requestedScale = config.scale.factor,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )

        val runtimePair = getOrCreateSession(context)
        if (runtimePair != null) {
            val neuralPixels = runCatching {
                runTiledRealEsrgan(
                    env = runtimePair.first,
                    session = runtimePair.second,
                    inputName = cachedInputName,
                    srcPixels = srcPixels,
                    srcW = srcW,
                    srcH = srcH,
                    dstW = dstW,
                    dstH = dstH,
                    config = config,
                    lowRam = FileParserService.isLowRamDevice(context),
                    onTileProgress = onTileProgress
                )
            }.getOrNull()

            if (neuralPixels != null) {
                val outBmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
                outBmp.setPixels(neuralPixels, 0, dstW, 0, 0, dstW, dstH)
                return NeuralEnhancementOutput(
                    bitmap = outBmp,
                    usedNeuralOnnx = true,
                    engineLabel = "Real-ESRGAN IA Neural (${config.scale.labelEs})"
                )
            }
        }

        // Pure-Kotlin structural fallback (only when ONNX native runtime is unavailable, e.g. x86 JVM tests)
        val fallback = BiggerPicsPixelCore.enhanceArgb(
            srcPixels = srcPixels,
            srcWidth = srcW,
            srcHeight = srcH,
            config = config,
            maxDimension = maxDimension,
            maxPixels = maxPixels
        )
        val outBmp = Bitmap.createBitmap(fallback.width, fallback.height, Bitmap.Config.ARGB_8888)
        outBmp.setPixels(fallback.pixels, 0, fallback.width, 0, 0, fallback.width, fallback.height)
        return NeuralEnhancementOutput(
            bitmap = outBmp,
            usedNeuralOnnx = false,
            engineLabel = "Super-resolución adaptativa (${config.scale.labelEs})"
        )
    }

    private suspend fun runTiledRealEsrgan(
        env: OrtEnvironment,
        session: OrtSession,
        inputName: String,
        srcPixels: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
        config: BiggerPicsConfig,
        lowRam: Boolean,
        onTileProgress: ((Float) -> Unit)?
    ): IntArray {
        val workingInput = if (config.denoise == DenoiseStrength.STRONG) {
            applyMildPreDeblock(srcPixels, srcW, srcH)
        } else {
            srcPixels
        }

        val tileSize = if (lowRam) 96 else 128
        val tilesX = ceil(srcW.toDouble() / tileSize).toInt().coerceAtLeast(1)
        val tilesY = ceil(srcH.toDouble() / tileSize).toInt().coerceAtLeast(1)
        val totalTiles = tilesX * tilesY
        var doneTiles = 0

        val dstPixels = IntArray(dstW * dstH)
        val inv255 = 1f / 255f
        val exactScaleX = dstW.toDouble() / (srcW.toDouble() * MODEL_SCALE)
        val exactScaleY = dstH.toDouble() / (srcH.toDouble() * MODEL_SCALE)
        val isExact4x = dstW == srcW * 4 && dstH == srcH * 4
        val isExact2x = dstW == srcW * 2 && dstH == srcH * 2
        val isExact1x = dstW == srcW && dstH == srcH

        for (ty in 0 until tilesY) {
            for (tx in 0 until tilesX) {
                currentCoroutineContext().ensureActive()

                val x0 = tx * tileSize
                val y0 = ty * tileSize
                val x1 = min(x0 + tileSize, srcW)
                val y1 = min(y0 + tileSize, srcH)

                val padLeft = min(TILE_PAD, x0)
                val padTop = min(TILE_PAD, y0)
                val padRight = min(TILE_PAD, srcW - x1)
                val padBottom = min(TILE_PAD, srcH - y1)

                val inX0 = x0 - padLeft
                val inY0 = y0 - padTop
                val inW = (x1 - x0) + padLeft + padRight
                val inH = (y1 - y0) + padTop + padBottom
                val planeSize = inW * inH

                val inputData = FloatArray(3 * planeSize)
                for (py in 0 until inH) {
                    val srcRow = (inY0 + py) * srcW
                    val dstRow = py * inW
                    for (px in 0 until inW) {
                        val argb = workingInput[srcRow + inX0 + px]
                        val idx = dstRow + px
                        inputData[idx] = ((argb ushr 16) and 0xFF) * inv255
                        inputData[planeSize + idx] = ((argb ushr 8) and 0xFF) * inv255
                        inputData[2 * planeSize + idx] = (argb and 0xFF) * inv255
                    }
                }

                val shape = longArrayOf(1L, 3L, inH.toLong(), inW.toLong())
                val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(inputData), shape)
                val outW = inW * MODEL_SCALE
                val outH = inH * MODEL_SCALE
                val outPlane = outW * outH
                val rawOut = FloatArray(3 * outPlane)

                tensor.use { inTensor ->
                    session.run(mapOf(inputName to inTensor)).use { result ->
                        val outTensor = result[0] as OnnxTensor
                        outTensor.floatBuffer.get(rawOut)
                    }
                }

                val validOutX0 = padLeft * MODEL_SCALE
                val validOutY0 = padTop * MODEL_SCALE
                val validOutW = (x1 - x0) * MODEL_SCALE
                val validOutH = (y1 - y0) * MODEL_SCALE

                when {
                    isExact4x -> {
                        val baseDstX = x0 * 4
                        val baseDstY = y0 * 4
                        for (oy in 0 until validOutH) {
                            val srcY = validOutY0 + oy
                            val srcRow = srcY * outW
                            val dstRow = (baseDstY + oy) * dstW
                            for (ox in 0 until validOutW) {
                                val idx = srcRow + validOutX0 + ox
                                val r = (rawOut[idx] * 255f).roundToInt().coerceIn(0, 255)
                                val g = (rawOut[outPlane + idx] * 255f).roundToInt().coerceIn(0, 255)
                                val b = (rawOut[2 * outPlane + idx] * 255f).roundToInt().coerceIn(0, 255)
                                dstPixels[dstRow + baseDstX + ox] =
                                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }

                    isExact2x -> {
                        val baseDstX = x0 * 2
                        val baseDstY = y0 * 2
                        val tileDstW = (x1 - x0) * 2
                        val tileDstH = (y1 - y0) * 2
                        for (dy in 0 until tileDstH) {
                            val sy0 = validOutY0 + dy * 2
                            val sy1 = sy0 + 1
                            val dstRow = (baseDstY + dy) * dstW
                            for (dx in 0 until tileDstW) {
                                val sx0 = validOutX0 + dx * 2
                                val sx1 = sx0 + 1
                                val i00 = sy0 * outW + sx0
                                val i01 = sy0 * outW + sx1
                                val i10 = sy1 * outW + sx0
                                val i11 = sy1 * outW + sx1
                                val r = (((rawOut[i00] + rawOut[i01] + rawOut[i10] + rawOut[i11]) * 0.25f) * 255f)
                                    .roundToInt().coerceIn(0, 255)
                                val g = (((rawOut[outPlane + i00] + rawOut[outPlane + i01] + rawOut[outPlane + i10] + rawOut[outPlane + i11]) * 0.25f) * 255f)
                                    .roundToInt().coerceIn(0, 255)
                                val b = (((rawOut[2 * outPlane + i00] + rawOut[2 * outPlane + i01] + rawOut[2 * outPlane + i10] + rawOut[2 * outPlane + i11]) * 0.25f) * 255f)
                                    .roundToInt().coerceIn(0, 255)
                                dstPixels[dstRow + baseDstX + dx] =
                                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }

                    isExact1x -> {
                        val tileDstW = x1 - x0
                        val tileDstH = y1 - y0
                        for (dy in 0 until tileDstH) {
                            val syBase = validOutY0 + dy * 4
                            val dstRow = (y0 + dy) * dstW
                            for (dx in 0 until tileDstW) {
                                val sxBase = validOutX0 + dx * 4
                                var rSum = 0f
                                var gSum = 0f
                                var bSum = 0f
                                for (ky in 0 until 4) {
                                    val rowOff = (syBase + ky) * outW + sxBase
                                    for (kx in 0 until 4) {
                                        val idx = rowOff + kx
                                        rSum += rawOut[idx]
                                        gSum += rawOut[outPlane + idx]
                                        bSum += rawOut[2 * outPlane + idx]
                                    }
                                }
                                val r = ((rSum / 16f) * 255f).roundToInt().coerceIn(0, 255)
                                val g = ((gSum / 16f) * 255f).roundToInt().coerceIn(0, 255)
                                val b = ((bSum / 16f) * 255f).roundToInt().coerceIn(0, 255)
                                dstPixels[dstRow + x0 + dx] =
                                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }

                    else -> {
                        // General capped resolution: area-resample the clean 4x neural tile onto dstPixels
                        val globalOutX0 = x0 * MODEL_SCALE
                        val globalOutY0 = y0 * MODEL_SCALE
                        val globalOutX1 = x1 * MODEL_SCALE
                        val globalOutY1 = y1 * MODEL_SCALE
                        val dstXStart = (globalOutX0 * exactScaleX).toInt().coerceIn(0, dstW)
                        val dstXEnd = ceil(globalOutX1 * exactScaleX).toInt().coerceIn(dstXStart, dstW)
                        val dstYStart = (globalOutY0 * exactScaleY).toInt().coerceIn(0, dstH)
                        val dstYEnd = ceil(globalOutY1 * exactScaleY).toInt().coerceIn(dstYStart, dstH)

                        val invScaleX = 1.0 / exactScaleX
                        val invScaleY = 1.0 / exactScaleY
                        for (dy in dstYStart until dstYEnd) {
                            val fy0 = max(globalOutY0.toDouble(), dy * invScaleY)
                            val fy1 = min(globalOutY1.toDouble(), (dy + 1) * invScaleY)
                            val sy0 = fy0.toInt().coerceIn(globalOutY0, globalOutY1 - 1)
                            val sy1 = ceil(fy1).toInt().coerceIn(sy0 + 1, globalOutY1)
                            val dstRow = dy * dstW
                            for (dx in dstXStart until dstXEnd) {
                                val fx0 = max(globalOutX0.toDouble(), dx * invScaleX)
                                val fx1 = min(globalOutX1.toDouble(), (dx + 1) * invScaleX)
                                val sx0 = fx0.toInt().coerceIn(globalOutX0, globalOutX1 - 1)
                                val sx1 = ceil(fx1).toInt().coerceIn(sx0 + 1, globalOutX1)

                                var rSum = 0f
                                var gSum = 0f
                                var bSum = 0f
                                var count = 0
                                for (gy in sy0 until sy1) {
                                    val localY = validOutY0 + (gy - globalOutY0)
                                    val rowOff = localY * outW
                                    for (gx in sx0 until sx1) {
                                        val localX = validOutX0 + (gx - globalOutX0)
                                        val idx = rowOff + localX
                                        rSum += rawOut[idx]
                                        gSum += rawOut[outPlane + idx]
                                        bSum += rawOut[2 * outPlane + idx]
                                        count++
                                    }
                                }
                                val invCount = 1f / count.coerceAtLeast(1)
                                val r = ((rSum * invCount) * 255f).roundToInt().coerceIn(0, 255)
                                val g = ((gSum * invCount) * 255f).roundToInt().coerceIn(0, 255)
                                val b = ((bSum * invCount) * 255f).roundToInt().coerceIn(0, 255)
                                dstPixels[dstRow + dx] =
                                    (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                            }
                        }
                    }
                }

                doneTiles++
                onTileProgress?.invoke(doneTiles.toFloat() / totalTiles.toFloat())
            }
        }

        // Preset-specific neural finishing (preserving neural output without synthetic sharpening halos)
        when (config.preset) {
            EnhancementPreset.MANGA_LINEART -> {
                for (i in dstPixels.indices) {
                    val p = dstPixels[i]
                    val r = (p ushr 16) and 0xFF
                    val g = (p ushr 8) and 0xFF
                    val b = p and 0xFF
                    val luma = (77 * r + 150 * g + 29 * b) shr 8
                    val maxCh = max(r, max(g, b))
                    val minCh = min(r, min(g, b))
                    if (luma >= 242 && (maxCh - minCh) < 16) {
                        dstPixels[i] = 0xFFFFFFFF.toInt()
                    } else if (luma <= 24 && (maxCh - minCh) < 16) {
                        dstPixels[i] = (0xFF shl 24) or ((r * 3 / 4) shl 16) or ((g * 3 / 4) shl 8) or (b * 3 / 4)
                    }
                }
            }
            EnhancementPreset.WEBTOON_COLOR, EnhancementPreset.PHOTO_DETAIL -> Unit
        }

        return dstPixels
    }

    private fun applyMildPreDeblock(src: IntArray, w: Int, h: Int): IntArray {
        val out = src.copyOf()
        if (w < 3 || h < 3) return out
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val cR = (c ushr 16) and 0xFF
                val cG = (c ushr 8) and 0xFF
                val cB = c and 0xFF
                var sumR = cR * 2f
                var sumG = cG * 2f
                var sumB = cB * 2f
                var wSum = 2f
                val neighbors = intArrayOf(
                    src[row + x - 1],
                    src[row + x + 1],
                    src[row - w + x],
                    src[row + w + x]
                )
                for (nb in neighbors) {
                    val nr = (nb ushr 16) and 0xFF
                    val ng = (nb ushr 8) and 0xFF
                    val nbB = nb and 0xFF
                    val diff = kotlin.math.abs(nr - cR) + kotlin.math.abs(ng - cG) + kotlin.math.abs(nbB - cB)
                    if (diff < 36) {
                        val wt = 1f - (diff / 36f)
                        sumR += nr * wt
                        sumG += ng * wt
                        sumB += nbB * wt
                        wSum += wt
                    }
                }
                val r = (sumR / wSum).roundToInt().coerceIn(0, 255)
                val g = (sumG / wSum).roundToInt().coerceIn(0, 255)
                val b = (sumB / wSum).roundToInt().coerceIn(0, 255)
                out[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}
