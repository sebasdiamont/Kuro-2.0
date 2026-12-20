package com.example.data.aichat

import android.content.Context
import com.example.data.reader.LocalProseModelCatalog
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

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
 * Captures the loaded native model handle in typed closures so no internal
 * library handle class name is coupled directly outside this class.
 */
object AiChatGgufEngine {

    private val mutex = Mutex()
    private val cancelRequested = AtomicBoolean(false)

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

    suspend fun generate(
        conversationId: String,
        model: AiChatLocalModel,
        modelFile: File,
        systemPrompt: String,
        userPrompt: String,
        maxOutputTokens: Int,
        stream: Boolean,
        onDelta: (String) -> Unit
    ): AiChatCompletionResult = withContext(Dispatchers.IO) {
        if (!GgufMetadataParser.hasGgufMagic(modelFile)) {
            return@withContext AiChatCompletionResult.Failure(
                "El archivo «${model.fileName}» no tiene una cabecera GGUF válida o está dañado."
            )
        }

        val contextTokens = AiChatLocalModelValidator.clampContextTokens(model.contextTokens)
        val threads = resolveThreads(model)

        activeConversationId = conversationId
        cancelRequested.set(false)
        val accumulated = StringBuilder()

        return@withContext try {
            val runner = mutex.withLock {
                ensureLoadedLocked(model, modelFile, contextTokens, threads)
            }
            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled("")
            }

            val startMs = System.currentTimeMillis()
            val (rawText, reportedTps) = runner(userPrompt, systemPrompt, maxOutputTokens.coerceIn(32, 4096))
            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled("")
            }

            val finalText = rawText.trim()
            if (finalText.isEmpty()) {
                return@withContext AiChatCompletionResult.Failure(
                    "El modelo GGUF «${model.displayName}» finalizó sin devolver texto."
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
                backendEngine = "llama.cpp (GGUF)",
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
                "Memoria RAM insuficiente para cargar el modelo GGUF «${model.displayName}». Prueba una cuantización más ligera (Q4_K_M / Q3_K_M) o reduce el contexto."
            )
        } catch (t: Throwable) {
            if (cancelRequested.get()) {
                return@withContext AiChatCompletionResult.Cancelled(synchronized(accumulated) { accumulated.toString() })
            }
            val msg = t.message?.takeIf { it.isNotBlank() }.orEmpty()
            AiChatCompletionResult.Failure(
                if (msg.isNotEmpty()) {
                    "Error al ejecutar GGUF «${model.displayName}»: ${msg.take(220)}"
                } else {
                    "Error al ejecutar el modelo GGUF «${model.displayName}»."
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

    private suspend fun ensureLoadedLocked(
        model: AiChatLocalModel,
        modelFile: File,
        contextTokens: Int,
        threads: Int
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
        try {
            closeLocked()
            val loadStart = System.currentTimeMillis()
            val nativeModel = Llama.loadModel(
                modelPath = modelFile.absolutePath,
                config = LlamaConfig(
                    contextSize = contextTokens,
                    threads = threads
                )
            )
            val loadElapsed = (System.currentTimeMillis() - loadStart).coerceAtLeast(1L)

            val runner: suspend (String, String, Int) -> Pair<String, Double> =
                { prompt, sysPrompt, maxTok ->
                    val res = Llama.complete(
                        model = nativeModel,
                        prompt = prompt,
                        systemPrompt = sysPrompt,
                        maxTokens = maxTok
                    )
                    res.text to res.tokensPerSecond.toDouble()
                }
            val releaser: () -> Unit = {
                runCatching { Llama.releaseModel(nativeModel) }
            }

            completeAction = runner
            releaseAction = releaser
            loadedModelId = model.id
            loadedContextTokens = contextTokens
            loadedThreads = threads
            val label = "llama.cpp CPU ($threads hilos)"
            _loadedBackendLabel.value = label
            _metrics.value = _metrics.value.copy(
                modelLoadMs = loadElapsed,
                loadProgress = 1f,
                backendEngine = label,
                lastUpdatedMs = System.currentTimeMillis()
            )
            return runner
        } catch (t: Throwable) {
            closeLocked()
            throw t
        } finally {
            _isLoading.value = false
        }
    }

    private fun closeLocked() {
        val releaser = releaseAction
        completeAction = null
        releaseAction = null
        loadedModelId = null
        loadedContextTokens = 0
        loadedThreads = 0
        _loadedBackendLabel.value = ""
        releaser?.invoke()
    }

    private fun resolveThreads(model: AiChatLocalModel): Int {
        val configured = model.cpuThreads
        if (configured in 1..16) return configured
        return LocalProseModelCatalog.optimalCpuThreads(Runtime.getRuntime().availableProcessors())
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
