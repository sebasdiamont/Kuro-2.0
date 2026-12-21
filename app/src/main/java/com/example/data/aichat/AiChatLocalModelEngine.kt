package com.example.data.aichat

import android.content.Context
import com.example.data.reader.LocalProseModelCatalog
import com.example.data.reader.LocalProseTranslationManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Dedicated on-device LiteRT-LM (`0.16.1`) runner for user-imported private AI Chat models
 * (`.litertlm` / `.task`). Keeps its own native [Engine], [Mutex], shader cache, and
 * storage boundary (`filesDir/ai_chat_models/`), completely separate from the manga/book
 * translator's model catalog.
 *
 * All static initialization avoids JNI calls so pure-JVM unit tests stay safe.
 */
object AiChatLocalModelEngine {

    private const val GPU_INIT_TIMEOUT_MS = 25_000L
    private const val CPU_INIT_TIMEOUT_MS = 60_000L
    private const val STALL_TIMEOUT_MS = 45_000L
    private const val TOTAL_GEN_TIMEOUT_MS = 180_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineMutex = Mutex()
    private val failedGpuModelIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val nativeLogConfigured = AtomicBoolean(false)
    private val initExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "KuroLiteRtInit").apply { isDaemon = true }
    }

    @Volatile
    private var loadedEngine: Engine? = null

    @Volatile
    private var loadedModelKey: String? = null

    @Volatile
    private var loadedUsingGpu: Boolean = false

    @Volatile
    private var loadedContextTokens: Int = 0

    @Volatile
    private var activeConversationRef: Conversation? = null

    @Volatile
    private var activeConversationId: String? = null

    private val activeCancelRequested = AtomicBoolean(false)

    private val _loadedModelId = MutableStateFlow<String?>(null)
    val loadedModelId: StateFlow<String?> = _loadedModelId.asStateFlow()

    private val _loadedBackendLabel = MutableStateFlow("")
    val loadedBackendLabel: StateFlow<String> = _loadedBackendLabel.asStateFlow()

    private val _isLoadingModel = MutableStateFlow(false)
    val isLoadingModel: StateFlow<Boolean> = _isLoadingModel.asStateFlow()

    private val _metrics = MutableStateFlow(AiChatLocalMetrics())
    val metrics: StateFlow<AiChatLocalMetrics> = _metrics.asStateFlow()

    fun cancelActiveGeneration(conversationId: String? = null) {
        val currentId = activeConversationId
        if (conversationId == null || currentId == conversationId) {
            activeCancelRequested.set(true)
            runCatching { activeConversationRef?.cancelProcess() }
        }
        AiChatGgufEngine.cancelActive(conversationId)
    }

    suspend fun generateStream(
        context: Context,
        conversationId: String,
        model: AiChatLocalModel,
        prompt: AiChatBuiltPrompt,
        charName: String,
        userName: String,
        params: AiChatGenerationParams,
        stream: Boolean,
        onDelta: (String) -> Unit
    ): AiChatCompletionResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val modelFile = resolveConfinedModelFile(appCtx, model)
            ?: return@withContext AiChatCompletionResult.Failure(
                "El archivo del modelo privado «${model.displayName}» no se encuentra o está fuera de la carpeta de modelos. Impórtalo de nuevo."
            )

        val validated = params.validatedFor(AiChatProviderFormat.LOCAL_PRIVATE_MODEL)
        val contextTokens = AiChatLocalModelValidator.clampContextTokens(model.contextTokens)
        val userText = AiChatLocalModelValidator.buildTranscriptUserPrompt(prompt.messages, charName, userName)
        val systemText = prompt.systemPrompt.ifBlank { "Eres $charName. Responde de forma natural en español." }
        val estimatedInputTokens = AiChatLocalModelValidator.estimateTokens(systemText) +
            AiChatLocalModelValidator.estimateTokens(userText) + 40
        val remainingTokens = contextTokens - estimatedInputTokens
        if (remainingTokens < 48) {
            return@withContext AiChatCompletionResult.Failure(
                "El texto enviado (~$estimatedInputTokens tokens) supera el límite de «${model.displayName}» ($contextTokens tokens en total). Toca el contador de tokens en el chat para desactivar secciones largas o activar el ajuste automático."
            )
        }
        val maxOutput = validated.maxOutputTokens.coerceAtMost(remainingTokens.coerceAtLeast(64))

        // Route quantized GGUF models to native llama.cpp engine
        if (model.isGguf() || GgufMetadataParser.hasGgufMagic(modelFile)) {
            engineMutex.withLock { closeEngineLocked() }
            runCatching { LocalProseTranslationManager.unloadModel() }
            _loadedModelId.value = model.id
            val mirrorJob = scope.launch {
                AiChatGgufEngine.isLoading.collect { loading ->
                    _isLoadingModel.value = loading
                }
            }
            val ggufRes = try {
                AiChatGgufEngine.generate(
                    context = appCtx,
                    conversationId = conversationId,
                    model = model,
                    modelFile = modelFile,
                    systemPrompt = systemText,
                    userPrompt = userText,
                    maxOutputTokens = maxOutput,
                    stream = stream,
                    onDelta = onDelta,
                    charName = charName,
                    thinkingLevel = validated.resolvedThinkingLevel
                )
            } catch (ce: CancellationException) {
                AiChatCompletionResult.Cancelled("")
            } catch (t: Throwable) {
                AiChatCompletionResult.Failure(
                    "No se pudo iniciar el motor local GGUF para «${model.displayName}»: ${t.message?.take(180).orEmpty()}"
                )
            } finally {
                mirrorJob.cancel()
                _isLoadingModel.value = false
            }
            _loadedBackendLabel.value = runCatching { AiChatGgufEngine.loadedBackendLabel.value }.getOrDefault("")
            runCatching { _metrics.value = AiChatGgufEngine.metrics.value }
            if (_loadedBackendLabel.value.isBlank()) {
                _loadedModelId.value = null
            }
            return@withContext ggufRes
        }

        val accumulated = StringBuilder()
        return@withContext try {
            val startGenMs = System.currentTimeMillis()
            val resultText = engineMutex.withLock {
                AiChatGgufEngine.unload()
                val engine = ensureEngineLoadedLocked(appCtx, model, modelFile, contextTokens)
                runConversationLocked(
                    engine = engine,
                    conversationId = conversationId,
                    systemPrompt = systemText,
                    userPrompt = userText,
                    params = validated,
                    maxOutputTokens = maxOutput,
                    stream = stream,
                    accumulated = accumulated,
                    onDelta = onDelta
                )
            }
            if (resultText.isNotEmpty()) {
                val elapsed = (System.currentTimeMillis() - startGenMs).coerceAtLeast(1L)
                val tokEst = AiChatLocalModelValidator.estimateTokens(resultText)
                _metrics.value = AiChatLocalMetrics(
                    tokensPerSecond = (tokEst * 1000.0) / elapsed.toDouble(),
                    generatedTokens = tokEst,
                    elapsedMs = elapsed,
                    loadProgress = 1f,
                    backendEngine = _loadedBackendLabel.value.ifBlank { "LiteRT-LM" },
                    lastUpdatedMs = System.currentTimeMillis()
                )
                AiChatCompletionResult.Success(resultText)
            } else {
                AiChatCompletionResult.Failure("El modelo privado finalizó sin devolver texto.")
            }
        } catch (ce: CancellationException) {
            val partial = synchronized(accumulated) { accumulated.toString() }
            AiChatCompletionResult.Cancelled(partial)
        } catch (_: OutOfMemoryError) {
            runCatching { unloadModel() }
            AiChatCompletionResult.Failure(
                "Memoria RAM insuficiente para ejecutar «${model.displayName}». Prueba a reducir su ventana de contexto o usar un archivo más ligero.",
                partialText = synchronized(accumulated) { accumulated.toString() }
            )
        } catch (t: Throwable) {
            val partial = synchronized(accumulated) { accumulated.toString() }
            if (activeCancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled(partial)
            }
            val rawMsg = t.message?.takeIf { it.isNotBlank() }.orEmpty()
            val isMemory = rawMsg.contains("memory", ignoreCase = true) ||
                rawMsg.contains("oom", ignoreCase = true) ||
                rawMsg.contains("alloc", ignoreCase = true)
            val isContextLimit = rawMsg.contains("kv-cache", ignoreCase = true) ||
                rawMsg.contains("kv cache", ignoreCase = true) ||
                rawMsg.contains("max_num_tokens", ignoreCase = true) ||
                rawMsg.contains("maxnumtokens", ignoreCase = true) ||
                rawMsg.contains("token", ignoreCase = true) && (
                    rawMsg.contains("limit", ignoreCase = true) ||
                        rawMsg.contains("exceed", ignoreCase = true) ||
                        rawMsg.contains("reach", ignoreCase = true)
                    ) ||
                rawMsg.contains("context length", ignoreCase = true)
            if (isMemory) {
                runCatching { unloadModel() }
            }
            val friendly = when {
                isMemory -> "RAM insuficiente para «${model.displayName}». Reduce el contexto o prueba un modelo más ligero."
                isContextLimit -> "Se superó el límite de contexto del modelo local ($contextTokens tokens en total entre la ficha, el historial y la respuesta; estimado enviado: ~$estimatedInputTokens tok). Toca el contador de tokens en la barra de chat para ver qué se envía y controlarlo."
                rawMsg.isNotEmpty() -> "Error al ejecutar «${model.displayName}»: ${rawMsg.take(220)}"
                else -> "Error al ejecutar el modelo privado «${model.displayName}»."
            }
            AiChatCompletionResult.Failure(friendly, partialText = partial)
        } finally {
            activeConversationRef = null
            activeConversationId = null
            activeCancelRequested.set(false)
        }
    }

    suspend fun testModel(context: Context, model: AiChatLocalModel): Result<String> {
        val prompt = AiChatBuiltPrompt(
            systemPrompt = "Responde únicamente con OK.",
            messages = listOf(AiChatPromptMessage("user", "OK")),
            omittedEarlierCount = 0
        )
        val params = AiChatGenerationParams(temperature = 0.0f, topP = 1.0f, topK = 16, maxOutputTokens = 32)
        return when (
            val res = generateStream(
                context = context,
                conversationId = "test_${model.id}",
                model = model,
                prompt = prompt,
                charName = "Asistente",
                userName = AI_CHAT_DEFAULT_USER_NAME,
                params = params,
                stream = false,
                onDelta = {}
            )
        ) {
            is AiChatCompletionResult.Success -> {
                val backend = _loadedBackendLabel.value.ifBlank { "LiteRT-LM" }
                Result.success("Modelo «${model.displayName}» listo en $backend.")
            }
            is AiChatCompletionResult.Cancelled -> Result.failure(IllegalStateException("Prueba cancelada."))
            is AiChatCompletionResult.Failure -> Result.failure(IllegalStateException(res.message))
        }
    }

    suspend fun unloadModel() {
        engineMutex.withLock {
            closeEngineLocked()
        }
        AiChatGgufEngine.unload()
        _loadedModelId.value = null
        _loadedBackendLabel.value = ""
    }

    suspend fun unloadModelIfMatches(modelId: String) {
        engineMutex.withLock {
            if (loadedModelKey == modelId) {
                closeEngineLocked()
            }
        }
        AiChatGgufEngine.unloadIfMatches(modelId)
        if (_loadedModelId.value == modelId) {
            _loadedModelId.value = null
            _loadedBackendLabel.value = ""
        }
    }

    fun unloadModelAsync() {
        scope.launch {
            runCatching { unloadModel() }
        }
    }

    private suspend fun ensureEngineLoadedLocked(
        appCtx: Context,
        model: AiChatLocalModel,
        modelFile: File,
        contextTokens: Int
    ): Engine {
        val existing = loadedEngine
        val wantGpu = model.preferGpu && model.id !in failedGpuModelIds
        if (existing != null &&
            existing.isInitialized() &&
            loadedModelKey == model.id &&
            loadedUsingGpu == wantGpu &&
            loadedContextTokens == contextTokens
        ) {
            return existing
        }

        _isLoadingModel.value = true
        try {
            closeEngineLocked()
            // Release any cached translator LLM so two multi-GB engines don't compete for RAM.
            runCatching { LocalProseTranslationManager.unloadModel() }

            if (nativeLogConfigured.compareAndSet(false, true)) {
                runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
            }

            val safeId = AiChatUrlValidator.sanitizeId(model.id)
            val cacheDir = File(appCtx.cacheDir, "kuro_aichat_litertlm_cache/$safeId")
                .apply { mkdirs() }
                .absolutePath

            if (wantGpu) {
                var gpuEngine: Engine? = null
                try {
                    gpuEngine = Engine(
                        EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = Backend.GPU(),
                            maxNumTokens = contextTokens,
                            cacheDir = cacheDir
                        )
                    )
                    val targetGpu = gpuEngine
                    val gpuOk = runInitWithTimeout(GPU_INIT_TIMEOUT_MS) {
                        targetGpu.initialize()
                    }
                    if (!gpuOk) {
                        throw IllegalStateException("GPU OpenCL tardó más de ${GPU_INIT_TIMEOUT_MS / 1000}s al inicializar.")
                    }
                    loadedEngine = gpuEngine
                    loadedModelKey = model.id
                    loadedUsingGpu = true
                    loadedContextTokens = contextTokens
                    _loadedModelId.value = model.id
                    _loadedBackendLabel.value = "GPU OpenCL"
                    return gpuEngine
                } catch (_: Throwable) {
                    failedGpuModelIds.add(model.id)
                    runCatching { gpuEngine?.close() }
                    runCatching { closeEngineLocked() }
                }
            }

            val threads = LocalProseModelCatalog.optimalCpuThreads(Runtime.getRuntime().availableProcessors())
            val cpuEngine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(threadCount = threads),
                    maxNumTokens = contextTokens,
                    cacheDir = cacheDir
                )
            )
            try {
                val cpuOk = runInitWithTimeout(CPU_INIT_TIMEOUT_MS) {
                    cpuEngine.initialize()
                }
                if (!cpuOk) {
                    throw IllegalStateException("Tiempo de espera agotado al inicializar «${model.displayName}» en CPU (${CPU_INIT_TIMEOUT_MS / 1000}s).")
                }
            } catch (t: Throwable) {
                runCatching { cpuEngine.close() }
                throw t
            }
            loadedEngine = cpuEngine
            loadedModelKey = model.id
            loadedUsingGpu = false
            loadedContextTokens = contextTokens
            _loadedModelId.value = model.id
            _loadedBackendLabel.value = "CPU ($threads hilos)"
            return cpuEngine
        } finally {
            _isLoadingModel.value = false
        }
    }

    private suspend fun runInitWithTimeout(timeoutMs: Long, block: () -> Unit): Boolean {
        val outcome = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Result<Unit>> { cont ->
                initExecutor.execute {
                    val res = runCatching { block() }
                    if (cont.isActive) cont.resume(res)
                }
            }
        } ?: return false
        outcome.getOrThrow()
        return true
    }

    private suspend fun runConversationLocked(
        engine: Engine,
        conversationId: String,
        systemPrompt: String,
        userPrompt: String,
        params: AiChatGenerationParams,
        maxOutputTokens: Int,
        stream: Boolean,
        accumulated: StringBuilder,
        onDelta: (String) -> Unit
    ): String {
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(
                topK = (params.topK ?: 40).coerceIn(1, 100),
                topP = params.topP.toDouble().coerceIn(0.05, 1.0),
                temperature = params.temperature.toDouble().coerceIn(0.0, 2.0)
            ),
            automaticToolCalling = false,
            maxOutputToken = maxOutputTokens
        )

        return engine.createConversation(convConfig).use { conversation ->
            activeCancelRequested.set(false)
            activeConversationRef = conversation
            activeConversationId = conversationId
            suspendCancellableCoroutine { cont ->
                val finished = AtomicBoolean(false)
                val errorRef = AtomicReference<Throwable?>(null)
                val startedAtMs = System.currentTimeMillis()
                val lastActivityAtMs = AtomicLong(startedAtMs)

                val watchdogJob = scope.launch {
                    while (!finished.get()) {
                        delay(2_000L)
                        if (finished.get()) break
                        val now = System.currentTimeMillis()
                        val stalled = (now - lastActivityAtMs.get()) >= STALL_TIMEOUT_MS
                        val expired = (now - startedAtMs) >= TOTAL_GEN_TIMEOUT_MS
                        if (stalled || expired) {
                            if (finished.compareAndSet(false, true)) {
                                runCatching { conversation.cancelProcess() }
                                val msg = if (stalled) {
                                    "El modelo local dejó de responder durante ${STALL_TIMEOUT_MS / 1000}s. Prueba un modelo más ligero o vuelve a intentar."
                                } else {
                                    "La generación local superó el límite de ${TOTAL_GEN_TIMEOUT_MS / 1000}s."
                                }
                                if (cont.isActive) {
                                    cont.resumeWithException(IllegalStateException(msg))
                                }
                            }
                            break
                        }
                    }
                }

                cont.invokeOnCancellation {
                    finished.set(true)
                    watchdogJob.cancel()
                    runCatching { conversation.cancelProcess() }
                }

                val callback = object : MessageCallback {
                    override fun onMessage(message: Message) {
                        if (finished.get()) return
                        val piece = message.toString()
                        if (piece.isNotEmpty()) {
                            lastActivityAtMs.set(System.currentTimeMillis())
                            synchronized(accumulated) { accumulated.append(piece) }
                            if (stream) {
                                onDelta(piece)
                            }
                        }
                    }

                    override fun onDone() {
                        if (!finished.compareAndSet(false, true)) return
                        watchdogJob.cancel()
                        val err = errorRef.get()
                        if (err != null) {
                            if (cont.isActive) cont.resumeWithException(err)
                        } else {
                            val result = synchronized(accumulated) { accumulated.toString() }
                            if (cont.isActive) cont.resume(result)
                        }
                    }

                    override fun onError(throwable: Throwable) {
                        errorRef.compareAndSet(null, throwable)
                        if (!finished.compareAndSet(false, true)) return
                        watchdogJob.cancel()
                        if (cont.isActive) cont.resumeWithException(throwable)
                    }
                }

                try {
                    conversation.sendMessageAsync(
                        text = userPrompt,
                        callback = callback,
                        maxOutputToken = maxOutputTokens
                    )
                } catch (t: Throwable) {
                    if (finished.compareAndSet(false, true)) {
                        watchdogJob.cancel()
                        if (cont.isActive) cont.resumeWithException(t)
                    }
                }
            }
        }
    }

    private fun closeEngineLocked() {
        val current = loadedEngine
        loadedEngine = null
        loadedModelKey = null
        loadedUsingGpu = false
        loadedContextTokens = 0
        _loadedModelId.value = null
        _loadedBackendLabel.value = ""
        if (current != null) {
            runCatching { current.close() }
        }
    }

    private fun resolveConfinedModelFile(appCtx: Context, model: AiChatLocalModel): File? {
        if (model.filePath.isBlank()) return null
        return runCatching {
            val modelsRoot = File(appCtx.filesDir, "ai_chat_models")
            val canonicalRoot = modelsRoot.canonicalPath + File.separator
            val file = File(model.filePath)
            if (file.canonicalPath.startsWith(canonicalRoot) && file.isFile && file.length() > 0L) {
                file
            } else {
                null
            }
        }.getOrNull()
    }
}
