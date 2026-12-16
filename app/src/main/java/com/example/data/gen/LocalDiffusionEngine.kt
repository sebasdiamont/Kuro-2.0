package com.example.data.gen

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.platform.Fp16Conversions
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import kotlin.random.Random

data class LocalDiffusionOutput(
    val bitmap: Bitmap,
    val durationMs: Long,
    val usedReferenceImage: Boolean,
    val activeProviderLabel: String
)

/**
 * Sequential, strictly offline ONNX Runtime diffusion pipeline.
 * Opens ONLY one OrtSession at a time (text_encoder -> optional vae_encoder -> unet -> vae_decoder)
 * and closes each session in finally{} to stay safe within Android RAM limits.
 */
object LocalDiffusionEngine {

    suspend fun generate(
        context: Context,
        model: GenModelSpec,
        modelDir: File,
        request: GenGenerationRequest,
        onProgress: (GenGenerationProgress) -> Unit
    ): LocalDiffusionOutput = withContext(Dispatchers.Default) {
        val startedMs = System.currentTimeMillis()
        require(model.isCompatible) {
            model.incompatibilityReason.ifBlank { "El modelo ${model.name} no es compatible con este dispositivo." }
        }
        require(modelDir.exists()) { "El modelo ${model.name} no está descargado." }

        val vocabFile = File(modelDir, "tokenizer/vocab.json")
        val mergesFile = File(modelDir, "tokenizer/merges.txt")
        val textEncoderFile = File(modelDir, "text_encoder/model.onnx")
        val unetFile = File(modelDir, "unet/model.onnx")
        val vaeDecoderFile = File(modelDir, "vae_decoder/model.onnx")
        val vaeEncoderFile = File(modelDir, "vae_encoder/model.onnx")

        require(vocabFile.exists() && mergesFile.exists()) {
            "Faltan archivos del tokenizador (vocab.json / merges.txt)."
        }
        require(textEncoderFile.exists() && unetFile.exists() && vaeDecoderFile.exists()) {
            "Faltan submodelos ONNX obligatorios (text_encoder, unet o vae_decoder)."
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val availMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            memInfo.availMem / (1024L * 1024L)
        } else 2048L
        if (availMb < 650L) {
            throw IllegalStateException(
                "Memoria libre insuficiente ($availMb MB). Cierra aplicaciones en segundo plano e inténtalo de nuevo."
            )
        }

        val env = OrtEnvironment.getEnvironment()
        val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 6)
        val doCfg = request.guidanceScale > 1.05f

        val stylePreset = GenModelCatalog.stylePresets.firstOrNull { it.id == request.styleId }
        val finalPositive = buildString {
            append(request.positivePrompt.trim())
            if (stylePreset != null && stylePreset.positiveSuffix.isNotBlank()) {
                if (isNotEmpty()) append(", ")
                append(stylePreset.positiveSuffix)
            }
        }
        val finalNegative = buildString {
            append(request.negativePrompt.trim())
            if (stylePreset != null && stylePreset.negativeAddition.isNotBlank()) {
                if (isNotEmpty()) append(", ")
                append(stylePreset.negativeAddition)
            }
        }

        // Stage 1: Tokenize + Text Encoder
        currentCoroutineContext().ensureActive()
        onProgress(
            GenGenerationProgress(
                stageLabel = "Codificando prompt con CLIP...",
                stepIndex = 0,
                totalSteps = request.steps,
                elapsedMs = System.currentTimeMillis() - startedMs,
                estimatedRemainingMs = null
            )
        )

        val tokenizer = ClipBpeTokenizer.fromFiles(vocabFile, mergesFile)
        val posIds = tokenizer.encode(finalPositive)
        val negIds = if (doCfg) tokenizer.encode(finalNegative) else null

        val posEmbeds: FloatArray
        val negEmbeds: FloatArray?
        val embedShape: LongArray

        val textSession = createSession(env, textEncoderFile, threads)
        try {
            val (pArr, pShape) = runTextEncoder(env, textSession, posIds)
            posEmbeds = pArr
            embedShape = pShape
            negEmbeds = if (negIds != null) runTextEncoder(env, textSession, negIds).first else null
        } finally {
            runCatching { textSession.close() }
        }

        // Stage 1b: Optional Image-to-Image VAE Encoder
        val latentH = (request.height / 8).coerceAtLeast(16)
        val latentW = (request.width / 8).coerceAtLeast(16)
        val latentCount = DiffusionSchedulers.LATENT_CHANNELS * latentH * latentW

        var usedRefImage = false
        val refBitmap = if (!request.referenceImageUri.isNullOrBlank() && vaeEncoderFile.exists()) {
            loadScaledReferenceBitmap(context, Uri.parse(request.referenceImageUri), request.width, request.height)
        } else null

        val schedule = DiffusionSchedulers.createSchedule(
            schedulerType = request.scheduler,
            numInferenceSteps = request.steps,
            strength = request.referenceStrength,
            isImg2Img = refBitmap != null
        )

        val initialNoise = DiffusionSchedulers.gaussianNoise(latentCount, request.seed)
        var latents: FloatArray = if (refBitmap != null) {
            currentCoroutineContext().ensureActive()
            onProgress(
                GenGenerationProgress(
                    stageLabel = "Codificando imagen de referencia...",
                    stepIndex = 0,
                    totalSteps = schedule.timesteps.size,
                    elapsedMs = System.currentTimeMillis() - startedMs,
                    estimatedRemainingMs = null
                )
            )
            val encodedLatents = encodeReferenceLatents(env, vaeEncoderFile, threads, refBitmap, latentH, latentW)
            refBitmap.recycle()
            usedRefImage = true
            DiffusionSchedulers.addNoiseForImg2Img(encodedLatents, initialNoise, schedule)
        } else {
            FloatArray(latentCount) { i -> initialNoise[i] * schedule.initialNoiseSigma }
        }

        // Stage 2: UNet Denoising Loop (Single session loaded, closed in finally)
        val stepRng = Random(request.seed xor 0x5DEECE66DL)
        val activeTimesteps = schedule.timesteps
        val totalSteps = activeTimesteps.size.coerceAtLeast(1)

        currentCoroutineContext().ensureActive()
        onProgress(
            GenGenerationProgress(
                stageLabel = "Cargando UNet (${model.precision.label})...",
                stepIndex = 0,
                totalSteps = totalSteps,
                elapsedMs = System.currentTimeMillis() - startedMs,
                estimatedRemainingMs = null
            )
        )

        val unetSession = createSession(env, unetFile, threads)
        var stepAvgMs = 0.0
        try {
            val inputInfo = unetSession.inputInfo
            val outputInfo = unetSession.outputInfo
            val sampleInfo = inputInfo["sample"]?.info as? TensorInfo
                ?: throw IllegalStateException("El UNet no expone entrada 'sample'.")
            val timestepInfo = inputInfo["timestep"]?.info as? TensorInfo
                ?: throw IllegalStateException("El UNet no expone entrada 'timestep'.")
            val hiddenInfo = inputInfo["encoder_hidden_states"]?.info as? TensorInfo
                ?: throw IllegalStateException("El UNet no expone entrada 'encoder_hidden_states'.")
            val timestepCondInfo = inputInfo["timestep_cond"]?.info as? TensorInfo
            val outName = if ("out_sample" in outputInfo) "out_sample" else outputInfo.keys.first()

            val guidanceEmb = if (timestepCondInfo != null) {
                DiffusionSchedulers.buildGuidanceScaleEmbedding(request.guidanceScale)
            } else null

            val batchOneHiddenDims = longArrayOf(1L, embedShape[1], embedShape[2])
            val batchOneLatentDims = longArrayOf(1L, 4L, latentH.toLong(), latentW.toLong())

            for (stepIdx in activeTimesteps.indices) {
                currentCoroutineContext().ensureActive()
                val stepStart = System.currentTimeMillis()
                val t = activeTimesteps[stepIdx]

                // Thermal check & gentle pause on severe throttling to prevent device overheating/crash
                val thermalNote = checkThermalCooldownIfNeeded(context)

                val scaledLatent = DiffusionSchedulers.scaleModelInput(latents, stepIdx, schedule)

                val noisePred: FloatArray = if (doCfg && negEmbeds != null) {
                    val uncondPred = runUnetSinglePass(
                        env = env,
                        session = unetSession,
                        sampleData = scaledLatent,
                        sampleDims = batchOneLatentDims,
                        sampleType = sampleInfo.type,
                        timestep = t,
                        timestepInfo = timestepInfo,
                        hiddenData = negEmbeds,
                        hiddenDims = batchOneHiddenDims,
                        hiddenType = hiddenInfo.type,
                        guidanceEmb = guidanceEmb,
                        timestepCondInfo = timestepCondInfo,
                        outputName = outName
                    )
                    currentCoroutineContext().ensureActive()
                    val condPred = runUnetSinglePass(
                        env = env,
                        session = unetSession,
                        sampleData = scaledLatent,
                        sampleDims = batchOneLatentDims,
                        sampleType = sampleInfo.type,
                        timestep = t,
                        timestepInfo = timestepInfo,
                        hiddenData = posEmbeds,
                        hiddenDims = batchOneHiddenDims,
                        hiddenType = hiddenInfo.type,
                        guidanceEmb = guidanceEmb,
                        timestepCondInfo = timestepCondInfo,
                        outputName = outName
                    )
                    val g = request.guidanceScale
                    FloatArray(uncondPred.size) { i ->
                        uncondPred[i] + g * (condPred[i] - uncondPred[i])
                    }
                } else {
                    runUnetSinglePass(
                        env = env,
                        session = unetSession,
                        sampleData = scaledLatent,
                        sampleDims = batchOneLatentDims,
                        sampleType = sampleInfo.type,
                        timestep = t,
                        timestepInfo = timestepInfo,
                        hiddenData = posEmbeds,
                        hiddenDims = batchOneHiddenDims,
                        hiddenType = hiddenInfo.type,
                        guidanceEmb = guidanceEmb,
                        timestepCondInfo = timestepCondInfo,
                        outputName = outName
                    )
                }

                latents = DiffusionSchedulers.step(
                    modelOutput = noisePred,
                    stepIndex = stepIdx,
                    sample = latents,
                    schedule = schedule,
                    stepRng = stepRng
                )

                val stepElapsed = (System.currentTimeMillis() - stepStart).coerceAtLeast(1L)
                stepAvgMs = if (stepIdx == 0) stepElapsed.toDouble() else (stepAvgMs * 0.6 + stepElapsed * 0.4)
                val remainingSteps = (totalSteps - 1 - stepIdx).coerceAtLeast(0)
                val etaMs = (stepAvgMs * remainingSteps + 2500.0).toLong()

                onProgress(
                    GenGenerationProgress(
                        stageLabel = "Paso ${stepIdx + 1} de $totalSteps (t=$t)",
                        stepIndex = stepIdx + 1,
                        totalSteps = totalSteps,
                        elapsedMs = System.currentTimeMillis() - startedMs,
                        estimatedRemainingMs = etaMs,
                        thermalNote = thermalNote
                    )
                )
            }
        } finally {
            runCatching { unetSession.close() }
        }

        // Stage 3: VAE Decoder
        currentCoroutineContext().ensureActive()
        onProgress(
            GenGenerationProgress(
                stageLabel = "Decodificando imagen con VAE...",
                stepIndex = totalSteps,
                totalSteps = totalSteps,
                elapsedMs = System.currentTimeMillis() - startedMs,
                estimatedRemainingMs = 2000L
            )
        )

        val vaeSession = createSession(env, vaeDecoderFile, threads)
        val bitmap: Bitmap = try {
            decodeLatentsToBitmap(env, vaeSession, latents, latentH, latentW, request.width, request.height)
        } finally {
            runCatching { vaeSession.close() }
        }

        val totalMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val peakJavaMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L)
        GenDeviceProfiler.recordMeasuredBenchmark(
            context,
            GenMeasuredBenchmark(
                modelId = model.id,
                modelName = model.name,
                width = request.width,
                height = request.height,
                steps = totalSteps,
                durationMs = totalMs,
                peakJavaHeapMb = peakJavaMb,
                recordedAtMs = System.currentTimeMillis()
            )
        )

        LocalDiffusionOutput(
            bitmap = bitmap,
            durationMs = totalMs,
            usedReferenceImage = usedRefImage,
            activeProviderLabel = "ONNX Runtime 1.22.0 CPU (${model.precision.label})"
        )
    }

    private fun createSession(
        env: OrtEnvironment,
        modelFile: File,
        threads: Int
    ): OrtSession {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setMemoryPatternOptimization(false)
            setCPUArenaAllocator(false)
        }
        return opts.use { o -> env.createSession(modelFile.absolutePath, o) }
    }

    private fun runTextEncoder(
        env: OrtEnvironment,
        session: OrtSession,
        tokenIds: IntArray
    ): Pair<FloatArray, LongArray> {
        val inputName = if ("input_ids" in session.inputInfo) "input_ids" else session.inputInfo.keys.first()
        val inInfo = session.inputInfo[inputName]?.info as? TensorInfo
            ?: throw IllegalStateException("Contrato text_encoder inválido.")
        val shape = longArrayOf(1L, tokenIds.size.toLong())

        val inputTensor = when (inInfo.type) {
            OnnxJavaType.INT64 -> {
                val buf = LongBuffer.allocate(tokenIds.size)
                for (id in tokenIds) buf.put(id.toLong())
                buf.rewind()
                OnnxTensor.createTensor(env, buf, shape)
            }
            else -> {
                val buf = IntBuffer.wrap(tokenIds)
                OnnxTensor.createTensor(env, buf, shape)
            }
        }

        val outName = if ("last_hidden_state" in session.outputInfo) "last_hidden_state" else session.outputInfo.keys.first()
        return inputTensor.use { t ->
            session.run(mapOf(inputName to t)).use { res ->
                val tensor = res.get(outName).get() as OnnxTensor
                val outShape = tensor.info.shape
                val floats = readTensorAsFloatArray(tensor)
                floats to outShape
            }
        }
    }

    private fun encodeReferenceLatents(
        env: OrtEnvironment,
        vaeEncoderFile: File,
        threads: Int,
        bitmap: Bitmap,
        latentH: Int,
        latentW: Int
    ): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val nchw = FloatArray(3 * w * h)
        val plane = w * h
        for (i in 0 until plane) {
            val px = pixels[i]
            nchw[i] = ((px shr 16) and 0xFF) / 127.5f - 1f
            nchw[plane + i] = ((px shr 8) and 0xFF) / 127.5f - 1f
            nchw[2 * plane + i] = (px and 0xFF) / 127.5f - 1f
        }

        val session = createSession(env, vaeEncoderFile, threads)
        try {
            val inName = if ("sample" in session.inputInfo) "sample" else session.inputInfo.keys.first()
            val inInfo = session.inputInfo[inName]?.info as TensorInfo
            val outName = if ("latent_sample" in session.outputInfo) "latent_sample" else session.outputInfo.keys.first()
            val tensor = createFloatOrFp16Tensor(env, nchw, longArrayOf(1L, 3L, h.toLong(), w.toLong()), inInfo.type)
            return tensor.use { t ->
                session.run(mapOf(inName to t)).use { res ->
                    val outTensor = res.get(outName).get() as OnnxTensor
                    val raw = readTensorAsFloatArray(outTensor)
                    val expected = 4 * latentH * latentW
                    FloatArray(expected) { idx ->
                        (raw.getOrElse(idx) { 0f }) * DiffusionSchedulers.LATENT_SCALE_FACTOR
                    }
                }
            }
        } finally {
            runCatching { session.close() }
        }
    }

    private fun runUnetSinglePass(
        env: OrtEnvironment,
        session: OrtSession,
        sampleData: FloatArray,
        sampleDims: LongArray,
        sampleType: OnnxJavaType,
        timestep: Int,
        timestepInfo: TensorInfo,
        hiddenData: FloatArray,
        hiddenDims: LongArray,
        hiddenType: OnnxJavaType,
        guidanceEmb: FloatArray?,
        timestepCondInfo: TensorInfo?,
        outputName: String
    ): FloatArray {
        val sampleTensor = createFloatOrFp16Tensor(env, sampleData, sampleDims, sampleType)
        val timestepTensor = createTimestepTensor(env, timestep, timestepInfo)
        val hiddenTensor = createFloatOrFp16Tensor(env, hiddenData, hiddenDims, hiddenType)
        val condTensor = if (guidanceEmb != null && timestepCondInfo != null) {
            createFloatOrFp16Tensor(
                env,
                guidanceEmb,
                longArrayOf(1L, guidanceEmb.size.toLong()),
                timestepCondInfo.type
            )
        } else null

        val inputs = LinkedHashMap<String, OnnxTensor>(4)
        inputs["sample"] = sampleTensor
        inputs["timestep"] = timestepTensor
        inputs["encoder_hidden_states"] = hiddenTensor
        if (condTensor != null) {
            inputs["timestep_cond"] = condTensor
        }

        return try {
            session.run(inputs).use { res ->
                val outTensor = res.get(outputName).get() as OnnxTensor
                readTensorAsFloatArray(outTensor)
            }
        } finally {
            sampleTensor.close()
            timestepTensor.close()
            hiddenTensor.close()
            condTensor?.close()
        }
    }

    private fun decodeLatentsToBitmap(
        env: OrtEnvironment,
        session: OrtSession,
        latents: FloatArray,
        latentH: Int,
        latentW: Int,
        outW: Int,
        outH: Int
    ): Bitmap {
        val scaled = FloatArray(latents.size) { i -> latents[i] / DiffusionSchedulers.LATENT_SCALE_FACTOR }
        val inName = if ("latent_sample" in session.inputInfo) "latent_sample" else session.inputInfo.keys.first()
        val inInfo = session.inputInfo[inName]?.info as TensorInfo
        val outName = if ("sample" in session.outputInfo) "sample" else session.outputInfo.keys.first()

        val inTensor = createFloatOrFp16Tensor(env, scaled, longArrayOf(1L, 4L, latentH.toLong(), latentW.toLong()), inInfo.type)
        val rgbNchw = inTensor.use { t ->
            session.run(mapOf(inName to t)).use { res ->
                val outTensor = res.get(outName).get() as OnnxTensor
                readTensorAsFloatArray(outTensor)
            }
        }

        val plane = outW * outH
        val pixels = IntArray(plane)
        for (i in 0 until plane) {
            val r = (((rgbNchw[i] * 0.5f) + 0.5f).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val g = (((rgbNchw[plane + i] * 0.5f) + 0.5f).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val b = (((rgbNchw[2 * plane + i] * 0.5f) + 0.5f).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }

    private fun createFloatOrFp16Tensor(
        env: OrtEnvironment,
        data: FloatArray,
        shape: LongArray,
        targetType: OnnxJavaType
    ): OnnxTensor {
        return if (targetType == OnnxJavaType.FLOAT16) {
            val fp16Buf = Fp16Conversions.convertFloatBufferToFp16Buffer(FloatBuffer.wrap(data))
            OnnxTensor.createTensor(env, fp16Buf, shape, OnnxJavaType.FLOAT16)
        } else {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
        }
    }

    private fun createTimestepTensor(
        env: OrtEnvironment,
        timestep: Int,
        info: TensorInfo
    ): OnnxTensor {
        val rawShape = info.shape
        val shape = when {
            rawShape.isEmpty() -> longArrayOf()
            else -> longArrayOf(1L)
        }
        return when (info.type) {
            OnnxJavaType.FLOAT16 -> {
                val fp16 = Fp16Conversions.convertFloatBufferToFp16Buffer(FloatBuffer.wrap(floatArrayOf(timestep.toFloat())))
                OnnxTensor.createTensor(env, fp16, shape, OnnxJavaType.FLOAT16)
            }
            OnnxJavaType.INT64 -> {
                val buf = LongBuffer.wrap(longArrayOf(timestep.toLong()))
                OnnxTensor.createTensor(env, buf, shape)
            }
            OnnxJavaType.INT32 -> {
                val buf = IntBuffer.wrap(intArrayOf(timestep))
                OnnxTensor.createTensor(env, buf, shape)
            }
            else -> {
                val buf = FloatBuffer.wrap(floatArrayOf(timestep.toFloat()))
                OnnxTensor.createTensor(env, buf, shape)
            }
        }
    }

    private fun readTensorAsFloatArray(tensor: OnnxTensor): FloatArray {
        return if (tensor.info.type == OnnxJavaType.FLOAT16) {
            val shortBuf = tensor.shortBuffer
            val n = shortBuf.remaining()
            val out = FloatArray(n)
            for (i in 0 until n) {
                out[i] = Fp16Conversions.fp16ToFloat(shortBuf.get(i))
            }
            out
        } else {
            val floatBuf = tensor.floatBuffer
            val out = FloatArray(floatBuf.remaining())
            floatBuf.get(out)
            out
        }
    }

    private fun loadScaledReferenceBitmap(
        context: Context,
        uri: Uri,
        targetW: Int,
        targetH: Int
    ): Bitmap? {
        return runCatching {
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@runCatching null
            val scale = maxOf(targetW.toFloat() / decoded.width, targetH.toFloat() / decoded.height)
            val sw = (decoded.width * scale).toInt().coerceAtLeast(targetW)
            val sh = (decoded.height * scale).toInt().coerceAtLeast(targetH)
            val scaled = Bitmap.createScaledBitmap(decoded, sw, sh, true)
            if (scaled != decoded) decoded.recycle()
            val x = ((sw - targetW) / 2).coerceAtLeast(0)
            val y = ((sh - targetH) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(scaled, x, y, targetW, targetH)
            if (cropped != scaled) scaled.recycle()
            cropped
        }.getOrNull()
    }

    private suspend fun checkThermalCooldownIfNeeded(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
        val status = runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        return when {
            status >= PowerManager.THERMAL_STATUS_CRITICAL -> {
                delay(1600L)
                "Temperatura crítica detectada: pausa térmica breve entre pasos"
            }
            status >= PowerManager.THERMAL_STATUS_SEVERE -> {
                delay(650L)
                "Temperatura alta: ritmo moderado para proteger el dispositivo"
            }
            else -> null
        }
    }
}
