package com.example.data.reader

import android.content.Context
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, bounded glossary tracker that remembers recurring capitalized proper nouns
 * (characters, places, titles) across chunks and chapters so LLM providers keep consistent
 * naming without extra API calls or heavy RAM usage.
 */
class BookGlossaryTracker(
    initial: Map<String, String> = emptyMap(),
    private val maxEntries: Int = 24
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, String>(initial)
    private val frequency = HashMap<String, Int>()

    init {
        initial.keys.forEach { frequency[it] = 2 }
    }

    fun recordTranslatedPairs(sourceById: Map<String, String>, translatedById: Map<String, String>) {
        if (sourceById.isEmpty() || translatedById.isEmpty()) return
        synchronized(lock) {
            for ((id, src) in sourceById) {
                val tx = translatedById[id] ?: continue
                if (src.length < 10 || tx.length < 10) continue
                val srcTokens = extractProperNounCandidates(src)
                if (srcTokens.isEmpty()) continue
                for (token in srcTokens) {
                    val count = (frequency[token] ?: 0) + 1
                    frequency[token] = count
                    if (count >= 2 && !entries.containsKey(token)) {
                        // Prefer preserving proper nouns that clearly appear in the target text as well
                        if (tx.contains(token, ignoreCase = false)) {
                            entries[token] = token
                            trimToMax()
                        }
                    }
                }
            }
        }
    }

    fun snapshot(): Map<String, String> = synchronized(lock) { LinkedHashMap(entries) }

    private fun trimToMax() {
        while (entries.size > maxEntries) {
            val eldest = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldest)
        }
    }

    companion object {
        private val PROPER_NOUN_REGEX = Regex("""(?<!^)(?<![.!?]\s)\b([A-Z][a-z]{2,}(?:\s+[A-Z][a-z]{2,})?)\b""")
        private val STOP_WORDS = setOf(
            "The", "This", "That", "These", "Those", "There", "Then", "They", "Their", "What",
            "When", "Where", "While", "Which", "With", "From", "Into", "After", "Before", "About",
            "Chapter", "Part", "Book", "Volume", "Prologue", "Epilogue", "Monday", "Tuesday",
            "Wednesday", "Thursday", "Friday", "Saturday", "Sunday", "January", "February",
            "March", "April", "June", "July", "August", "September", "October", "November", "December",
            "Pero", "Como", "Cuando", "Donde", "Porque", "Aunque", "Entonces", "Capítulo"
        )

        internal fun extractProperNounCandidates(text: String): List<String> {
            return PROPER_NOUN_REGEX.findAll(text)
                .map { it.groupValues[1].trim() }
                .filter { cand ->
                    cand.length in 3..32 &&
                        cand !in STOP_WORDS &&
                        cand.split(' ').none { it in STOP_WORDS }
                }
                .distinct()
                .toList()
        }
    }
}

data class BookChapterSource(
    val chapterIndex: Int,
    val title: String,
    val readOriginalHtml: () -> String,
    val persistTranslatedHtml: ((originalHtml: String, outcome: BookChapterTranslationOutcome) -> Unit)? = null
)

data class CompletedSingleChapterEvent(
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val originalHtml: String,
    val outcome: BookChapterTranslationOutcome,
    val targetLang: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class BookTranslationLiveState(
    val jobId: String,
    val bookId: String,
    val bookTitle: String,
    val status: BookTranslationJobStatus,
    val isMultiChapter: Boolean,
    val progress: ChapterTranslationProgressInfo,
    val errorMessage: String? = null,
    val summaryMessage: String? = null,
    val lastUpdatedChapterIndex: Int? = null,
    val completedChapterIndices: Set<Int> = emptySet(),
    val failedChapters: Map<Int, String> = emptyMap(),
    val partialFailure: BookChapterTranslationRun.PartialFailure? = null,
    val jobState: BookTranslationJobState? = null
) {
    val isRunningOrPaused: Boolean
        get() = status == BookTranslationJobStatus.RUNNING || status == BookTranslationJobStatus.PAUSED

    val isPaused: Boolean
        get() = status == BookTranslationJobStatus.PAUSED
}

data class BookTranslationStartRequest(
    val bookId: String,
    val bookTitle: String,
    val chapters: List<BookChapterSource>,
    val sourceLang: String,
    val targetLang: String,
    val profile: TranslationProviderProfile,
    val apiKey: String,
    val modelOverride: String,
    val isLowRamDevice: Boolean = false,
    val autoReplaceOriginal: Boolean = chapters.size > 1,
    val existingJobState: BookTranslationJobState? = null,
    val existingSingleChapterPartial: BookPartialTranslationState? = null,
    val segmentTranslatorOverride: BookSegmentTranslator? = null,
    val maxChunkCharsOverride: Int? = null,
    val maxSegmentsPerChunkOverride: Int? = null
)

/**
 * Process-scoped book translation coordinator supporting single-chapter and multi-chapter runs,
 * cooperative pause/resume, clean cancel, cross-chapter context & glossary continuity, and
 * atomic disk checkpointing via [BookTranslationCache].
 *
 * Leaving [EpubReaderScreen] keeps the active job running; closing or killing the app keeps
 * every completed chunk/chapter checkpoint persisted on disk so the user can resume cleanly.
 */
class BookTranslationCoordinator(
    val cache: BookTranslationCache,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onReleaseOfflineTranslators: () -> Unit = {
        MlKitLocalTranslationManager.releaseActiveTranslators()
        LocalProseTranslationManager.unloadModelAsync()
    }
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val pauseGates = ConcurrentHashMap<String, BookTranslationPauseGate>()

    private val _liveStates = MutableStateFlow<Map<String, BookTranslationLiveState>>(emptyMap())
    val liveStates: StateFlow<Map<String, BookTranslationLiveState>> = _liveStates.asStateFlow()

    private val _resumableByBook = MutableStateFlow<Map<String, BookTranslationJobState>>(emptyMap())
    val resumableByBook: StateFlow<Map<String, BookTranslationJobState>> = _resumableByBook.asStateFlow()

    private val _singleChapterCompleted = MutableStateFlow<CompletedSingleChapterEvent?>(null)
    val singleChapterCompleted: StateFlow<CompletedSingleChapterEvent?> = _singleChapterCompleted.asStateFlow()

    init {
        refreshResumableJobs()
    }

    fun refreshResumableJobs() {
        val activeBookIds = runningJobs.entries.filter { it.value.isActive }.map { it.key }.toSet()
        val resumable = LinkedHashMap<String, BookTranslationJobState>()
        for (job in cache.listJobs()) {
            if (job.isResumable && job.bookId !in activeBookIds) {
                val prev = resumable[job.bookId]
                if (prev == null || job.updatedAtMs > prev.updatedAtMs) {
                    resumable[job.bookId] = job
                }
            }
        }
        _resumableByBook.value = resumable
    }

    fun getResumableJobForBook(bookId: String): BookTranslationJobState? {
        if (runningJobs[bookId]?.isActive == true) return null
        return _resumableByBook.value[bookId] ?: cache.loadLatestResumableJobForBook(bookId)
    }

    fun startOrResume(request: BookTranslationStartRequest): Job {
        val bookId = request.bookId
        runningJobs[bookId]?.cancel()
        pauseGates.remove(bookId)?.resume()

        val sortedChapters = request.chapters.sortedBy { it.chapterIndex }
        val isMulti = request.existingJobState?.isMultiChapter ?: (sortedChapters.size > 1)
        val autoReplace = request.existingJobState?.autoReplaceOriginal ?: (request.autoReplaceOriginal || isMulti)
        val effectiveModel = UnifiedTranslationClient.effectiveModelId(request.profile, request.modelOverride)
            .ifBlank { request.profile.name }
        val engineLabel = if (effectiveModel != request.profile.name && effectiveModel.isNotBlank()) {
            "${request.profile.name} ($effectiveModel)"
        } else {
            request.profile.name
        }

        val initialState = request.existingJobState?.copy(
            status = BookTranslationJobStatus.RUNNING,
            providerId = request.profile.id,
            providerFormatId = request.profile.format.id,
            engineLabel = engineLabel,
            modelId = effectiveModel,
            sourceLang = request.sourceLang,
            targetLang = request.targetLang,
            updatedAtMs = clock()
        ) ?: BookTranslationJobState(
            jobId = "btx_${UUID.randomUUID().toString().take(10)}",
            bookId = bookId,
            bookTitle = request.bookTitle,
            sourceLang = request.sourceLang,
            targetLang = request.targetLang,
            providerId = request.profile.id,
            providerFormatId = request.profile.format.id,
            engineLabel = engineLabel,
            modelId = effectiveModel,
            chapterIndices = sortedChapters.map { it.chapterIndex },
            isMultiChapter = isMulti,
            autoReplaceOriginal = autoReplace,
            status = BookTranslationJobStatus.RUNNING,
            createdAtMs = clock(),
            updatedAtMs = clock()
        )

        val gate = BookTranslationPauseGate(clock = clock)
        pauseGates[bookId] = gate

        // Remove older checkpoints for this book so only the latest active job is tracked
        if (request.existingJobState == null) {
            cache.deleteJobsForBook(bookId)
        }
        cache.saveJobState(initialState)
        _resumableByBook.update { it - bookId }

        val job = scope.launch {
            runTranslationJob(
                request = request,
                chaptersByIndex = sortedChapters.associateBy { it.chapterIndex },
                initialJobState = initialState,
                pauseGate = gate,
                engineLabel = engineLabel,
                effectiveModel = effectiveModel
            )
        }
        runningJobs[bookId] = job
        return job
    }

    fun pause(bookId: String) {
        val gate = pauseGates[bookId] ?: return
        gate.pause()
        _liveStates.update { map ->
            val cur = map[bookId] ?: return@update map
            val updatedJob = cur.jobState?.copy(
                status = BookTranslationJobStatus.PAUSED,
                updatedAtMs = clock()
            )
            if (updatedJob != null) {
                runCatching { cache.saveJobState(updatedJob) }
            }
            map + (bookId to cur.copy(
                status = BookTranslationJobStatus.PAUSED,
                progress = cur.progress.copy(
                    isPaused = true,
                    stageLabel = "Traducción pausada · progreso guardado"
                ),
                jobState = updatedJob
            ))
        }
    }

    fun resumeIfPaused(bookId: String): Boolean {
        val gate = pauseGates[bookId] ?: return false
        if (!gate.isPaused) return false
        gate.resume()
        _liveStates.update { map ->
            val cur = map[bookId] ?: return@update map
            val updatedJob = cur.jobState?.copy(
                status = BookTranslationJobStatus.RUNNING,
                updatedAtMs = clock()
            )
            if (updatedJob != null) {
                runCatching { cache.saveJobState(updatedJob) }
            }
            map + (bookId to cur.copy(
                status = BookTranslationJobStatus.RUNNING,
                progress = cur.progress.copy(
                    isPaused = false,
                    stageLabel = "Reanudando traducción..."
                ),
                jobState = updatedJob
            ))
        }
        return true
    }

    fun cancel(bookId: String) {
        val active = runningJobs.remove(bookId)
        val gate = pauseGates.remove(bookId)
        gate?.resume()
        active?.cancel()

        val curLive = _liveStates.value[bookId]
        val saved = curLive?.jobState ?: cache.loadLatestResumableJobForBook(bookId)
        if (saved != null) {
            val hasAnyProgress = saved.completedBlocks > 0 || saved.completedChapterIndices.isNotEmpty() ||
                saved.chapterCheckpoints.values.any { it.completedChunks > 0 }
            if (hasAnyProgress && saved.pendingChapterIndices.isNotEmpty()) {
                cache.saveJobState(
                    saved.copy(
                        status = BookTranslationJobStatus.CANCELLED,
                        summaryMessage = "Cancelada. Los bloques ya traducidos siguen guardados en caché.",
                        updatedAtMs = clock()
                    )
                )
            } else {
                cache.deleteJob(saved.jobId)
            }
        }
        _liveStates.update { it - bookId }
        refreshResumableJobs()
    }

    fun discardResumableJob(bookId: String) {
        cache.deleteJobsForBook(bookId)
        _resumableByBook.update { it - bookId }
        _liveStates.update { map ->
            val cur = map[bookId]
            if (cur != null && !cur.isRunningOrPaused) map - bookId else map
        }
    }

    fun dismissFinishedState(bookId: String) {
        _liveStates.update { map ->
            val cur = map[bookId]
            if (cur != null && !cur.isRunningOrPaused) map - bookId else map
        }
    }

    fun consumeSingleChapterCompleted(timestampMs: Long) {
        _singleChapterCompleted.update { cur ->
            if (cur != null && cur.timestampMs == timestampMs) null else cur
        }
    }

    private suspend fun runTranslationJob(
        request: BookTranslationStartRequest,
        chaptersByIndex: Map<Int, BookChapterSource>,
        initialJobState: BookTranslationJobState,
        pauseGate: BookTranslationPauseGate,
        engineLabel: String,
        effectiveModel: String
    ) {
        val bookId = request.bookId
        val totalChapters = initialJobState.chapterIndices.size.coerceAtLeast(1)
        val glossary = BookGlossaryTracker(initialJobState.glossarySnapshot)
        var jobState = initialJobState
        var lastContext = initialJobState.lastContextExcerpt
        val stateLock = Any()

        val maxWorkers = UnifiedTranslationClient.recommendedMaxConcurrency(request.profile, request.isLowRamDevice)
        val sharedController = AdaptiveConcurrencyController(
            maxUpperBound = maxWorkers,
            initialWorkers = maxWorkers,
            clock = clock
        )
        val runStartMs = clock()
        var totalErrors = initialJobState.errorCount
        var totalRetries = initialJobState.retryCount
        var totalCached = initialJobState.cachedBlocks
        var lastSingleOutcome: BookChapterTranslationOutcome? = null
        var lastSingleOrigHtml: String? = null
        var lastSingleChapter: BookChapterSource? = null
        var lastPartialFailure: BookChapterTranslationRun.PartialFailure? = null

        fun currentActiveElapsedMs(): Long {
            val delta = ((clock() - runStartMs) - pauseGate.totalPausedMs()).coerceAtLeast(0L)
            return initialJobState.elapsedActiveMs + delta
        }

        fun publishLive(
            status: BookTranslationJobStatus,
            progress: ChapterTranslationProgressInfo,
            errorMsg: String? = null,
            summaryMsg: String? = null,
            updatedChIdx: Int? = null,
            partial: BookChapterTranslationRun.PartialFailure? = null
        ) {
            val effectiveStatus = if (status == BookTranslationJobStatus.RUNNING && pauseGate.isPaused) {
                BookTranslationJobStatus.PAUSED
            } else {
                status
            }
            _liveStates.update { map ->
                map + (bookId to BookTranslationLiveState(
                    jobId = jobState.jobId,
                    bookId = bookId,
                    bookTitle = request.bookTitle,
                    status = effectiveStatus,
                    isMultiChapter = jobState.isMultiChapter,
                    progress = progress.copy(isPaused = effectiveStatus == BookTranslationJobStatus.PAUSED),
                    errorMessage = errorMsg,
                    summaryMessage = summaryMsg,
                    lastUpdatedChapterIndex = updatedChIdx,
                    completedChapterIndices = jobState.completedChapterIndices.toSet(),
                    failedChapters = jobState.failedChapters,
                    partialFailure = partial,
                    jobState = jobState
                ))
            }
        }

        publishLive(
            status = BookTranslationJobStatus.RUNNING,
            progress = ChapterTranslationProgressInfo(
                completedSegments = 0,
                totalSegments = 1,
                stageLabel = "Preparando traducción con ${request.profile.name}...",
                completedChapters = jobState.completedChapterIndices.size,
                totalChapters = totalChapters,
                currentChapterNumber = (jobState.completedChapterIndices.size + 1).coerceAtMost(totalChapters),
                engineLabel = engineLabel,
                activeConcurrency = sharedController.currentConcurrency()
            )
        )

        var abortedByFatal = false
        var fatalErrorMessage: String? = null

        try {
            val pendingIndices = jobState.pendingChapterIndices
            for (chIdx in pendingIndices) {
                pauseGate.awaitIfPaused()
                val chapterSource = chaptersByIndex[chIdx] ?: continue
                val chapterOrdinal = (jobState.chapterIndices.indexOf(chIdx) + 1).coerceAtLeast(1)

                val originalHtml = try {
                    chapterSource.readOriginalHtml()
                } catch (t: Throwable) {
                    val msg = t.message ?: "No se pudo leer el capítulo ${chIdx + 1}."
                    synchronized(stateLock) {
                        jobState = jobState.copy(
                            failedChapters = jobState.failedChapters + (chIdx to msg),
                            errorCount = jobState.errorCount + 1,
                            elapsedActiveMs = currentActiveElapsedMs()
                        )
                        cache.saveJobState(jobState)
                    }
                    totalErrors++
                    continue
                }

                val maxChars = request.maxChunkCharsOverride
                    ?: UnifiedTranslationClient.recommendedBookChunkMaxChars(request.profile)
                val maxSegs = request.maxSegmentsPerChunkOverride
                    ?: UnifiedTranslationClient.recommendedBookSegmentsPerChunk(request.profile)

                val existingPartial: BookPartialTranslationState? = when {
                    request.existingSingleChapterPartial != null && !jobState.isMultiChapter ->
                        request.existingSingleChapterPartial
                    else -> jobState.chapterCheckpoints[chIdx]?.let { savedCp ->
                        BookChapterTranslator.restorePartialStateFromCheckpoint(
                            chapterHtml = originalHtml,
                            checkpoint = savedCp,
                            providerName = request.profile.name,
                            effectiveModel = effectiveModel,
                            maxChunkChars = maxChars,
                            maxSegmentsPerChunk = maxSegs
                        )
                    }
                }

                val errorsBeforeChapter = totalErrors
                val retriesBeforeChapter = totalRetries
                val cachedBeforeChapter = totalCached

                val options = BookChapterTranslationOptions(
                    cache = cache,
                    pauseGate = pauseGate,
                    concurrencyController = sharedController,
                    previousChapterContext = lastContext,
                    glossaryProvider = { glossary.snapshot() },
                    maxChunkCharsOverride = request.maxChunkCharsOverride,
                    maxSegmentsPerChunkOverride = request.maxSegmentsPerChunkOverride,
                    segmentTranslator = request.segmentTranslatorOverride,
                    clock = clock,
                    onChunkCheckpoint = { chunks, chErr, chRetry, chCached ->
                        synchronized(stateLock) {
                            val savedChunks = chunks.map { item ->
                                SavedChapterChunkProgress(
                                    chunkIndex = item.chunkIndex,
                                    status = item.status.name,
                                    translatedMap = item.translatedMap,
                                    errorMessage = item.errorMessage
                                )
                            }
                            val doneChunks = chunks.count { it.status == BookChunkStatus.DONE }
                            val totalSegs = chunks.sumOf { it.segments.size }
                            val doneSegs = chunks.sumOf { c -> c.segments.count { s -> !c.translatedMap[s.id].isNullOrBlank() } }
                            val cp = SavedChapterTranslationCheckpoint(
                                chapterIndex = chIdx,
                                chapterTitle = chapterSource.title,
                                totalChunks = chunks.size,
                                completedChunks = doneChunks,
                                totalSegments = totalSegs,
                                completedSegments = doneSegs,
                                chunks = savedChunks,
                                isCompleted = false
                            )
                            val updatedMap = jobState.chapterCheckpoints + (chIdx to cp)
                            val sumBlocks = updatedMap.values.sumOf { it.totalChunks.coerceAtLeast(1) }
                            val sumDone = updatedMap.values.sumOf { it.completedChunks }
                            jobState = jobState.copy(
                                chapterCheckpoints = updatedMap,
                                totalBlocks = sumBlocks,
                                completedBlocks = sumDone,
                                cachedBlocks = cachedBeforeChapter + chCached,
                                errorCount = errorsBeforeChapter + chErr,
                                retryCount = retriesBeforeChapter + chRetry,
                                status = if (pauseGate.isPaused) BookTranslationJobStatus.PAUSED else BookTranslationJobStatus.RUNNING,
                                elapsedActiveMs = currentActiveElapsedMs(),
                                updatedAtMs = clock()
                            )
                            cache.saveJobState(jobState)
                        }
                    }
                )

                val txResult = BookChapterTranslator.translateChapterHtmlWithProvider(
                    chapterHtml = originalHtml,
                    chapterTitle = chapterSource.title,
                    profile = request.profile,
                    apiKey = request.apiKey,
                    modelOverride = request.modelOverride,
                    sourceLang = request.sourceLang,
                    targetLang = request.targetLang,
                    isLowRamDevice = request.isLowRamDevice,
                    existingPartialState = existingPartial,
                    options = options,
                    onProgress = { info ->
                        val chapterPrefix = if (jobState.isMultiChapter) {
                            "Cap. $chapterOrdinal/$totalChapters · "
                        } else {
                            ""
                        }
                        publishLive(
                            status = BookTranslationJobStatus.RUNNING,
                            progress = info.copy(
                                stageLabel = if (pauseGate.isPaused) "Traducción pausada · progreso guardado" else "$chapterPrefix${info.stageLabel}",
                                completedChapters = jobState.completedChapterIndices.size,
                                totalChapters = totalChapters,
                                currentChapterNumber = chapterOrdinal,
                                currentChapterTitle = chapterSource.title,
                                cachedBlocks = cachedBeforeChapter + info.cachedBlocks,
                                errorCount = errorsBeforeChapter + info.errorCount,
                                retryCount = retriesBeforeChapter + info.retryCount,
                                engineLabel = engineLabel
                            )
                        )
                    }
                )

                val run = txResult.getOrNull()
                if (txResult.isSuccess && run != null) {
                    when (run) {
                        is BookChapterTranslationRun.Completed -> {
                            val outcome = run.outcome
                            totalErrors = errorsBeforeChapter + outcome.errorCount
                            totalRetries = retriesBeforeChapter + outcome.retryCount
                            totalCached = cachedBeforeChapter + outcome.cachedSegmentsCount

                            if (outcome.tailContextText.isNotBlank()) {
                                lastContext = outcome.tailContextText
                            }
                            glossary.recordTranslatedPairs(outcome.sourceMap, outcome.translatedMap)

                            if (jobState.autoReplaceOriginal) {
                                val check = BookChapterTranslator.validateTranslatedXhtml(outcome.translatedHtml)
                                if (check.isValid) {
                                    chapterSource.persistTranslatedHtml?.invoke(originalHtml, outcome)
                                }
                            } else {
                                lastSingleOutcome = outcome
                                lastSingleOrigHtml = originalHtml
                                lastSingleChapter = chapterSource
                            }

                            synchronized(stateLock) {
                                val prevCp = jobState.chapterCheckpoints[chIdx]
                                val doneCp = SavedChapterTranslationCheckpoint(
                                    chapterIndex = chIdx,
                                    chapterTitle = chapterSource.title,
                                    totalChunks = prevCp?.totalChunks?.coerceAtLeast(1) ?: 1,
                                    completedChunks = prevCp?.totalChunks?.coerceAtLeast(1) ?: 1,
                                    totalSegments = outcome.totalSegmentsCount,
                                    completedSegments = outcome.translatedSegmentsCount,
                                    chunks = emptyList(), // Drop full chunk payload once chapter is safely saved
                                    isCompleted = true,
                                    tailContextText = outcome.tailContextText
                                )
                                val newCompleted = (jobState.completedChapterIndices + chIdx).distinct().sorted()
                                val newFailed = jobState.failedChapters - chIdx
                                val newCheckpoints = jobState.chapterCheckpoints + (chIdx to doneCp)
                                jobState = jobState.copy(
                                    completedChapterIndices = newCompleted,
                                    failedChapters = newFailed,
                                    chapterCheckpoints = newCheckpoints,
                                    glossarySnapshot = glossary.snapshot(),
                                    lastContextExcerpt = lastContext,
                                    totalBlocks = newCheckpoints.values.sumOf { it.totalChunks.coerceAtLeast(1) },
                                    completedBlocks = newCheckpoints.values.sumOf { it.completedChunks },
                                    cachedBlocks = totalCached,
                                    errorCount = totalErrors,
                                    retryCount = totalRetries,
                                    elapsedActiveMs = currentActiveElapsedMs(),
                                    updatedAtMs = clock()
                                )
                                cache.saveJobState(jobState)
                            }

                            publishLive(
                                status = BookTranslationJobStatus.RUNNING,
                                progress = ChapterTranslationProgressInfo(
                                    completedSegments = outcome.totalSegmentsCount,
                                    totalSegments = outcome.totalSegmentsCount,
                                    stageLabel = "Capítulo $chapterOrdinal/$totalChapters completado",
                                    completedChapters = jobState.completedChapterIndices.size,
                                    totalChapters = totalChapters,
                                    currentChapterNumber = chapterOrdinal,
                                    currentChapterTitle = chapterSource.title,
                                    cachedBlocks = totalCached,
                                    errorCount = totalErrors,
                                    retryCount = totalRetries,
                                    engineLabel = engineLabel,
                                    activeConcurrency = sharedController.currentConcurrency()
                                ),
                                updatedChIdx = chIdx
                            )
                        }
                        is BookChapterTranslationRun.PartialFailure -> {
                            lastPartialFailure = run
                            synchronized(stateLock) {
                                jobState = jobState.copy(
                                    failedChapters = jobState.failedChapters + (chIdx to run.summaryError),
                                    elapsedActiveMs = currentActiveElapsedMs(),
                                    updatedAtMs = clock()
                                )
                                cache.saveJobState(jobState)
                            }
                            if (BookChapterTranslator.isFatalErrorMessage(run.summaryError)) {
                                abortedByFatal = true
                                fatalErrorMessage = run.summaryError
                                break
                            }
                        }
                    }
                } else {
                    val err = txResult.exceptionOrNull()
                    if (err is CancellationException) throw err
                    val msg = (err as? TranslationFailureException)?.userMessageEs
                        ?: err?.message
                        ?: "No se pudo traducir el capítulo ${chIdx + 1}."
                    totalErrors++
                    synchronized(stateLock) {
                        jobState = jobState.copy(
                            failedChapters = jobState.failedChapters + (chIdx to msg),
                            errorCount = totalErrors,
                            elapsedActiveMs = currentActiveElapsedMs(),
                            updatedAtMs = clock()
                        )
                        cache.saveJobState(jobState)
                    }
                    if (!jobState.isMultiChapter || BookChapterTranslator.isFatalErrorMessage(msg)) {
                        abortedByFatal = true
                        fatalErrorMessage = msg
                        break
                    }
                }
            }

            val allDone = jobState.pendingChapterIndices.isEmpty() && jobState.failedChapters.isEmpty()
            if (allDone) {
                cache.deleteJob(jobState.jobId)
                if (!jobState.isMultiChapter && !jobState.autoReplaceOriginal &&
                    lastSingleOutcome != null && lastSingleOrigHtml != null && lastSingleChapter != null
                ) {
                    _singleChapterCompleted.value = CompletedSingleChapterEvent(
                        bookId = bookId,
                        chapterIndex = lastSingleChapter!!.chapterIndex,
                        chapterTitle = lastSingleChapter!!.title,
                        originalHtml = lastSingleOrigHtml!!,
                        outcome = lastSingleOutcome!!,
                        targetLang = request.targetLang,
                        timestampMs = clock()
                    )
                    _liveStates.update { it - bookId }
                } else {
                    val doneCount = jobState.completedChapterIndices.size
                    val summary = if (doneCount == 1) {
                        "Capítulo traducido y guardado con respaldo recuperable."
                    } else {
                        "$doneCount capítulos traducidos y guardados con respaldo recuperable."
                    }
                    publishLive(
                        status = BookTranslationJobStatus.COMPLETED,
                        progress = ChapterTranslationProgressInfo(
                            completedSegments = 1,
                            totalSegments = 1,
                            stageLabel = summary,
                            completedBlocks = jobState.totalBlocks.coerceAtLeast(1),
                            totalBlocks = jobState.totalBlocks.coerceAtLeast(1),
                            completedChapters = doneCount,
                            totalChapters = totalChapters,
                            currentChapterNumber = totalChapters,
                            cachedBlocks = totalCached,
                            errorCount = totalErrors,
                            retryCount = totalRetries,
                            engineLabel = engineLabel,
                            etaMs = 0L
                        ),
                        summaryMsg = summary
                    )
                }
            } else {
                val finalStatus = if (jobState.completedChapterIndices.isNotEmpty() || lastPartialFailure != null) {
                    BookTranslationJobStatus.PARTIAL
                } else {
                    BookTranslationJobStatus.FAILED
                }
                val summary = fatalErrorMessage ?: buildString {
                    append("Completados ${jobState.completedChapterIndices.size}/$totalChapters capítulos. ")
                    if (jobState.failedChapters.isNotEmpty()) {
                        append("${jobState.failedChapters.size} capítulo(s) quedaron pendientes con errores.")
                    } else if (abortedByFatal) {
                        append("Traducción detenida por error de configuración.")
                    }
                }
                synchronized(stateLock) {
                    jobState = jobState.copy(
                        status = finalStatus,
                        summaryMessage = summary,
                        elapsedActiveMs = currentActiveElapsedMs(),
                        updatedAtMs = clock()
                    )
                    cache.saveJobState(jobState)
                }
                publishLive(
                    status = finalStatus,
                    progress = ChapterTranslationProgressInfo(
                        completedSegments = jobState.completedBlocks,
                        totalSegments = jobState.totalBlocks.coerceAtLeast(1),
                        stageLabel = summary,
                        completedBlocks = jobState.completedBlocks,
                        totalBlocks = jobState.totalBlocks,
                        pendingBlocks = (jobState.totalBlocks - jobState.completedBlocks).coerceAtLeast(0),
                        failedBlocks = lastPartialFailure?.failedChunks ?: jobState.failedChapters.size,
                        completedChapters = jobState.completedChapterIndices.size,
                        totalChapters = totalChapters,
                        currentChapterNumber = (jobState.completedChapterIndices.size + 1).coerceAtMost(totalChapters),
                        cachedBlocks = totalCached,
                        errorCount = totalErrors,
                        retryCount = totalRetries,
                        engineLabel = engineLabel
                    ),
                    errorMsg = fatalErrorMessage ?: lastPartialFailure?.summaryError ?: summary,
                    summaryMsg = summary,
                    partial = if (!jobState.isMultiChapter) lastPartialFailure else null
                )
            }
        } catch (ce: CancellationException) {
            synchronized(stateLock) {
                val hasWork = jobState.completedBlocks > 0 || jobState.completedChapterIndices.isNotEmpty() ||
                    jobState.chapterCheckpoints.values.any { it.completedChunks > 0 }
                if (hasWork && jobState.pendingChapterIndices.isNotEmpty()) {
                    jobState = jobState.copy(
                        status = BookTranslationJobStatus.CANCELLED,
                        elapsedActiveMs = currentActiveElapsedMs(),
                        updatedAtMs = clock()
                    )
                    cache.saveJobState(jobState)
                }
            }
            throw ce
        } finally {
            runningJobs.remove(bookId)
            pauseGates.remove(bookId)
            if (request.profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
                runCatching { onReleaseOfflineTranslators() }
            }
            refreshResumableJobs()
        }
    }

    companion object {
        fun formatDurationEs(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSec / 3600L
            val mins = (totalSec % 3600L) / 60L
            val secs = totalSec % 60L
            return when {
                hours > 0L -> "${hours}h ${mins}m"
                mins > 0L -> "${mins}m ${secs}s"
                else -> "${secs}s"
            }
        }

        fun formatBytesEs(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes.toDouble() / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            return String.format(Locale.US, "%.1f MB", mb)
        }

        fun createAndroidChapterPersister(
            backupManager: BookOriginalBackupManager,
            bookId: String,
            chapterIndex: Int,
            chapterTitle: String,
            chapterFilePath: String,
            extractDir: File,
            internalEpubPath: String?,
            targetLang: String
        ): (String, BookChapterTranslationOutcome) -> Unit = { originalHtml, outcome ->
            val chFile = File(chapterFilePath)
            backupManager.saveOriginalBackupIfAbsent(bookId, chapterIndex, originalHtml)
            val relZip = BookOriginalBackupManager.computeRelativeZipPath(extractDir, chFile)
            backupManager.saveChapterReplacement(
                mangaId = bookId,
                chapterIndex = chapterIndex,
                translatedHtml = outcome.translatedHtml,
                targetLang = targetLang,
                modelId = outcome.detectedOrUsedModel,
                chapterTitle = chapterTitle,
                relativeZipPath = relZip
            )
            BookTranslationCache.writeTextAtomic(chFile, outcome.translatedHtml)
            val epubFile = internalEpubPath
                ?.takeIf { it.lowercase(Locale.ROOT).endsWith(".epub") }
                ?.let { File(it) }
            if (epubFile != null && epubFile.exists() && !relZip.isNullOrBlank()) {
                BookOriginalBackupManager.patchInternalEpubEntryAtomic(
                    epubFile,
                    relZip,
                    outcome.translatedHtml.toByteArray(Charsets.UTF_8)
                )
            }
        }
    }
}

object BookTranslationCoordinatorRegistry {
    @Volatile
    private var instance: BookTranslationCoordinator? = null

    fun getOrCreate(context: Context): BookTranslationCoordinator {
        val appCtx = context.applicationContext
        LocalProseTranslationManager.init(appCtx)
        return instance ?: synchronized(this) {
            instance ?: BookTranslationCoordinator(
                cache = BookTranslationCache(appCtx)
            ).also { instance = it }
        }
    }
}
