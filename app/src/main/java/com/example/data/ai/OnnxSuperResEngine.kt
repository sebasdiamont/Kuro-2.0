package com.example.data.ai

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.example.data.parser.FileParserService
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class OnnxModelCompatibilityReport(
    val inputName: String,
    val outputName: String,
    val isNchw: Boolean,
    val providerLabel: String
)

data class OnnxAiUpscaleResult(
    val bitmap: Bitmap,
    val modelSpec: LocalAiModelSpec,
    val activeProvider: String,
    val tilesProcessed: Int,
    val preFitInputWidth: Int,
    val preFitInputHeight: Int,
    val durationMs: Long
)

object OnnxSuperResEngine {

    private data class LoadedSessionHandle(
        val modelId: String,
        val fileLength: Long,
        val lastModified: Long,
        val session: OrtSession,
        val compat: OnnxModelCompatibilityReport
    )

    private val sessionLock = Any()
    @Volatile
    private var cachedHandle: LoadedSessionHandle? = null
    private val providerLabelsByModelId = ConcurrentHashMap<String, String>()

    fun cachedProviderFor(modelId: String): String? = providerLabelsByModelId[modelId]

    fun releaseModelSessionIfLoaded(modelId: String? = null) {
        synchronized(sessionLock) {
            val cur = cachedHandle ?: return
            if (modelId == null || cur.modelId == modelId) {
                runCatching { cur.session.close() }
                cachedHandle = null
            }
        }
    }

    fun verifyModelCompatibility(
        context: Context,
        spec: LocalAiModelSpec,
        modelFile: File
    ): OnnxModelCompatibilityReport {
        val loaded = getOrCreateSession(context, spec, modelFile)
        return loaded.compat
    }

    private fun getOrCreateSession(
        context: Context,
        spec: LocalAiModelSpec,
        modelFile: File
    ): LoadedSessionHandle {
        require(modelFile.exists() && modelFile.length() == spec.expectedBytes) {
            "El modelo ${spec.displayName} no está descargado o está incompleto. Descárgalo antes de mejorar."
        }
        synchronized(sessionLock) {
            val cur = cachedHandle
            if (cur != null &&
                cur.modelId == spec.id &&
                cur.fileLength == modelFile.length() &&
                cur.lastModified == modelFile.lastModified()
            ) {
                return cur
            }
            if (cur != null) {
                runCatching { cur.session.close() }
                cachedHandle = null
            }

            val env = OrtEnvironment.getEnvironment()
            val lowRam = FileParserService.isLowRamDevice(context)
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, if (lowRam) 2 else 4)

            val (session, providerLabel) = createOrtSessionSafely(
                env = env,
                modelPath = modelFile.absolutePath,
                threads = threads,
                allowNnapi = !lowRam && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            )

            val compat = inspectSessionContract(session, spec, providerLabel)
            providerLabelsByModelId[spec.id] = providerLabel
            val handle = LoadedSessionHandle(
                modelId = spec.id,
                fileLength = modelFile.length(),
                lastModified = modelFile.lastModified(),
                session = session,
                compat = compat
            )
            cachedHandle = handle
            return handle
        }
    }

    private fun createOrtSessionSafely(
        env: OrtEnvironment,
        modelPath: String,
        threads: Int,
        allowNnapi: Boolean
    ): Pair<OrtSession, String> {
        if (allowNnapi) {
            val nnapiAttempt = runCatching {
                val opts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(threads)
                    setInterOpNumThreads(1)
                    addNnapi()
                }
                env.createSession(modelPath, opts)
            }.getOrNull()
            if (nnapiAttempt != null) {
                return nnapiAttempt to "NNAPI / NPU (Android)"
            }
        }

        val cpuOpts = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            runCatching { addConfigEntry("session.intra_op.allow_spinning", "1") }
        }
        return env.createSession(modelPath, cpuOpts) to "CPU Optimizado (ONNX XNNPACK · $threads hilos)"
    }

    private fun inspectSessionContract(
        session: OrtSession,
        spec: LocalAiModelSpec,
        providerLabel: String
    ): OnnxModelCompatibilityReport {
        val inputEntry = session.inputInfo.entries.firstOrNull()
            ?: throw IllegalStateException("El modelo ${spec.displayName} no declara tensor de entrada.")
        val outputEntry = session.outputInfo.entries.firstOrNull()
            ?: throw IllegalStateException("El modelo ${spec.displayName} no declara tensor de salida.")

        val inInfo = inputEntry.value.info as? TensorInfo
            ?: throw IllegalStateException("La entrada del modelo ${spec.displayName} no es un tensor.")
        val outInfo = outputEntry.value.info as? TensorInfo
            ?: throw IllegalStateException("La salida del modelo ${spec.displayName} no es un tensor.")

        if (inInfo.type != OnnxJavaType.FLOAT || outInfo.type != OnnxJavaType.FLOAT) {
            throw IllegalStateException(
                "Tipo de tensor incompatible (${inInfo.type} -> ${outInfo.type}); se requiere FLOAT32."
            )
        }
        val shape = inInfo.shape
        if (shape.size != 4) {
            throw IllegalStateException("Se esperaba un tensor 4D de imagen, pero el modelo usa rango ${shape.size}.")
        }
        val isNchw = when {
            shape[1] == 3L -> true
            shape[3] == 3L -> false
            else -> throw IllegalStateException("Canales de entrada incompatibles: ${shape.joinToString("x")}")
        }
        return OnnxModelCompatibilityReport(
            inputName = inputEntry.key,
            outputName = outputEntry.key,
            isNchw = isNchw,
            providerLabel = providerLabel
        )
    }

    /**
     * Runs genuine local tiled ONNX neural super-resolution on [src].
     * Never delegates to classical sharpening/bicubic filters.
     */
    suspend fun upscaleBitmapWithAi(
        context: Context,
        src: Bitmap,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        maxOutputDimension: Int,
        maxOutputPixels: Long,
        onTileProgress: (doneTiles: Int, totalTiles: Int, activeProvider: String) -> Unit = { _, _, _ -> }
    ): OnnxAiUpscaleResult {
        val startMs = System.currentTimeMillis()
        currentCoroutineContext().ensureActive()

        val modelFile = LocalAiModelManager.getModelFile(context, modelSpec)
        if (!modelFile.exists() || modelFile.length() != modelSpec.expectedBytes) {
            throw IllegalStateException(
                "Descarga el modelo local \"${modelSpec.displayName}\" (${modelSpec.approximateSizeMb}) antes de ejecutar Mejorar con IA."
            )
        }
        val marker = File(LocalAiModelManager.getModelsDir(context), "${modelSpec.fileName}.sha256")
        if (!marker.exists() && !LocalAiModelManager.verifyFileSha256(modelFile, modelSpec.sha256)) {
            throw IllegalStateException(
                "El modelo \"${modelSpec.displayName}\" falló la verificación SHA-256. Elimínalo y vuelve a descargarlo."
            )
        }
        if (!marker.exists()) {
            runCatching { marker.writeText(modelSpec.sha256) }
        }

        val handle = getOrCreateSession(context, modelSpec, modelFile)
        val compat = handle.compat
        val env = OrtEnvironment.getEnvironment()

        val srcW = src.width.coerceAtLeast(1)
        val srcH = src.height.coerceAtLeast(1)
        val requestedFactor = outputScale.factor
        val (fitW, fitH) = TiledInferencePlanner.computePreInferenceFitDimensions(
            srcWidth = srcW,
            srcHeight = srcH,
            requestedOutputScale = requestedFactor,
            maxOutputDimension = maxOutputDimension,
            maxOutputPixels = maxOutputPixels
        )

        val workingSrc: Bitmap = if (fitW != srcW || fitH != srcH) {
            Bitmap.createScaledBitmap(src, fitW, fitH, true)
        } else if (src.config == Bitmap.Config.ARGB_8888) {
            src
        } else {
            src.copy(Bitmap.Config.ARGB_8888, false)
        }

        val recycleWorkingSrc = workingSrc !== src
        try {
            val effectiveTileMode = if (fitW * fitH > 1_800_000 && tileMode == AiTileQualityMode.HIGH) {
                AiTileQualityMode.BALANCED
            } else {
                tileMode
            }
            val tiles = TiledInferencePlanner.planTiles(
                imageWidth = workingSrc.width,
                imageHeight = workingSrc.height,
                tileSize = effectiveTileMode.tileSize,
                overlap = effectiveTileMode.overlap
            )

            val nativeScale = modelSpec.nativeScaleFactor.coerceAtLeast(2)
            val finalScale = outputScale.factor.coerceIn(2, nativeScale)
            val supersampleDivisor = if (finalScale < nativeScale && nativeScale % finalScale == 0) {
                nativeScale / finalScale
            } else 1

            val outW = workingSrc.width * finalScale
            val outH = workingSrc.height * finalScale
            val accumSize = outW * outH

            val accumR = FloatArray(accumSize)
            val accumG = FloatArray(accumSize)
            val accumB = FloatArray(accumSize)
            val accumWeight = FloatArray(accumSize)

            val overlapOut = effectiveTileMode.overlap * finalScale
            val srcPixelsBuffer = IntArray(effectiveTileMode.tileSize * effectiveTileMode.tileSize)

            for (tile in tiles) {
                currentCoroutineContext().ensureActive()
                onTileProgress(tile.index, tile.totalTiles, compat.providerLabel)

                val tw = tile.width
                val th = tile.height
                val pixelCount = tw * th
                workingSrc.getPixels(srcPixelsBuffer, 0, tw, tile.srcX, tile.srcY, tw, th)

                val inputData = FloatArray(pixelCount * 3)
                if (compat.isNchw) {
                    val gOffset = pixelCount
                    val bOffset = pixelCount * 2
                    for (i in 0 until pixelCount) {
                        val px = srcPixelsBuffer[i]
                        inputData[i] = ((px ushr 16) and 0xFF) / 255f
                        inputData[gOffset + i] = ((px ushr 8) and 0xFF) / 255f
                        inputData[bOffset + i] = (px and 0xFF) / 255f
                    }
                } else {
                    var j = 0
                    for (i in 0 until pixelCount) {
                        val px = srcPixelsBuffer[i]
                        inputData[j++] = ((px ushr 16) and 0xFF) / 255f
                        inputData[j++] = ((px ushr 8) and 0xFF) / 255f
                        inputData[j++] = (px and 0xFF) / 255f
                    }
                }

                val shape = if (compat.isNchw) {
                    longArrayOf(1L, 3L, th.toLong(), tw.toLong())
                } else {
                    longArrayOf(1L, th.toLong(), tw.toLong(), 3L)
                }

                OnnxTensor.createTensor(env, FloatBuffer.wrap(inputData), shape).use { inputTensor ->
                    currentCoroutineContext().ensureActive()
                    handle.session.run(mapOf(compat.inputName to inputTensor)).use { result ->
                        val outTensor = result[0] as? OnnxTensor
                            ?: throw IllegalStateException("La red neuronal no devolvió un tensor de imagen válido.")
                        val outInfo = outTensor.info as TensorInfo
                        val outShape = outInfo.shape
                        val rawH = (if (compat.isNchw) outShape[2] else outShape[1]).toInt()
                        val rawW = (if (compat.isNchw) outShape[3] else outShape[2]).toInt()
                        val rawChannelStride = rawW * rawH
                        val rawFloatBuf = outTensor.floatBuffer

                        val tileOutW = tw * finalScale
                        val tileOutH = th * finalScale
                        val dstStartX = tile.srcX * finalScale
                        val dstStartY = tile.srcY * finalScale

                        for (ly in 0 until tileOutH) {
                            val dy = dstStartY + ly
                            if (dy >= outH) continue
                            val rowBase = dy * outW
                            for (lx in 0 until tileOutW) {
                                val dx = dstStartX + lx
                                if (dx >= outW) continue

                                val rVal: Float
                                val gVal: Float
                                val bVal: Float
                                if (supersampleDivisor == 1) {
                                    val srcIdx = ly * rawW + lx
                                    if (compat.isNchw) {
                                        rVal = rawFloatBuf.get(srcIdx)
                                        gVal = rawFloatBuf.get(rawChannelStride + srcIdx)
                                        bVal = rawFloatBuf.get(rawChannelStride * 2 + srcIdx)
                                    } else {
                                        val bIdx = srcIdx * 3
                                        rVal = rawFloatBuf.get(bIdx)
                                        gVal = rawFloatBuf.get(bIdx + 1)
                                        bVal = rawFloatBuf.get(bIdx + 2)
                                    }
                                } else {
                                    // Clean box-supersampling of genuine 4x neural inference down to 2x target
                                    val ry0 = (ly * supersampleDivisor).coerceAtMost(rawH - 1)
                                    val rx0 = (lx * supersampleDivisor).coerceAtMost(rawW - 1)
                                    var sr = 0f
                                    var sg = 0f
                                    var sb = 0f
                                    var count = 0
                                    for (sy in 0 until supersampleDivisor) {
                                        val ry = (ry0 + sy).coerceAtMost(rawH - 1)
                                        val rBase = ry * rawW
                                        for (sx in 0 until supersampleDivisor) {
                                            val rx = (rx0 + sx).coerceAtMost(rawW - 1)
                                            val sIdx = rBase + rx
                                            if (compat.isNchw) {
                                                sr += rawFloatBuf.get(sIdx)
                                                sg += rawFloatBuf.get(rawChannelStride + sIdx)
                                                sb += rawFloatBuf.get(rawChannelStride * 2 + sIdx)
                                            } else {
                                                val bIdx = sIdx * 3
                                                sr += rawFloatBuf.get(bIdx)
                                                sg += rawFloatBuf.get(bIdx + 1)
                                                sb += rawFloatBuf.get(bIdx + 2)
                                            }
                                            count++
                                        }
                                    }
                                    val inv = 1f / count.coerceAtLeast(1)
                                    rVal = sr * inv
                                    gVal = sg * inv
                                    bVal = sb * inv
                                }

                                val weight = TiledInferencePlanner.computeFeatherWeight(
                                    localX = lx,
                                    localY = ly,
                                    tileOutWidth = tileOutW,
                                    tileOutHeight = tileOutH,
                                    overlapOut = overlapOut,
                                    hasLeftNeighbor = tile.hasLeftNeighbor,
                                    hasTopNeighbor = tile.hasTopNeighbor,
                                    hasRightNeighbor = tile.hasRightNeighbor,
                                    hasBottomNeighbor = tile.hasBottomNeighbor
                                )
                                val dstIdx = rowBase + dx
                                accumR[dstIdx] += rVal.coerceIn(0f, 1f) * weight
                                accumG[dstIdx] += gVal.coerceIn(0f, 1f) * weight
                                accumB[dstIdx] += bVal.coerceIn(0f, 1f) * weight
                                accumWeight[dstIdx] += weight
                            }
                        }
                    }
                }
                onTileProgress(tile.index + 1, tile.totalTiles, compat.providerLabel)
            }

            currentCoroutineContext().ensureActive()
            val outPixels = IntArray(accumSize)
            for (i in 0 until accumSize) {
                val wSum = accumWeight[i]
                if (wSum > 0f) {
                    val invW = 1f / wSum
                    val r = (accumR[i] * invW * 255f).roundToInt().coerceIn(0, 255)
                    val g = (accumG[i] * invW * 255f).roundToInt().coerceIn(0, 255)
                    val b = (accumB[i] * invW * 255f).roundToInt().coerceIn(0, 255)
                    outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    outPixels[i] = 0xFF000000.toInt()
                }
            }

            val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            outBitmap.setPixels(outPixels, 0, outW, 0, 0, outW, outH)

            return OnnxAiUpscaleResult(
                bitmap = outBitmap,
                modelSpec = modelSpec,
                activeProvider = compat.providerLabel,
                tilesProcessed = tiles.size,
                preFitInputWidth = workingSrc.width,
                preFitInputHeight = workingSrc.height,
                durationMs = System.currentTimeMillis() - startMs
            )
        } finally {
            if (recycleWorkingSrc && !workingSrc.isRecycled) {
                workingSrc.recycle()
            }
        }
    }
}
