package com.example.data.reader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

enum class TranslationErrorCategory {
    NO_INTERNET,
    MISSING_API_KEY,
    MISSING_MODEL_ID,
    BAD_ENDPOINT,
    AUTH,
    RATE_LIMIT,
    MODEL_ERROR,
    TIMEOUT,
    PROVIDER_UNAVAILABLE,
    EMPTY_RESPONSE,
    PARSE_ERROR,
    IMAGE_INCOMPATIBLE,
    OFFLINE_MODEL_MISSING,
    LOCAL_ERROR
}

open class TranslationFailureException(
    val category: TranslationErrorCategory,
    val userMessageEs: String,
    val retryable: Boolean,
    val suggestedRetryAfterMs: Long = 0L,
    cause: Throwable? = null
) : IOException(userMessageEs, cause)

class PartialTranslationException(
    val partialTranslations: Map<String, String>,
    val primaryFailure: TranslationFailureException
) : TranslationFailureException(
    category = primaryFailure.category,
    userMessageEs = primaryFailure.userMessageEs,
    retryable = primaryFailure.retryable,
    suggestedRetryAfterMs = primaryFailure.suggestedRetryAfterMs,
    cause = primaryFailure
)

enum class ProviderAvailabilityState(val labelEs: String) {
    READY_FREE("Servicio gratuito listo"),
    READY_EXTERNAL("Proveedor listo"),
    READY_OFFLINE("Sin conexión listo"),
    MISSING_KEY("Falta clave API"),
    MISSING_MODEL("Falta modelo manual"),
    BAD_URL("URL no válida"),
    NO_INTERNET("Sin conexión a internet")
}

data class ProviderConnectionTestResult(
    val success: Boolean,
    val titleEs: String,
    val detailEs: String,
    val latencyMs: Long = 0L,
    val category: TranslationErrorCategory? = null
)

/**
 * Optional read-only continuity context attached to book chunk translation requests.
 * Never included in the returned "translations" array; strictly prevents drift in names,
 * gender, tone, and dialogue register across chunks and chapters.
 */
data class BookTranslationContext(
    val previousContextExcerpt: String = "",
    val previousContextIsTranslated: Boolean = true,
    val glossary: Map<String, String> = emptyMap()
) {
    val isEmpty: Boolean
        get() = previousContextExcerpt.isBlank() && glossary.isEmpty()
}

/**
 * Dynamic concurrency & rate-limit controller shared by Manga and Book translators.
 * Genuinely enforces [activeLimit] via [withAdaptivePermit] so sibling workers stop hitting
 * the provider in parallel when a 429 occurs, honors provider Retry-After up to 120 s,
 * and ramps concurrency back up smoothly after consecutive healthy responses.
 */
class AdaptiveConcurrencyController(
    private val maxUpperBound: Int,
    initialWorkers: Int,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    private val safeMax = maxUpperBound.coerceAtLeast(1)
    private val activeLimit = AtomicInteger(initialWorkers.coerceIn(1, safeMax))
    private val cooldownUntilMs = AtomicLong(0L)
    private val consecutiveSuccesses = AtomicInteger(0)
    private val consecutiveRateLimits = AtomicInteger(0)
    private val inFlight = AtomicInteger(0)
    private val permitSignal = MutableStateFlow(0L)

    fun currentConcurrency(): Int = activeLimit.get()

    fun currentInFlight(): Int = inFlight.get()

    fun maxUpperBoundLimit(): Int = safeMax

    fun remainingCooldownMs(): Long = (cooldownUntilMs.get() - clock()).coerceAtLeast(0L)

    suspend fun awaitCooldownIfNeeded(
        onPauseCheck: (suspend () -> Unit)? = null,
        onCooldownTick: ((Long) -> Unit)? = null
    ) {
        while (true) {
            onPauseCheck?.invoke()
            val remaining = remainingCooldownMs()
            if (remaining <= 0L) {
                onCooldownTick?.invoke(0L)
                return
            }
            onCooldownTick?.invoke(remaining)
            val slice = if (onPauseCheck != null || onCooldownTick != null) {
                remaining.coerceAtMost(500L)
            } else {
                remaining.coerceAtMost(MAX_COOLDOWN_MS)
            }
            sleeper(slice)
        }
    }

    suspend fun <T> withAdaptivePermit(
        onPauseCheck: (suspend () -> Unit)? = null,
        onCooldownTick: ((Long) -> Unit)? = null,
        block: suspend () -> T
    ): T {
        acquirePermit(onPauseCheck, onCooldownTick)
        return try {
            block()
        } finally {
            inFlight.decrementAndGet()
            permitSignal.update { it + 1L }
        }
    }

    private suspend fun acquirePermit(
        onPauseCheck: (suspend () -> Unit)?,
        onCooldownTick: ((Long) -> Unit)?
    ) {
        while (true) {
            onPauseCheck?.invoke()
            awaitCooldownIfNeeded(onPauseCheck, onCooldownTick)
            val snapshot = permitSignal.value
            val current = inFlight.get()
            val limit = activeLimit.get().coerceIn(1, safeMax)
            if (current < limit && inFlight.compareAndSet(current, current + 1)) {
                return
            }
            permitSignal.first { it != snapshot }
        }
    }

    fun recordSuccess(latencyMs: Long) {
        consecutiveRateLimits.set(0)
        val streak = consecutiveSuccesses.incrementAndGet()
        if (latencyMs < 9_000L && streak >= 3) {
            consecutiveSuccesses.set(0)
            val previous = activeLimit.getAndUpdate { cur -> (cur + 1).coerceAtMost(safeMax) }
            if (previous < safeMax) {
                permitSignal.update { it + 1L }
            }
        }
    }

    fun recordFailure(err: Throwable) {
        consecutiveSuccesses.set(0)
        val failure = err as? TranslationFailureException
        when (failure?.category) {
            TranslationErrorCategory.RATE_LIMIT -> {
                val rlCount = consecutiveRateLimits.incrementAndGet()
                activeLimit.set(1)
                val expBackoff = (2_000L shl (rlCount - 1).coerceAtMost(4)).coerceAtMost(32_000L)
                val backoff = if (failure.suggestedRetryAfterMs > 0L) {
                    failure.suggestedRetryAfterMs.coerceIn(1_000L, MAX_COOLDOWN_MS)
                } else {
                    expBackoff
                }
                val targetUntil = clock() + backoff
                cooldownUntilMs.updateAndGet { prev -> maxOf(prev, targetUntil) }
            }
            TranslationErrorCategory.TIMEOUT, TranslationErrorCategory.PROVIDER_UNAVAILABLE -> {
                activeLimit.updateAndGet { cur -> (cur - 1).coerceAtLeast(1) }
                if (failure.suggestedRetryAfterMs > 0L) {
                    val targetUntil = clock() + failure.suggestedRetryAfterMs.coerceIn(1_000L, 30_000L)
                    cooldownUntilMs.updateAndGet { prev -> maxOf(prev, targetUntil) }
                }
            }
            else -> Unit
        }
    }

    companion object {
        const val MAX_COOLDOWN_MS = 120_000L
    }
}

object UnifiedTranslationClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val FREE_GTX_ENDPOINT = "https://translate.googleapis.com/translate_a/single"
    private const val DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    private const val MAX_FREE_BATCH_CHARS = 3200
    private const val MAX_FREE_BATCH_ITEMS = 24
    private const val MAX_FREE_MEMORY_CACHE_ENTRIES = 2500
    private const val MAX_RETRY_AFTER_MS = AdaptiveConcurrencyController.MAX_COOLDOWN_MS
    private val RETRY_DELAY_JSON_REGEX = Regex(
        "\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)\\s*(ms|s)\"",
        RegexOption.IGNORE_CASE
    )
    private val RETRY_IN_MSG_REGEX = Regex(
        """retry\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(ms|milliseconds?|s|sec(?:onds?)?|m|min(?:utes?)?)""",
        RegexOption.IGNORE_CASE
    )

    private val baseHttpClient: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 20
        }
        OkHttpClient.Builder()
            .connectionPool(okhttp3.ConnectionPool(16, 2, TimeUnit.MINUTES))
            .dispatcher(dispatcher)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val clientsByTimeout = java.util.concurrent.ConcurrentHashMap<Int, OkHttpClient>()
    private val freeTranslationCache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_FREE_MEMORY_CACHE_ENTRIES
    }

    private fun freeCacheKey(sourceLang: String, targetLang: String, preserveInlineMarkers: Boolean, text: String): String =
        "$sourceLang|$targetLang|${if (preserveInlineMarkers) 1 else 0}|$text"

    private fun getCachedFreeTranslation(key: String): String? = synchronized(freeTranslationCache) {
        freeTranslationCache[key]
    }

    private fun putCachedFreeTranslation(key: String, value: String) {
        if (value.isBlank()) return
        synchronized(freeTranslationCache) {
            freeTranslationCache[key] = value
        }
    }

    private fun clientForTimeout(timeoutSeconds: Int): OkHttpClient {
        val safeSec = timeoutSeconds.coerceIn(10, 180)
        return clientsByTimeout.getOrPut(safeSec) {
            val secL = safeSec.toLong()
            baseHttpClient.newBuilder()
                .connectTimeout(minOf(16L, secL), TimeUnit.SECONDS)
                .readTimeout(secL, TimeUnit.SECONDS)
                .writeTimeout(minOf(24L, secL), TimeUnit.SECONDS)
                .build()
        }
    }

    fun isInternetAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        return hasTransport && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun checkAvailability(
        context: Context,
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String = ""
    ): ProviderAvailabilityState {
        val online = isInternetAvailable(context)
        if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            LocalProseTranslationManager.init(context.applicationContext)
            return ProviderAvailabilityState.READY_OFFLINE
        }
        if (!online) return ProviderAvailabilityState.NO_INTERNET
        if (profile.format == TranslationApiFormat.FREE_BUILTIN) {
            return ProviderAvailabilityState.READY_FREE
        }
        if (profile.requiresApiKey && apiKey.trim().isEmpty()) {
            return ProviderAvailabilityState.MISSING_KEY
        }
        val effectiveModel = effectiveModelId(profile, modelOverride)
        if (profile.requiresManualModelId && effectiveModel.isEmpty()) {
            return ProviderAvailabilityState.MISSING_MODEL
        }
        if (profile.baseUrl.trim().isEmpty() &&
            (profile.format == TranslationApiFormat.OPENAI_COMPATIBLE || profile.format == TranslationApiFormat.CUSTOM_REST_JSON)
        ) {
            return ProviderAvailabilityState.BAD_URL
        }
        return ProviderAvailabilityState.READY_EXTERNAL
    }

    fun effectiveModelId(profile: TranslationProviderProfile, modelOverride: String): String {
        if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            val clean = modelOverride.trim()
            if (clean == LocalProseModelCatalog.MLKIT_NATIVE_MODEL_TAG ||
                clean.startsWith(LocalProseModelCatalog.LOCAL_LLM_MODEL_PREFIX)
            ) {
                return clean
            }
            return LocalProseTranslationManager.effectiveEngineModelTag()
        }
        return modelOverride.trim().ifEmpty { profile.modelId.trim() }
    }

    fun recommendedBookChunkMaxChars(profile: TranslationProviderProfile, modelOverride: String = ""): Int {
        return when (profile.format) {
            TranslationApiFormat.FREE_BUILTIN -> 2600
            TranslationApiFormat.MLKIT_OFFLINE -> {
                LocalProseTranslationManager.activeSpecOrNull(modelOverride)?.recommendedChunkMaxChars ?: 1800
            }
            TranslationApiFormat.GEMINI_API -> 11_000
            TranslationApiFormat.OPENAI_COMPATIBLE -> 9_000
            TranslationApiFormat.CUSTOM_REST_JSON -> 4_800
        }
    }

    fun recommendedBookSegmentsPerChunk(profile: TranslationProviderProfile, modelOverride: String = ""): Int {
        return when (profile.format) {
            TranslationApiFormat.FREE_BUILTIN -> 16
            TranslationApiFormat.MLKIT_OFFLINE -> {
                LocalProseTranslationManager.activeSpecOrNull(modelOverride)?.recommendedSegmentsPerChunk ?: 12
            }
            TranslationApiFormat.GEMINI_API -> 48
            TranslationApiFormat.OPENAI_COMPATIBLE -> 36
            TranslationApiFormat.CUSTOM_REST_JSON -> 20
        }
    }

    fun recommendedMaxConcurrency(profile: TranslationProviderProfile, isLowRamDevice: Boolean): Int {
        if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) return 1
        if (profile.maxConcurrency > 0) {
            return profile.maxConcurrency.coerceIn(1, 6)
        }
        return when (profile.format) {
            TranslationApiFormat.FREE_BUILTIN -> if (isLowRamDevice) 3 else 5
            TranslationApiFormat.MLKIT_OFFLINE -> 1
            TranslationApiFormat.OPENAI_COMPATIBLE,
            TranslationApiFormat.GEMINI_API -> if (isLowRamDevice) 2 else 3
            TranslationApiFormat.CUSTOM_REST_JSON -> if (isLowRamDevice) 1 else 2
        }
    }

    /**
     * Higher-throughput worker concurrency tailored for multi-page manga translation:
     * pipelines OCR + bubble segmentation ahead of LLM/ML Kit inference and lets cloud APIs run 3-5 pages concurrently.
     */
    fun recommendedMangaWorkerConcurrency(
        profile: TranslationProviderProfile,
        isLowRamDevice: Boolean,
        modelOverride: String = ""
    ): Int {
        if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            val isLocalLlm = LocalProseTranslationManager.activeSpecOrNull(modelOverride) != null
            return if (isLocalLlm) {
                if (isLowRamDevice) 1 else 2
            } else {
                if (isLowRamDevice) 2 else 4
            }
        }
        if (profile.maxConcurrency > 0) {
            return profile.maxConcurrency.coerceIn(1, 8)
        }
        return when (profile.format) {
            TranslationApiFormat.FREE_BUILTIN -> if (isLowRamDevice) 4 else 6
            TranslationApiFormat.MLKIT_OFFLINE -> if (isLowRamDevice) 2 else 4
            TranslationApiFormat.OPENAI_COMPATIBLE,
            TranslationApiFormat.GEMINI_API -> if (isLowRamDevice) 3 else 5
            TranslationApiFormat.CUSTOM_REST_JSON -> if (isLowRamDevice) 2 else 3
        }
    }

    suspend fun testProviderConnection(
        context: Context,
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String = ""
    ): ProviderConnectionTestResult = withContext(Dispatchers.IO) {
        if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            LocalProseTranslationManager.init(context.applicationContext)
            LocalProseTranslationManager.refreshInstalledStates(context.applicationContext)
            val activeSpec = LocalProseTranslationManager.activeSpecOrNull(modelOverride)
            val readyLlmCount = LocalProseTranslationManager.readyModelIds().size
            val downloaded = MlKitLocalTranslationManager.refreshDownloadedModels()
            val names = downloaded.sorted().take(6).joinToString(", ") { MangaTranslationCatalog.labelForCode(it) }
            val extra = if (downloaded.size > 6) " y ${downloaded.size - 6} más" else ""
            if (activeSpec != null) {
                val backendHint = if (LocalProseTranslationManager.preferGpuBackend.value) {
                    "GPU OpenCL (con respaldo automático a CPU)"
                } else {
                    "CPU optimizada"
                }
                val fallbackNote = if (LocalProseTranslationManager.autoFallbackEnabled.value) {
                    if (downloaded.isNotEmpty()) " Respaldo automático activo hacia ML Kit (${downloaded.size} idioma(s))."
                    else " Respaldo automático activo (descarga idiomas ML Kit si quieres respaldo ligero)."
                } else ""
                return@withContext ProviderConnectionTestResult(
                    success = true,
                    titleEs = "Local listo: ${activeSpec.shortName}",
                    detailEs = "Modelo neuronal ${activeSpec.quantizationLabel} verificado (100% sin internet). Aceleración: $backendHint. " +
                        "Modelos de prosa instalados: $readyLlmCount.$fallbackNote"
                )
            }
            return@withContext ProviderConnectionTestResult(
                success = true,
                titleEs = if (downloaded.isNotEmpty()) {
                    "ML Kit listo (${downloaded.size} idioma(s))"
                } else if (readyLlmCount > 0) {
                    "ML Kit sin idiomas · $readyLlmCount modelo(s) de prosa listo(s)"
                } else {
                    "Modo local disponible (sin descargas aún)"
                },
                detailEs = if (downloaded.isNotEmpty()) {
                    val llmNote = if (readyLlmCount > 0) " También tienes $readyLlmCount modelo(s) de prosa descargado(s)." else ""
                    "Idiomas ML Kit: $names$extra. Traduce al instante sin internet (calidad literaria básica).$llmNote"
                } else {
                    "Descarga paquetes de idioma ML Kit (rápidos y ligeros) o un modelo de prosa (mejor calidad literaria) desde el traductor de libros, manga o Ajustes."
                }
            )
        }
        if (!isInternetAvailable(context)) {
            return@withContext ProviderConnectionTestResult(
                success = false,
                titleEs = "Sin conexión a internet",
                detailEs = "Comprueba tu red Wi-Fi o datos móviles e inténtalo de nuevo.",
                category = TranslationErrorCategory.NO_INTERNET
            )
        }

        val probeId = "probe_0"
        val start = System.currentTimeMillis()
        val res = translateSegmentsInternal(
            profile = profile,
            apiKey = apiKey,
            modelOverride = modelOverride,
            sourceLang = "en",
            targetLang = "es",
            entries = listOf(SegmentEntry(id = probeId, text = "Hello world.", tag = "p")),
            isMangaMode = false,
            chapterTitle = null
        )
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        res.fold(
            onSuccess = { map ->
                val sample = map[probeId].orEmpty().ifBlank { "OK" }
                val usedModel = effectiveModelId(profile, modelOverride)
                val modelText = if (usedModel.isNotEmpty()) "Modelo «$usedModel» · " else ""
                ProviderConnectionTestResult(
                    success = true,
                    titleEs = "Conexión verificada (${elapsed} ms)",
                    detailEs = "${modelText}Respuesta de prueba: «$sample»",
                    latencyMs = elapsed
                )
            },
            onFailure = { err ->
                val txErr = err as? TranslationFailureException
                ProviderConnectionTestResult(
                    success = false,
                    titleEs = "Error de conexión",
                    detailEs = txErr?.userMessageEs ?: (err.message ?: "No se pudo conectar con el proveedor."),
                    latencyMs = elapsed,
                    category = txErr?.category ?: TranslationErrorCategory.PROVIDER_UNAVAILABLE
                )
            }
        )
    }

    suspend fun translateMangaBlocks(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String = "",
        sourceLang: String,
        targetLang: String,
        blocks: List<MangaBlockTranslationInput>,
        contextWindow: BookTranslationContext? = null
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (blocks.isEmpty()) return@withContext Result.success(emptyMap())
        val entries = blocks.map {
            SegmentEntry(
                id = it.id,
                text = it.text,
                tag = it.regionType,
                detectedSourceLang = it.detectedSourceLang,
                continuesFromId = it.continuesFromId,
                bubbleGroup = it.bubbleGroup
            )
        }
        translateSegmentsInternal(
            profile = profile,
            apiKey = apiKey,
            modelOverride = modelOverride,
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            isMangaMode = true,
            chapterTitle = null,
            contextWindow = contextWindow
        )
    }

    suspend fun translateBookSegments(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String = "",
        sourceLang: String,
        targetLang: String,
        segments: List<BookSegmentTranslationInput>,
        chapterTitle: String? = null,
        contextWindow: BookTranslationContext? = null,
        manageRetriesExternally: Boolean = false
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) return@withContext Result.success(emptyMap())
        val entries = segments.map {
            SegmentEntry(id = it.id, text = it.text, tag = it.tag)
        }
        translateSegmentsInternal(
            profile = profile,
            apiKey = apiKey,
            modelOverride = modelOverride,
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            isMangaMode = false,
            chapterTitle = chapterTitle,
            contextWindow = contextWindow,
            manageRetriesExternally = manageRetriesExternally
        )
    }

    internal data class SegmentEntry(
        val id: String,
        val text: String,
        val tag: String,
        val detectedSourceLang: String? = null,
        val continuesFromId: String? = null,
        val bubbleGroup: Int? = null
    )

    private suspend fun translateSegmentsInternal(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        isMangaMode: Boolean,
        chapterTitle: String?,
        contextWindow: BookTranslationContext? = null,
        manageRetriesExternally: Boolean = false
    ): Result<Map<String, String>> {
        val guardMs = if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            if (LocalProseTranslationManager.activeSpecOrNull(modelOverride) != null) {
                300_000L
            } else {
                180_000L
            }
        } else {
            ((profile.timeoutSeconds.coerceIn(10, 180) + 12) * 1000L)
        }
        return try {
            withTimeout(guardMs) {
                when (profile.format) {
                    TranslationApiFormat.FREE_BUILTIN -> {
                        translateWithFreeBuiltIn(
                            profile = profile,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            entries = entries,
                            preserveInlineMarkers = !isMangaMode
                        )
                    }
                    TranslationApiFormat.MLKIT_OFFLINE -> {
                        translateOfflineBookSegments(
                            modelOverride = modelOverride,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            entries = entries,
                            contextWindow = contextWindow,
                            preserveInlineMarkers = !isMangaMode,
                            isMangaMode = isMangaMode
                        )
                    }
                    TranslationApiFormat.OPENAI_COMPATIBLE -> {
                        translateWithOpenAiCompatible(
                            profile = profile,
                            apiKey = apiKey,
                            modelOverride = modelOverride,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            entries = entries,
                            isMangaMode = isMangaMode,
                            chapterTitle = chapterTitle,
                            contextWindow = contextWindow,
                            manageRetriesExternally = manageRetriesExternally
                        )
                    }
                    TranslationApiFormat.GEMINI_API -> {
                        translateWithGeminiApi(
                            profile = profile,
                            apiKey = apiKey,
                            modelOverride = modelOverride,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            entries = entries,
                            isMangaMode = isMangaMode,
                            chapterTitle = chapterTitle,
                            contextWindow = contextWindow,
                            manageRetriesExternally = manageRetriesExternally
                        )
                    }
                    TranslationApiFormat.CUSTOM_REST_JSON -> {
                        translateWithCustomRestJson(
                            profile = profile,
                            apiKey = apiKey,
                            modelOverride = modelOverride,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            entries = entries,
                            isMangaMode = isMangaMode,
                            chapterTitle = chapterTitle,
                            contextWindow = contextWindow
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (te: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.TIMEOUT,
                    userMessageEs = "El proveedor tardó demasiado en responder (${profile.timeoutSeconds} s).",
                    retryable = true,
                    cause = te
                )
            )
        } catch (t: Throwable) {
            Result.failure(classifyThrowable(t, profile))
        }
    }

    private suspend fun runLocalProseOffline(
        spec: LocalProseModelSpec,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        contextWindow: BookTranslationContext?,
        preserveInlineMarkers: Boolean,
        isMangaMode: Boolean
    ): Result<Map<String, String>> {
        if (!isMangaMode) {
            return LocalProseTranslationManager.translateSegmentsOffline(
                spec = spec,
                sourceLang = sourceLang,
                targetLang = targetLang,
                segments = entries.map { it.id to it.text },
                contextWindow = contextWindow,
                preserveInlineMarkers = preserveInlineMarkers,
                isMangaMode = false
            )
        }

        val maxBlocks = LocalProseModelCatalog.recommendedMangaBlocksPerChunk(spec)
        val maxChars = spec.recommendedChunkMaxChars.coerceAtLeast(400)
        val chunks = chunkEntriesForLocalManga(entries, maxBlocks, maxChars)
        val accumulated = LinkedHashMap<String, String>(entries.size)
        val rollingTail = ArrayDeque<String>(6)

        for (chunk in chunks) {
            val chunkContext = if (rollingTail.isNotEmpty()) {
                BookTranslationContext(
                    previousContextExcerpt = rollingTail.joinToString("\n").takeLast(spec.maxContextExcerptChars),
                    previousContextIsTranslated = true
                )
            } else {
                contextWindow
            }
            val indexById = HashMap<String, Int>(chunk.size)
            chunk.forEachIndexed { idx, e -> indexById[e.id] = idx + 1 }
            val linkedPairs = ArrayList<Pair<Int, Int>>()
            chunk.forEachIndexed { idx, e ->
                val prevId = e.continuesFromId
                val prevOneBased = if (prevId != null) indexById[prevId] else null
                if (prevOneBased != null && prevOneBased != idx + 1) {
                    linkedPairs.add((idx + 1) to prevOneBased)
                }
            }

            val res = LocalProseTranslationManager.translateSegmentsOffline(
                spec = spec,
                sourceLang = sourceLang,
                targetLang = targetLang,
                segments = chunk.map { it.id to it.text },
                contextWindow = chunkContext,
                preserveInlineMarkers = false,
                isMangaMode = true,
                linkedContinuationPairs = linkedPairs
            )
            if (res.isSuccess) {
                val map = res.getOrNull().orEmpty()
                accumulated.putAll(map)
                for (entry in chunk) {
                    if (entry.tag == MangaTextRegionType.SFX_ONOMATOPOEIA.name) continue
                    val tx = map[entry.id]?.trim().orEmpty()
                    if (tx.isNotEmpty()) {
                        if (rollingTail.size >= 4) rollingTail.removeFirst()
                        rollingTail.addLast(tx)
                    }
                }
            } else {
                val err = res.exceptionOrNull()!!
                if (err is CancellationException) throw err
                val partial = (err as? PartialTranslationException)?.partialTranslations.orEmpty()
                accumulated.putAll(partial)
                if (accumulated.isNotEmpty()) {
                    val primary = (err as? PartialTranslationException)?.primaryFailure
                        ?: (err as? TranslationFailureException)
                        ?: TranslationFailureException(
                            category = TranslationErrorCategory.LOCAL_ERROR,
                            userMessageEs = err.message ?: "Error parcial en ${spec.shortName}.",
                            retryable = true,
                            cause = err
                        )
                    return Result.failure(PartialTranslationException(accumulated, primary))
                }
                return Result.failure(err)
            }
        }
        return Result.success(accumulated)
    }

    private fun chunkEntriesForLocalManga(
        entries: List<SegmentEntry>,
        maxBlocks: Int,
        maxChars: Int
    ): List<List<SegmentEntry>> {
        if (entries.size <= maxBlocks && entries.sumOf { it.text.length } <= maxChars) {
            return listOf(entries)
        }
        val out = ArrayList<List<SegmentEntry>>()
        var cur = ArrayList<SegmentEntry>()
        var chars = 0
        for (entry in entries) {
            val len = entry.text.length + 12
            val exceeds = cur.isNotEmpty() && (cur.size >= maxBlocks || chars + len > maxChars)
            val isLinkedToPrev = cur.isNotEmpty() &&
                entry.continuesFromId != null &&
                entry.continuesFromId == cur.last().id
            if (exceeds && !(isLinkedToPrev && cur.size < maxBlocks + 2 && chars + len <= (maxChars * 1.25).toInt())) {
                out.add(cur)
                cur = ArrayList()
                chars = 0
            }
            cur.add(entry)
            chars += len
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    private suspend fun translateOfflineBookSegments(
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        contextWindow: BookTranslationContext?,
        preserveInlineMarkers: Boolean,
        isMangaMode: Boolean = false
    ): Result<Map<String, String>> {
        val pairs = entries.map { it.id to it.text }
        val activeSpec = LocalProseTranslationManager.activeSpecOrNull(modelOverride)
        val allowFallback = LocalProseTranslationManager.autoFallbackEnabled.value

        if (activeSpec != null) {
            val primary = runLocalProseOffline(
                spec = activeSpec,
                sourceLang = sourceLang,
                targetLang = targetLang,
                entries = entries,
                contextWindow = contextWindow,
                preserveInlineMarkers = preserveInlineMarkers,
                isMangaMode = isMangaMode
            )
            if (primary.isSuccess || !allowFallback) return primary
            val primaryErr = primary.exceptionOrNull()
            if (primaryErr is CancellationException) throw primaryErr
            // Preserve partial outputs & transient parse errors so callers retry/bisect cleanly with the same engine
            if (primaryErr is PartialTranslationException) return primary
            val txErr = primaryErr as? TranslationFailureException
            if (txErr?.category == TranslationErrorCategory.PARSE_ERROR ||
                txErr?.category == TranslationErrorCategory.EMPTY_RESPONSE
            ) {
                return primary
            }

            val altSpec = LocalProseModelCatalog.pickBestFallbackModel(
                readyModelIds = LocalProseTranslationManager.readyModelIds(),
                sourceLang = sourceLang,
                targetLang = targetLang,
                excludeModelId = activeSpec.id
            )
            if (altSpec != null) {
                val altRes = runLocalProseOffline(
                    spec = altSpec,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    entries = entries,
                    contextWindow = contextWindow,
                    preserveInlineMarkers = preserveInlineMarkers,
                    isMangaMode = isMangaMode
                )
                if (altRes.isSuccess) return altRes
                val altErr = altRes.exceptionOrNull()
                if (altErr is CancellationException) throw altErr
            }

            val mlKitFallback = MlKitLocalTranslationManager.translateSegmentsOffline(
                sourceLang = sourceLang,
                targetLang = targetLang,
                segments = pairs,
                preserveInlineMarkers = preserveInlineMarkers
            )
            if (mlKitFallback.isSuccess) return mlKitFallback
            val mkErr = mlKitFallback.exceptionOrNull()
            if (mkErr is CancellationException) throw mkErr
            return primary
        }

        val mlKitPrimary = MlKitLocalTranslationManager.translateSegmentsOffline(
            sourceLang = sourceLang,
            targetLang = targetLang,
            segments = pairs,
            preserveInlineMarkers = preserveInlineMarkers
        )
        if (mlKitPrimary.isSuccess || !allowFallback) return mlKitPrimary
        val err = mlKitPrimary.exceptionOrNull()
        if (err is CancellationException) throw err

        val fallbackSpec = LocalProseModelCatalog.pickBestFallbackModel(
            readyModelIds = LocalProseTranslationManager.readyModelIds(),
            sourceLang = sourceLang,
            targetLang = targetLang
        ) ?: return mlKitPrimary

        val llmFallback = runLocalProseOffline(
            spec = fallbackSpec,
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            contextWindow = contextWindow,
            preserveInlineMarkers = preserveInlineMarkers,
            isMangaMode = isMangaMode
        )
        if (llmFallback.isSuccess) return llmFallback
        val llmErr = llmFallback.exceptionOrNull()
        if (llmErr is CancellationException) throw llmErr
        return mlKitPrimary
    }

    // -------------------------------------------------------------------------
    // 1. FREE BUILT-IN PROVIDER (Google Translate public gtx endpoint, zero API key)
    // -------------------------------------------------------------------------

    private suspend fun translateWithFreeBuiltIn(
        profile: TranslationProviderProfile,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        preserveInlineMarkers: Boolean
    ): Result<Map<String, String>> {
        if (entries.isEmpty()) return Result.success(emptyMap())
        val normTarget = normalizeFreeLangCode(targetLang)
        val out = ConcurrentHashMap<String, String>(entries.size)

        // 1. Resolve in-memory cached entries & deduplicate identical texts within this batch
        val duplicateMap = LinkedHashMap<String, MutableList<SegmentEntry>>()
        val uniquePending = ArrayList<SegmentEntry>(entries.size)
        for (entry in entries) {
            val normSrc = resolveBatchSourceLang(sourceLang, listOf(entry))
            val cKey = freeCacheKey(normSrc, normTarget, preserveInlineMarkers, entry.text)
            val cached = getCachedFreeTranslation(cKey)
            if (cached != null) {
                out[entry.id] = cached
                continue
            }
            val groupKey = "$normSrc\u0000${entry.text}"
            val group = duplicateMap[groupKey]
            if (group == null) {
                duplicateMap[groupKey] = mutableListOf(entry)
                uniquePending += entry
            } else {
                group.add(entry)
            }
        }

        if (uniquePending.isEmpty()) {
            val ordered = LinkedHashMap<String, String>(entries.size)
            entries.forEach { e -> out[e.id]?.let { ordered[e.id] = it } }
            return Result.success(ordered)
        }

        val batches = groupForFreeEndpoint(uniquePending)
        val client = clientForTimeout(profile.timeoutSeconds)
        val endpoint = profile.baseUrl.trim().ifBlank { FREE_GTX_ENDPOINT }
        val batchSemaphore = Semaphore(4)
        val firstFailure = AtomicReference<Throwable?>(null)

        coroutineScope<Unit> {
            val jobs: List<Deferred<Unit>> = batches.map { batch ->
                async<Unit> {
                    batchSemaphore.withPermit {
                        val res: Result<Map<String, String>> = translateFreeBatchRecursive(
                            client = client,
                            endpoint = endpoint,
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                            batch = batch,
                            preserveInlineMarkers = preserveInlineMarkers,
                            depth = 0
                        )
                        res.onSuccess { map ->
                            batch.forEach { repEntry ->
                                val tx = map[repEntry.id]
                                if (!tx.isNullOrBlank()) {
                                    val normSrc = resolveBatchSourceLang(sourceLang, listOf(repEntry))
                                    putCachedFreeTranslation(
                                        freeCacheKey(normSrc, normTarget, preserveInlineMarkers, repEntry.text),
                                        tx
                                    )
                                    val groupKey = "$normSrc\u0000${repEntry.text}"
                                    duplicateMap[groupKey]?.forEach { dup ->
                                        out[dup.id] = tx
                                    }
                                }
                            }
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            firstFailure.compareAndSet(null, err)
                            val partial = (err as? PartialTranslationException)?.partialTranslations
                            if (!partial.isNullOrEmpty()) {
                                batch.forEach { repEntry ->
                                    val tx = partial[repEntry.id]
                                    if (!tx.isNullOrBlank()) {
                                        val normSrc = resolveBatchSourceLang(sourceLang, listOf(repEntry))
                                        putCachedFreeTranslation(
                                            freeCacheKey(normSrc, normTarget, preserveInlineMarkers, repEntry.text),
                                            tx
                                        )
                                        val groupKey = "$normSrc\u0000${repEntry.text}"
                                        duplicateMap[groupKey]?.forEach { dup ->
                                            out[dup.id] = tx
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            jobs.awaitAll()
        }

        val ordered = LinkedHashMap<String, String>(entries.size)
        entries.forEach { e -> out[e.id]?.let { ordered[e.id] = it } }

        val failure = firstFailure.get()
        if (failure != null) {
            val txFail: TranslationFailureException = when (failure) {
                is PartialTranslationException -> failure.primaryFailure
                is TranslationFailureException -> failure
                else -> classifyThrowable(failure, profile, isFreeBuiltIn = true)
            }
            return if (ordered.isNotEmpty()) {
                Result.failure(PartialTranslationException(ordered, txFail))
            } else {
                Result.failure(txFail)
            }
        }
        return Result.success(ordered)
    }

    internal fun groupForFreeEndpoint(entries: List<SegmentEntry>): List<List<SegmentEntry>> {
        if (entries.isEmpty()) return emptyList()
        val batches = ArrayList<List<SegmentEntry>>()
        var current = ArrayList<SegmentEntry>()
        var charCount = 0
        for (item in entries) {
            val estLen = item.text.length + 14
            if (current.isNotEmpty() && (charCount + estLen > MAX_FREE_BATCH_CHARS || current.size >= MAX_FREE_BATCH_ITEMS)) {
                batches += current
                current = ArrayList()
                charCount = 0
            }
            current += item
            charCount += estLen
        }
        if (current.isNotEmpty()) batches += current
        return batches
    }

    private suspend fun translateFreeBatchRecursive(
        client: OkHttpClient,
        endpoint: String,
        sourceLang: String,
        targetLang: String,
        batch: List<SegmentEntry>,
        preserveInlineMarkers: Boolean,
        depth: Int
    ): Result<Map<String, String>> {
        if (batch.isEmpty()) return Result.success(emptyMap())

        val normTarget = normalizeFreeLangCode(targetLang)
        val normSource = resolveBatchSourceLang(sourceLang, batch)

        if (batch.size == 1) {
            val single = batch.first()
            val prepared = if (preserveInlineMarkers) encodeMarkersToTokens(single.text) else single.text
            val translatedRaw = executeFreeGtxWithRetry(client, endpoint, normSource, normTarget, prepared)
                .getOrElse { return Result.failure(it) }
            val restored = if (preserveInlineMarkers) restoreTokensToMarkers(translatedRaw) else translatedRaw
            return Result.success(mapOf(single.id to restored.trim().ifBlank { single.text }))
        }

        // Indexed marker wrapping keeps bubble/paragraph identity strictly separated
        val joinedPayload = buildString {
            batch.forEachIndexed { idx, entry ->
                val textBody = if (preserveInlineMarkers) encodeMarkersToTokens(entry.text) else entry.text
                if (idx > 0) append("\n")
                append("[[KURO_SEG_$idx]]\n")
                append(textBody)
            }
        }

        val gtxRes = executeFreeGtxWithRetry(client, endpoint, normSource, normTarget, joinedPayload)
        if (gtxRes.isSuccess) {
            val splitByIds = parseFreeDelimitedBatch(gtxRes.getOrThrow(), batch, preserveInlineMarkers)
            if (splitByIds != null) {
                return Result.success(splitByIds)
            }
        } else if (depth >= 2 && batch.size > 4) {
            // Avoid excessive recursive fanout on systemic errors, but still preserve partial rescues
            val err = gtxRes.exceptionOrNull()!!
            val txErr = (err as? TranslationFailureException) ?: classifyThrowable(err, null, isFreeBuiltIn = true)
            if (txErr.category == TranslationErrorCategory.NO_INTERNET || txErr.category == TranslationErrorCategory.BAD_ENDPOINT) {
                return Result.failure(txErr)
            }
        }

        // Delimiters altered/dropped or batch failed: bisect in parallel cleanly while preserving any successful half
        val mid = batch.size / 2
        val (leftRes, rightRes) = coroutineScope<Pair<Result<Map<String, String>>, Result<Map<String, String>>>> {
            val leftDef: Deferred<Result<Map<String, String>>> = async {
                translateFreeBatchRecursive(client, endpoint, sourceLang, targetLang, batch.subList(0, mid), preserveInlineMarkers, depth + 1)
            }
            val rightDef: Deferred<Result<Map<String, String>>> = async {
                translateFreeBatchRecursive(client, endpoint, sourceLang, targetLang, batch.subList(mid, batch.size), preserveInlineMarkers, depth + 1)
            }
            leftDef.await() to rightDef.await()
        }

        val merged = LinkedHashMap<String, String>(batch.size)
        leftRes.onSuccess { merged.putAll(it) }
            .onFailure { err ->
                if (err is CancellationException) throw err
                (err as? PartialTranslationException)?.partialTranslations?.let { merged.putAll(it) }
            }
        rightRes.onSuccess { merged.putAll(it) }
            .onFailure { err ->
                if (err is CancellationException) throw err
                (err as? PartialTranslationException)?.partialTranslations?.let { merged.putAll(it) }
            }

        val subErr: Throwable? = leftRes.exceptionOrNull() ?: rightRes.exceptionOrNull()
        return if (subErr == null) {
            Result.success(merged)
        } else {
            val txErr: TranslationFailureException = when (subErr) {
                is PartialTranslationException -> subErr.primaryFailure
                is TranslationFailureException -> subErr
                else -> classifyThrowable(subErr, null, isFreeBuiltIn = true)
            }
            if (merged.isNotEmpty()) {
                Result.failure(PartialTranslationException(merged, txErr))
            } else {
                Result.failure(txErr)
            }
        }
    }

    private fun resolveBatchSourceLang(sourceLang: String, batch: List<SegmentEntry>): String {
        val clean = sourceLang.trim()
        if (!clean.isBlank() && !clean.equals("auto", ignoreCase = true)) {
            return normalizeFreeLangCode(clean)
        }
        val detected = batch.firstNotNullOfOrNull { it.detectedSourceLang?.takeIf { s -> s.isNotBlank() && s != "auto" } }
        return if (detected != null) normalizeFreeLangCode(detected) else "auto"
    }

    private suspend fun executeFreeGtxWithRetry(
        client: OkHttpClient,
        endpoint: String,
        sourceCode: String,
        targetCode: String,
        queryText: String
    ): Result<String> {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < 3) {
            attempt++
            val res = executeSingleFreeGtxRequest(client, endpoint, sourceCode, targetCode, queryText)
            if (res.isSuccess) return res
            val err = res.exceptionOrNull()
            lastError = err
            val txErr = err as? TranslationFailureException
            if (txErr == null || !txErr.retryable || attempt >= 3) {
                return Result.failure(err ?: TranslationFailureException(TranslationErrorCategory.PROVIDER_UNAVAILABLE, "Error del servicio gratuito.", false))
            }
            val backoff = when {
                txErr.suggestedRetryAfterMs > 0 -> txErr.suggestedRetryAfterMs
                txErr.category == TranslationErrorCategory.RATE_LIMIT -> attempt * 1200L
                else -> attempt * 350L
            }
            delay(backoff.coerceAtMost(6000L))
        }
        return Result.failure(lastError ?: IOException("Servicio gratuito no disponible temporalmente."))
    }

    private fun executeSingleFreeGtxRequest(
        client: OkHttpClient,
        endpoint: String,
        sourceCode: String,
        targetCode: String,
        queryText: String
    ): Result<String> {
        val baseUrl = endpoint.toHttpUrlOrNull()
            ?: return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.BAD_ENDPOINT,
                    userMessageEs = "URL del servicio gratuito no válida.",
                    retryable = false
                )
            )
        val url = baseUrl.newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", sourceCode)
            .addQueryParameter("tl", targetCode)
            .addQueryParameter("dt", "t")
            .build()

        val formBody = FormBody.Builder(Charsets.UTF_8)
            .add("q", queryText)
            .build()

        val postReq = Request.Builder()
            .url(url)
            .post(formBody)
            .header("Accept", "application/json, text/plain, */*")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
            .build()

        return try {
            client.newCall(postReq).execute().use { resp ->
                val code = resp.code
                val raw = resp.body?.string().orEmpty()
                if (code == 400 || code == 405 || code == 411) {
                    // Fallback to GET if endpoint rejects POST form
                    val getUrl = url.newBuilder().addQueryParameter("q", queryText).build()
                    val getReq = Request.Builder()
                        .url(getUrl)
                        .get()
                        .header("Accept", "application/json, text/plain, */*")
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
                        .build()
                    client.newCall(getReq).execute().use { getResp ->
                        handleFreeHttpResponse(getResp.code, getResp.header("Retry-After"), getResp.body?.string().orEmpty())
                    }
                } else {
                    handleFreeHttpResponse(code, resp.header("Retry-After"), raw)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(classifyThrowable(t, null, isFreeBuiltIn = true))
        }
    }

    private fun handleFreeHttpResponse(
        httpCode: Int,
        retryAfterHeader: String?,
        rawBody: String
    ): Result<String> {
        if (httpCode == 429) {
            val retrySec = retryAfterHeader?.trim()?.toLongOrNull()?.coerceIn(2L, 30L) ?: 3L
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.RATE_LIMIT,
                    userMessageEs = "El servicio gratuito alcanzó su límite temporal de solicitudes (HTTP 429). Reintentando o selecciona otro proveedor.",
                    retryable = true,
                    suggestedRetryAfterMs = retrySec * 1000L
                )
            )
        }
        if (httpCode !in 200..299) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                    userMessageEs = "El servicio gratuito no pudo responder en este momento (HTTP $httpCode). Puedes reintentar o configurar otro proveedor.",
                    retryable = httpCode >= 500
                )
            )
        }
        val text = parseFreeGtxResponse(rawBody)
            ?: return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.PARSE_ERROR,
                    userMessageEs = "El servicio gratuito devolvió una respuesta inesperada. Intenta de nuevo.",
                    retryable = true
                )
            )
        return Result.success(text)
    }

    internal fun parseFreeGtxResponse(rawJson: String): String? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("[")) return null
        val rootArr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
        val sentencesArr = rootArr.optJSONArray(0) ?: return null
        val sb = StringBuilder()
        for (i in 0 until sentencesArr.length()) {
            val piece = sentencesArr.optJSONArray(i)?.optString(0).orEmpty()
            if (piece.isNotEmpty()) sb.append(piece)
        }
        val out = sb.toString()
        return out.takeIf { it.isNotBlank() }
    }

    internal fun parseFreeDelimitedBatch(
        translatedBlock: String,
        batch: List<SegmentEntry>,
        restoreBookMarkers: Boolean
    ): Map<String, String>? {
        val markerRegex = Regex("""\[\[\s*KURO[_\s-]*SEG[_\s-]*(\d+)\s*\]\]""", RegexOption.IGNORE_CASE)
        val matches = markerRegex.findAll(translatedBlock).toList()
        if (matches.size != batch.size) return null

        val out = LinkedHashMap<String, String>(batch.size)
        for (i in matches.indices) {
            val match = matches[i]
            val idxNum = match.groupValues[1].toIntOrNull() ?: return null
            if (idxNum != i) return null
            val start = match.range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else translatedBlock.length
            if (end < start) return null
            val rawSlice = translatedBlock.substring(start, end).trim()
            val cleaned = if (restoreBookMarkers) restoreTokensToMarkers(rawSlice) else rawSlice
            out[batch[i].id] = cleaned.ifBlank { batch[i].text }
        }
        return if (out.size == batch.size) out else null
    }

    internal fun encodeMarkersToTokens(text: String): String {
        return text
            .replace("[[i]]", " ⟪I1⟫ ")
            .replace("[[/i]]", " ⟪I0⟫ ")
            .replace("[[em]]", " ⟪I1⟫ ")
            .replace("[[/em]]", " ⟪I0⟫ ")
            .replace("[[b]]", " ⟪B1⟫ ")
            .replace("[[/b]]", " ⟪B0⟫ ")
            .replace("[[strong]]", " ⟪B1⟫ ")
            .replace("[[/strong]]", " ⟪B0⟫ ")
            .replace("[[br]]", " ⟪BR⟫ ")
    }

    internal fun restoreTokensToMarkers(text: String): String {
        return text
            .replace(Regex("""\s*⟪\s*I1\s*⟫\s*"""), "[[i]]")
            .replace(Regex("""\s*⟪\s*I0\s*⟫\s*"""), "[[/i]]")
            .replace(Regex("""\s*⟪\s*B1\s*⟫\s*"""), "[[b]]")
            .replace(Regex("""\s*⟪\s*B0\s*⟫\s*"""), "[[/b]]")
            .replace(Regex("""\s*⟪\s*BR\s*⟫\s*"""), " [[br]] ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    private fun normalizeFreeLangCode(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.equals("auto", ignoreCase = true)) return "auto"
        return when (clean.lowercase(Locale.ROOT)) {
            "zh", "zh-hans" -> "zh-CN"
            "zh-hant" -> "zh-TW"
            "jp" -> "ja"
            "kr" -> "ko"
            else -> clean
        }
    }

    // -------------------------------------------------------------------------
    // 2. OPENAI / OPENAI-COMPATIBLE ADAPTER
    // -------------------------------------------------------------------------

    private suspend fun translateWithOpenAiCompatible(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        isMangaMode: Boolean,
        chapterTitle: String?,
        contextWindow: BookTranslationContext? = null,
        manageRetriesExternally: Boolean = false
    ): Result<Map<String, String>> {
        val model = effectiveModelId(profile, modelOverride)
        if (model.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MISSING_MODEL_ID,
                    userMessageEs = "Escribe manualmente el nombre o identificador del modelo para «${profile.name}».",
                    retryable = false
                )
            )
        }
        val cleanKey = apiKey.trim()
        if (profile.requiresApiKey && cleanKey.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MISSING_API_KEY,
                    userMessageEs = "Introduce una clave API para «${profile.name}».",
                    retryable = false
                )
            )
        }

        val url = resolveOpenAiChatEndpoint(profile.baseUrl, profile.endpointPath)
            ?: return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.BAD_ENDPOINT,
                    userMessageEs = "La URL del proveedor «${profile.name}» no es válida.",
                    retryable = false
                )
            )

        val (sysPrompt, userPrompt) = buildStructuredPrompts(
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            isMangaMode = isMangaMode,
            chapterTitle = chapterTitle,
            contextWindow = contextWindow
        )
        val client = clientForTimeout(profile.timeoutSeconds)
        val expectedIds = entries.map { it.id }.toSet()

        fun buildBody(useResponseFormat: Boolean): String {
            return JSONObject().apply {
                put("model", model)
                put("temperature", profile.temperature.toDouble().coerceIn(0.0, 1.5))
                if (useResponseFormat) {
                    put("response_format", JSONObject().put("type", "json_object"))
                }
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", sysPrompt))
                        put(JSONObject().put("role", "user").put("content", userPrompt))
                    }
                )
            }.toString()
        }

        val maxAttempts = 2 // allows 1 compat retry if response_format is rejected
        var attempt = 0
        var allowResponseFormat = true
        while (attempt < maxAttempts) {
            attempt++
            val reqBuilder = Request.Builder()
                .url(url)
                .post(buildBody(allowResponseFormat).toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
            applyAuthAndHeaders(reqBuilder, profile, cleanKey)

            try {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val code = resp.code
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (allowResponseFormat && code == 400 && rawBody.contains("response_format", ignoreCase = true)) {
                            allowResponseFormat = false
                            continue
                        }
                        val err = mapHttpErrorToException(code, resp.header("Retry-After"), rawBody, profile, model)
                        if (!manageRetriesExternally && err.retryable && attempt < maxAttempts) {
                            val waitMs = err.suggestedRetryAfterMs.takeIf { it > 0 } ?: 1400L
                            delay(waitMs.coerceAtMost(8000L))
                            continue
                        }
                        return Result.failure(err)
                    }

                    val contentText = extractOpenAiContent(rawBody)
                        ?: return Result.failure(
                            TranslationFailureException(
                                category = TranslationErrorCategory.EMPTY_RESPONSE,
                                userMessageEs = "El modelo «$model» no devolvió contenido traducido.",
                                retryable = true
                            )
                        )
                    val parsed = GeminiTranslationClient.parseTranslationJsonResponse(contentText, expectedIds)
                    return validateParsedCompleteness(parsed, expectedIds, model)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val classified = classifyThrowable(t, profile)
                if (!manageRetriesExternally && classified.retryable && attempt < maxAttempts) {
                    delay(1200L)
                    continue
                }
                return Result.failure(classified)
            }
        }
        return Result.failure(
            TranslationFailureException(
                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                userMessageEs = "No se recibió respuesta de «${profile.name}».",
                retryable = true
            )
        )
    }

    internal fun resolveOpenAiChatEndpoint(baseUrlRaw: String, endpointPathRaw: String): String? {
        val base = baseUrlRaw.trim().trimEnd('/')
        if (base.isEmpty()) return null
        val path = endpointPathRaw.trim()
        val combined = when {
            path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true) -> path
            path.isNotEmpty() -> {
                val cleanPath = if (path.startsWith("/")) path else "/$path"
                base + cleanPath
            }
            base.endsWith("/chat/completions", ignoreCase = true) -> base
            base.endsWith("/v1", ignoreCase = true) ||
                base.endsWith("/v2", ignoreCase = true) ||
                base.endsWith("/openai", ignoreCase = true) -> "$base/chat/completions"
            else -> "$base/chat/completions"
        }
        return combined.toHttpUrlOrNull()?.toString()
    }

    internal fun extractOpenAiContent(rawResponseJson: String): String? {
        val root = runCatching { JSONObject(rawResponseJson) }.getOrNull() ?: return null
        val choices = root.optJSONArray("choices") ?: return null
        for (i in 0 until choices.length()) {
            val ch = choices.optJSONObject(i) ?: continue
            val msg = ch.optJSONObject("message")
            if (msg != null) {
                val str = msg.opt("content")
                when (str) {
                    is String -> if (str.isNotBlank()) return str.trim()
                    is JSONArray -> {
                        val sb = StringBuilder()
                        for (j in 0 until str.length()) {
                            val part = str.optJSONObject(j)
                            val txt = part?.optString("text").orEmpty()
                            if (txt.isNotEmpty()) sb.append(txt)
                        }
                        if (sb.isNotEmpty()) return sb.toString().trim()
                    }
                }
            }
            val legacyText = ch.optString("text", "").trim()
            if (legacyText.isNotEmpty()) return legacyText
        }
        return null
    }

    // -------------------------------------------------------------------------
    // 3. GEMINI API ADAPTER (explicit manual model ID; never substituted automatically)
    // -------------------------------------------------------------------------

    fun resolveGeminiEndpoint(
        rawBaseUrl: String,
        modelId: String,
        apiKey: String,
        action: String = "generateContent"
    ): Pair<okhttp3.HttpUrl, String> {
        val cleanModel = modelId.trim().removePrefix("models/").trim().ifBlank { "gemini-2.5-flash" }
        val raw = rawBaseUrl.trim()
        val defaultUrl = DEFAULT_GEMINI_BASE_URL.toHttpUrlOrNull()!!

        val parsed = runCatching {
            if (raw.isBlank()) defaultUrl
            else if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) {
                "https://$raw".toHttpUrlOrNull() ?: defaultUrl
            } else {
                raw.toHttpUrlOrNull() ?: defaultUrl
            }
        }.getOrDefault(defaultUrl)

        val queryKey = parsed.queryParameter("key").orEmpty().trim()
        val finalKey = apiKey.trim().ifBlank { queryKey }

        val builder = okhttp3.HttpUrl.Builder()
            .scheme(parsed.scheme)
            .host(parsed.host)
            .port(parsed.port)

        val segments = parsed.pathSegments.filter { it.isNotBlank() }
        val keptSegments = ArrayList<String>()
        for (seg in segments) {
            val s = seg.lowercase(Locale.ROOT)
            if (s.startsWith("models") || s.contains("generatecontent") || s.contains(":")) {
                continue
            }
            keptSegments.add(seg)
        }

        if (parsed.host.contains("googleapis.com", ignoreCase = true)) {
            if (keptSegments.none { it.equals("v1beta", true) || it.equals("v1", true) }) {
                keptSegments.add("v1beta")
            }
        }

        for (seg in keptSegments) {
            builder.addPathSegment(seg)
        }

        builder.addPathSegment("models")
        builder.addPathSegment("$cleanModel:$action")

        if (finalKey.isNotEmpty()) {
            builder.addQueryParameter("key", finalKey)
        }

        return builder.build() to finalKey
    }

    internal fun sanitizeGeminiModelId(modelId: String): String {
        val clean = modelId.trim().removePrefix("models/").trim()
        return if (clean.isBlank()) "gemini-2.5-flash" else clean
    }

    internal fun shouldDisableGeminiThinking(modelId: String): Boolean {
        val norm = sanitizeGeminiModelId(modelId).lowercase(Locale.ROOT)
        return norm.startsWith("gemini-2.5-flash")
    }

    internal fun geminiThinkingBudget(modelId: String): Int? {
        val norm = sanitizeGeminiModelId(modelId).lowercase(Locale.ROOT)
        return when {
            shouldDisableGeminiThinking(norm) -> 0
            norm.startsWith("gemini-2.5-pro") -> 128
            else -> null
        }
    }

    internal fun validateParsedCompleteness(
        parsed: Map<String, String>,
        expectedIds: Set<String>,
        modelLabel: String
    ): Result<Map<String, String>> {
        if (expectedIds.isEmpty()) return Result.success(parsed)
        val clean = LinkedHashMap<String, String>(parsed.size)
        for (id in expectedIds) {
            val value = parsed[id]?.trim()
            if (!value.isNullOrEmpty()) {
                clean[id] = value
            }
        }
        if (clean.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.PARSE_ERROR,
                    userMessageEs = "La respuesta de «$modelLabel» no incluyó traducciones con los IDs esperados.",
                    retryable = true
                )
            )
        }
        val missingCount = expectedIds.size - clean.size
        if (missingCount > 0) {
            val primary = TranslationFailureException(
                category = TranslationErrorCategory.PARSE_ERROR,
                userMessageEs = "El modelo «$modelLabel» omitió $missingCount de ${expectedIds.size} párrafo(s). Reintentando solo los faltantes.",
                retryable = true
            )
            return Result.failure(PartialTranslationException(clean, primary))
        }
        return Result.success(clean)
    }

    private suspend fun translateWithGeminiApi(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        isMangaMode: Boolean,
        chapterTitle: String?,
        contextWindow: BookTranslationContext? = null,
        manageRetriesExternally: Boolean = false
    ): Result<Map<String, String>> {
        val rawModel = effectiveModelId(profile, modelOverride).removePrefix("models/").trim()
        var currentModel = sanitizeGeminiModelId(rawModel)
        if (currentModel.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MISSING_MODEL_ID,
                    userMessageEs = "Introduce manualmente el nombre o identificador del modelo Gemini (sin listas prefijadas).",
                    retryable = false
                )
            )
        }
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MISSING_API_KEY,
                    userMessageEs = "Introduce tu clave API de Gemini en «${profile.name}».",
                    retryable = false
                )
            )
        }

        val (sysPrompt, userPrompt) = buildStructuredPrompts(
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            isMangaMode = isMangaMode,
            chapterTitle = chapterTitle,
            contextWindow = contextWindow
        )

        var thinkingBudget: Int? = geminiThinkingBudget(currentModel)
        var useResponseSchema = true
        var useResponseMimeType = true

        fun buildBody(): String {
            return JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt)))
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                        }
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", profile.temperature.toDouble().coerceIn(0.0, 1.5))
                        if (useResponseMimeType) {
                            put("responseMimeType", "application/json")
                        }
                        if (thinkingBudget != null) {
                            put("thinkingConfig", JSONObject().put("thinkingBudget", thinkingBudget))
                        }
                        if (useResponseSchema && useResponseMimeType) {
                            val itemSchema = JSONObject().apply {
                                put("type", "OBJECT")
                                put(
                                    "properties",
                                    JSONObject().apply {
                                        put("id", JSONObject().put("type", "STRING"))
                                        put("translatedText", JSONObject().put("type", "STRING"))
                                    }
                                )
                                put("required", JSONArray().put("id").put("translatedText"))
                            }
                            put(
                                "responseSchema",
                                JSONObject().apply {
                                    put("type", "OBJECT")
                                    put(
                                        "properties",
                                        JSONObject().put(
                                            "translations",
                                            JSONObject().put("type", "ARRAY").put("items", itemSchema)
                                        )
                                    )
                                    put("required", JSONArray().put("translations"))
                                }
                            )
                        }
                    }
                )
            }.toString()
        }

        val client = clientForTimeout(profile.timeoutSeconds)
        val expectedIds = entries.map { it.id }.toSet()

        var attempt = 0
        var compatFallbacks = 0
        while (attempt < 6) {
            attempt++
            val (finalGeminiUrl, effectiveKey) = resolveGeminiEndpoint(
                rawBaseUrl = profile.baseUrl,
                modelId = currentModel,
                apiKey = cleanKey,
                action = "generateContent"
            )
            val reqBuilder = Request.Builder()
                .url(finalGeminiUrl)
                .post(buildBody().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
            if (effectiveKey.isNotEmpty()) {
                reqBuilder.header("x-goog-api-key", effectiveKey)
            }
            if (profile.authMode == TranslationAuthMode.HEADER_KEY &&
                profile.authHeaderName.isNotBlank() &&
                !profile.authHeaderName.equals("x-goog-api-key", ignoreCase = true) &&
                !profile.authHeaderName.equals("Authorization", ignoreCase = true)
            ) {
                reqBuilder.header(profile.authHeaderName.trim(), effectiveKey)
            }
            applyExtraHeadersOnly(reqBuilder, profile)

            try {
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val code = resp.code
                    val rawBody = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        if (code == 400 && compatFallbacks < 4) {
                            if (thinkingBudget != null) {
                                thinkingBudget = null
                                compatFallbacks++
                                continue
                            }
                            if (useResponseSchema) {
                                useResponseSchema = false
                                compatFallbacks++
                                continue
                            }
                            if (useResponseMimeType) {
                                useResponseMimeType = false
                                compatFallbacks++
                                continue
                            }
                            if (currentModel != "gemini-2.5-flash") {
                                currentModel = "gemini-2.5-flash"
                                thinkingBudget = null
                                useResponseSchema = true
                                useResponseMimeType = true
                                compatFallbacks++
                                continue
                            }
                        } else if (code == 404 && currentModel != "gemini-2.5-flash") {
                            currentModel = "gemini-2.5-flash"
                            thinkingBudget = null
                            useResponseSchema = true
                            useResponseMimeType = true
                            continue
                        }
                        val err = mapHttpErrorToException(code, resp.header("Retry-After"), rawBody, profile, currentModel)
                        if (!manageRetriesExternally && err.retryable && attempt < 2) {
                            val waitMs = err.suggestedRetryAfterMs.takeIf { it > 0 } ?: 1400L
                            delay(waitMs.coerceAtMost(8000L))
                            continue
                        }
                        return Result.failure(err)
                    }

                    val candidate = GeminiTranslationClient.extractCandidateText(rawBody)
                        ?: return Result.failure(
                            TranslationFailureException(
                                category = TranslationErrorCategory.EMPTY_RESPONSE,
                                userMessageEs = "El modelo «$currentModel» no devolvió texto traducido.",
                                retryable = true
                            )
                        )
                    val parsed = GeminiTranslationClient.parseTranslationJsonResponse(candidate, expectedIds)
                    return validateParsedCompleteness(parsed, expectedIds, currentModel)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val classified = classifyThrowable(t, profile)
                if (!manageRetriesExternally && classified.retryable && attempt < 2) {
                    delay(1200L)
                    continue
                }
                return Result.failure(classified)
            }
        }
        return Result.failure(
            TranslationFailureException(
                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                userMessageEs = "No se pudo recibir traducción de Gemini.",
                retryable = true
            )
        )
    }

    // -------------------------------------------------------------------------
    // 4. CUSTOM REST / JSON ADAPTER
    // -------------------------------------------------------------------------

    private suspend fun translateWithCustomRestJson(
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        isMangaMode: Boolean,
        chapterTitle: String?,
        contextWindow: BookTranslationContext? = null
    ): Result<Map<String, String>> {
        val cleanKey = apiKey.trim()
        if (profile.requiresApiKey && cleanKey.isEmpty()) {
            return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MISSING_API_KEY,
                    userMessageEs = "Introduce la credencial API requerida para «${profile.name}».",
                    retryable = false
                )
            )
        }
        val base = profile.baseUrl.trim().trimEnd('/')
        val path = profile.endpointPath.trim()
        val fullUrl = when {
            path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true) -> path
            base.isEmpty() -> ""
            path.isNotEmpty() -> base + (if (path.startsWith("/")) path else "/$path")
            else -> base
        }
        val parsedUrl = fullUrl.toHttpUrlOrNull()
            ?: return Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.BAD_ENDPOINT,
                    userMessageEs = "El endpoint de «${profile.name}» no es una URL válida.",
                    retryable = false
                )
            )
        val finalUrl = if (profile.authMode == TranslationAuthMode.QUERY_PARAM && cleanKey.isNotEmpty()) {
            val paramName = profile.authHeaderName.trim().ifBlank { "key" }
            parsedUrl.newBuilder().addQueryParameter(paramName, cleanKey).build()
        } else {
            parsedUrl
        }

        val model = effectiveModelId(profile, modelOverride)
        val (sysPrompt, userPrompt) = buildStructuredPrompts(
            sourceLang = sourceLang,
            targetLang = targetLang,
            entries = entries,
            isMangaMode = isMangaMode,
            chapterTitle = chapterTitle,
            contextWindow = contextWindow
        )
        val itemsArr = JSONArray().apply {
            entries.forEach { e ->
                put(JSONObject().put("id", e.id).put("tag", e.tag).put("text", e.text))
            }
        }
        val bodyJson = JSONObject().apply {
            if (model.isNotEmpty()) put("model", model)
            put("source_language", sourceLang.ifBlank { "auto" })
            put("target_language", targetLang)
            put("system", sysPrompt)
            put("prompt", userPrompt)
            put("items", itemsArr)
            put("text", entries.joinToString("\n") { "[[KURO_SEG_${it.id}]] ${it.text}" })
            put("temperature", profile.temperature.toDouble().coerceIn(0.0, 1.5))
        }.toString()

        val client = clientForTimeout(profile.timeoutSeconds)
        val expectedIds = entries.map { it.id }.toSet()

        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
        if (profile.authMode != TranslationAuthMode.QUERY_PARAM) {
            applyAuthAndHeaders(reqBuilder, profile, cleanKey)
        } else {
            applyExtraHeadersOnly(reqBuilder, profile)
        }

        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return Result.failure(mapHttpErrorToException(resp.code, resp.header("Retry-After"), rawBody, profile, model))
                }
                val parsed = extractCustomJsonTranslations(rawBody, expectedIds, entries)
                validateParsedCompleteness(parsed, expectedIds, model.ifBlank { profile.name })
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(classifyThrowable(t, profile))
        }
    }

    internal fun extractCustomJsonTranslations(
        rawBody: String,
        expectedIds: Set<String>,
        entries: List<SegmentEntry>
    ): Map<String, String> {
        // 1. Direct JSON object with {"translations":[...]} or {"id":"..."}
        val direct = GeminiTranslationClient.parseTranslationJsonResponse(rawBody, expectedIds)
        if (direct.isNotEmpty()) return direct

        // 2. OpenAI format
        extractOpenAiContent(rawBody)?.let { content ->
            val p = GeminiTranslationClient.parseTranslationJsonResponse(content, expectedIds)
            if (p.isNotEmpty()) return p
            if (entries.size == 1) return mapOf(entries.first().id to content)
        }

        // 3. Gemini format
        GeminiTranslationClient.extractCandidateText(rawBody)?.let { cand ->
            val p = GeminiTranslationClient.parseTranslationJsonResponse(cand, expectedIds)
            if (p.isNotEmpty()) return p
            if (entries.size == 1) return mapOf(entries.first().id to cand)
        }

        // 4. Anthropic / generic wrapper fields
        val root = runCatching { JSONObject(rawBody) }.getOrNull() ?: return emptyMap()
        root.optJSONArray("content")?.let { contentArr ->
            val sb = StringBuilder()
            for (i in 0 until contentArr.length()) {
                val txt = contentArr.optJSONObject(i)?.optString("text").orEmpty()
                if (txt.isNotEmpty()) sb.append(txt)
            }
            val combined = sb.toString().trim()
            if (combined.isNotEmpty()) {
                val p = GeminiTranslationClient.parseTranslationJsonResponse(combined, expectedIds)
                if (p.isNotEmpty()) return p
                if (entries.size == 1) return mapOf(entries.first().id to combined)
            }
        }

        val singleField = listOf("translatedText", "translated_text", "translation", "output", "result", "text")
            .firstNotNullOfOrNull { key -> root.optString(key, "").trim().takeIf { it.isNotEmpty() } }
        if (singleField != null) {
            val nested = GeminiTranslationClient.parseTranslationJsonResponse(singleField, expectedIds)
            if (nested.isNotEmpty()) return nested
            if (entries.size == 1) return mapOf(entries.first().id to singleField)
        }

        return emptyMap()
    }

    // -------------------------------------------------------------------------
    // Shared Prompt Builder, Auth Headers & Error Classification
    // -------------------------------------------------------------------------

    internal fun buildBookSystemPrompt(
        sourceLabel: String,
        targetLabel: String,
        chapterTitle: String?,
        contextWindow: BookTranslationContext?
    ): String {
        val hasContext = contextWindow != null && !contextWindow.isEmpty
        return buildString {
            appendLine("Traductor literario experto de $sourceLabel a $targetLabel.")
            if (!chapterTitle.isNullOrBlank()) {
                appendLine("Capítulo: \"$chapterTitle\".")
            }
            appendLine("Reglas:")
            appendLine("1. Prosa natural, fluida y fiel al tono, diálogos, género y nombres propios.")
            appendLine("2. Traduce TODOS los \"segments\" manteniendo su \"id\" y orden exactos, sin omitir ni resumir.")
            appendLine("3. Conserva intactos los marcadores [[i]], [[/i]], [[b]], [[/b]], [[em]], [[/em]], [[strong]], [[/strong]] y [[br]].")
            if (hasContext) {
                appendLine("4. \"previousContext\" y \"glossary\" son SOLO referencia; no los traduzcas ni incluyas.")
            }
            append("Devuelve SOLO JSON válido: {\"translations\":[{\"id\":\"<id exacto>\",\"translatedText\":\"<texto>\"}]}")
        }
    }

    private fun buildStructuredPrompts(
        sourceLang: String,
        targetLang: String,
        entries: List<SegmentEntry>,
        isMangaMode: Boolean,
        chapterTitle: String?,
        contextWindow: BookTranslationContext? = null
    ): Pair<String, String> {
        val targetLabel = MangaTranslationCatalog.labelForCode(targetLang)
        val sourceLabel = if (sourceLang.isBlank() || sourceLang.equals("auto", ignoreCase = true)) {
            "automático"
        } else {
            MangaTranslationCatalog.labelForCode(sourceLang)
        }

        val distinctDetectedLangs = if (isMangaMode) {
            entries.mapNotNull { it.detectedSourceLang?.takeIf { s -> s.isNotBlank() } }.distinct()
        } else {
            emptyList()
        }
        val includePerItemLang = distinctDetectedLangs.size > 1

        val itemsArray = JSONArray().apply {
            entries.forEachIndexed { idx, e ->
                put(
                    JSONObject().apply {
                        put("id", e.id)
                        if (isMangaMode) put("order", idx + 1)
                        put(if (isMangaMode) "region" else "tag", e.tag)
                        if (includePerItemLang && !e.detectedSourceLang.isNullOrBlank()) {
                            put("detectedLang", e.detectedSourceLang)
                        }
                        if (isMangaMode && !e.continuesFromId.isNullOrBlank()) {
                            put("continuesFrom", e.continuesFromId)
                        }
                        if (isMangaMode && e.bubbleGroup != null) {
                            put("bubbleGroup", e.bubbleGroup)
                        }
                        put("text", e.text)
                    }
                )
            }
        }

        val hasMangaContext = isMangaMode && contextWindow != null && !contextWindow.isEmpty
        val sysPrompt = if (isMangaMode) {
            buildString {
                appendLine("Traductor profesional de manga y cómics de $sourceLabel a $targetLabel.")
                appendLine("Reglas:")
                appendLine("1. Lee TODOS los \"items\" en su \"order\" de lectura como una única escena continua para mantener coherencia total en diálogos, sujetos, género, trato (tú/usted) y nombres.")
                appendLine("2. Elementos con \"continuesFrom\" o igual \"bubbleGroup\" son mitades de la MISMA frase; redacta cada parte para que al leerse seguidas fluyan con gramática natural.")
                appendLine("3. Conserva cada \"id\" y su orden sin fusionar, omitir ni añadir notas.")
                appendLine("4. Diálogos naturales y concisos; si \"region\" es \"SFX_ONOMATOPOEIA\", adapta brevemente la onomatopeya.")
                if (hasMangaContext) {
                    appendLine("5. \"previousContext\" y \"glossary\" son SOLO referencia para coherencia entre páginas; no los incluyas en \"translations\".")
                }
                append("Devuelve SOLO JSON válido: {\"translations\":[{\"id\":\"<id exacto>\",\"translatedText\":\"<traducción>\"}]}")
            }
        } else {
            buildBookSystemPrompt(sourceLabel, targetLabel, chapterTitle, contextWindow)
        }

        val userPrompt = JSONObject().apply {
            put("targetLanguage", targetLabel)
            if (contextWindow != null && !contextWindow.isEmpty) {
                if (contextWindow.previousContextExcerpt.isNotBlank()) {
                    put(
                        "previousContext",
                        JSONObject().apply {
                            put("readOnlyDoNotTranslate", true)
                            put("kind", if (contextWindow.previousContextIsTranslated) "previous_translation" else "previous_source")
                            put("excerpt", contextWindow.previousContextExcerpt.take(750))
                        }
                    )
                }
                if (contextWindow.glossary.isNotEmpty()) {
                    val glossObj = JSONObject()
                    contextWindow.glossary.entries.take(24).forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) glossObj.put(k, v)
                    }
                    if (glossObj.length() > 0) {
                        put("glossary", glossObj)
                    }
                }
            }
            put(if (isMangaMode) "items" else "segments", itemsArray)
        }.toString()

        return sysPrompt to userPrompt
    }

    private fun applyAuthAndHeaders(
        builder: Request.Builder,
        profile: TranslationProviderProfile,
        cleanKey: String
    ) {
        when (profile.authMode) {
            TranslationAuthMode.NONE -> Unit
            TranslationAuthMode.BEARER -> if (cleanKey.isNotEmpty()) {
                val hdr = profile.authHeaderName.trim().ifBlank { "Authorization" }
                builder.header(hdr, "Bearer $cleanKey")
            }
            TranslationAuthMode.HEADER_KEY -> if (cleanKey.isNotEmpty()) {
                val hdr = profile.authHeaderName.trim().ifBlank { "x-api-key" }
                builder.header(hdr, cleanKey)
            }
            TranslationAuthMode.QUERY_PARAM -> Unit
        }
        applyExtraHeadersOnly(builder, profile)
    }

    private fun applyExtraHeadersOnly(builder: Request.Builder, profile: TranslationProviderProfile) {
        val rawExtra = profile.extraHeadersJson.trim()
        if (rawExtra.isEmpty()) return
        val obj = runCatching { JSONObject(rawExtra) }.getOrNull() ?: return
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim()
            val v = obj.optString(k, "").trim()
            if (k.isNotEmpty() && v.isNotEmpty() && !k.equals("Authorization", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
    }

    private fun mapHttpErrorToException(
        httpCode: Int,
        retryAfterHeader: String?,
        rawBody: String,
        profile: TranslationProviderProfile,
        modelId: String
    ): TranslationFailureException {
        val serverMsg = extractServerErrorMessage(rawBody)
        return when {
            httpCode == 401 || httpCode == 403 -> TranslationFailureException(
                category = TranslationErrorCategory.AUTH,
                userMessageEs = serverMsg.ifBlank {
                    "Credencial inválida o sin permisos en «${profile.name}» (HTTP $httpCode)."
                },
                retryable = false
            )
            httpCode == 404 -> TranslationFailureException(
                category = if (modelId.isNotEmpty()) TranslationErrorCategory.MODEL_ERROR else TranslationErrorCategory.BAD_ENDPOINT,
                userMessageEs = serverMsg.ifBlank {
                    if (modelId.isNotEmpty()) {
                        "El modelo «$modelId» o el endpoint de «${profile.name}» no existe (HTTP 404)."
                    } else {
                        "Endpoint no encontrado en «${profile.name}» (HTTP 404)."
                    }
                },
                retryable = false
            )
            httpCode == 400 -> TranslationFailureException(
                category = TranslationErrorCategory.MODEL_ERROR,
                userMessageEs = serverMsg.ifBlank {
                    "Solicitud rechazada por «${profile.name}» (HTTP 400). Revisa el modelo o parámetros."
                },
                retryable = false
            )
            httpCode == 429 -> {
                val parsedMs = parseRetryAfterMs(retryAfterHeader, rawBody)
                val waitMs = if (parsedMs > 0L) parsedMs else 0L
                val waitHint = if (waitMs >= 1000L) " Esperando ${(waitMs + 999L) / 1000L} s." else ""
                TranslationFailureException(
                    category = TranslationErrorCategory.RATE_LIMIT,
                    userMessageEs = "Límite de solicitudes alcanzado en «${profile.name}» (HTTP 429).$waitHint",
                    retryable = true,
                    suggestedRetryAfterMs = waitMs
                )
            }
            httpCode == 503 -> {
                val parsedMs = parseRetryAfterMs(retryAfterHeader, rawBody)
                TranslationFailureException(
                    category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                    userMessageEs = serverMsg.ifBlank {
                        "«${profile.name}» está temporalmente saturado (HTTP 503)."
                    },
                    retryable = true,
                    suggestedRetryAfterMs = if (parsedMs > 0L) parsedMs else 2_500L
                )
            }
            httpCode >= 500 -> TranslationFailureException(
                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                userMessageEs = serverMsg.ifBlank {
                    "El servidor de «${profile.name}» respondió con error temporal (HTTP $httpCode)."
                },
                retryable = true
            )
            else -> TranslationFailureException(
                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                userMessageEs = serverMsg.ifBlank {
                    "Error HTTP $httpCode al comunicarse con «${profile.name}»."
                },
                retryable = false
            )
        }
    }

    internal fun parseRetryAfterMs(retryAfterHeader: String?, rawBody: String = ""): Long {
        val headerTrim = retryAfterHeader?.trim().orEmpty()
        if (headerTrim.isNotEmpty()) {
            headerTrim.toDoubleOrNull()?.let { sec ->
                if (sec > 0.0 && sec.isFinite()) {
                    return (sec * 1000.0).toLong().coerceIn(1_000L, MAX_RETRY_AFTER_MS)
                }
            }
            runCatching {
                val sdf = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
                val parsed = sdf.parse(headerTrim)
                if (parsed != null) {
                    val delta = parsed.time - System.currentTimeMillis()
                    if (delta > 0L) return delta.coerceIn(1_000L, MAX_RETRY_AFTER_MS)
                }
            }
        }
        if (rawBody.isBlank()) return 0L
        RETRY_DELAY_JSON_REGEX.find(rawBody)?.let { m ->
            val num = m.groupValues[1].toDoubleOrNull()
            val unit = m.groupValues[2].lowercase(Locale.ROOT)
            if (num != null && num > 0.0 && num.isFinite()) {
                val ms = if (unit == "ms") num.toLong() else (num * 1000.0).toLong()
                return ms.coerceIn(1_000L, MAX_RETRY_AFTER_MS)
            }
        }
        RETRY_IN_MSG_REGEX.find(rawBody)?.let { m ->
            val num = m.groupValues[1].toDoubleOrNull()
            val unit = m.groupValues[2].lowercase(Locale.ROOT)
            if (num != null && num > 0.0 && num.isFinite()) {
                val ms = when {
                    unit.startsWith("ms") -> num.toLong()
                    unit.startsWith("m") -> (num * 60_000.0).toLong()
                    else -> (num * 1000.0).toLong()
                }
                return ms.coerceIn(1_000L, MAX_RETRY_AFTER_MS)
            }
        }
        return 0L
    }

    private fun extractServerErrorMessage(rawBody: String): String {
        val obj = runCatching { JSONObject(rawBody) }.getOrNull() ?: return ""
        val nested = obj.optJSONObject("error")?.optString("message").orEmpty().trim()
        if (nested.isNotEmpty()) return nested
        return obj.optString("message", "").trim().ifBlank { obj.optString("detail", "").trim() }
    }

    private fun classifyThrowable(
        t: Throwable,
        profile: TranslationProviderProfile?,
        isFreeBuiltIn: Boolean = false
    ): TranslationFailureException {
        if (t is TranslationFailureException) return t
        val providerLabel = profile?.name ?: if (isFreeBuiltIn) "el servicio gratuito" else "el proveedor"
        return when (t) {
            is SocketTimeoutException -> TranslationFailureException(
                category = TranslationErrorCategory.TIMEOUT,
                userMessageEs = "Tiempo de espera agotado al conectar con $providerLabel.",
                retryable = true,
                cause = t
            )
            is UnknownHostException -> TranslationFailureException(
                category = TranslationErrorCategory.NO_INTERNET,
                userMessageEs = "Sin conexión o host inalcanzable para $providerLabel.",
                retryable = true,
                cause = t
            )
            is IOException -> TranslationFailureException(
                category = TranslationErrorCategory.PROVIDER_UNAVAILABLE,
                userMessageEs = t.message?.takeIf { it.isNotBlank() }
                    ?: "Error de red al comunicarse con $providerLabel.",
                retryable = true,
                cause = t
            )
            else -> TranslationFailureException(
                category = TranslationErrorCategory.LOCAL_ERROR,
                userMessageEs = t.message ?: "Error inesperado en el traductor.",
                retryable = false,
                cause = t
            )
        }
    }
}
