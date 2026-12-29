package com.example.data.aichat

import android.app.ActivityManager
import android.content.Context
import com.example.data.reader.LocalProseModelCatalog
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

data class AiChatLocalMetrics(
    val tokensPerSecond: Double = 0.0,
    val generatedTokens: Int = 0,
    val elapsedMs: Long = 0L,
    val modelLoadMs: Long = 0L,
    val loadProgress: Float = 0f,
    val backendEngine: String = "",
    val lastUpdatedMs: Long = 0L
)

/**
 * Native `llama.cpp` runner for quantized `.gguf` models powered by
 * `dev.ffmpegkit-maintained:llama-android` (prebuilt `arm64-v8a` AAR).
 *
 * Includes pre-flight GGUF integrity verification, expected catalog size checking,
 * RAM headroom protection (auto-stepping context down before failing gracefully
 * instead of triggering Android LMK instant app kill), cancellable timeouts so slow
 * or stuck native calls never freeze the chat forever, and a native-crash sentinel
 * file so even hard SIGSEGV/SIGABRT/LMK kills are diagnosed clearly on next launch.
 */
object AiChatGgufEngine {

    private const val CRASH_SENTINEL_NAME = "ai_chat_gguf_loading.flag"
    private const val MIN_VALID_GGUF_BYTES = 1024L * 1024L
    private const val RAM_HEADROOM_BYTES = 320L * 1024L * 1024L
    private const val LOAD_TIMEOUT_MS = 90_000L
    private const val COMPLETE_TIMEOUT_MS = 180_000L

    private val mutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)
    private val nativeCallInFlight = AtomicBoolean(false)
    private val pendingReleaseAfterNative = AtomicBoolean(false)
    private val nativeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "KuroGgufNative").apply { isDaemon = true }
    }

    @Volatile
    private var loadedModelId: String? = null

    @Volatile
    private var loadedContextTokens: Int = 0

    @Volatile
    private var loadedThreads: Int = 0

    @Volatile
    private var completeAction: (suspend (prompt: String, systemPrompt: String, maxTokens: Int) -> Pair<String, Double>)? = null

    @Volatile
    private var releaseAction: (() -> Unit)? = null

    @Volatile
    private var activeConversationId: String? = null

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadedBackendLabel = MutableStateFlow("")
    val loadedBackendLabel: StateFlow<String> = _loadedBackendLabel.asStateFlow()

    private val _metrics = MutableStateFlow(AiChatLocalMetrics())
    val metrics: StateFlow<AiChatLocalMetrics> = _metrics.asStateFlow()

    fun cancelActive(conversationId: String? = null) {
        if (conversationId == null || activeConversationId == conversationId) {
            cancelRequested.set(true)
        }
    }

    /**
     * Checks whether the previous app session died natively (SIGSEGV/SIGABRT/LMK) while
     * loading a GGUF model and clears the sentinel so the app never loops silently.
     */
    fun consumePreviousNativeCrash(context: Context): String? = runCatching {
        val flag = File(context.applicationContext.filesDir, CRASH_SENTINEL_NAME)
        if (!flag.isFile) return null
        val content = flag.readText(Charsets.UTF_8).trim()
        flag.delete()
        if (content.isBlank()) null else content
    }.getOrNull()

    suspend fun generate(
        context: Context,
        conversationId: String,
        model: AiChatLocalModel,
        modelFile: File,
        systemPrompt: String,
        userPrompt: String,
        maxOutputTokens: Int,
        stream: Boolean,
        onDelta: (String) -> Unit,
        charName: String = "",
        thinkingLevel: AiChatThinkingLevel = AiChatThinkingLevel.AUTO
    ): AiChatCompletionResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext

        if (nativeCallInFlight.get()) {
            return@withContext AiChatCompletionResult.Failure(
                "El motor local aún está cerrando la operación anterior. Espera unos segundos e inténtalo de nuevo."
            )
        }

        // 1. Strict file & GGUF header validation before invoking native C++ loader
        if (!modelFile.isFile || modelFile.length() < MIN_VALID_GGUF_BYTES) {
            return@withContext AiChatCompletionResult.Failure(
                "El archivo «${model.fileName}» está incompleto o vacío. Descárgalo o impórtalo de nuevo."
            )
        }
        val catalogSpec = AiChatUncensoredCatalog.findById(model.repoCatalogId)
        if (catalogSpec != null && catalogSpec.sizeBytes > 0L) {
            val minExpected = (catalogSpec.sizeBytes * 0.96).toLong()
            if (modelFile.length() < minExpected) {
                val gotMb = modelFile.length() / (1024L * 1024L)
                val expMb = catalogSpec.sizeBytes / (1024L * 1024L)
                return@withContext AiChatCompletionResult.Failure(
                    "La descarga de «${model.displayName}» está incompleta ($gotMb MB de $expMb MB). Elimínalo y vuelve a descargarlo para evitar cierres."
                )
            }
        }
        if (!GgufMetadataParser.hasGgufMagic(modelFile)) {
            return@withContext AiChatCompletionResult.Failure(
                "El archivo «${model.fileName}» no tiene una cabecera GGUF válida o está dañado."
            )
        }
        val alreadyLoadedSameModel = loadedModelId == model.id && completeAction != null
        val parsedMeta = if (alreadyLoadedSameModel) null else GgufMetadataParser.parse(modelFile)
        if (parsedMeta != null && (!parsedMeta.isValid || parsedMeta.tensorCount <= 0L)) {
            return@withContext AiChatCompletionResult.Failure(
                "Los metadatos GGUF de «${model.displayName}» están corruptos o vacíos. Descárgalo de nuevo."
            )
        }
        val detectedArch = parsedMeta?.architecture?.ifBlank { model.architecture } ?: model.architecture

        // 2. RAM headroom pre-flight check to prevent Android LMK / native bad_alloc kills
        val requestedCtx = AiChatLocalModelValidator.clampContextTokens(model.contextTokens)
        var availRamBytes = readAvailableRamBytes(appCtx)
        var effectiveContextTokens = chooseSafeContextTokens(
            requestedCtx = requestedCtx,
            modelSizeBytes = modelFile.length(),
            availRamBytes = availRamBytes
        )
        if (effectiveContextTokens == null || effectiveContextTokens < requestedCtx) {
            runCatching { System.gc() }
            availRamBytes = readAvailableRamBytes(appCtx)
            effectiveContextTokens = chooseSafeContextTokens(
                requestedCtx = requestedCtx,
                modelSizeBytes = modelFile.length(),
                availRamBytes = availRamBytes
            )
        }
        if (effectiveContextTokens == null) {
            val minNeededBytes = (modelFile.length() * 1.12) + (90L * 1024L * 1024L) + RAM_HEADROOM_BYTES
            val needGb = String.format(Locale.US, "%.1f", minNeededBytes / (1024.0 * 1024.0 * 1024.0))
            val freeGb = String.format(Locale.US, "%.1f", availRamBytes / (1024.0 * 1024.0 * 1024.0))
            return@withContext AiChatCompletionResult.Failure(
                "RAM libre insuficiente para cargar «${model.displayName}» (tienes ~$freeGb GB libres y este modelo requiere ~$needGb GB). Cierra otras apps o usa un modelo más ligero (p. ej. Gemma 2 2B, Qwen 2.5 1.5B o Llama 3.2 1B)."
            )
        }

        val threads = resolveThreads(model)
        val safeChar = charName.trim()
        val defaultSys = if (safeChar.isNotEmpty()) {
            "Eres $safeChar. Habla y actúa SIEMPRE en primera persona como $safeChar. Nunca respondas como un asistente de IA ni salgas del personaje."
        } else {
            "Responde de forma directa, natural y fiel al rol indicado."
        }
        val baseSystem = systemPrompt.trim().ifEmpty { defaultSys }
        val rawSystem = if (safeChar.isNotEmpty() && !baseSystem.contains("en primera persona", ignoreCase = true)) {
            "Eres $safeChar. Habla y actúa SIEMPRE en primera persona como $safeChar. No salgas del personaje ni antepongas «$safeChar:».\n\n$baseSystem"
        } else {
            baseSystem
        }
        val safeMaxTokens = maxOutputTokens.coerceIn(
            32,
            (effectiveContextTokens / 2).coerceIn(32, 1024)
        )
        val inputBudgetTokens = (effectiveContextTokens - safeMaxTokens - 48).coerceAtLeast(128)
        val safeSystem = trimToApproxTokens(rawSystem, (inputBudgetTokens / 2).coerceAtLeast(64))
        val sysTokens = AiChatLocalModelValidator.estimateTokens(safeSystem)
        val userBudgetTokens = (inputBudgetTokens - sysTokens).coerceAtLeast(64)
        val basePrompt = trimTailToApproxTokens(
            userPrompt.trim().ifEmpty { "Continúa la conversación de forma natural." },
            userBudgetTokens
        )
        val isQwen3Model = model.displayName.contains("qwen 3", ignoreCase = true) ||
            model.displayName.contains("qwen3", ignoreCase = true) ||
            model.fileName.contains("qwen3", ignoreCase = true) ||
            detectedArch.equals("qwen3", ignoreCase = true)
        val isReasoningModel = model.displayName.contains("deepseek", ignoreCase = true) ||
            model.displayName.contains("r1", ignoreCase = true) ||
            catalogSpec?.badgeLabel.orEmpty().contains("razonamiento", ignoreCase = true)
        val thinkingHint = when (thinkingLevel) {
            AiChatThinkingLevel.OFF -> if (isReasoningModel) "\nResponde directamente sin razonamiento largo." else ""
            AiChatThinkingLevel.LOW -> "\nPiensa de forma muy breve antes de responder."
            AiChatThinkingLevel.MEDIUM -> "\nPiensa de forma equilibrada antes de responder."
            AiChatThinkingLevel.HIGH -> "\nAnaliza con profundidad antes de responder."
            AiChatThinkingLevel.AUTO -> ""
        }
        val safePrompt = when {
            isQwen3Model && !basePrompt.contains("/no_think") && !basePrompt.contains("/think") -> {
                when (thinkingLevel) {
                    AiChatThinkingLevel.AUTO, AiChatThinkingLevel.OFF -> "$basePrompt\n/no_think"
                    AiChatThinkingLevel.LOW, AiChatThinkingLevel.MEDIUM, AiChatThinkingLevel.HIGH ->
                        "$basePrompt$thinkingHint\n/think"
                }
            }
            thinkingHint.isNotEmpty() -> "$basePrompt$thinkingHint"
            else -> basePrompt
        }

        activeConversationId = conversationId
        cancelRequested.set(false)
        val accumulated = StringBuilder()

        return@withContext try {
            val runner = mutex.withLock {
                ensureLoadedLocked(
                    appCtx = appCtx,
                    model = model,
                    modelFile = modelFile,
                    contextTokens = effectiveContextTokens,
                    threads = threads,
                    arch = detectedArch
                )
            }
            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled("")
            }

            val startMs = System.currentTimeMillis()
            val (rawText, reportedTps) = runner(safePrompt, safeSystem, safeMaxTokens)
            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled("")
            }

            val parsed = AiChatTextParser.splitThinking(rawText.trim())
            val cleanedAnswer = AiChatTextParser.stripSpeakerPrefix(parsed.answer.trim(), safeChar).trim()
            val finalText = when {
                parsed.thinking.isNotEmpty() && cleanedAnswer.isNotEmpty() ->
                    "<think>\n${parsed.thinking}\n</think>\n\n$cleanedAnswer"
                parsed.thinking.isNotEmpty() ->
                    "<think>\n${parsed.thinking}\n</think>"
                else -> cleanedAnswer
            }
            if (finalText.isEmpty()) {
                return@withContext AiChatCompletionResult.Failure(
                    "El modelo «${model.displayName}» finalizó sin devolver texto. Pulsa Reintentar o prueba con otra indicación."
                )
            }

            val tokenEstimate = AiChatLocalModelValidator.estimateTokens(finalText)
            val computedTps = if (reportedTps > 0.0) {
                reportedTps
            } else {
                (tokenEstimate * 1000.0) / elapsedMs.toDouble()
            }

            _metrics.value = _metrics.value.copy(
                tokensPerSecond = computedTps,
                generatedTokens = tokenEstimate,
                elapsedMs = elapsedMs,
                loadProgress = 1f,
                backendEngine = "llama.cpp CPU ($effectiveContextTokens ctx)",
                lastUpdatedMs = System.currentTimeMillis()
            )

            synchronized(accumulated) { accumulated.append(finalText) }
            if (stream) {
                emitChunkedText(finalText, onDelta)
            }
            AiChatCompletionResult.Success(finalText)
        } catch (ce: CancellationException) {
            AiChatCompletionResult.Cancelled(synchronized(accumulated) { accumulated.toString() })
        } catch (_: OutOfMemoryError) {
            runCatching { unload() }
            AiChatCompletionResult.Failure(
                "Memoria RAM insuficiente para ejecutar «${model.displayName}». Prueba un modelo más ligero (Gemma 2 2B / Qwen 2.5 1.5B)."
            )
        } catch (t: UnsatisfiedLinkError) {
            runCatching { unload() }
            AiChatCompletionResult.Failure(
                "El motor nativo llama.cpp no es compatible con la arquitectura de este dispositivo (${t.message?.take(120).orEmpty()})."
            )
        } catch (t: NoClassDefFoundError) {
            runCatching { unload() }
            AiChatCompletionResult.Failure(
                "No se pudo inicializar el motor llama.cpp en esta compilación (${t.message?.take(120).orEmpty()})."
            )
        } catch (t: Throwable) {
            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled(synchronized(accumulated) { accumulated.toString() })
            }
            val msg = t.message?.takeIf { it.isNotBlank() }.orEmpty()
            val archHint = if (detectedArch.contains("gemma4", ignoreCase = true) ||
                msg.contains("unknown model architecture", ignoreCase = true)
            ) {
                " Es posible que esta versión de llama.cpp no soporte la arquitectura «$detectedArch». Prueba Gemma 2 2B, Llama 3.2, Dolphin o Phi-3.5."
            } else ""
            AiChatCompletionResult.Failure(
                if (msg.isNotEmpty()) {
                    "Error al ejecutar «${model.displayName}»: ${msg.take(220)}$archHint"
                } else {
                    "Error al ejecutar el modelo «${model.displayName}».$archHint"
                }
            )
        } finally {
            activeConversationId = null
            cancelRequested.set(false)
        }
    }

    suspend fun unload() {
        mutex.withLock {
            closeLocked()
        }
    }

    suspend fun unloadIfMatches(modelId: String) {
        mutex.withLock {
            if (loadedModelId == modelId) {
                closeLocked()
            }
        }
    }

    private suspend fun <T> runNativeWithTimeout(
        timeoutMs: Long,
        timeoutMessage: String,
        onAbandoned: ((T) -> Unit)? = null,
        block: suspend () -> T
    ): T {
        if (!nativeCallInFlight.compareAndSet(false, true)) {
            throw IllegalStateException("El motor local sigue ocupado con la solicitud anterior.")
        }
        val abandoned = AtomicBoolean(false)
        val resultRef = AtomicReference<Result<T>?>(null)
        val completed = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Result<T>> { cont ->
                nativeExecutor.execute {
                    val outcome = try {
                        val value = runBlocking { block() }
                        if ((abandoned.get() || !cont.isActive) && onAbandoned != null) {
                            runCatching { onAbandoned(value) }
                        }
                        Result.success(value)
                    } catch (t: Throwable) {
                        Result.failure(t)
                    } finally {
                        nativeCallInFlight.set(false)
                        if (pendingReleaseAfterNative.getAndSet(false)) {
                            runCatching { releaseAction?.invoke() }
                            completeAction = null
                            releaseAction = null
                            loadedModelId = null
                            loadedContextTokens = 0
                            loadedThreads = 0
                            _loadedBackendLabel.value = ""
                        }
                    }
                    resultRef.set(outcome)
                    if (cont.isActive) {
                        cont.resume(outcome)
                    }
                }
            }
        }
        if (completed == null) {
            abandoned.set(true)
            if (cancelRequested.get()) {
                throw CancellationException("Generación local cancelada")
            }
            throw IllegalStateException(timeoutMessage)
        }
        return completed.getOrThrow()
    }

    private suspend fun ensureLoadedLocked(
        appCtx: Context,
        model: AiChatLocalModel,
        modelFile: File,
        contextTokens: Int,
        threads: Int,
        arch: String
    ): suspend (String, String, Int) -> Pair<String, Double> {
        val existing = completeAction
        if (existing != null &&
            loadedModelId == model.id &&
            loadedContextTokens == contextTokens &&
            loadedThreads == threads
        ) {
            return existing
        }

        _isLoading.value = true
        _metrics.value = _metrics.value.copy(
            loadProgress = 0.15f,
            backendEngine = "llama.cpp (GGUF)"
        )
        val sentinelFile = File(appCtx.filesDir, CRASH_SENTINEL_NAME)
        try {
            closeLocked()
            // Avoid redundant GC pause before load unless RAM was actually tight earlier

            // Record sentinel right before native load so a SIGSEGV/LMK kill is diagnosable on next launch
            runCatching {
                val archNote = if (arch.isNotBlank()) " [$arch]" else ""
                sentinelFile.writeText("${model.displayName}$archNote", Charsets.UTF_8)
            }

            val loadStart = System.currentTimeMillis()
            val nativeModel = runNativeWithTimeout(
                timeoutMs = LOAD_TIMEOUT_MS,
                timeoutMessage = "Tiempo de espera agotado al cargar «${model.displayName}» (${LOAD_TIMEOUT_MS / 1000}s). Prueba un modelo más ligero o reduce el contexto.",
                onAbandoned = { lateModel -> runCatching { Llama.releaseModel(lateModel) } }
            ) {
                Llama.loadModel(
                    modelPath = modelFile.absolutePath,
                    config = LlamaConfig(
                        contextSize = contextTokens,
                        threads = threads
                    )
                )
            }
            // Native load succeeded cleanly -> remove crash sentinel
            runCatching { sentinelFile.delete() }
            val loadElapsed = (System.currentTimeMillis() - loadStart).coerceAtLeast(1L)

            val runner: suspend (String, String, Int) -> Pair<String, Double> =
                { prompt, sysPrompt, maxTok ->
                    runNativeWithTimeout(
                        timeoutMs = COMPLETE_TIMEOUT_MS,
                        timeoutMessage = "El modelo local tardó demasiado (${COMPLETE_TIMEOUT_MS / 1000}s) en responder. Prueba con un mensaje más corto o un modelo más pequeño (1B–2B)."
                    ) {
                        val res = Llama.complete(
                            model = nativeModel,
                            prompt = prompt,
                            systemPrompt = sysPrompt,
                            maxTokens = maxTok
                        )
                        res.text to res.tokensPerSecond.toDouble()
                    }
                }
            val releaser: () -> Unit = {
                runCatching { Llama.releaseModel(nativeModel) }
            }

            completeAction = runner
            releaseAction = releaser
            loadedModelId = model.id
            loadedContextTokens = contextTokens
            loadedThreads = threads
            val label = "llama.cpp CPU ($threads hilos · $contextTokens ctx)"
            _loadedBackendLabel.value = label
            _metrics.value = _metrics.value.copy(
                modelLoadMs = loadElapsed,
                loadProgress = 1f,
                backendEngine = label,
                lastUpdatedMs = System.currentTimeMillis()
            )
            return runner
        } catch (t: Throwable) {
            // Kotlin exception caught cleanly -> clear sentinel so we don't report a phantom native crash
            runCatching { sentinelFile.delete() }
            closeLocked()
            throw t
        } finally {
            _isLoading.value = false
        }
    }

    private fun closeLocked() {
        if (nativeCallInFlight.get()) {
            // Defer native free until the in-flight llama.cpp call unwinds so we never SIGSEGV
            pendingReleaseAfterNative.set(true)
            return
        }
        val releaser = releaseAction
        completeAction = null
        releaseAction = null
        loadedModelId = null
        loadedContextTokens = 0
        loadedThreads = 0
        _loadedBackendLabel.value = ""
        releaser?.invoke()
    }

    private fun readAvailableRamBytes(appCtx: Context): Long = runCatching {
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return Long.MAX_VALUE
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        info.availMem
    }.getOrDefault(Long.MAX_VALUE)

    /**
     * Picks the largest context window that fits comfortably inside available RAM without
     * risking an Android LMK / native bad_alloc process kill. Returns null if even 512 ctx
     * exceeds available headroom.
     */
    private fun chooseSafeContextTokens(
        requestedCtx: Int,
        modelSizeBytes: Long,
        availRamBytes: Long
    ): Int? {
        if (availRamBytes == Long.MAX_VALUE || availRamBytes <= 0L) return requestedCtx
        val candidates = listOf(requestedCtx, 2048, 1024, 512)
            .filter { it <= requestedCtx }
            .distinct()
        for (ctx in candidates) {
            val kvEstimateBytes = when {
                ctx >= 4096 -> 520L * 1024L * 1024L
                ctx >= 2048 -> 280L * 1024L * 1024L
                ctx >= 1024 -> 150L * 1024L * 1024L
                else -> 90L * 1024L * 1024L
            }
            val needed = (modelSizeBytes * 1.12).toLong() + kvEstimateBytes + RAM_HEADROOM_BYTES
            if (availRamBytes >= needed) return ctx
        }
        return null
    }

    private fun trimToApproxTokens(text: String, maxTokens: Int): String {
        val maxChars = (maxTokens * 3.2).toInt().coerceAtLeast(120)
        return if (text.length <= maxChars) text else text.take(maxChars)
    }

    private fun trimTailToApproxTokens(text: String, maxTokens: Int): String {
        val maxChars = (maxTokens * 3.2).toInt().coerceAtLeast(160)
        return if (text.length <= maxChars) text else text.takeLast(maxChars)
    }

    private fun resolveThreads(model: AiChatLocalModel): Int {
        val configured = model.cpuThreads
        if (configured in 1..8) return configured
        return LocalProseModelCatalog.optimalCpuThreads(Runtime.getRuntime().availableProcessors())
            .coerceIn(2, 6)
    }

    private fun emitChunkedText(text: String, onDelta: (String) -> Unit) {
        val chunkSize = 24
        var idx = 0
        while (idx < text.length && !cancelRequested.get()) {
            val end = (idx + chunkSize).coerceAtMost(text.length)
            onDelta(text.substring(idx, end))
            idx = end
        }
    }
}
