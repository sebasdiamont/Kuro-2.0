package com.example.data.ai

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
        val threadsPerSession: Int,
        val allowNnapi: Boolean,
        val workerCount: Int,
        val sessions: List<OrtSession>,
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
                cur.sessions.forEach { session -> runCatching { session.close() } }
                cachedHandle = null
            }
        }
    }

    fun verifyModelCompatibility(
        context: Context,
        spec: LocalAiModelSpec,
        modelFile: File
    ): OnnxModelCompatibilityReport {
        val profile = AiRamBudgetManager.resolveProfile(context, AiTileQualityMode.BALANCED)
        val loaded = getOrCreateSessionPool(spec, modelFile, profile)
        return loaded.compat
    }

    private fun getOrCreateSessionPool(
        spec: LocalAiModelSpec,
        modelFile: File,
        profile: AiExecutionProfile
    ): LoadedSessionHandle {
        require(modelFile.exists() && modelFile.length() == spec.expectedBytes) {
            "El modelo ${spec.displayName} no está descargado o está incompleto. Descárgalo antes de mejorar."
        }
        val allowNnapi = profile.allowNnapi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val requestedWorkers = profile.parallelSessionWorkers.coerceIn(1, 2)
        val threads = profile.threadsPerSession.coerceIn(2, 8)

        synchronized(sessionLock) {
            val cur = cachedHandle
            if (cur != null &&
                cur.modelId == spec.id &&
                cur.fileLength == modelFile.length() &&
                cur.lastModified == modelFile.lastModified() &&
                cur.threadsPerSession == threads &&
                cur.allowNnapi == allowNnapi &&
                cur.workerCount == requestedWorkers
            ) {
                return cur
            }
            if (cur != null) {
                cur.sessions.forEach { s -> runCatching { s.close() } }
                cachedHandle = null
            }

            val env = OrtEnvironment.getEnvironment()
            val (sessions, providerLabel) = createOrtSessionPoolSafely(
                env = env,
                modelPath = modelFile.absolutePath,
                threadsPerSession = threads,
                workerCount = requestedWorkers,
                allowNnapi = allowNnapi,
                enableCpuMemArena = profile.enableCpuMemArena
            )

            val compat = inspectSessionContract(sessions.first(), spec, providerLabel)
            providerLabelsByModelId[spec.id] = providerLabel
            val handle = LoadedSessionHandle(
                modelId = spec.id,
                fileLength = modelFile.length(),
                lastModified = modelFile.lastModified(),
                threadsPerSession = threads,
                allowNnapi = allowNnapi,
                workerCount = requestedWorkers,
                sessions = sessions,
                compat = compat
            )
            cachedHandle = handle
            return handle
        }
    }

    private fun createOrtSessionPoolSafely(
        env: OrtEnvironment,
        modelPath: String,
        threadsPerSession: Int,
        workerCount: Int,
        allowNnapi: Boolean,
        enableCpuMemArena: Boolean
    ): Pair<List<OrtSession>, String> {
        if (allowNnapi) {
            val singleThreads = (threadsPerSession * workerCount).coerceIn(2, 8)
            val nnapiAttempt = runCatching {
                val opts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(singleThreads)
                    setInterOpNumThreads(1)
                    addNnapi()
                }
                env.createSession(modelPath, opts)
            }.getOrNull()
            if (nnapiAttempt != null) {
                return listOf(nnapiAttempt) to "NNAPI / NPU (Android)"
            }
        }

        val count = workerCount.coerceIn(1, 2)
        val sessions = ArrayList<OrtSession>(count)
        try {
            for (i in 0 until count) {
                val cpuOpts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(threadsPerSession)
                    setInterOpNumThreads(1)
                    runCatching { addConfigEntry("session.intra_op.allow_spinning", "1") }
                    runCatching { addConfigEntry("session.set_denormal_as_zero", "1") }
                    if (!enableCpuMemArena) {
                        runCatching { addConfigEntry("session.disable_prepacking", "0") }
                    }
                }
                sessions.add(env.createSession(modelPath, cpuOpts))
            }
        } catch (t: Throwable) {
            sessions.forEach { s -> runCatching { s.close() } }
            throw t
        }
        val label = if (count > 1) {
            "CPU Paralelo (${count}×${threadsPerSession} hilos · XNNPACK)"
        } else {
            "CPU Optimizado (ONNX XNNPACK · $threadsPerSession hilos)"
        }
        return sessions to label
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

    private class WorkerScratchBuffers(
        maxInputPixels: Int,
        maxRawOutputElems: Int
    ) {
        val srcPixels = IntArray(maxInputPixels)
        val inputFloats = FloatArray(maxInputPixels * 3)
        val directInputBuf: FloatBuffer = ByteBuffer
            .allocateDirect(maxInputPixels * 3 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        var outputFloats = FloatArray(maxRawOutputElems)

        fun ensureOutputCapacity(required: Int): FloatArray {
            if (outputFloats.size < required) {
                outputFloats = FloatArray(required)
            }
            return outputFloats
        }
    }

    /**
     * Runs genuine local tiled ONNX neural super-resolution on [src].
     * Scales tile size, multi-session parallelism, and buffers dynamically from [AiRamBudgetManager].
     */
    suspend fun upscaleBitmapWithAi(
        context: Context,
        src: Bitmap,
        modelSpec: LocalAiModelSpec,
        outputScale: AiOutputScale,
        tileMode: AiTileQualityMode,
        maxOutputDimension: Int,
        maxOutputPixels: Long,
        aiProfileOverride: AiExecutionProfile? = null,
        onTileProgress: (doneTiles: Int, totalTiles: Int, activeProvider: String) -> Unit = { _, _, _ -> }
    ): OnnxAiUpscaleResult {
        val startMs = System.currentTimeMillis()
        currentCoroutineContext().ensureActive()

        if (!modelSpec.isCompatible) {
            throw IllegalStateException(
                modelSpec.incompatibilityReason.ifBlank {
                    "El modelo \"${modelSpec.displayName}\" no es compatible con este motor ONNX."
                }
            )
        }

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

        val profile = aiProfileOverride ?: AiRamBudgetManager.resolveProfile(context, tileMode)
        val handle = getOrCreateSessionPool(modelSpec, modelFile, profile)
        val compat = handle.compat
        val env = OrtEnvironment.getEnvironment()

        val nativeScale = modelSpec.nativeScaleFactor.coerceAtLeast(1)
        val requestedFactor = if (nativeScale == 1) {
            1
        } else if (outputScale.factor in 1..nativeScale && nativeScale % outputScale.factor == 0) {
            outputScale.factor
        } else {
            nativeScale
        }
        val srcW = src.width.coerceAtLeast(1)
        val srcH = src.height.coerceAtLeast(1)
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
            val tiles = TiledInferencePlanner.planTiles(
                imageWidth = workingSrc.width,
                imageHeight = workingSrc.height,
                tileSize = profile.tileSize,
                overlap = profile.overlap
            )

            val finalScale = requestedFactor
            val supersampleDivisor = if (finalScale < nativeScale && nativeScale % finalScale == 0) {
                nativeScale / finalScale
            } else 1
            val padMultiple = modelSpec.padMultiple.coerceAtLeast(1)

            val outW = workingSrc.width * finalScale
            val outH = workingSrc.height * finalScale
            val outPixelCount = outW * outH

            val maxTileW = tiles.maxOf { it.width }.coerceAtLeast(1)
            val maxTileH = tiles.maxOf { it.height }.coerceAtLeast(1)
            val maxPaddedW = ((maxTileW + padMultiple - 1) / padMultiple) * padMultiple
            val maxPaddedH = ((maxTileH + padMultiple - 1) / padMultiple) * padMultiple
            val maxPaddedInputPixels = maxPaddedW * maxPaddedH
            val maxRawOutputElems = maxPaddedInputPixels * nativeScale * nativeScale * 3

            val inv255 = 1f / 255f

            // Fast path: single tile covers the whole image — write directly to ARGB IntArray with zero float accumulators
            if (tiles.size == 1 && tiles[0].width == workingSrc.width && tiles[0].height == workingSrc.height) {
                val tile = tiles[0]
                onTileProgress(0, 1, compat.providerLabel)
                val scratch = WorkerScratchBuffers(maxPaddedInputPixels, maxRawOutputElems)
                val rawShape = runTileIntoScratch(
                    env = env,
                    session = handle.sessions.first(),
                    compat = compat,
                    workingSrc = workingSrc,
                    tile = tile,
                    padMultiple = padMultiple,
                    inv255 = inv255,
                    scratch = scratch
                )
                val rawW = rawShape.first
                val rawH = rawShape.second
                val validRawW = minOf(rawW, tile.width * nativeScale)
                val validRawH = minOf(rawH, tile.height * nativeScale)
                val outPixels = IntArray(outPixelCount)
                copyDirectToArgb(
                    outFloats = scratch.outputFloats,
                    rawW = rawW,
                    rawH = rawH,
                    validRawW = validRawW,
                    validRawH = validRawH,
                    isNchw = compat.isNchw,
                    supersampleDivisor = supersampleDivisor,
                    outW = outW,
                    outH = outH,
                    outPixels = outPixels
                )
                onTileProgress(1, 1, compat.providerLabel)

                val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                outBitmap.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
                val elapsedMs = System.currentTimeMillis() - startMs
                AiDeviceProfiler.recordMeasuredBenchmark(
                    context = context,
                    modelId = modelSpec.id,
                    inputWidth = workingSrc.width,
                    inputHeight = workingSrc.height,
                    durationMs = elapsedMs,
                    providerLabel = compat.providerLabel
                )
                return OnnxAiUpscaleResult(
                    bitmap = outBitmap,
                    modelSpec = modelSpec,
                    activeProvider = compat.providerLabel,
                    tilesProcessed = 1,
                    preFitInputWidth = workingSrc.width,
                    preFitInputHeight = workingSrc.height,
                    durationMs = elapsedMs
                )
            }

            // Multi-tile path with precomputed 1D feather LUTs and optional multi-session parallel workers
            val accumR = FloatArray(outPixelCount)
            val accumG = FloatArray(outPixelCount)
            val accumB = FloatArray(outPixelCount)
            val accumWeight = FloatArray(outPixelCount)

            val overlapOut = profile.overlap * finalScale
            val workerCount = if (handle.sessions.size > 1 && tiles.size >= 2) {
                minOf(handle.sessions.size, tiles.size)
            } else {
                1
            }

            val nextTileIndex = AtomicInteger(0)
            val completedTiles = AtomicInteger(0)
            val mergeLock = Any()

            onTileProgress(0, tiles.size, compat.providerLabel)

            coroutineScope {
                val workerJobs = (0 until workerCount).map { workerIdx ->
                    async(Dispatchers.Default) {
                        val session = handle.sessions[workerIdx]
                        val scratch = WorkerScratchBuffers(maxPaddedInputPixels, maxRawOutputElems)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val idx = nextTileIndex.getAndIncrement()
                            if (idx >= tiles.size) break
                            val tile = tiles[idx]

                            val (rawW, rawH) = runTileIntoScratch(
                                env = env,
                                session = session,
                                compat = compat,
                                workingSrc = workingSrc,
                                tile = tile,
                                padMultiple = padMultiple,
                                inv255 = inv255,
                                scratch = scratch
                            )
                            val validRawW = minOf(rawW, tile.width * nativeScale)
                            val validRawH = minOf(rawH, tile.height * nativeScale)

                            val tileOutW = tile.width * finalScale
                            val tileOutH = tile.height * finalScale
                            val dstStartX = tile.srcX * finalScale
                            val dstStartY = tile.srcY * finalScale

                            val wxLut = TiledInferencePlanner.computeFeatherAxisWeights(
                                axisOutputLength = tileOutW,
                                overlapOut = overlapOut,
                                hasStartNeighbor = tile.hasLeftNeighbor,
                                hasEndNeighbor = tile.hasRightNeighbor
                            )
                            val wyLut = TiledInferencePlanner.computeFeatherAxisWeights(
                                axisOutputLength = tileOutH,
                                overlapOut = overlapOut,
                                hasStartNeighbor = tile.hasTopNeighbor,
                                hasEndNeighbor = tile.hasBottomNeighbor
                            )

                            synchronized(mergeLock) {
                                accumulateTile(
                                    outFloats = scratch.outputFloats,
                                    rawW = rawW,
                                    rawH = rawH,
                                    validRawW = validRawW,
                                    validRawH = validRawH,
                                    isNchw = compat.isNchw,
                                    supersampleDivisor = supersampleDivisor,
                                    tileOutW = tileOutW,
                                    tileOutH = tileOutH,
                                    dstStartX = dstStartX,
                                    dstStartY = dstStartY,
                                    outW = outW,
                                    outH = outH,
                                    wxLut = wxLut,
                                    wyLut = wyLut,
                                    accumR = accumR,
                                    accumG = accumG,
                                    accumB = accumB,
                                    accumWeight = accumWeight
                                )
                            }

                            val done = completedTiles.incrementAndGet()
                            onTileProgress(done, tiles.size, compat.providerLabel)
                        }
                    }
                }
                workerJobs.awaitAll()
            }

            currentCoroutineContext().ensureActive()
            val outPixels = IntArray(outPixelCount)
            for (i in 0 until outPixelCount) {
                val wSum = accumWeight[i]
                if (wSum > 0f) {
                    val scaleToByte = 255f / wSum
                    val r = (accumR[i] * scaleToByte + 0.5f).toInt().coerceIn(0, 255)
                    val g = (accumG[i] * scaleToByte + 0.5f).toInt().coerceIn(0, 255)
                    val b = (accumB[i] * scaleToByte + 0.5f).toInt().coerceIn(0, 255)
                    outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    outPixels[i] = 0xFF000000.toInt()
                }
            }

            val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            outBitmap.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
            val elapsedMs = System.currentTimeMillis() - startMs
            AiDeviceProfiler.recordMeasuredBenchmark(
                context = context,
                modelId = modelSpec.id,
                inputWidth = workingSrc.width,
                inputHeight = workingSrc.height,
                durationMs = elapsedMs,
                providerLabel = compat.providerLabel
            )

            return OnnxAiUpscaleResult(
                bitmap = outBitmap,
                modelSpec = modelSpec,
                activeProvider = compat.providerLabel,
                tilesProcessed = tiles.size,
                preFitInputWidth = workingSrc.width,
                preFitInputHeight = workingSrc.height,
                durationMs = elapsedMs
            )
        } finally {
            if (recycleWorkingSrc && !workingSrc.isRecycled) {
                workingSrc.recycle()
            }
        }
    }

    private suspend fun runTileIntoScratch(
        env: OrtEnvironment,
        session: OrtSession,
        compat: OnnxModelCompatibilityReport,
        workingSrc: Bitmap,
        tile: InferenceTileRegion,
        padMultiple: Int,
        inv255: Float,
        scratch: WorkerScratchBuffers
    ): Pair<Int, Int> {
        val tw = tile.width
        val th = tile.height
        val paddedW = if (padMultiple > 1) ((tw + padMultiple - 1) / padMultiple) * padMultiple else tw
        val paddedH = if (padMultiple > 1) ((th + padMultiple - 1) / padMultiple) * padMultiple else th
        val pixelCount = tw * th
        val paddedPixelCount = paddedW * paddedH
        val srcPixels = scratch.srcPixels
        val inputFloats = scratch.inputFloats

        synchronized(workingSrc) {
            workingSrc.getPixels(srcPixels, 0, tw, tile.srcX, tile.srcY, tw, th)
        }

        if (paddedW == tw && paddedH == th) {
            if (compat.isNchw) {
                val gOffset = pixelCount
                val bOffset = pixelCount * 2
                for (i in 0 until pixelCount) {
                    val px = srcPixels[i]
                    inputFloats[i] = ((px ushr 16) and 0xFF) * inv255
                    inputFloats[gOffset + i] = ((px ushr 8) and 0xFF) * inv255
                    inputFloats[bOffset + i] = (px and 0xFF) * inv255
                }
            } else {
                var j = 0
                for (i in 0 until pixelCount) {
                    val px = srcPixels[i]
                    inputFloats[j++] = ((px ushr 16) and 0xFF) * inv255
                    inputFloats[j++] = ((px ushr 8) and 0xFF) * inv255
                    inputFloats[j++] = (px and 0xFF) * inv255
                }
            }
        } else {
            if (compat.isNchw) {
                val gOffset = paddedPixelCount
                val bOffset = paddedPixelCount * 2
                for (py in 0 until paddedH) {
                    val sy = if (py < th) py else th - 1
                    val srcRow = sy * tw
                    val dstRow = py * paddedW
                    for (pxX in 0 until paddedW) {
                        val sx = if (pxX < tw) pxX else tw - 1
                        val px = srcPixels[srcRow + sx]
                        val idx = dstRow + pxX
                        inputFloats[idx] = ((px ushr 16) and 0xFF) * inv255
                        inputFloats[gOffset + idx] = ((px ushr 8) and 0xFF) * inv255
                        inputFloats[bOffset + idx] = (px and 0xFF) * inv255
                    }
                }
            } else {
                var j = 0
                for (py in 0 until paddedH) {
                    val sy = if (py < th) py else th - 1
                    val srcRow = sy * tw
                    for (pxX in 0 until paddedW) {
                        val sx = if (pxX < tw) pxX else tw - 1
                        val px = srcPixels[srcRow + sx]
                        inputFloats[j++] = ((px ushr 16) and 0xFF) * inv255
                        inputFloats[j++] = ((px ushr 8) and 0xFF) * inv255
                        inputFloats[j++] = (px and 0xFF) * inv255
                    }
                }
            }
        }

        val floatCount = paddedPixelCount * 3
        val directInput = scratch.directInputBuf
        directInput.clear()
        directInput.put(inputFloats, 0, floatCount)
        directInput.flip()

        val shape = if (compat.isNchw) {
            longArrayOf(1L, 3L, paddedH.toLong(), paddedW.toLong())
        } else {
            longArrayOf(1L, paddedH.toLong(), paddedW.toLong(), 3L)
        }

        currentCoroutineContext().ensureActive()
        OnnxTensor.createTensor(env, directInput, shape).use { inputTensor ->
            session.run(mapOf(compat.inputName to inputTensor)).use { result ->
                val outTensor = result[0] as? OnnxTensor
                    ?: throw IllegalStateException("La red neuronal no devolvió un tensor de imagen válido.")
                val outShape = (outTensor.info as TensorInfo).shape
                val rawH = (if (compat.isNchw) outShape[2] else outShape[1]).toInt()
                val rawW = (if (compat.isNchw) outShape[3] else outShape[2]).toInt()
                val rawFloatBuf = outTensor.floatBuffer
                val needed = rawFloatBuf.remaining()
                val dstArr = scratch.ensureOutputCapacity(needed)
                rawFloatBuf.get(dstArr, 0, needed)
                return rawW to rawH
            }
        }
    }

    private fun copyDirectToArgb(
        outFloats: FloatArray,
        rawW: Int,
        rawH: Int,
        validRawW: Int,
        validRawH: Int,
        isNchw: Boolean,
        supersampleDivisor: Int,
        outW: Int,
        outH: Int,
        outPixels: IntArray
    ) {
        val channelStride = rawW * rawH
        val gBase = channelStride
        val bBase = channelStride * 2
        val maxValidX = (validRawW - 1).coerceAtLeast(0)
        val maxValidY = (validRawH - 1).coerceAtLeast(0)
        if (supersampleDivisor == 1) {
            val copyW = minOf(outW, validRawW)
            val copyH = minOf(outH, validRawH)
            if (isNchw) {
                for (y in 0 until copyH) {
                    val srcRow = y * rawW
                    val dstRow = y * outW
                    for (x in 0 until copyW) {
                        val sIdx = srcRow + x
                        val r = (outFloats[sIdx].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val g = (outFloats[gBase + sIdx].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val b = (outFloats[bBase + sIdx].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        outPixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            } else {
                for (y in 0 until copyH) {
                    val srcRow = y * rawW
                    val dstRow = y * outW
                    for (x in 0 until copyW) {
                        val bIdx = (srcRow + x) * 3
                        val r = (outFloats[bIdx].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val g = (outFloats[bIdx + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        val b = (outFloats[bIdx + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                        outPixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            return
        }

        val invSamples = 255f / (supersampleDivisor * supersampleDivisor).toFloat()
        for (y in 0 until outH) {
            val ry0 = (y * supersampleDivisor).coerceAtMost(maxValidY)
            val dstRow = y * outW
            for (x in 0 until outW) {
                val rx0 = (x * supersampleDivisor).coerceAtMost(maxValidX)
                var sr = 0f
                var sg = 0f
                var sb = 0f
                for (sy in 0 until supersampleDivisor) {
                    val ry = (ry0 + sy).coerceAtMost(maxValidY)
                    val rBase = ry * rawW
                    for (sx in 0 until supersampleDivisor) {
                        val rx = (rx0 + sx).coerceAtMost(maxValidX)
                        val sIdx = rBase + rx
                        if (isNchw) {
                            sr += outFloats[sIdx]
                            sg += outFloats[gBase + sIdx]
                            sb += outFloats[bBase + sIdx]
                        } else {
                            val bIdx = sIdx * 3
                            sr += outFloats[bIdx]
                            sg += outFloats[bIdx + 1]
                            sb += outFloats[bIdx + 2]
                        }
                    }
                }
                val r = (sr * invSamples + 0.5f).toInt().coerceIn(0, 255)
                val g = (sg * invSamples + 0.5f).toInt().coerceIn(0, 255)
                val b = (sb * invSamples + 0.5f).toInt().coerceIn(0, 255)
                outPixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun accumulateTile(
        outFloats: FloatArray,
        rawW: Int,
        rawH: Int,
        validRawW: Int,
        validRawH: Int,
        isNchw: Boolean,
        supersampleDivisor: Int,
        tileOutW: Int,
        tileOutH: Int,
        dstStartX: Int,
        dstStartY: Int,
        outW: Int,
        outH: Int,
        wxLut: FloatArray,
        wyLut: FloatArray,
        accumR: FloatArray,
        accumG: FloatArray,
        accumB: FloatArray,
        accumWeight: FloatArray
    ) {
        val rawChannelStride = rawW * rawH
        val gBase = rawChannelStride
        val bBase = rawChannelStride * 2
        val maxValidX = (validRawW - 1).coerceAtLeast(0)
        val maxValidY = (validRawH - 1).coerceAtLeast(0)
        val maxLy = minOf(tileOutH, outH - dstStartY)
        val maxLx = minOf(tileOutW, outW - dstStartX)

        if (supersampleDivisor == 1) {
            val clampLx = minOf(maxLx, validRawW)
            val clampLy = minOf(maxLy, validRawH)
            if (isNchw) {
                for (ly in 0 until clampLy) {
                    val wy = wyLut[ly]
                    val srcRow = ly * rawW
                    val dstRow = (dstStartY + ly) * outW + dstStartX
                    for (lx in 0 until clampLx) {
                        val w = wy * wxLut[lx]
                        val sIdx = srcRow + lx
                        val dstIdx = dstRow + lx
                        val r = outFloats[sIdx].coerceIn(0f, 1f)
                        val g = outFloats[gBase + sIdx].coerceIn(0f, 1f)
                        val b = outFloats[bBase + sIdx].coerceIn(0f, 1f)
                        accumR[dstIdx] += r * w
                        accumG[dstIdx] += g * w
                        accumB[dstIdx] += b * w
                        accumWeight[dstIdx] += w
                    }
                }
            } else {
                for (ly in 0 until clampLy) {
                    val wy = wyLut[ly]
                    val srcRow = ly * rawW
                    val dstRow = (dstStartY + ly) * outW + dstStartX
                    for (lx in 0 until clampLx) {
                        val w = wy * wxLut[lx]
                        val bIdx = (srcRow + lx) * 3
                        val dstIdx = dstRow + lx
                        val r = outFloats[bIdx].coerceIn(0f, 1f)
                        val g = outFloats[bIdx + 1].coerceIn(0f, 1f)
                        val b = outFloats[bIdx + 2].coerceIn(0f, 1f)
                        accumR[dstIdx] += r * w
                        accumG[dstIdx] += g * w
                        accumB[dstIdx] += b * w
                        accumWeight[dstIdx] += w
                    }
                }
            }
            return
        }

        val invSamples = 1f / (supersampleDivisor * supersampleDivisor).toFloat()
        for (ly in 0 until maxLy) {
            val wy = wyLut[ly]
            val ry0 = (ly * supersampleDivisor).coerceAtMost(maxValidY)
            val dstRow = (dstStartY + ly) * outW + dstStartX
            for (lx in 0 until maxLx) {
                val rx0 = (lx * supersampleDivisor).coerceAtMost(maxValidX)
                var sr = 0f
                var sg = 0f
                var sb = 0f
                for (sy in 0 until supersampleDivisor) {
                    val ry = (ry0 + sy).coerceAtMost(maxValidY)
                    val rBase = ry * rawW
                    for (sx in 0 until supersampleDivisor) {
                        val rx = (rx0 + sx).coerceAtMost(maxValidX)
                        val sIdx = rBase + rx
                        if (isNchw) {
                            sr += outFloats[sIdx]
                            sg += outFloats[gBase + sIdx]
                            sb += outFloats[bBase + sIdx]
                        } else {
                            val bIdx = sIdx * 3
                            sr += outFloats[bIdx]
                            sg += outFloats[bIdx + 1]
                            sb += outFloats[bIdx + 2]
                        }
                    }
                }
                val w = wy * wxLut[lx]
                val dstIdx = dstRow + lx
                accumR[dstIdx] += (sr * invSamples).coerceIn(0f, 1f) * w
                accumG[dstIdx] += (sg * invSamples).coerceIn(0f, 1f) * w
                accumB[dstIdx] += (sb * invSamples).coerceIn(0f, 1f) * w
                accumWeight[dstIdx] += w
            }
        }
    }
}
