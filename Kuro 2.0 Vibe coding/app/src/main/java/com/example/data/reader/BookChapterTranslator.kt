package com.example.data.reader

import com.example.data.model.GEMINI_BUILTIN_PROVIDER_ID
import com.example.data.model.TranslationApiFormat
import com.example.data.model.TranslationAuthMode
import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class ExtractedBookBlock(
    val id: String,
    val tag: String,
    val placeholder: String,
    val originalInnerHtml: String,
    val plainWithInlineMarkers: String
)

data class ParsedChapterDocument(
    val originalHtml: String,
    val templateHtml: String,
    val blocks: List<ExtractedBookBlock>,
    val originalImageCount: Int
)

data class ChapterTranslationProgressInfo(
    val completedSegments: Int,
    val totalSegments: Int,
    val stageLabel: String,
    val completedBlocks: Int = 0,
    val totalBlocks: Int = 0,
    val pendingBlocks: Int = 0,
    val failedBlocks: Int = 0,
    val cachedBlocks: Int = 0,
    val completedChapters: Int = 0,
    val totalChapters: Int = 1,
    val currentChapterNumber: Int = 1,
    val currentChapterTitle: String = "",
    val errorCount: Int = 0,
    val retryCount: Int = 0,
    val engineLabel: String = "",
    val activeConcurrency: Int = 1,
    val blocksPerMinute: Double? = null,
    val charsPerSecond: Double? = null,
    val etaMs: Long? = null,
    val isPaused: Boolean = false,
    val cooldownRemainingMs: Long = 0L
) {
    val progressFraction: Float
        get() = when {
            totalSegments > 0 -> (completedSegments.toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
            totalBlocks > 0 -> (completedBlocks.toFloat() / totalBlocks.toFloat()).coerceIn(0f, 1f)
            totalChapters > 0 -> (completedChapters.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class BookChapterTranslationOutcome(
    val translatedHtml: String,
    val translatedSegmentsCount: Int,
    val totalSegmentsCount: Int,
    val detectedOrUsedModel: String,
    val cachedSegmentsCount: Int = 0,
    val errorCount: Int = 0,
    val retryCount: Int = 0,
    val tailContextText: String = "",
    val translatedMap: Map<String, String> = emptyMap(),
    val sourceMap: Map<String, String> = emptyMap()
)

/**
 * Cooperative pause/resume gate for book translations that tracks paused duration separately
 * so speed and ETA metrics reflect only active translation time.
 */
class BookTranslationPauseGate(
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val pausedFlow = MutableStateFlow(false)
    private val pauseStartedAtMs = AtomicLong(0L)
    private val accumulatedPausedMs = AtomicLong(0L)

    val isPaused: Boolean
        get() = pausedFlow.value

    val isPausedState: StateFlow<Boolean> = pausedFlow.asStateFlow()

    fun pause() {
        if (pausedFlow.compareAndSet(false, true)) {
            pauseStartedAtMs.set(clock())
        }
    }

    fun resume() {
        if (pausedFlow.compareAndSet(true, false)) {
            val started = pauseStartedAtMs.getAndSet(0L)
            if (started > 0L) {
                accumulatedPausedMs.addAndGet((clock() - started).coerceAtLeast(0L))
            }
        }
    }

    fun totalPausedMs(): Long {
        val acc = accumulatedPausedMs.get()
        val started = pauseStartedAtMs.get()
        return if (pausedFlow.value && started > 0L) {
            acc + (clock() - started).coerceAtLeast(0L)
        } else {
            acc
        }
    }

    suspend fun awaitIfPaused() {
        if (pausedFlow.value) {
            pausedFlow.first { !it }
        }
    }
}

fun interface BookSegmentTranslator {
    suspend fun translate(
        segments: List<BookSegmentTranslationInput>,
        context: BookTranslationContext?
    ): Result<Map<String, String>>
}

data class BookChapterTranslationOptions(
    val cache: BookTranslationCache? = null,
    val pauseGate: BookTranslationPauseGate? = null,
    val concurrencyController: AdaptiveConcurrencyController? = null,
    val previousChapterContext: String = "",
    val glossaryProvider: (() -> Map<String, String>)? = null,
    val maxRetriesPerChunk: Int? = null,
    val maxChunkCharsOverride: Int? = null,
    val maxSegmentsPerChunkOverride: Int? = null,
    val segmentTranslator: BookSegmentTranslator? = null,
    val clock: () -> Long = System::currentTimeMillis,
    val sleeper: suspend (Long) -> Unit = { ms -> delay(ms) },
    val onChunkCheckpoint: ((chunks: List<BookChunkWorkItem>, errorCount: Int, retryCount: Int, cachedCount: Int) -> Unit)? = null
)

enum class BookChunkStatus {
    PENDING,
    DONE,
    FAILED
}

data class BookChunkWorkItem(
    val chunkIndex: Int,
    val segments: List<BookSegmentTranslationInput>,
    val status: BookChunkStatus = BookChunkStatus.PENDING,
    val translatedMap: Map<String, String> = emptyMap(),
    val errorMessage: String? = null
)

data class BookPartialTranslationState(
    val parsed: ParsedChapterDocument,
    val chunks: List<BookChunkWorkItem>,
    val providerName: String,
    val effectiveModel: String
)

sealed interface BookChapterTranslationRun {
    data class Completed(val outcome: BookChapterTranslationOutcome) : BookChapterTranslationRun
    data class PartialFailure(
        val partialState: BookPartialTranslationState,
        val completedChunks: Int,
        val failedChunks: Int,
        val totalChunks: Int,
        val summaryError: String
    ) : BookChapterTranslationRun
}

data class XhtmlValidationResult(
    val isValid: Boolean,
    val reason: String? = null
)

object BookChapterTranslator {

    private val BLOCK_OPEN_REGEX = Regex(
        """<(h[1-6]|p|blockquote|li|figcaption|dt|dd)(\b[^>]*)>""",
        RegexOption.IGNORE_CASE
    )

    private val LEAF_DIV_REGEX = Regex(
        """<div(\b[^>]*)>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )

    private val NESTED_BLOCK_CHECK_REGEX = Regex(
        """<\s*/?\s*(p|h[1-6]|div|blockquote|ul|ol|li|figure|table|section|article|header|footer|aside|nav|hr)\b""",
        RegexOption.IGNORE_CASE
    )

    private val MEDIA_TAG_REGEX = Regex(
        """<\s*(img|svg|video|audio|canvas|iframe)\b""",
        RegexOption.IGNORE_CASE
    )

    private val PLACEHOLDER_REGEX = Regex("""<!--KURO_BOOK_SEG_(seg_\d+)-->""")

    private const val MAX_CHUNK_CHARS = 2800
    private const val MAX_SEGMENTS_PER_CHUNK = 14
    private const val MAX_CONTEXT_EXCERPT_CHARS = 700

    fun extractTranslatableBlocks(chapterHtml: String): ParsedChapterDocument {
        val originalImageCount = countImages(chapterHtml)
        val bodyBounds = findBodyBounds(chapterHtml)
        val prefix = if (bodyBounds != null) chapterHtml.substring(0, bodyBounds.first) else ""
        val workingBody = if (bodyBounds != null) {
            chapterHtml.substring(bodyBounds.first, bodyBounds.second)
        } else {
            chapterHtml
        }
        val suffix = if (bodyBounds != null) chapterHtml.substring(bodyBounds.second) else ""

        val replacements = ArrayList<Triple<IntRange, String, ExtractedBookBlock>>()
        var segCounter = 0

        // Pass 1: standard block tags (h1..h6, p, blockquote, li, figcaption, dt, dd)
        val matches = BLOCK_OPEN_REGEX.findAll(workingBody).toList()
        var cursorLimit = 0
        for (match in matches) {
            val openStart = match.range.first
            if (openStart < cursorLimit) continue
            val tag = match.groupValues[1].lowercase(Locale.ROOT)
            val openEnd = match.range.last + 1
            val closeRange = findMatchingClosingTag(workingBody, openEnd, tag) ?: continue
            val innerHtml = workingBody.substring(openEnd, closeRange.first)
            cursorLimit = closeRange.last + 1

            // Skip containers that wrap inner block elements or inline images/SVGs
            if (NESTED_BLOCK_CHECK_REGEX.containsMatchIn(innerHtml)) continue
            if (MEDIA_TAG_REGEX.containsMatchIn(innerHtml)) continue

            val normalized = htmlInlineToMarkers(innerHtml)
            if (!isMeaningfulText(normalized)) continue

            val segId = "seg_${segCounter++}"
            val placeholder = "<!--KURO_BOOK_SEG_$segId-->"
            val block = ExtractedBookBlock(
                id = segId,
                tag = tag,
                placeholder = placeholder,
                originalInnerHtml = innerHtml,
                plainWithInlineMarkers = normalized
            )
            replacements += Triple(openEnd until closeRange.first, placeholder, block)
        }

        // Apply pass 1 into an intermediate string before scanning leaf divs cleanly
        val midBody = applySpanReplacements(workingBody, replacements.map { it.first to it.second })

        // Pass 2: leaf <div> elements that have no nested blocks or previously inserted placeholders
        val divReplacements = ArrayList<Pair<IntRange, String>>()
        val blocks = replacements.map { it.third }.toMutableList()
        for (match in LEAF_DIV_REGEX.findAll(midBody)) {
            val attrs = match.groupValues[1]
            val innerHtml = match.groupValues[2]
            if (attrs.contains("pagebreak", ignoreCase = true)) continue
            if (innerHtml.contains("<!--KURO_BOOK_SEG_")) continue
            if (NESTED_BLOCK_CHECK_REGEX.containsMatchIn(innerHtml)) continue
            if (MEDIA_TAG_REGEX.containsMatchIn(innerHtml)) continue

            val normalized = htmlInlineToMarkers(innerHtml)
            if (!isMeaningfulText(normalized)) continue

            val segId = "seg_${segCounter++}"
            val placeholder = "<!--KURO_BOOK_SEG_$segId-->"
            blocks += ExtractedBookBlock(
                id = segId,
                tag = "div",
                placeholder = placeholder,
                originalInnerHtml = innerHtml,
                plainWithInlineMarkers = normalized
            )
            val innerStart = match.groups[2]?.range?.first ?: continue
            val innerEnd = (match.groups[2]?.range?.last ?: continue) + 1
            divReplacements += (innerStart until innerEnd) to placeholder
        }

        val finalBody = applySpanReplacements(midBody, divReplacements)
        return ParsedChapterDocument(
            originalHtml = chapterHtml,
            templateHtml = prefix + finalBody + suffix,
            blocks = blocks,
            originalImageCount = originalImageCount
        )
    }

    /**
     * Groups chapter blocks into chunks respecting paragraph boundaries first, and splitting
     * extraordinarily long single paragraphs only on sentence boundaries so no sentence is cut
     * in half and strict segment order is preserved without duplication.
     */
    fun buildTranslationChunks(blocks: List<ExtractedBookBlock>): List<List<BookSegmentTranslationInput>> {
        return buildTranslationChunks(
            blocks = blocks,
            maxChunkChars = MAX_CHUNK_CHARS,
            maxSegmentsPerChunk = MAX_SEGMENTS_PER_CHUNK
        )
    }

    fun buildTranslationChunks(
        blocks: List<ExtractedBookBlock>,
        maxChunkChars: Int,
        maxSegmentsPerChunk: Int
    ): List<List<BookSegmentTranslationInput>> {
        if (blocks.isEmpty()) return emptyList()
        val safeMaxChars = maxChunkChars.coerceIn(700, 18_000)
        val safeMaxSegs = maxSegmentsPerChunk.coerceIn(2, 80)

        val preparedInputs = ArrayList<BookSegmentTranslationInput>(blocks.size)
        for (block in blocks) {
            if (block.plainWithInlineMarkers.length <= safeMaxChars) {
                preparedInputs += BookSegmentTranslationInput(
                    id = block.id,
                    text = block.plainWithInlineMarkers,
                    tag = block.tag
                )
            } else {
                val sentenceParts = splitLongParagraphOnSentenceBoundaries(
                    block.plainWithInlineMarkers,
                    safeMaxChars
                )
                if (sentenceParts.size <= 1) {
                    preparedInputs += BookSegmentTranslationInput(
                        id = block.id,
                        text = block.plainWithInlineMarkers,
                        tag = block.tag
                    )
                } else {
                    sentenceParts.forEachIndexed { subIdx, part ->
                        preparedInputs += BookSegmentTranslationInput(
                            id = "${block.id}__part_$subIdx",
                            text = part,
                            tag = block.tag
                        )
                    }
                }
            }
        }

        val chunks = ArrayList<List<BookSegmentTranslationInput>>()
        var currentChunk = ArrayList<BookSegmentTranslationInput>()
        var currentChars = 0

        for (seg in preparedInputs) {
            val segLen = seg.text.length
            val exceedsChars = currentChunk.isNotEmpty() && (currentChars + segLen > safeMaxChars)
            val exceedsCount = currentChunk.size >= safeMaxSegs
            if (exceedsChars || exceedsCount) {
                chunks += currentChunk
                currentChunk = ArrayList()
                currentChars = 0
            }
            currentChunk += seg
            currentChars += segLen
        }
        if (currentChunk.isNotEmpty()) {
            chunks += currentChunk
        }
        return chunks
    }

    internal fun splitLongParagraphOnSentenceBoundaries(text: String, maxChars: Int): List<String> {
        val clean = text.trim()
        if (clean.length <= maxChars) return listOf(clean)

        val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
        iterator.setText(clean)
        val sentences = ArrayList<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val piece = clean.substring(start, end).trim()
            if (piece.isNotEmpty()) sentences += piece
            start = end
            end = iterator.next()
        }
        if (sentences.isEmpty()) return listOf(clean)

        val parts = ArrayList<String>()
        val sb = StringBuilder()
        for (sentence in sentences) {
            if (sb.isNotEmpty() && sb.length + 1 + sentence.length > maxChars) {
                parts += sb.toString().trim()
                sb.setLength(0)
            }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(sentence)
        }
        if (sb.isNotEmpty()) parts += sb.toString().trim()
        return parts
    }

    suspend fun translateChapterHtml(
        chapterHtml: String,
        chapterTitle: String,
        apiKey: String,
        modelId: String,
        sourceLang: String,
        targetLang: String,
        onProgress: (ChapterTranslationProgressInfo) -> Unit
    ): Result<BookChapterTranslationOutcome> {
        val geminiProfile = TranslationProviderProfile(
            id = GEMINI_BUILTIN_PROVIDER_ID,
            name = "Gemini (Google AI)",
            format = TranslationApiFormat.GEMINI_API,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = modelId.trim(),
            authMode = TranslationAuthMode.HEADER_KEY,
            authHeaderName = "x-goog-api-key",
            timeoutSeconds = 60,
            temperature = 0.2f,
            isBuiltIn = true
        )
        return translateChapterHtmlWithProvider(
            chapterHtml = chapterHtml,
            chapterTitle = chapterTitle,
            profile = geminiProfile,
            apiKey = apiKey,
            modelOverride = modelId.trim(),
            sourceLang = sourceLang,
            targetLang = targetLang,
            onProgress = onProgress
        ).fold(
            onSuccess = { run ->
                when (run) {
                    is BookChapterTranslationRun.Completed -> Result.success(run.outcome)
                    is BookChapterTranslationRun.PartialFailure ->
                        Result.failure(IllegalStateException(run.summaryError))
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    /**
     * Multi-provider concurrent chapter translator with real adaptive concurrency enforcement,
     * pause/resume gating, persistent segment caching & deduplication, cross-chunk context
     * continuity, partial-response bisection, and per-chunk error isolation.
     */
    suspend fun translateChapterHtmlWithProvider(
        chapterHtml: String,
        chapterTitle: String,
        profile: TranslationProviderProfile,
        apiKey: String,
        modelOverride: String,
        sourceLang: String,
        targetLang: String,
        isLowRamDevice: Boolean = false,
        existingPartialState: BookPartialTranslationState? = null,
        options: BookChapterTranslationOptions = BookChapterTranslationOptions(),
        onProgress: (ChapterTranslationProgressInfo) -> Unit
    ): Result<BookChapterTranslationRun> {
        val parsed = existingPartialState?.parsed ?: extractTranslatableBlocks(chapterHtml)
        if (parsed.blocks.isEmpty()) {
            return Result.failure(IllegalStateException("Este capítulo no contiene párrafos de texto traducible."))
        }

        val activeLocalSpec = if (profile.format == TranslationApiFormat.MLKIT_OFFLINE) {
            LocalProseTranslationManager.activeSpecOrNull(modelOverride)
        } else {
            null
        }
        val effectiveModel = UnifiedTranslationClient.effectiveModelId(profile, modelOverride)
            .ifBlank { profile.name }
        val engineKey = BookTranslationCache.buildEngineKey(profile, effectiveModel)
        val engineLabel = when {
            activeLocalSpec != null -> "Local (${activeLocalSpec.shortName})"
            profile.format == TranslationApiFormat.MLKIT_OFFLINE -> "Local (ML Kit)"
            effectiveModel != profile.name && effectiveModel.isNotBlank() -> "${profile.name} ($effectiveModel)"
            else -> profile.name
        }

        val rawInitialChunks: List<BookChunkWorkItem> = if (existingPartialState != null) {
            existingPartialState.chunks
        } else {
            val maxChars = options.maxChunkCharsOverride
                ?: UnifiedTranslationClient.recommendedBookChunkMaxChars(profile, modelOverride)
            val maxSegs = options.maxSegmentsPerChunkOverride
                ?: UnifiedTranslationClient.recommendedBookSegmentsPerChunk(profile, modelOverride)
            buildTranslationChunks(parsed.blocks, maxChars, maxSegs).mapIndexed { idx, segs ->
                BookChunkWorkItem(chunkIndex = idx, segments = segs, status = BookChunkStatus.PENDING)
            }
        }

        // Pre-populate already-translated segments from persistent disk/memory cache & within-chapter dedupe
        val cache = options.cache
        val allSegments = rawInitialChunks.flatMap { it.segments }
        val sourceById = LinkedHashMap<String, String>(allSegments.size)
        allSegments.forEach { sourceById[it.id] = it.text }

        val dedupeByNormText = ConcurrentHashMap<String, String>()
        var cachedHits = 0
        if (cache != null) {
            val missingForCache = LinkedHashMap<String, String>()
            val existingIds = HashSet<String>()
            rawInitialChunks.forEach { item ->
                item.translatedMap.forEach { (id, tx) ->
                    if (tx.isNotBlank()) {
                        existingIds.add(id)
                        sourceById[id]?.let { src ->
                            dedupeByNormText.putIfAbsent(BookTranslationCache.normalizeForHash(src), tx)
                        }
                    }
                }
            }
            allSegments.forEach { seg ->
                if (seg.id !in existingIds) missingForCache[seg.id] = seg.text
            }
            val foundInCache = cache.getSegmentsBatch(sourceLang, targetLang, engineKey, missingForCache)
            foundInCache.forEach { (id, tx) ->
                sourceById[id]?.let { src ->
                    dedupeByNormText[BookTranslationCache.normalizeForHash(src)] = tx
                }
            }
            cachedHits = foundInCache.size
        }

        val initialChunks = rawInitialChunks.map { item ->
            if (item.status == BookChunkStatus.DONE) return@map item
            val merged = LinkedHashMap<String, String>(item.translatedMap)
            for (seg in item.segments) {
                if (!merged.containsKey(seg.id)) {
                    val norm = BookTranslationCache.normalizeForHash(seg.text)
                    val hit = dedupeByNormText[norm]
                    if (!hit.isNullOrBlank()) {
                        merged[seg.id] = hit
                    }
                }
            }
            val allDone = item.segments.all { !merged[it.id].isNullOrBlank() }
            if (allDone) {
                item.copy(status = BookChunkStatus.DONE, translatedMap = merged, errorMessage = null)
            } else if (merged.size != item.translatedMap.size) {
                item.copy(translatedMap = merged)
            } else {
                item
            }
        }

        val totalSegments = parsed.blocks.size
        val totalChunks = initialChunks.size
        val chunkStates = ConcurrentHashMap<Int, BookChunkWorkItem>()
        initialChunks.forEach { chunkStates[it.chunkIndex] = it }

        val maxWorkers = UnifiedTranslationClient.recommendedMaxConcurrency(profile, isLowRamDevice)
        val controller = options.concurrencyController ?: AdaptiveConcurrencyController(
            maxUpperBound = maxWorkers,
            initialWorkers = maxWorkers,
            clock = options.clock,
            sleeper = options.sleeper
        )
        val pauseGate = options.pauseGate
        val clock = options.clock
        val sleeper = options.sleeper
        val maxRetries = options.maxRetriesPerChunk ?: when {
            activeLocalSpec != null -> 2
            profile.format == TranslationApiFormat.MLKIT_OFFLINE -> 1
            else -> 4
        }

        val translateFn = options.segmentTranslator ?: BookSegmentTranslator { segments, ctx ->
            UnifiedTranslationClient.translateBookSegments(
                profile = profile,
                apiKey = apiKey,
                modelOverride = modelOverride,
                sourceLang = sourceLang,
                targetLang = targetLang,
                segments = segments,
                chapterTitle = chapterTitle,
                contextWindow = ctx,
                manageRetriesExternally = true
            )
        }

        val errorCounter = AtomicInteger(0)
        val retryCounter = AtomicInteger(0)
        val newlyTranslatedSegmentsCounter = AtomicInteger(0)
        val newlyTranslatedCharsCounter = AtomicLong(0L)
        val activeCooldownMs = AtomicLong(0L)
        val startedAtMs = clock()
        val initialPausedMs = pauseGate?.totalPausedMs() ?: 0L
        val supportsContext = profile.format == TranslationApiFormat.GEMINI_API ||
            profile.format == TranslationApiFormat.OPENAI_COMPATIBLE ||
            profile.format == TranslationApiFormat.CUSTOM_REST_JSON ||
            activeLocalSpec != null
        val contextLimitChars = activeLocalSpec?.maxContextExcerptChars ?: MAX_CONTEXT_EXCERPT_CHARS
        val lastProgressEmitMs = AtomicLong(0L)
        val progressLock = Any()

        fun buildProgress(stageOverride: String? = null): ChapterTranslationProgressInfo {
            val values = chunkStates.values.toList()
            val merged = mergeCompletedChunkMaps(values)
            val doneSegs = countCompletedBlocks(parsed.blocks, merged, values)
            val doneChunks = values.count { it.status == BookChunkStatus.DONE }
            val failedChunks = values.count { it.status == BookChunkStatus.FAILED }
            val pendingChunks = (totalChunks - doneChunks - failedChunks).coerceAtLeast(0)
            val pausedDelta = ((pauseGate?.totalPausedMs() ?: 0L) - initialPausedMs).coerceAtLeast(0L)
            val activeElapsed = ((clock() - startedAtMs) - pausedDelta).coerceAtLeast(0L)
            val remainingSegs = (totalSegments - doneSegs).coerceAtLeast(0)
            val (segsPerMin, charsPerSec, etaMs) = computeSpeedAndEta(
                activeElapsedMs = activeElapsed,
                newlyTranslatedSegments = newlyTranslatedSegmentsCounter.get(),
                newlyTranslatedChars = newlyTranslatedCharsCounter.get(),
                remainingSegments = remainingSegs
            )
            val cooldown = activeCooldownMs.get().coerceAtLeast(controller.remainingCooldownMs())
            val paused = pauseGate?.isPaused == true
            val stage = stageOverride ?: when {
                paused -> "Traducción pausada ($doneChunks/$totalChunks bloques)"
                cooldown > 0L -> "Límite de ${profile.name} · esperando ${(cooldown + 999L) / 1000L} s..."
                else -> "Bloques: $doneChunks/$totalChunks · ${profile.name}"
            }
            return ChapterTranslationProgressInfo(
                completedSegments = doneSegs,
                totalSegments = totalSegments,
                stageLabel = stage,
                completedBlocks = doneChunks,
                totalBlocks = totalChunks,
                pendingBlocks = pendingChunks,
                failedBlocks = failedChunks,
                cachedBlocks = cachedHits,
                currentChapterTitle = chapterTitle,
                errorCount = errorCounter.get(),
                retryCount = retryCounter.get(),
                engineLabel = engineLabel,
                activeConcurrency = controller.currentConcurrency(),
                blocksPerMinute = segsPerMin,
                charsPerSecond = charsPerSec,
                etaMs = etaMs,
                isPaused = paused,
                cooldownRemainingMs = cooldown
            )
        }

        fun emitProgress(stageOverride: String? = null, force: Boolean = false) {
            val now = clock()
            if (!force && stageOverride == null && now - lastProgressEmitMs.get() < 150L) return
            synchronized(progressLock) {
                if (!force && stageOverride == null && now - lastProgressEmitMs.get() < 150L) return
                lastProgressEmitMs.set(now)
                onProgress(buildProgress(stageOverride))
            }
        }

        fun persistNewTranslations(segments: List<BookSegmentTranslationInput>, incoming: Map<String, String>) {
            if (incoming.isEmpty()) return
            val srcToTx = LinkedHashMap<String, String>(incoming.size)
            for (seg in segments) {
                val tx = incoming[seg.id]?.trim()
                if (!tx.isNullOrEmpty()) {
                    srcToTx[seg.text] = tx
                    dedupeByNormText[BookTranslationCache.normalizeForHash(seg.text)] = tx
                }
            }
            if (srcToTx.isNotEmpty()) {
                cache?.putSegmentsBatch(sourceLang, targetLang, engineKey, srcToTx)
            }
        }

        fun buildContextForChunk(chunkIndex: Int): BookTranslationContext? {
            if (!supportsContext) return null
            val glossary = options.glossaryProvider?.invoke().orEmpty()
            var excerpt = ""
            var isTranslated = true
            if (chunkIndex == 0) {
                excerpt = options.previousChapterContext.trim().takeLast(contextLimitChars)
            } else {
                val prevItem = chunkStates[chunkIndex - 1]
                if (prevItem != null) {
                    val tailSegs = prevItem.segments.takeLast(3)
                    val translatedTail = tailSegs.mapNotNull { prevItem.translatedMap[it.id]?.takeIf { t -> t.isNotBlank() } }
                    if (translatedTail.isNotEmpty()) {
                        excerpt = translatedTail.joinToString("\n").takeLast(contextLimitChars)
                        isTranslated = true
                    } else {
                        excerpt = tailSegs.joinToString("\n") { it.text }.takeLast(contextLimitChars)
                        isTranslated = false
                    }
                }
            }
            val ctx = BookTranslationContext(
                previousContextExcerpt = excerpt,
                previousContextIsTranslated = isTranslated,
                glossary = glossary
            )
            return if (ctx.isEmpty) null else ctx
        }

        fun checkpointNow() {
            val ordered = chunkStates.values.sortedBy { it.chunkIndex }
            options.onChunkCheckpoint?.invoke(ordered, errorCounter.get(), retryCounter.get(), cachedHits)
        }

        val toProcess = initialChunks.filter { it.status != BookChunkStatus.DONE }
        val initialStage = when {
            toProcess.isEmpty() -> "Capítulo recuperado desde caché ($cachedHits bloques)."
            existingPartialState != null -> "Reanudando ${toProcess.size} bloque(s) pendientes con ${profile.name}..."
            cachedHits > 0 -> "Preparando ${toProcess.size}/$totalChunks bloques ($cachedHits desde caché)..."
            else -> "Preparando $totalSegments párrafos en $totalChunks bloque(s) (${profile.name})..."
        }
        emitProgress(initialStage, force = true)
        if (cachedHits > 0) checkpointNow()

        suspend fun translateSubsetWithBisect(
            chunkIndex: Int,
            subset: List<BookSegmentTranslationInput>,
            accumulated: MutableMap<String, String>,
            depth: Int
        ) {
            if (subset.isEmpty()) return
            pauseGate?.awaitIfPaused()
            val pending = subset.filterNot { accumulated.containsKey(it.id) }
            if (pending.isEmpty()) return
            val ctx = buildContextForChunk(chunkIndex)
            val (res, elapsed) = controller.withAdaptivePermit(
                onPauseCheck = { pauseGate?.awaitIfPaused() },
                onCooldownTick = { rem ->
                    activeCooldownMs.set(rem)
                    if (rem > 0L) emitProgress(null, force = false)
                }
            ) {
                val t0 = clock()
                val r = translateFn.translate(pending, ctx)
                r to (clock() - t0).coerceAtLeast(1L)
            }
            res.onSuccess { map ->
                val valid = LinkedHashMap<String, String>()
                for (seg in pending) {
                    val tx = map[seg.id]?.trim()
                    if (!tx.isNullOrEmpty()) {
                        valid[seg.id] = tx
                        accumulated[seg.id] = tx
                    }
                }
                persistNewTranslations(pending, valid)
                val stillMissing = pending.filterNot { accumulated.containsKey(it.id) }
                if (stillMissing.isEmpty()) {
                    controller.recordSuccess(elapsed)
                } else if (stillMissing.size < pending.size && stillMissing.size >= 2 && depth < 3) {
                    retryCounter.incrementAndGet()
                    val mid = stillMissing.size / 2
                    translateSubsetWithBisect(chunkIndex, stillMissing.subList(0, mid), accumulated, depth + 1)
                    translateSubsetWithBisect(chunkIndex, stillMissing.subList(mid, stillMissing.size), accumulated, depth + 1)
                } else if (stillMissing.size == 1 && depth < 2) {
                    retryCounter.incrementAndGet()
                    translateSubsetWithBisect(chunkIndex, stillMissing, accumulated, depth + 1)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                (err as? PartialTranslationException)?.partialTranslations?.let { partial ->
                    val valid = LinkedHashMap<String, String>()
                    for (seg in pending) {
                        val tx = partial[seg.id]?.trim()
                        if (!tx.isNullOrEmpty()) {
                            valid[seg.id] = tx
                            accumulated[seg.id] = tx
                        }
                    }
                    persistNewTranslations(pending, valid)
                }
                controller.recordFailure(err)
                val stillMissing = pending.filterNot { accumulated.containsKey(it.id) }
                val isParseOrPartial = (err as? TranslationFailureException)?.category == TranslationErrorCategory.PARSE_ERROR ||
                    err is PartialTranslationException
                if (isParseOrPartial && stillMissing.size >= 2 && depth < 3) {
                    retryCounter.incrementAndGet()
                    val mid = stillMissing.size / 2
                    translateSubsetWithBisect(chunkIndex, stillMissing.subList(0, mid), accumulated, depth + 1)
                    translateSubsetWithBisect(chunkIndex, stillMissing.subList(mid, stillMissing.size), accumulated, depth + 1)
                }
            }
        }

        if (toProcess.isNotEmpty()) {
            val stopFatal = java.util.concurrent.atomic.AtomicReference<TranslationFailureException?>(null)
            coroutineScope {
                toProcess.map { workItem ->
                    async {
                        val chunkAccumulatedMap = LinkedHashMap<String, String>(workItem.translatedMap)
                        var lastErr: Throwable? = null
                        var partialDropCount = 0
                        try {
                            for (attempt in 0..maxRetries) {
                                pauseGate?.awaitIfPaused()
                                val fatal = stopFatal.get()
                                if (fatal != null) {
                                    lastErr = fatal
                                    break
                                }

                                // Resolve any segments duplicated by an earlier finished chunk
                                for (seg in workItem.segments) {
                                    if (!chunkAccumulatedMap.containsKey(seg.id)) {
                                        val norm = BookTranslationCache.normalizeForHash(seg.text)
                                        dedupeByNormText[norm]?.takeIf { it.isNotBlank() }?.let { hit ->
                                            chunkAccumulatedMap[seg.id] = hit
                                        }
                                    }
                                }

                                val pendingSegments = workItem.segments.filterNot { chunkAccumulatedMap.containsKey(it.id) }
                                if (pendingSegments.isEmpty()) {
                                    lastErr = null
                                    break
                                }

                                // Deduplicate identical texts within this single request
                                val groupedByNorm = LinkedHashMap<String, MutableList<BookSegmentTranslationInput>>()
                                val uniqueRequestSegs = ArrayList<BookSegmentTranslationInput>(pendingSegments.size)
                                for (seg in pendingSegments) {
                                    val norm = BookTranslationCache.normalizeForHash(seg.text)
                                    val group = groupedByNorm[norm]
                                    if (group == null) {
                                        groupedByNorm[norm] = mutableListOf(seg)
                                        uniqueRequestSegs.add(seg)
                                    } else {
                                        group.add(seg)
                                    }
                                }

                                val contextWindow = buildContextForChunk(workItem.chunkIndex)
                                val (res, elapsed) = controller.withAdaptivePermit(
                                    onPauseCheck = { pauseGate?.awaitIfPaused() },
                                    onCooldownTick = { rem ->
                                        activeCooldownMs.set(rem)
                                        emitProgress(
                                            if (rem > 0L) "Límite de ${profile.name} · esperando ${(rem + 999L) / 1000L} s..."
                                            else null,
                                            force = rem == 0L
                                        )
                                    }
                                ) {
                                    val t0 = clock()
                                    val r = translateFn.translate(uniqueRequestSegs, contextWindow)
                                    r to (clock() - t0).coerceAtLeast(1L)
                                }

                                val beforeSize = chunkAccumulatedMap.size
                                fun absorbTranslations(returned: Map<String, String>) {
                                    val newlyAdded = LinkedHashMap<String, String>()
                                    for (rep in uniqueRequestSegs) {
                                        val tx = returned[rep.id]?.trim()
                                        if (!tx.isNullOrEmpty()) {
                                            newlyAdded[rep.id] = tx
                                            val norm = BookTranslationCache.normalizeForHash(rep.text)
                                            groupedByNorm[norm]?.forEach { dup ->
                                                if (!chunkAccumulatedMap.containsKey(dup.id)) {
                                                    chunkAccumulatedMap[dup.id] = tx
                                                }
                                            }
                                        }
                                    }
                                    if (newlyAdded.isNotEmpty()) {
                                        persistNewTranslations(uniqueRequestSegs, newlyAdded)
                                        val addedSegs = (chunkAccumulatedMap.size - beforeSize).coerceAtLeast(0)
                                        if (addedSegs > 0) {
                                            newlyTranslatedSegmentsCounter.addAndGet(addedSegs)
                                            var chars = 0L
                                            newlyAdded.keys.forEach { id -> chars += (sourceById[id]?.length ?: 0).toLong() }
                                            newlyTranslatedCharsCounter.addAndGet(chars)
                                        }
                                    }
                                }

                                if (res.isSuccess) {
                                    absorbTranslations(res.getOrNull().orEmpty())
                                    val stillMissing = workItem.segments.filterNot { chunkAccumulatedMap.containsKey(it.id) }
                                    if (stillMissing.isEmpty()) {
                                        controller.recordSuccess(elapsed)
                                        lastErr = null
                                        break
                                    } else {
                                        // Provider returned success but silently omitted some segments
                                        errorCounter.incrementAndGet()
                                        partialDropCount++
                                        lastErr = TranslationFailureException(
                                            category = TranslationErrorCategory.PARSE_ERROR,
                                            userMessageEs = "Faltaron ${stillMissing.size} párrafo(s) en la respuesta del bloque ${workItem.chunkIndex + 1}.",
                                            retryable = true
                                        )
                                        if (partialDropCount >= 2 && stillMissing.size >= 2) {
                                            val mid = stillMissing.size / 2
                                            translateSubsetWithBisect(workItem.chunkIndex, stillMissing.subList(0, mid), chunkAccumulatedMap, 0)
                                            translateSubsetWithBisect(workItem.chunkIndex, stillMissing.subList(mid, stillMissing.size), chunkAccumulatedMap, 0)
                                            if (workItem.segments.all { chunkAccumulatedMap.containsKey(it.id) }) {
                                                lastErr = null
                                                break
                                            }
                                        }
                                        if (attempt < maxRetries) {
                                            retryCounter.incrementAndGet()
                                            emitProgress("Reintentando ${stillMissing.size} párrafo(s) faltantes...", force = false)
                                            sleeper(500L)
                                        }
                                    }
                                } else {
                                    val err = res.exceptionOrNull()!!
                                    if (err is CancellationException) throw err
                                    (err as? PartialTranslationException)?.partialTranslations?.let { partial ->
                                        absorbTranslations(partial)
                                    }
                                    errorCounter.incrementAndGet()
                                    lastErr = err
                                    controller.recordFailure(err)

                                    val txErr = err as? TranslationFailureException
                                    if (txErr != null && txErr.category in FATAL_ABORT_CATEGORIES) {
                                        stopFatal.compareAndSet(null, txErr)
                                        break
                                    }
                                    val isPartialOrParse = txErr?.category == TranslationErrorCategory.PARSE_ERROR ||
                                        err is PartialTranslationException
                                    if (isPartialOrParse) {
                                        partialDropCount++
                                        val stillMissing = workItem.segments.filterNot { chunkAccumulatedMap.containsKey(it.id) }
                                        if (partialDropCount >= 2 && stillMissing.size >= 2) {
                                            val mid = stillMissing.size / 2
                                            translateSubsetWithBisect(workItem.chunkIndex, stillMissing.subList(0, mid), chunkAccumulatedMap, 0)
                                            translateSubsetWithBisect(workItem.chunkIndex, stillMissing.subList(mid, stillMissing.size), chunkAccumulatedMap, 0)
                                            if (workItem.segments.all { chunkAccumulatedMap.containsKey(it.id) }) {
                                                lastErr = null
                                                break
                                            }
                                        }
                                    }
                                    val canRetry = (txErr?.retryable == true) && attempt < maxRetries
                                    if (!canRetry) break

                                    retryCounter.incrementAndGet()
                                    if (txErr?.category != TranslationErrorCategory.RATE_LIMIT) {
                                        val backoff = (1_000L * (attempt + 1)).coerceAtMost(8_000L)
                                        emitProgress("Error temporal en bloque ${workItem.chunkIndex + 1} · reintentando...", force = false)
                                        sleeper(backoff)
                                    } else {
                                        emitProgress(null, force = true)
                                    }
                                }
                            }
                        } catch (ce: CancellationException) {
                            if (chunkAccumulatedMap.size > workItem.translatedMap.size) {
                                chunkStates[workItem.chunkIndex] = workItem.copy(
                                    status = BookChunkStatus.PENDING,
                                    translatedMap = chunkAccumulatedMap
                                )
                                checkpointNow()
                            }
                            throw ce
                        }

                        val allSegmentsResolved = workItem.segments.all { !chunkAccumulatedMap[it.id].isNullOrBlank() }
                        if (allSegmentsResolved) {
                            val resolvedMap = LinkedHashMap<String, String>(workItem.segments.size)
                            for (seg in workItem.segments) {
                                resolvedMap[seg.id] = chunkAccumulatedMap[seg.id]!!
                            }
                            chunkStates[workItem.chunkIndex] = workItem.copy(
                                status = BookChunkStatus.DONE,
                                translatedMap = resolvedMap,
                                errorMessage = null
                            )
                        } else {
                            val msg = (lastErr as? TranslationFailureException)?.userMessageEs
                                ?: lastErr?.message
                                ?: "Error en el bloque ${workItem.chunkIndex + 1}."
                            chunkStates[workItem.chunkIndex] = workItem.copy(
                                status = BookChunkStatus.FAILED,
                                translatedMap = chunkAccumulatedMap,
                                errorMessage = msg
                            )
                        }

                        checkpointNow()
                        emitProgress(null, force = true)
                    }
                }.awaitAll()
            }
        }

        val orderedChunks = chunkStates.values.sortedBy { it.chunkIndex }
        val failedList = orderedChunks.filter { it.status == BookChunkStatus.FAILED }
        val completedChunks = orderedChunks.count { it.status == BookChunkStatus.DONE }
        val partialState = BookPartialTranslationState(
            parsed = parsed,
            chunks = orderedChunks,
            providerName = profile.name,
            effectiveModel = effectiveModel
        )

        if (failedList.isNotEmpty()) {
            val firstMsg = failedList.firstNotNullOfOrNull { it.errorMessage }
                ?: "Algunos fragmentos no respondieron."
            return Result.success(
                BookChapterTranslationRun.PartialFailure(
                    partialState = partialState,
                    completedChunks = completedChunks,
                    failedChunks = failedList.size,
                    totalChunks = orderedChunks.size,
                    summaryError = "${failedList.size} de ${orderedChunks.size} bloque(s) fallaron ($firstMsg). El avance ya traducido se conserva para reanudar."
                )
            )
        }

        emitProgress("Reconstruyendo estructura XHTML...", force = true)
        return finalizePartialTranslation(partialState).map { outcome ->
            val tail = extractTailContext(parsed.blocks, outcome.translatedMap)
            BookChapterTranslationRun.Completed(
                outcome.copy(
                    cachedSegmentsCount = cachedHits,
                    errorCount = errorCounter.get(),
                    retryCount = retryCounter.get(),
                    tailContextText = tail,
                    sourceMap = sourceById
                )
            )
        }
    }

    fun finalizePartialTranslation(
        partialState: BookPartialTranslationState
    ): Result<BookChapterTranslationOutcome> {
        val merged = mergeCompletedChunkMaps(partialState.chunks)
        val rebuilt = reconstructTranslatedHtml(partialState.parsed, merged)
        val validation = validateTranslatedXhtml(rebuilt, partialState.parsed.originalImageCount)
        if (!validation.isValid) {
            return Result.failure(
                IllegalStateException(validation.reason ?: "El XHTML traducido no superó la validación estructural.")
            )
        }
        val completedBlocks = countCompletedBlocks(partialState.parsed.blocks, merged, partialState.chunks)
        return Result.success(
            BookChapterTranslationOutcome(
                translatedHtml = rebuilt,
                translatedSegmentsCount = completedBlocks,
                totalSegmentsCount = partialState.parsed.blocks.size,
                detectedOrUsedModel = partialState.effectiveModel,
                translatedMap = merged
            )
        )
    }

    internal fun extractTailContext(
        blocks: List<ExtractedBookBlock>,
        translatedMap: Map<String, String>
    ): String {
        val tail = blocks.takeLast(3).mapNotNull { block ->
            val direct = translatedMap[block.id]?.takeIf { it.isNotBlank() }
            if (direct != null) {
                direct
            } else {
                val prefix = "${block.id}__part_"
                val parts = translatedMap.entries
                    .filter { it.key.startsWith(prefix) }
                    .sortedBy { it.key.removePrefix(prefix).toIntOrNull() ?: 0 }
                    .map { it.value.trim() }
                    .filter { it.isNotEmpty() }
                parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
            }
        }
        return tail.joinToString("\n")
            .replace(Regex("""\[\[/?(?:i|b|em|strong|br)\]\]""", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeLast(MAX_CONTEXT_EXCERPT_CHARS)
    }

    internal fun computeSpeedAndEta(
        activeElapsedMs: Long,
        newlyTranslatedSegments: Int,
        newlyTranslatedChars: Long,
        remainingSegments: Int
    ): Triple<Double?, Double?, Long?> {
        if (activeElapsedMs < 1_500L || newlyTranslatedSegments < 2) {
            return Triple(null, null, null)
        }
        val elapsedSec = activeElapsedMs.toDouble() / 1000.0
        val segsPerSec = newlyTranslatedSegments.toDouble() / elapsedSec
        val segsPerMin = segsPerSec * 60.0
        val charsPerSec = if (newlyTranslatedChars > 0L) newlyTranslatedChars.toDouble() / elapsedSec else null
        val etaMs = when {
            remainingSegments <= 0 -> 0L
            segsPerSec > 0.001 -> ((remainingSegments.toDouble() / segsPerSec) * 1000.0).toLong().coerceAtLeast(1_000L)
            else -> null
        }
        return Triple(segsPerMin, charsPerSec, etaMs)
    }

    internal fun restorePartialStateFromCheckpoint(
        chapterHtml: String,
        checkpoint: SavedChapterTranslationCheckpoint,
        providerName: String,
        effectiveModel: String,
        maxChunkChars: Int,
        maxSegmentsPerChunk: Int
    ): BookPartialTranslationState {
        val parsed = extractTranslatableBlocks(chapterHtml)
        val freshChunks = buildTranslationChunks(parsed.blocks, maxChunkChars, maxSegmentsPerChunk)
        val savedByIdx = checkpoint.chunks.associateBy { it.chunkIndex }
        val allSavedTranslations = LinkedHashMap<String, String>()
        checkpoint.chunks.forEach { ch -> allSavedTranslations.putAll(ch.translatedMap) }

        val restored = freshChunks.mapIndexed { idx, segs ->
            val saved = savedByIdx[idx]
            val merged = LinkedHashMap<String, String>()
            for (seg in segs) {
                val tx = saved?.translatedMap?.get(seg.id) ?: allSavedTranslations[seg.id]
                if (!tx.isNullOrBlank()) merged[seg.id] = tx
            }
            val isDone = segs.all { !merged[it.id].isNullOrBlank() }
            BookChunkWorkItem(
                chunkIndex = idx,
                segments = segs,
                status = if (isDone) BookChunkStatus.DONE else BookChunkStatus.PENDING,
                translatedMap = merged,
                errorMessage = if (isDone) null else saved?.errorMessage
            )
        }
        return BookPartialTranslationState(
            parsed = parsed,
            chunks = restored,
            providerName = providerName,
            effectiveModel = effectiveModel
        )
    }

    private val FATAL_ABORT_CATEGORIES = setOf(
        TranslationErrorCategory.AUTH,
        TranslationErrorCategory.MISSING_API_KEY,
        TranslationErrorCategory.MISSING_MODEL_ID,
        TranslationErrorCategory.BAD_ENDPOINT,
        TranslationErrorCategory.OFFLINE_MODEL_MISSING,
        TranslationErrorCategory.MODEL_ERROR
    )

    internal fun isFatalErrorMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val lower = message.lowercase(Locale.ROOT)
        return lower.contains("clave api") ||
            lower.contains("credencial inválida") ||
            lower.contains("faltan modelos sin conexión") ||
            lower.contains("http 401") ||
            lower.contains("http 403") ||
            lower.contains("http 404")
    }

    private fun mergeCompletedChunkMaps(chunks: Iterable<BookChunkWorkItem>): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        chunks.forEach { item ->
            if (item.translatedMap.isNotEmpty()) {
                merged.putAll(item.translatedMap)
            }
        }
        return merged
    }

    internal fun countCompletedBlocks(
        blocks: List<ExtractedBookBlock>,
        translatedMap: Map<String, String>,
        chunks: Iterable<BookChunkWorkItem>? = null
    ): Int {
        val expectedPartsByBlock: Map<String, List<String>>? = chunks?.let { list ->
            val grouped = HashMap<String, MutableList<String>>()
            for (item in list) {
                for (seg in item.segments) {
                    val splitIdx = seg.id.indexOf("__part_")
                    if (splitIdx > 0) {
                        val baseId = seg.id.substring(0, splitIdx)
                        grouped.getOrPut(baseId) { ArrayList() }.add(seg.id)
                    }
                }
            }
            grouped
        }
        return blocks.count { block ->
            if (!translatedMap[block.id].isNullOrBlank()) return@count true
            val expectedParts = expectedPartsByBlock?.get(block.id)
            if (!expectedParts.isNullOrEmpty()) {
                expectedParts.all { partId -> !translatedMap[partId].isNullOrBlank() }
            } else {
                translatedMap.entries.any { (k, v) -> k.startsWith("${block.id}__part_") && v.isNotBlank() }
            }
        }
    }

    fun reconstructTranslatedHtml(
        parsed: ParsedChapterDocument,
        translations: Map<String, String>
    ): String {
        if (parsed.blocks.isEmpty()) return parsed.templateHtml
        val replacementById = HashMap<String, String>(parsed.blocks.size * 2)
        for (block in parsed.blocks) {
            val direct = translations[block.id]
            val assembled = if (!direct.isNullOrBlank()) {
                direct
            } else {
                val partPrefix = "${block.id}__part_"
                val partEntries = translations.entries
                    .filter { it.key.startsWith(partPrefix) }
                    .sortedBy { it.key.removePrefix(partPrefix).toIntOrNull() ?: 0 }
                    .map { it.value.trim() }
                    .filter { it.isNotEmpty() }
                if (partEntries.isNotEmpty()) partEntries.joinToString(" ") else null
            }
            replacementById[block.id] = if (!assembled.isNullOrBlank()) {
                markersToSafeHtml(assembled)
            } else {
                block.originalInnerHtml
            }
        }
        return PLACEHOLDER_REGEX.replace(parsed.templateHtml) { match ->
            val segId = match.groupValues[1]
            replacementById[segId] ?: match.value
        }
    }

    fun validateTranslatedXhtml(
        html: String,
        expectedMinImages: Int = 0
    ): XhtmlValidationResult {
        if (html.isBlank()) {
            return XhtmlValidationResult(false, "El contenido traducido está vacío.")
        }
        val plain = html
            .replace(Regex("<(script|style|head)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (plain.length < 3) {
            return XhtmlValidationResult(false, "No se generó texto legible en el capítulo traducido.")
        }
        if (expectedMinImages > 0 && countImages(html) < expectedMinImages) {
            return XhtmlValidationResult(false, "Se perdieron imágenes al reconstruir el capítulo.")
        }
        val emOpens = Regex("<em(\\s+[^>]*)?>", RegexOption.IGNORE_CASE).findAll(html).count()
        val emCloses = Regex("</em>", RegexOption.IGNORE_CASE).findAll(html).count()
        if (emOpens != emCloses) {
            return XhtmlValidationResult(false, "Etiquetas de énfasis desbalanceadas.")
        }
        val strongOpens = Regex("<strong(\\s+[^>]*)?>", RegexOption.IGNORE_CASE).findAll(html).count()
        val strongCloses = Regex("</strong>", RegexOption.IGNORE_CASE).findAll(html).count()
        if (strongOpens != strongCloses) {
            return XhtmlValidationResult(false, "Etiquetas de negrita desbalanceadas.")
        }
        return XhtmlValidationResult(true, null)
    }

    internal fun htmlInlineToMarkers(innerHtml: String): String {
        var s = innerHtml
        s = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " [[br]] ")
        s = s.replace(Regex("<(em|i)(\\b[^>]*)>", RegexOption.IGNORE_CASE), "[[i]]")
        s = s.replace(Regex("</(em|i)>", RegexOption.IGNORE_CASE), "[[/i]]")
        s = s.replace(Regex("<(strong|b)(\\b[^>]*)>", RegexOption.IGNORE_CASE), "[[b]]")
        s = s.replace(Regex("</(strong|b)>", RegexOption.IGNORE_CASE), "[[/b]]")
        // Strip remaining inline tags (span, a, sup, etc.) while keeping their text
        s = s.replace(Regex("<[^>]+>"), "")
        s = decodeBasicEntities(s)
        // Clean redundant spaces around markers
        return s.replace(Regex("[ \\t\\r\\n]+"), " ").trim()
    }

    internal fun markersToSafeHtml(translatedText: String): String {
        var s = escapeXmlText(translatedText.trim())
        s = s.replace("[[br]]", "<br/>", ignoreCase = true)
        s = s.replace("[[em]]", "[[i]]", ignoreCase = true)
            .replace("[[/em]]", "[[/i]]", ignoreCase = true)
            .replace("[[strong]]", "[[b]]", ignoreCase = true)
            .replace("[[/strong]]", "[[/b]]", ignoreCase = true)

        // Balance inline formatting markers cleanly so XHTML never breaks
        s = replaceBalancedMarker(s, "[[i]]", "[[/i]]", "<em>", "</em>")
        s = replaceBalancedMarker(s, "[[b]]", "[[/b]]", "<strong>", "</strong>")
        // Remove any lingering orphan marker brackets
        s = s.replace(Regex("\\[\\[/?(?:i|b|em|strong|br)\\]\\]", RegexOption.IGNORE_CASE), "")
        return s.trim()
    }

    private fun replaceBalancedMarker(
        input: String,
        openTok: String,
        closeTok: String,
        openHtml: String,
        closeHtml: String
    ): String {
        val out = StringBuilder(input.length + 16)
        var idx = 0
        var openDepth = 0
        while (idx < input.length) {
            when {
                input.regionMatches(idx, openTok, 0, openTok.length, ignoreCase = true) -> {
                    out.append(openHtml)
                    openDepth++
                    idx += openTok.length
                }
                input.regionMatches(idx, closeTok, 0, closeTok.length, ignoreCase = true) -> {
                    if (openDepth > 0) {
                        out.append(closeHtml)
                        openDepth--
                    }
                    idx += closeTok.length
                }
                else -> {
                    out.append(input[idx])
                    idx++
                }
            }
        }
        repeat(openDepth) { out.append(closeHtml) }
        return out.toString()
    }

    private fun findBodyBounds(html: String): Pair<Int, Int>? {
        val openBody = Regex("<body(\\b[^>]*)>", RegexOption.IGNORE_CASE).find(html) ?: return null
        val closeBody = Regex("</body>", RegexOption.IGNORE_CASE).find(html, openBody.range.last + 1)
            ?: return (openBody.range.last + 1) to html.length
        return (openBody.range.last + 1) to closeBody.range.first
    }

    private fun findMatchingClosingTag(text: String, searchFrom: Int, tag: String): IntRange? {
        val pattern = Regex("<(/)?$tag(\\b[^>]*)>", RegexOption.IGNORE_CASE)
        var depth = 1
        var cursor = searchFrom
        while (cursor < text.length) {
            val m = pattern.find(text, cursor) ?: return null
            val isClosing = m.groupValues[1] == "/"
            val isSelfClosing = m.value.endsWith("/>")
            if (!isSelfClosing) {
                if (isClosing) {
                    depth--
                    if (depth == 0) return m.range
                } else {
                    depth++
                }
            }
            cursor = m.range.last + 1
        }
        return null
    }

    private fun applySpanReplacements(
        source: String,
        spans: List<Pair<IntRange, String>>
    ): String {
        if (spans.isEmpty()) return source
        val sorted = spans.sortedBy { it.first.first }
        val sb = StringBuilder(source.length)
        var cursor = 0
        for ((range, rep) in sorted) {
            if (range.first < cursor) continue
            sb.append(source, cursor, range.first)
            sb.append(rep)
            cursor = range.last + 1
        }
        if (cursor < source.length) {
            sb.append(source, cursor, source.length)
        }
        return sb.toString()
    }

    private fun isMeaningfulText(markerText: String): Boolean {
        val stripped = markerText
            .replace(Regex("\\[\\[/?(?:i|b|em|strong|br)\\]\\]", RegexOption.IGNORE_CASE), " ")
            .trim()
        if (stripped.isEmpty()) return false
        // Skip scene breaks like "* * *", "---", "•••"
        if (stripped.none { it.isLetterOrDigit() }) return false
        return stripped.any { it.isLetter() }
    }

    private fun countImages(html: String): Int {
        return Regex("<(img|svg)\\b", RegexOption.IGNORE_CASE).findAll(html).count()
    }

    private fun decodeBasicEntities(s: String): String {
        return s
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&#160;", " ")
    }

    private fun escapeXmlText(s: String): String {
        return buildString(s.length + 12) {
            for (ch in s) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    else -> append(ch)
                }
            }
        }
    }
}
