package com.example.data.reader

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.util.Log
import com.example.data.gen.GenDeviceProfiler
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.RepetitionPenaltyConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Manages downloading, verifying (SHA-256), selecting, and executing real on-device open-weights
 * `.litertlm` language models for offline literary book translation via LiteRT-LM (`0.16.1`).
 *
 * Key speed & reliability guarantees:
 * - Resumable HTTP `Range` downloads with atomic staging and SHA-256 verification.
 * - Lazy-loads a single warm [Engine] instance behind a [Mutex] across chunks/chapters, reusing
 *   LiteRT-LM's compiled GPU shader cacheDir, and releases native RAM cleanly via [unloadModel].
 * - Tries GPU OpenCL when enabled and automatically falls back to CPU with big.LITTLE-safe thread
 *   count (4–6 threads) if a device GPU driver rejects a model, caching that fallback in memory.
 * - Disables reasoning/thinking tokens on Qwen 3 / SmolLM 3 so decode speed stays fast.
 * - Cancels active native generation promptly via `conversation.cancelProcess()` on coroutine cancel.
 * - Keeps all static initialization free of JNI loads so pure-JVM unit tests stay safe.
 */
object LocalProseTranslationManager {

    private const val TAG = "KuroLocalProse"
    private const val PREFS_NAME = "kuro_local_prose_prefs"
    private const val KEY_ACTIVE_MODEL_ID = "active_model_id"
    private const val KEY_AUTO_FALLBACK = "auto_fallback_enabled"
    private const val KEY_PREFER_GPU = "prefer_gpu_backend"
    private const val MODELS_ROOT_DIR = "kuro_book_llm_models"
    private const val READY_MARKER_FILE = ".verified_sha256"
    private const val PROGRESS_EMIT_INTERVAL_MS = 250L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engineMutex = Mutex()
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val activeDownloadCalls = ConcurrentHashMap<String, okhttp3.Call>()
    private val cancelledDownloadIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val failedGpuModelIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val initialized = AtomicBoolean(false)
    private val nativeLogConfigured = AtomicBoolean(false)

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var prefsRef: SharedPreferences? = null

    @Volatile
    private var loadedEngine: Engine? = null

    @Volatile
    private var loadedModelId: String? = null

    @Volatile
    private var loadedUsingGpu: Boolean = false

    private val _downloadStates = MutableStateFlow<Map<String, LocalProseDownloadState>>(
        LocalProseModelCatalog.models.associate { spec ->
            spec.id to LocalProseDownloadState(
                modelId = spec.id,
                totalBytes = spec.sizeBytes
            )
        }
    )
    val downloadStates: StateFlow<Map<String, LocalProseDownloadState>> = _downloadStates.asStateFlow()

    /** Empty string = native lightweight ML Kit; non-empty = ID from [LocalProseModelCatalog.models]. */
    private val _activeModelId = MutableStateFlow(LocalProseModelCatalog.NATIVE_MLKIT_ENGINE_ID)
    val activeModelId: StateFlow<String> = _activeModelId.asStateFlow()

    private val _autoFallbackEnabled = MutableStateFlow(true)
    val autoFallbackEnabled: StateFlow<Boolean> = _autoFallbackEnabled.asStateFlow()

    private val _preferGpuBackend = MutableStateFlow(true)
    val preferGpuBackend: StateFlow<Boolean> = _preferGpuBackend.asStateFlow()

    private val _activeBackendLabel = MutableStateFlow("")
    val activeBackendLabel: StateFlow<String> = _activeBackendLabel.asStateFlow()

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (initialized.compareAndSet(false, true)) {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefsRef = prefs
            _activeModelId.value = prefs.getString(KEY_ACTIVE_MODEL_ID, "")?.trim().orEmpty()
            _autoFallbackEnabled.value = prefs.getBoolean(KEY_AUTO_FALLBACK, true)
            _preferGpuBackend.value = prefs.getBoolean(KEY_PREFER_GPU, true)
            scope.launch { refreshInstalledStates(appCtx) }
        }
    }

    fun refreshInstalledStates(context: Context? = appContextRef) {
        val appCtx = context?.applicationContext ?: return
        val updated = LinkedHashMap<String, LocalProseDownloadState>(LocalProseModelCatalog.models.size)
        val current = _downloadStates.value
        for (spec in LocalProseModelCatalog.models) {
            val prev = current[spec.id]
            val activeJob = downloadJobs[spec.id]
            if (activeJob?.isActive == true && prev != null) {
                updated[spec.id] = prev
                continue
            }
            val finalFile = modelFileFor(appCtx, spec)
            val readyMarker = File(finalFile.parentFile, READY_MARKER_FILE)
            val isReady = finalFile.isFile &&
                finalFile.length() == spec.sizeBytes &&
                runCatching { readyMarker.isFile && readyMarker.readText().trim().equals(spec.sha256, ignoreCase = true) }
                    .getOrDefault(false)
            if (isReady) {
                updated[spec.id] = LocalProseDownloadState(
                    modelId = spec.id,
                    status = LocalProseDownloadStatus.READY,
                    downloadedBytes = spec.sizeBytes,
                    totalBytes = spec.sizeBytes
                )
            } else {
                val partFile = partFileFor(appCtx, spec)
                val partLen = if (partFile.isFile) partFile.length().coerceIn(0L, spec.sizeBytes) else 0L
                updated[spec.id] = LocalProseDownloadState(
                    modelId = spec.id,
                    status = if (prev?.status == LocalProseDownloadStatus.ERROR) LocalProseDownloadStatus.ERROR else LocalProseDownloadStatus.NOT_INSTALLED,
                    downloadedBytes = partLen,
                    totalBytes = spec.sizeBytes,
                    hasPartialBytes = partLen > 0L,
                    errorMessage = if (prev?.status == LocalProseDownloadStatus.ERROR) prev.errorMessage else null
                )
            }
        }
        _downloadStates.value = updated

        // If the persisted active model was removed from disk, return safely to native ML Kit
        val currentActive = _activeModelId.value
        if (currentActive.isNotEmpty() && updated[currentActive]?.status != LocalProseDownloadStatus.READY) {
            setActiveModelId(LocalProseModelCatalog.NATIVE_MLKIT_ENGINE_ID)
        }
    }

    fun inspectDeviceSnapshot(context: Context): LocalProseDeviceSnapshot {
        val caps = GenDeviceProfiler.inspectDevice(context.applicationContext)
        return LocalProseDeviceSnapshot(
            totalRamMb = caps.totalRamMb,
            availableRamMb = caps.availableRamMb,
            freeDiskBytes = caps.freeDiskBytes,
            primaryAbi = caps.primaryAbi,
            cpuCores = caps.cpuCores,
            isThermalThrottled = caps.isThermalThrottled
        )
    }

    fun activeSpecOrNull(modelOverride: String = ""): LocalProseModelSpec? {
        val cleanOverride = modelOverride.trim()
        if (cleanOverride == LocalProseModelCatalog.MLKIT_NATIVE_MODEL_TAG) return null
        val fromOverride = LocalProseModelCatalog.parseModelTag(cleanOverride)
        val targetId = fromOverride ?: _activeModelId.value
        if (targetId.isBlank()) return null
        val spec = LocalProseModelCatalog.findById(targetId) ?: return null
        val state = _downloadStates.value[spec.id]
        if (state?.status == LocalProseDownloadStatus.READY) return spec
        // Synchronous disk probe in case refreshInstalledStates hasn't finished yet on cold start
        val ctx = appContextRef ?: return null
        val file = modelFileFor(ctx, spec)
        val marker = File(file.parentFile, READY_MARKER_FILE)
        val readyOnDisk = file.isFile &&
            file.length() == spec.sizeBytes &&
            runCatching { marker.isFile && marker.readText().trim().equals(spec.sha256, ignoreCase = true) }
                .getOrDefault(false)
        return if (readyOnDisk) spec else null
    }

    fun readyModelIds(): Set<String> {
        return _downloadStates.value.values
            .filter { it.status == LocalProseDownloadStatus.READY }
            .map { it.modelId }
            .toSet()
    }

    fun isModelReady(modelId: String): Boolean =
        _downloadStates.value[modelId]?.status == LocalProseDownloadStatus.READY

    fun effectiveEngineModelTag(modelOverride: String = ""): String {
        val spec = activeSpecOrNull(modelOverride)
        return LocalProseModelCatalog.toModelTag(spec?.id.orEmpty())
    }

    fun activeDisplayLabel(modelOverride: String = ""): String {
        val spec = activeSpecOrNull(modelOverride)
        return spec?.shortName ?: "ML Kit nativo"
    }

    fun setActiveModelId(modelId: String): Boolean {
        val clean = modelId.trim()
        if (clean.isEmpty()) {
            _activeModelId.value = ""
            prefsRef?.edit()?.putString(KEY_ACTIVE_MODEL_ID, "")?.apply()
            return true
        }
        val spec = LocalProseModelCatalog.findById(clean) ?: return false
        if (!isModelReady(spec.id)) return false
        _activeModelId.value = spec.id
        prefsRef?.edit()?.putString(KEY_ACTIVE_MODEL_ID, spec.id)?.apply()
        return true
    }

    fun setAutoFallbackEnabled(enabled: Boolean) {
        _autoFallbackEnabled.value = enabled
        prefsRef?.edit()?.putBoolean(KEY_AUTO_FALLBACK, enabled)?.apply()
    }

    fun setPreferGpuBackend(enabled: Boolean) {
        val changed = _preferGpuBackend.value != enabled
        _preferGpuBackend.value = enabled
        prefsRef?.edit()?.putBoolean(KEY_PREFER_GPU, enabled)?.apply()
        if (changed) {
            scope.launch { unloadModel() }
        }
    }

    fun startDownload(
        context: Context,
        modelId: String,
        autoActivateOnSuccess: Boolean = false,
        onError: ((String) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        init(appCtx)
        val spec = LocalProseModelCatalog.findById(modelId)
        if (spec == null || !LocalProseModelCatalog.isSafeModelId(spec.id) || !LocalProseModelCatalog.isSafeFileName(spec.fileName)) {
            onError?.invoke("Modelo local no reconocido.")
            return
        }
        if (downloadJobs[spec.id]?.isActive == true) return
        if (isModelReady(spec.id)) {
            if (autoActivateOnSuccess) setActiveModelId(spec.id)
            return
        }
        cancelledDownloadIds.remove(spec.id)

        val job = scope.launch {
            try {
                downloadAndVerify(appCtx, spec)
                if (autoActivateOnSuccess || _activeModelId.value.isEmpty()) {
                    setActiveModelId(spec.id)
                }
            } catch (ce: CancellationException) {
                // Keep partial .part bytes so the user can resume without losing downloaded MB
                val partLen = partFileFor(appCtx, spec).takeIf { it.isFile }?.length() ?: 0L
                updateState(spec.id) {
                    LocalProseDownloadState(
                        modelId = spec.id,
                        status = LocalProseDownloadStatus.NOT_INSTALLED,
                        downloadedBytes = partLen.coerceIn(0L, spec.sizeBytes),
                        totalBytes = spec.sizeBytes,
                        hasPartialBytes = partLen > 0L
                    )
                }
                throw ce
            } catch (t: Throwable) {
                if (cancelledDownloadIds.contains(spec.id)) {
                    val partLen = partFileFor(appCtx, spec).takeIf { it.isFile }?.length() ?: 0L
                    updateState(spec.id) {
                        LocalProseDownloadState(
                            modelId = spec.id,
                            status = LocalProseDownloadStatus.NOT_INSTALLED,
                            downloadedBytes = partLen.coerceIn(0L, spec.sizeBytes),
                            totalBytes = spec.sizeBytes,
                            hasPartialBytes = partLen > 0L
                        )
                    }
                    return@launch
                }
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Error al descargar ${spec.shortName}."
                Log.w(TAG, "Download failed for ${spec.id}: $msg", t)
                val partLen = partFileFor(appCtx, spec).takeIf { it.isFile }?.length() ?: 0L
                updateState(spec.id) {
                    LocalProseDownloadState(
                        modelId = spec.id,
                        status = LocalProseDownloadStatus.ERROR,
                        downloadedBytes = partLen.coerceIn(0L, spec.sizeBytes),
                        totalBytes = spec.sizeBytes,
                        hasPartialBytes = partLen > 0L,
                        errorMessage = msg
                    )
                }
                withContext(Dispatchers.Main.immediate) {
                    onError?.invoke(msg)
                }
            } finally {
                activeDownloadCalls.remove(spec.id)
                downloadJobs.remove(spec.id)
            }
        }
        downloadJobs[spec.id] = job
    }

    fun cancelDownload(modelId: String) {
        cancelledDownloadIds.add(modelId)
        activeDownloadCalls.remove(modelId)?.cancel()
        downloadJobs.remove(modelId)?.cancel()
    }

    suspend fun deleteModel(context: Context, modelId: String): Result<Long> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val spec = LocalProseModelCatalog.findById(modelId)
            ?: return@withContext Result.failure(IllegalArgumentException("Modelo no encontrado."))
        cancelDownload(spec.id)
        if (_activeModelId.value == spec.id) {
            setActiveModelId(LocalProseModelCatalog.NATIVE_MLKIT_ENGINE_ID)
        }
        if (loadedModelId == spec.id) {
            unloadModel()
        }
        var freed = 0L
        val finalDir = modelDirFor(appCtx, spec.id)
        val tmpDir = tempDirFor(appCtx, spec.id)
        val shaderCacheDir = shaderCacheDirFor(appCtx, spec.id)
        listOf(finalDir, tmpDir, shaderCacheDir).forEach { dir ->
            if (dir.exists()) {
                freed += computeDirSize(dir)
                dir.deleteRecursively()
            }
        }
        failedGpuModelIds.remove(spec.id)
        updateState(spec.id) {
            LocalProseDownloadState(
                modelId = spec.id,
                status = LocalProseDownloadStatus.NOT_INSTALLED,
                downloadedBytes = 0L,
                totalBytes = spec.sizeBytes,
                hasPartialBytes = false
            )
        }
        Result.success(freed)
    }

    private fun downloadAndVerify(appCtx: Context, spec: LocalProseModelSpec) {
        val tmpDir = tempDirFor(appCtx, spec.id).apply { mkdirs() }
        val partFile = File(tmpDir, "${spec.fileName}.part")
        val canonicalTmp = tmpDir.canonicalFile
        val canonicalPart = partFile.canonicalFile
        if (!canonicalPart.path.startsWith(canonicalTmp.path + File.separator)) {
            throw SecurityException("Ruta de descarga no válida.")
        }

        if (partFile.exists() && partFile.length() > spec.sizeBytes) {
            partFile.delete()
        }
        val existingBytes = if (partFile.isFile) partFile.length() else 0L
        val neededExtra = (spec.sizeBytes - existingBytes).coerceAtLeast(0L) + 128L * 1024L * 1024L
        val freeBytes = runCatching { StatFs(appCtx.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        if (freeBytes < neededExtra) {
            throw IOException(
                "Espacio insuficiente. Se requieren ${LocalProseModelCatalog.formatSizeEs(neededExtra)} libres " +
                    "(disponibles: ${LocalProseModelCatalog.formatSizeEs(freeBytes)})."
            )
        }

        if (existingBytes < spec.sizeBytes) {
            executeHttpDownloadWithResume(spec, partFile, allowRetryAfter416 = true)
        }

        val actualLen = partFile.length()
        if (actualLen != spec.sizeBytes) {
            partFile.delete()
            throw IOException(
                "Descarga incompleta (${LocalProseModelCatalog.formatSizeEs(actualLen)} de " +
                    "${LocalProseModelCatalog.formatSizeEs(spec.sizeBytes)}). Vuelve a intentarlo."
            )
        }

        updateState(spec.id) {
            LocalProseDownloadState(
                modelId = spec.id,
                status = LocalProseDownloadStatus.VERIFYING,
                downloadedBytes = spec.sizeBytes,
                totalBytes = spec.sizeBytes
            )
        }

        val computedSha = computeFileSha256(partFile, spec.id)
        if (!computedSha.equals(spec.sha256, ignoreCase = true)) {
            partFile.delete()
            throw IOException("Error de integridad SHA-256 al verificar ${spec.shortName}. El archivo fue descartado.")
        }

        val finalDir = modelDirFor(appCtx, spec.id).apply { mkdirs() }
        val finalFile = File(finalDir, spec.fileName)
        if (finalFile.exists() && !finalFile.delete()) {
            throw IOException("No se pudo reemplazar el archivo anterior del modelo.")
        }
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        File(finalDir, READY_MARKER_FILE).writeText(spec.sha256.lowercase(Locale.ROOT), Charsets.UTF_8)
        tmpDir.deleteRecursively()

        updateState(spec.id) {
            LocalProseDownloadState(
                modelId = spec.id,
                status = LocalProseDownloadStatus.READY,
                downloadedBytes = spec.sizeBytes,
                totalBytes = spec.sizeBytes
            )
        }
    }

    private fun executeHttpDownloadWithResume(
        spec: LocalProseModelSpec,
        partFile: File,
        allowRetryAfter416: Boolean
    ) {
        val resumeOffset = if (partFile.isFile) partFile.length() else 0L
        updateState(spec.id) {
            LocalProseDownloadState(
                modelId = spec.id,
                status = LocalProseDownloadStatus.DOWNLOADING,
                downloadedBytes = resumeOffset,
                totalBytes = spec.sizeBytes,
                hasPartialBytes = resumeOffset > 0L
            )
        }

        val reqBuilder = Request.Builder()
            .url(spec.downloadUrl)
            .header("User-Agent", "KuroLibrary/2.5 (Android)")
            .get()
        if (resumeOffset > 0L) {
            reqBuilder.header("Range", "bytes=$resumeOffset-")
        }

        val call = downloadClient.newCall(reqBuilder.build())
        activeDownloadCalls[spec.id] = call
        try {
            call.execute().use { response ->
                val code = response.code
                if (code == 416 && resumeOffset > 0L && allowRetryAfter416) {
                    partFile.delete()
                    executeHttpDownloadWithResume(spec, partFile, allowRetryAfter416 = false)
                    return
                }
                if (code != 200 && code != 206) {
                    throw IOException("El servidor devolvió HTTP $code al descargar ${spec.shortName}.")
                }
                val body = response.body ?: throw IOException("Respuesta vacía del servidor.")
                val append = code == 206 && resumeOffset > 0L
                var downloaded = if (append) resumeOffset else 0L
                var lastEmitMs = System.currentTimeMillis()
                var lastEmitBytes = downloaded

                body.byteStream().use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            if (cancelledDownloadIds.contains(spec.id) || Thread.currentThread().isInterrupted) {
                                throw CancellationException("Descarga cancelada")
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastEmitMs
                            if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                                val deltaBytes = (downloaded - lastEmitBytes).coerceAtLeast(0L)
                                val bps = (deltaBytes * 1000L) / elapsed.coerceAtLeast(1L)
                                lastEmitMs = now
                                lastEmitBytes = downloaded
                                updateState(spec.id) {
                                    LocalProseDownloadState(
                                        modelId = spec.id,
                                        status = LocalProseDownloadStatus.DOWNLOADING,
                                        downloadedBytes = downloaded.coerceAtMost(spec.sizeBytes),
                                        totalBytes = spec.sizeBytes,
                                        bytesPerSecond = bps,
                                        hasPartialBytes = true
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }
        } finally {
            activeDownloadCalls.remove(spec.id, call)
        }
    }

    suspend fun translateSegmentsOffline(
        spec: LocalProseModelSpec,
        sourceLang: String,
        targetLang: String,
        segments: List<Pair<String, String>>,
        contextWindow: BookTranslationContext? = null,
        preserveInlineMarkers: Boolean = true,
        isMangaMode: Boolean = false,
        linkedContinuationPairs: List<Pair<Int, Int>> = emptyList()
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) return@withContext Result.success(emptyMap())
        val appCtx = appContextRef ?: return@withContext Result.failure(
            TranslationFailureException(
                category = TranslationErrorCategory.LOCAL_ERROR,
                userMessageEs = "El gestor de modelos locales aún no está inicializado.",
                retryable = false
            )
        )

        val modelFile = modelFileFor(appCtx, spec)
        if (!modelFile.isFile || modelFile.length() != spec.sizeBytes) {
            refreshInstalledStates(appCtx)
            return@withContext Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.OFFLINE_MODEL_MISSING,
                    userMessageEs = "El modelo «${spec.shortName}» no está instalado o fue movido. Descárgalo nuevamente o cambia a ML Kit.",
                    retryable = false
                )
            )
        }

        val srcLabel = if (sourceLang.equals("auto", ignoreCase = true) || sourceLang.isBlank()) {
            "Auto"
        } else {
            MangaTranslationCatalog.labelForCode(sourceLang)
        }
        val dstLabel = MangaTranslationCatalog.labelForCode(targetLang)
        val built = LocalProsePromptCodec.buildPrompt(
            sourceLangLabel = srcLabel,
            targetLangLabel = dstLabel,
            segments = segments,
            contextWindow = contextWindow,
            preserveInlineMarkers = preserveInlineMarkers,
            maxContextExcerptChars = spec.maxContextExcerptChars,
            prependNoThinkInSystem = spec.prependNoThinkInSystem,
            maxModelContextTokens = spec.contextTokens,
            isMangaMode = isMangaMode,
            linkedContinuationPairs = linkedContinuationPairs
        )

        // Gentle thermal cooldown if the phone reports severe throttling to avoid sudden slowdown/kills
        if (isThermalThrottled(appCtx)) {
            delay(800L)
        }

        return@withContext try {
            val rawOutput = engineMutex.withLock {
                val engine = ensureEngineLoadedLocked(appCtx, spec, modelFile)
                runSingleConversation(engine, spec, built)
            }
            val parsed = LocalProsePromptCodec.parseResponse(rawOutput, segments)
            if (parsed.size == segments.size) {
                Result.success(parsed)
            } else if (parsed.isNotEmpty()) {
                val missing = segments.size - parsed.size
                Result.failure(
                    PartialTranslationException(
                        partialTranslations = parsed,
                        primaryFailure = TranslationFailureException(
                            category = TranslationErrorCategory.PARSE_ERROR,
                            userMessageEs = "«${spec.shortName}» devolvió ${parsed.size}/${segments.size} bloques (faltan $missing).",
                            retryable = true
                        )
                    )
                )
            } else {
                Result.failure(
                    TranslationFailureException(
                        category = TranslationErrorCategory.EMPTY_RESPONSE,
                        userMessageEs = "«${spec.shortName}» no devolvió texto traducido reconocible para este bloque.",
                        retryable = true
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (oom: OutOfMemoryError) {
            runCatching { unloadModel() }
            Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.LOCAL_ERROR,
                    userMessageEs = "Memoria RAM insuficiente para ejecutar «${spec.shortName}». Prueba un modelo más ligero (0.6B/1.7B) o ML Kit.",
                    retryable = false,
                    cause = oom
                )
            )
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Error ejecutando ${spec.shortName}."
            val isMemory = msg.contains("memory", ignoreCase = true) ||
                msg.contains("oom", ignoreCase = true) ||
                msg.contains("alloc", ignoreCase = true)
            if (isMemory) {
                runCatching { unloadModel() }
            }
            Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.LOCAL_ERROR,
                    userMessageEs = if (isMemory) {
                        "RAM insuficiente para «${spec.shortName}». Elige un modelo más ligero o activa el respaldo a ML Kit."
                    } else {
                        "Error del modelo local «${spec.shortName}»: $msg"
                    },
                    retryable = !isMemory,
                    cause = t
                )
            )
        }
    }

    private fun ensureEngineLoadedLocked(
        appCtx: Context,
        spec: LocalProseModelSpec,
        modelFile: File
    ): Engine {
        val existing = loadedEngine
        val wantGpu = _preferGpuBackend.value && spec.id !in failedGpuModelIds
        if (existing != null && existing.isInitialized() && loadedModelId == spec.id && loadedUsingGpu == wantGpu) {
            return existing
        }

        // Release any previous native engine before allocating a new one
        closeEngineLocked()

        if (nativeLogConfigured.compareAndSet(false, true)) {
            runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }
        }

        val cacheDir = shaderCacheDirFor(appCtx, spec.id).apply { mkdirs() }.absolutePath
        if (wantGpu) {
            try {
                val gpuEngine = Engine(
                    EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = Backend.GPU(),
                        maxNumTokens = spec.contextTokens,
                        cacheDir = cacheDir
                    )
                )
                gpuEngine.initialize()
                loadedEngine = gpuEngine
                loadedModelId = spec.id
                loadedUsingGpu = true
                _activeBackendLabel.value = "GPU OpenCL"
                return gpuEngine
            } catch (t: Throwable) {
                Log.w(TAG, "GPU backend failed for ${spec.id}, falling back to CPU: ${t.message}")
                failedGpuModelIds.add(spec.id)
                runCatching { closeEngineLocked() }
            }
        }

        val threads = LocalProseModelCatalog.optimalCpuThreads(Runtime.getRuntime().availableProcessors())
        val cpuEngine = Engine(
            EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(threadCount = threads),
                maxNumTokens = spec.contextTokens,
                cacheDir = cacheDir
            )
        )
        cpuEngine.initialize()
        loadedEngine = cpuEngine
        loadedModelId = spec.id
        loadedUsingGpu = false
        _activeBackendLabel.value = "CPU ($threads hilos)"
        return cpuEngine
    }

    private suspend fun runSingleConversation(
        engine: Engine,
        spec: LocalProseModelSpec,
        built: LocalProsePromptCodec.BuiltPrompt
    ): String {
        val extraCtx: Map<String, Any> = if (spec.disableThinking) {
            mapOf("enable_thinking" to false)
        } else {
            emptyMap()
        }
        val thinkingCfg = if (spec.disableThinking) {
            ThinkingConfig(enableThinking = false, thinkingTokenBudget = 0)
        } else {
            null
        }
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(built.systemPrompt),
            samplerConfig = SamplerConfig(topK = 24, topP = 0.85, temperature = 0.15),
            automaticToolCalling = false,
            extraContext = extraCtx,
            maxOutputToken = built.maxOutputTokens,
            thinkingConfig = thinkingCfg
        )
        val repPenalty = RepetitionPenaltyConfig(repetitionPenalty = 1.06f, windowSize = 64)

        return engine.createConversation(convConfig).use { conversation ->
            suspendCancellableCoroutine { cont ->
                val buffer = StringBuilder()
                val finished = AtomicBoolean(false)
                val errorRef = AtomicReference<Throwable?>(null)

                cont.invokeOnCancellation {
                    finished.set(true)
                    runCatching { conversation.cancelProcess() }
                }

                val callback = object : MessageCallback {
                    override fun onMessage(message: Message) {
                        if (finished.get()) return
                        val piece = message.toString()
                        if (piece.isNotEmpty()) {
                            synchronized(buffer) { buffer.append(piece) }
                        }
                    }

                    override fun onDone() {
                        if (!finished.compareAndSet(false, true)) return
                        val err = errorRef.get()
                        if (err != null) {
                            if (cont.isActive) cont.resumeWithException(err)
                        } else {
                            val result = synchronized(buffer) { buffer.toString() }
                            if (cont.isActive) cont.resume(result)
                        }
                    }

                    override fun onError(throwable: Throwable) {
                        errorRef.compareAndSet(null, throwable)
                        if (!finished.compareAndSet(false, true)) return
                        if (cont.isActive) cont.resumeWithException(throwable)
                    }
                }

                try {
                    conversation.sendMessageAsync(
                        text = built.userPrompt,
                        callback = callback,
                        extraContext = extraCtx,
                        repetitionPenaltyConfig = repPenalty,
                        maxOutputToken = built.maxOutputTokens,
                        thinkingConfig = thinkingCfg
                    )
                } catch (t: Throwable) {
                    if (finished.compareAndSet(false, true) && cont.isActive) {
                        cont.resumeWithException(t)
                    }
                }
            }
        }
    }

    suspend fun unloadModel() {
        engineMutex.withLock {
            closeEngineLocked()
        }
    }

    /** Non-suspending release hook for coordinator `finally` blocks. */
    fun unloadModelAsync() {
        scope.launch {
            runCatching { unloadModel() }
        }
    }

    private fun closeEngineLocked() {
        val current = loadedEngine
        loadedEngine = null
        loadedModelId = null
        loadedUsingGpu = false
        _activeBackendLabel.value = ""
        if (current != null) {
            runCatching { current.close() }
        }
    }

    private fun isThermalThrottled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE }
            .getOrDefault(false)
    }

    private fun modelsRoot(context: Context): File = File(context.filesDir, MODELS_ROOT_DIR)
    private fun modelDirFor(context: Context, modelId: String): File = File(modelsRoot(context), modelId)
    private fun tempDirFor(context: Context, modelId: String): File = File(modelsRoot(context), ".tmp_$modelId")
    private fun shaderCacheDirFor(context: Context, modelId: String): File = File(context.cacheDir, "kuro_litertlm_cache/$modelId")
    private fun modelFileFor(context: Context, spec: LocalProseModelSpec): File = File(modelDirFor(context, spec.id), spec.fileName)
    private fun partFileFor(context: Context, spec: LocalProseModelSpec): File = File(tempDirFor(context, spec.id), "${spec.fileName}.part")

    private fun updateState(modelId: String, transform: (LocalProseDownloadState?) -> LocalProseDownloadState) {
        _downloadStates.update { map ->
            map + (modelId to transform(map[modelId]))
        }
    }

    private fun computeDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { computeDirSize(it) } ?: 0L
    }

    private fun computeFileSha256(file: File, modelId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                if (cancelledDownloadIds.contains(modelId)) {
                    throw CancellationException("Descarga cancelada")
                }
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        val bytes = digest.digest()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
