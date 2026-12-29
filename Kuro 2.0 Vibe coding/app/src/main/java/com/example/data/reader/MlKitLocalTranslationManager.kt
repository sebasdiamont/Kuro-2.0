package com.example.data.reader

import com.example.data.parser.BookLanguageDetector
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Pure JVM-testable LRU pool that bounds the number of live resources (e.g. ML Kit Translator
 * instances) and invokes [onEvict] synchronously when evicting or clearing to release native RAM.
 */
internal class BoundedResourcePool<K, V>(
    private val maxSize: Int,
    private val onEvict: (K, V) -> Unit
) {
    private val lock = Any()
    private val map = LinkedHashMap<K, V>(maxSize.coerceAtLeast(1) + 1, 0.75f, true)

    fun getOrPut(key: K, factory: () -> V): V {
        var evicted: Pair<K, V>? = null
        val value = synchronized(lock) {
            val existing = map[key]
            if (existing != null) return@synchronized existing
            val created = factory()
            map[key] = created
            if (map.size > maxSize.coerceAtLeast(1)) {
                val eldest = map.entries.firstOrNull()
                if (eldest != null && eldest.key != key) {
                    evicted = eldest.key to eldest.value
                    map.remove(eldest.key)
                }
            }
            created
        }
        evicted?.let { (k, v) -> runCatching { onEvict(k, v) } }
        return value
    }

    fun removeMatching(predicate: (K) -> Boolean) {
        val removed = ArrayList<Pair<K, V>>()
        synchronized(lock) {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (predicate(entry.key)) {
                    removed.add(entry.key to entry.value)
                    it.remove()
                }
            }
        }
        removed.forEach { (k, v) -> runCatching { onEvict(k, v) } }
    }

    fun clear() {
        val removed = ArrayList<Pair<K, V>>()
        synchronized(lock) {
            map.entries.forEach { removed.add(it.key to it.value) }
            map.clear()
        }
        removed.forEach { (k, v) -> runCatching { onEvict(k, v) } }
    }

    fun size(): Int = synchronized(lock) { map.size }
}

/**
 * Shared manager for on-device ML Kit Translation models used by book translation and Settings.
 *
 * Guarantees:
 * - Never auto-downloads models during translation (user explicitly triggers download/delete).
 * - Translates strictly offline once models are present on device.
 * - Bounds native RAM by keeping at most 2 active [Translator] instances in an LRU pool and
 *   closing evicted or idle instances cleanly.
 * - Shares [RemoteModelManager] with Kuro's manga translator so downloaded/deleted packs stay synced.
 */
object MlKitLocalTranslationManager {

    private const val MAX_ACTIVE_TRANSLATORS = 4

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }
    private val languageIdentifier: LanguageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.45f)
                .build()
        )
    }

    private val modelOpMutex = Mutex()
    private val translatorPool = BoundedResourcePool<String, Translator>(
        maxSize = MAX_ACTIVE_TRANSLATORS,
        onEvict = { _, translator -> runCatching { translator.close() } }
    )

    private val _modelStatuses = MutableStateFlow<Map<String, LanguageModelStatus>>(emptyMap())
    val modelStatuses: StateFlow<Map<String, LanguageModelStatus>> = _modelStatuses.asStateFlow()

    private val _downloadedCodes = MutableStateFlow<Set<String>>(emptySet())
    val downloadedCodes: StateFlow<Set<String>> = _downloadedCodes.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun isLanguageSupported(code: String?): Boolean =
        MangaTranslationCatalog.normalizeMlKitCode(code) != null

    fun normalizeCode(code: String?): String? =
        MangaTranslationCatalog.normalizeMlKitCode(code)

    /**
     * Converts 3-letter codes returned by [BookLanguageDetector] (e.g. "ENG", "JPN") to ML Kit codes.
     */
    internal fun mapDetectorCodeToMlKit(detectorCode: String?): String? {
        return when (detectorCode?.trim()?.uppercase(Locale.ROOT)) {
            "ENG" -> "en"
            "ESP" -> "es"
            "JPN" -> "ja"
            "KOR" -> "ko"
            "CHN" -> "zh"
            "POR" -> "pt"
            "FRA" -> "fr"
            "ITA" -> "it"
            "DEU" -> "de"
            "RUS" -> "ru"
            "ARA" -> "ar"
            "POL" -> "pl"
            "NLD" -> "nl"
            "TUR" -> "tr"
            "IND" -> "id"
            "VIE" -> "vi"
            "UKR" -> "uk"
            else -> normalizeCode(detectorCode)
        }
    }

    /**
     * Pure helper returning the required ML Kit model codes for a translation pair.
     * English is ML Kit's pivot model; when source == target no model is needed.
     */
    internal fun requiredModelCodesForPair(sourceCode: String?, targetCode: String?): List<String> {
        val normTarget = targetCode?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "auto" }
        val normSource = sourceCode?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it != "auto" }
        val needed = LinkedHashSet<String>()
        if (normSource != null) needed.add(normSource)
        if (normTarget != null) needed.add(normTarget)
        if (normSource != null && normTarget != null && normSource == normTarget) {
            return emptyList()
        }
        return needed.toList()
    }

    fun getCachedMissingModels(sourceLang: String, targetLang: String): List<String> {
        val normSrc = normalizeCode(sourceLang)
        val normDst = normalizeCode(targetLang)
        val required = requiredModelCodesForPair(normSrc, normDst)
        val downloaded = _downloadedCodes.value
        return required.filter { it !in downloaded }
    }

    suspend fun refreshDownloadedModels(): Set<String> = withContext(Dispatchers.IO) {
        _isRefreshing.value = true
        try {
            val remoteModels = awaitTask(modelManager.getDownloadedModels(TranslateRemoteModel::class.java))
            val downloaded = remoteModels.mapNotNull { it.language }.toMutableSet()
            if ("en" !in downloaded) {
                val enReady = runCatching {
                    awaitTask(modelManager.isModelDownloaded(TranslateRemoteModel.Builder("en").build()))
                }.getOrDefault(false)
                if (enReady) downloaded.add("en")
            }
            _downloadedCodes.value = downloaded

            val allLangs = MangaTranslationCatalog.getAllAvailableLanguages()
            val prev = _modelStatuses.value
            val updated = LinkedHashMap<String, LanguageModelStatus>(allLangs.size)
            for (lang in allLangs) {
                val existing = prev[lang.code]
                val isDownloading = existing?.isDownloading == true && lang.code !in downloaded
                updated[lang.code] = LanguageModelStatus(
                    code = lang.code,
                    labelEs = lang.labelEs,
                    isDownloaded = lang.code in downloaded,
                    isDownloading = isDownloading,
                    error = if (lang.code in downloaded) null else existing?.error
                )
            }
            _modelStatuses.value = updated
            downloaded
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            _downloadedCodes.value
        } finally {
            _isRefreshing.value = false
        }
    }

    suspend fun isModelDownloaded(rawCode: String): Boolean = withContext(Dispatchers.IO) {
        val norm = normalizeCode(rawCode) ?: return@withContext false
        if (norm in _downloadedCodes.value) return@withContext true
        val model = TranslateRemoteModel.Builder(norm).build()
        val ok = runCatching { awaitTask(modelManager.isModelDownloaded(model)) }.getOrDefault(false)
        if (ok) {
            _downloadedCodes.update { it + norm }
        }
        ok
    }

    suspend fun findMissingModels(sourceLang: String, targetLang: String): List<String> = withContext(Dispatchers.IO) {
        val downloaded = refreshDownloadedModels()
        val normSrc = normalizeCode(sourceLang)
        val normDst = normalizeCode(targetLang)
        requiredModelCodesForPair(normSrc, normDst).filter { it !in downloaded }
    }

    suspend fun downloadLanguageModel(rawCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val code = normalizeCode(rawCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Idioma no compatible con ML Kit: $rawCode"))
        val label = MangaTranslationCatalog.labelForCode(code)

        modelOpMutex.withLock {
            val model = TranslateRemoteModel.Builder(code).build()
            val already = runCatching { awaitTask(modelManager.isModelDownloaded(model)) }.getOrDefault(false)
            if (already) {
                markModelState(code, label, isDownloaded = true, isDownloading = false, error = null)
                return@withContext Result.success(Unit)
            }

            markModelState(code, label, isDownloaded = false, isDownloading = true, error = null)
            return@withContext try {
                val conditions = DownloadConditions.Builder().build()
                awaitTask(modelManager.download(model, conditions))
                _downloadedCodes.update { it + code }
                markModelState(code, label, isDownloaded = true, isDownloading = false, error = null)
                Result.success(Unit)
            } catch (ce: CancellationException) {
                markModelState(code, label, isDownloaded = false, isDownloading = false, error = "Descarga cancelada")
                throw ce
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "No se pudo descargar el modelo de $label."
                markModelState(code, label, isDownloaded = false, isDownloading = false, error = msg)
                Result.failure(t)
            }
        }
    }

    suspend fun deleteLanguageModel(rawCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val code = normalizeCode(rawCode)
            ?: return@withContext Result.failure(IllegalArgumentException("Idioma no válido: $rawCode"))
        val label = MangaTranslationCatalog.labelForCode(code)

        modelOpMutex.withLock {
            // Release any active native Translator referencing this language before deleting on disk
            translatorPool.removeMatching { key ->
                val parts = key.split('|')
                parts.getOrNull(0) == code || parts.getOrNull(1) == code
            }
            val model = TranslateRemoteModel.Builder(code).build()
            return@withContext try {
                awaitTask(modelManager.deleteDownloadedModel(model))
                _downloadedCodes.update { it - code }
                markModelState(code, label, isDownloaded = false, isDownloading = false, error = null)
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "No se pudo eliminar el modelo de $label."
                markModelState(code, label, isDownloaded = code in _downloadedCodes.value, isDownloading = false, error = msg)
                Result.failure(t)
            }
        }
    }

    suspend fun detectLanguageOffline(sampleText: String): String? = withContext(Dispatchers.Default) {
        val clean = sampleText
            .replace(Regex("""\[\[/?(?:i|b|em|strong|br)\]\]""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1500)
        if (clean.length < 12) return@withContext null

        val mlDetected = runCatching {
            val tag = awaitTask(languageIdentifier.identifyLanguage(clean))
            if (tag == "und" || tag.isBlank()) null else normalizeCode(tag)
        }.getOrNull()
        if (mlDetected != null) return@withContext mlDetected

        val fallback = BookLanguageDetector.detectFromTextSample(clean)
        mapDetectorCodeToMlKit(fallback)
    }

    /**
     * Translates segments strictly offline using already-downloaded ML Kit models.
     * Never initiates network downloads; if a required model is missing, returns
     * [TranslationFailureException] with [TranslationErrorCategory.OFFLINE_MODEL_MISSING].
     */
    suspend fun translateSegmentsOffline(
        sourceLang: String,
        targetLang: String,
        segments: List<Pair<String, String>>, // id to text
        preserveInlineMarkers: Boolean
    ): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) return@withContext Result.success(emptyMap())

        val normTarget = normalizeCode(targetLang)
            ?: return@withContext Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.MODEL_ERROR,
                    userMessageEs = "El idioma de destino seleccionado no es compatible con ML Kit sin conexión.",
                    retryable = false
                )
            )

        val resolvedSource = normalizeCode(sourceLang) ?: run {
            val sample = segments.asSequence()
                .map { it.second }
                .take(8)
                .joinToString(" ")
            detectLanguageOffline(sample)
                ?: return@withContext Result.failure(
                    TranslationFailureException(
                        category = TranslationErrorCategory.MODEL_ERROR,
                        userMessageEs = "No se pudo detectar automáticamente el idioma para traducir sin conexión. Selecciona el idioma de origen manualmente.",
                        retryable = false
                    )
                )
        }

        if (resolvedSource == normTarget) {
            return@withContext Result.success(segments.toMap())
        }

        val required = requiredModelCodesForPair(resolvedSource, normTarget)
        val missing = ArrayList<String>()
        for (code in required) {
            if (!isModelDownloaded(code)) {
                missing.add(code)
            }
        }
        if (missing.isNotEmpty()) {
            val names = missing.joinToString(", ") { MangaTranslationCatalog.labelForCode(it) }
            return@withContext Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.OFFLINE_MODEL_MISSING,
                    userMessageEs = "Faltan modelos sin conexión de ML Kit: $names. Descárgalos antes de traducir sin internet.",
                    retryable = false
                )
            )
        }

        val pairKey = "$resolvedSource|$normTarget"
        val translator = try {
            translatorPool.getOrPut(pairKey) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(resolvedSource)
                    .setTargetLanguage(normTarget)
                    .build()
                Translation.getClient(options)
            }
        } catch (t: Throwable) {
            return@withContext Result.failure(
                TranslationFailureException(
                    category = TranslationErrorCategory.LOCAL_ERROR,
                    userMessageEs = t.message ?: "No se pudo iniciar el traductor local de ML Kit.",
                    retryable = false,
                    cause = t
                )
            )
        }

        val out = LinkedHashMap<String, String>(segments.size)
        try {
            val groups = LinkedHashMap<String, MutableList<Pair<String, String>>>(segments.size)
            for ((id, rawText) in segments) {
                currentCoroutineContext().ensureActive()
                if (rawText.isBlank()) continue
                val prepared = if (preserveInlineMarkers) encodeMlKitMarkers(rawText) else rawText
                groups.getOrPut(prepared) { ArrayList(2) }.add(id to rawText)
            }
            if (groups.isEmpty()) return@withContext Result.success(emptyMap())

            val uniquePrepared = groups.keys.toList()
            val translatedByPrepared = ConcurrentHashMap<String, String>(uniquePrepared.size)

            val singleLineItems = uniquePrepared.filter { !it.contains('\n') && !it.contains('\r') }
            val multiLineOrFallback = ArrayList<String>(uniquePrepared.filter { it.contains('\n') || it.contains('\r') })

            if (singleLineItems.size >= 3) {
                val batches = ArrayList<List<String>>()
                var cur = ArrayList<String>()
                var curChars = 0
                for (item in singleLineItems) {
                    if (cur.isNotEmpty() && (cur.size >= 10 || curChars + item.length > 1800)) {
                        batches.add(cur)
                        cur = ArrayList()
                        curChars = 0
                    }
                    cur.add(item)
                    curChars += item.length + 1
                }
                if (cur.isNotEmpty()) batches.add(cur)

                val batchSem = Semaphore(2)
                coroutineScope {
                    batches.map { batch ->
                        async {
                            batchSem.withPermit {
                                currentCoroutineContext().ensureActive()
                                if (batch.size == 1) {
                                    val single = batch[0]
                                    val tx = awaitTask(translator.translate(single))
                                    translatedByPrepared[single] = tx
                                } else {
                                    val joined = batch.joinToString("\n")
                                    val joinedTx = awaitTask(translator.translate(joined))
                                    val lines = joinedTx.split('\n').map { it.trim() }
                                    if (lines.size == batch.size && lines.all { it.isNotEmpty() }) {
                                        for (i in batch.indices) {
                                            translatedByPrepared[batch[i]] = lines[i]
                                        }
                                    } else {
                                        synchronized(multiLineOrFallback) {
                                            multiLineOrFallback.addAll(batch)
                                        }
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            } else {
                multiLineOrFallback.addAll(singleLineItems)
            }

            val remaining = multiLineOrFallback.distinct().filter { !translatedByPrepared.containsKey(it) }
            if (remaining.isNotEmpty()) {
                val itemSem = Semaphore(4)
                coroutineScope {
                    remaining.map { prepared ->
                        async {
                            itemSem.withPermit {
                                currentCoroutineContext().ensureActive()
                                val tx = awaitTask(translator.translate(prepared))
                                translatedByPrepared[prepared] = tx
                            }
                        }
                    }.awaitAll()
                }
            }

            for ((prepared, targets) in groups) {
                val translatedRaw = translatedByPrepared[prepared] ?: continue
                val restoredBase = if (preserveInlineMarkers) restoreMlKitMarkers(translatedRaw) else translatedRaw
                val trimmed = restoredBase.trim()
                for ((id, rawText) in targets) {
                    out[id] = trimmed.ifBlank { rawText }
                }
            }
            Result.success(out)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val failure = TranslationFailureException(
                category = TranslationErrorCategory.LOCAL_ERROR,
                userMessageEs = t.message?.takeIf { it.isNotBlank() }
                    ?: "Error al traducir localmente con ML Kit.",
                retryable = false,
                cause = t
            )
            if (out.isNotEmpty()) {
                Result.failure(PartialTranslationException(out, failure))
            } else {
                Result.failure(failure)
            }
        }
    }

    /**
     * Closes cached ML Kit native translators to free memory once a translation finishes or pauses.
     */
    fun releaseActiveTranslators() {
        translatorPool.clear()
    }

    internal fun encodeMlKitMarkers(text: String): String {
        return text
            .replace("[[i]]", "⟪I1⟫")
            .replace("[[/i]]", "⟪I0⟫")
            .replace("[[em]]", "⟪I1⟫")
            .replace("[[/em]]", "⟪I0⟫")
            .replace("[[b]]", "⟪B1⟫")
            .replace("[[/b]]", "⟪B0⟫")
            .replace("[[strong]]", "⟪B1⟫")
            .replace("[[/strong]]", "⟪B0⟫")
            .replace("[[br]]", " ⟪BR⟫ ")
    }

    internal fun restoreMlKitMarkers(text: String): String {
        return text
            .replace(Regex("""⟪\s*I\s*1\s*⟫""", RegexOption.IGNORE_CASE), "[[i]]")
            .replace(Regex("""⟪\s*I\s*0\s*⟫""", RegexOption.IGNORE_CASE), "[[/i]]")
            .replace(Regex("""⟪\s*B\s*1\s*⟫""", RegexOption.IGNORE_CASE), "[[b]]")
            .replace(Regex("""⟪\s*B\s*0\s*⟫""", RegexOption.IGNORE_CASE), "[[/b]]")
            .replace(Regex("""\s*⟪\s*BR\s*⟫\s*""", RegexOption.IGNORE_CASE), " [[br]] ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    private fun markModelState(
        code: String,
        label: String,
        isDownloaded: Boolean,
        isDownloading: Boolean,
        error: String?
    ) {
        _modelStatuses.update { cur ->
            val next = LinkedHashMap(cur)
            next[code] = LanguageModelStatus(
                code = code,
                labelEs = label,
                isDownloaded = isDownloaded,
                isDownloading = isDownloading,
                error = error
            )
            next
        }
    }

    suspend fun <T> awaitTask(task: Task<T>): T = suspendCancellableCoroutine { cont ->
        task.addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }.addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }.addOnCanceledListener {
            cont.cancel()
        }
    }

    /**
     * Common book translation languages shown at the top of the model manager,
     * followed by the rest of the ML Kit catalog.
     */
    fun getPopularBookLanguageCodes(): List<String> =
        listOf("es", "en", "ja", "pt", "fr", "de", "it", "ko", "zh", "ru")
}
