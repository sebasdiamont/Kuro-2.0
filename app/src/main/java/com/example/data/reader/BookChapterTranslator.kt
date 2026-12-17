package com.example.data.reader

import com.example.data.model.TranslationProviderProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.BreakIterator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
    val stageLabel: String
)

data class BookChapterTranslationOutcome(
    val translatedHtml: String,
    val translatedSegmentsCount: Int,
    val totalSegmentsCount: Int,
    val detectedOrUsedModel: String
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

    private const val MAX_CHUNK_CHARS = 2800
    private const val MAX_SEGMENTS_PER_CHUNK = 14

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
        val safeMaxChars = maxChunkChars.coerceIn(700, 12_000)
        val safeMaxSegs = maxSegmentsPerChunk.coerceIn(2, 50)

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
        val parsed = extractTranslatableBlocks(chapterHtml)
        if (parsed.blocks.isEmpty()) {
            return Result.failure(IllegalStateException("Este capítulo no contiene párrafos de texto traducible."))
        }

        val chunks = buildTranslationChunks(parsed.blocks)
        val totalSegments = parsed.blocks.size
        val translatedMap = LinkedHashMap<String, String>(totalSegments * 2)
        var doneCount = 0

        onProgress(
            ChapterTranslationProgressInfo(
                completedSegments = 0,
                totalSegments = totalSegments,
                stageLabel = "Preparando ${parsed.blocks.size} párrafos y encabezados..."
            )
        )

        for ((chunkIdx, chunk) in chunks.withIndex()) {
            onProgress(
                ChapterTranslationProgressInfo(
                    completedSegments = doneCount,
                    totalSegments = totalSegments,
                    stageLabel = "Traduciendo bloque ${chunkIdx + 1} de ${chunks.size}..."
                )
            )
            val result = GeminiTranslationClient.translateBookSegments(
                apiKey = apiKey,
                modelId = modelId,
                sourceLang = sourceLang,
                targetLang = targetLang,
                segments = chunk,
                chapterTitle = chapterTitle
            )
            val chunkTranslations = result.getOrElse { err ->
                return Result.failure(err)
            }
            for (seg in chunk) {
                val tx = chunkTranslations[seg.id]
                if (!tx.isNullOrBlank()) {
                    translatedMap[seg.id] = tx
                }
            }
            val completedBlocks = countCompletedBlocks(parsed.blocks, translatedMap)
            doneCount = completedBlocks
            onProgress(
                ChapterTranslationProgressInfo(
                    completedSegments = doneCount,
                    totalSegments = totalSegments,
                    stageLabel = "Traducidos $doneCount de $totalSegments elementos..."
                )
            )
        }

        onProgress(
            ChapterTranslationProgressInfo(
                completedSegments = totalSegments,
                totalSegments = totalSegments,
                stageLabel = "Reconstruyendo estructura XHTML..."
            )
        )

        val rebuilt = reconstructTranslatedHtml(parsed, translatedMap)
        val validation = validateTranslatedXhtml(rebuilt, parsed.originalImageCount)
        if (!validation.isValid) {
            return Result.failure(
                IllegalStateException(validation.reason ?: "El XHTML traducido no superó la validación estructural.")
            )
        }

        return Result.success(
            BookChapterTranslationOutcome(
                translatedHtml = rebuilt,
                translatedSegmentsCount = translatedMap.size.coerceAtMost(totalSegments),
                totalSegmentsCount = totalSegments,
                detectedOrUsedModel = modelId
            )
        )
    }

    /**
     * Multi-provider concurrent chapter translator with bounded worker pool and per-chunk
     * error isolation so individual chunk failures never discard already translated chunks.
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
        onProgress: (ChapterTranslationProgressInfo) -> Unit
    ): Result<BookChapterTranslationRun> {
        val parsed = existingPartialState?.parsed ?: extractTranslatableBlocks(chapterHtml)
        if (parsed.blocks.isEmpty()) {
            return Result.failure(IllegalStateException("Este capítulo no contiene párrafos de texto traducible."))
        }

        val initialChunks: List<BookChunkWorkItem> = if (existingPartialState != null) {
            existingPartialState.chunks
        } else {
            val maxChars = UnifiedTranslationClient.recommendedBookChunkMaxChars(profile)
            val maxSegs = UnifiedTranslationClient.recommendedBookSegmentsPerChunk(profile)
            buildTranslationChunks(parsed.blocks, maxChars, maxSegs).mapIndexed { idx, segs ->
                BookChunkWorkItem(chunkIndex = idx, segments = segs, status = BookChunkStatus.PENDING)
            }
        }

        val totalSegments = parsed.blocks.size
        val chunkStates = ConcurrentHashMap<Int, BookChunkWorkItem>()
        initialChunks.forEach { chunkStates[it.chunkIndex] = it }

        val toProcess = initialChunks.filter { it.status != BookChunkStatus.DONE }
        val maxWorkers = UnifiedTranslationClient.recommendedMaxConcurrency(profile, isLowRamDevice)
        val controller = AdaptiveConcurrencyController(
            maxUpperBound = maxWorkers,
            initialWorkers = maxWorkers
        )
        val semaphore = Semaphore(maxWorkers.coerceIn(1, 6))
        val completedChunkCounter = AtomicInteger(initialChunks.count { it.status == BookChunkStatus.DONE })
        val effectiveModel = UnifiedTranslationClient.effectiveModelId(profile, modelOverride)
            .ifBlank { profile.name }

        val alreadyCompletedMap = mergeCompletedChunkMaps(chunkStates.values)
        val initialDoneSegments = countCompletedBlocks(parsed.blocks, alreadyCompletedMap)
        onProgress(
            ChapterTranslationProgressInfo(
                completedSegments = initialDoneSegments,
                totalSegments = totalSegments,
                stageLabel = if (existingPartialState != null) {
                    "Reintentando ${toProcess.size} bloque(s) pendientes con ${profile.name}..."
                } else {
                    "Preparando ${parsed.blocks.size} párrafos en ${initialChunks.size} bloques (${profile.name})..."
                }
            )
        )

        if (toProcess.isNotEmpty()) {
            coroutineScope {
                toProcess.map { workItem ->
                    async {
                        semaphore.withPermit {
                            controller.awaitCooldownIfNeeded()
                            val chunkAccumulatedMap = LinkedHashMap<String, String>(workItem.translatedMap)
                            var resultMap: Map<String, String>? = null
                            var lastErr: Throwable? = null

                            for (attempt in 0..1) {
                                if (attempt > 0) {
                                    controller.awaitCooldownIfNeeded()
                                }
                                val pendingSegments = workItem.segments.filterNot { chunkAccumulatedMap.containsKey(it.id) }
                                if (pendingSegments.isEmpty()) {
                                    resultMap = chunkAccumulatedMap
                                    lastErr = null
                                    break
                                }
                                val t0 = System.currentTimeMillis()
                                val res = UnifiedTranslationClient.translateBookSegments(
                                    profile = profile,
                                    apiKey = apiKey,
                                    modelOverride = modelOverride,
                                    sourceLang = sourceLang,
                                    targetLang = targetLang,
                                    segments = pendingSegments,
                                    chapterTitle = chapterTitle
                                )
                                val elapsed = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
                                if (res.isSuccess) {
                                    controller.recordSuccess(elapsed)
                                    chunkAccumulatedMap.putAll(res.getOrNull().orEmpty())
                                    resultMap = chunkAccumulatedMap
                                    lastErr = null
                                    break
                                } else {
                                    val err = res.exceptionOrNull()!!
                                    if (err is CancellationException) throw err
                                    (err as? PartialTranslationException)?.partialTranslations?.let { partial ->
                                        partial.forEach { (id, txt) ->
                                            if (txt.isNotBlank()) chunkAccumulatedMap[id] = txt
                                        }
                                    }
                                    lastErr = err
                                    controller.recordFailure(err)
                                    val txErr = err as? TranslationFailureException
                                    if (txErr == null || !txErr.retryable || attempt >= 1) {
                                        break
                                    }
                                }
                            }

                            if (resultMap != null) {
                                val resolvedMap = LinkedHashMap<String, String>(workItem.segments.size)
                                for (seg in workItem.segments) {
                                    val tx = resultMap[seg.id]
                                    if (!tx.isNullOrBlank()) {
                                        resolvedMap[seg.id] = tx
                                    }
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

                            val doneChunks = completedChunkCounter.incrementAndGet()
                            val currentMerged = mergeCompletedChunkMaps(chunkStates.values)
                            val doneSegs = countCompletedBlocks(parsed.blocks, currentMerged)
                            onProgress(
                                ChapterTranslationProgressInfo(
                                    completedSegments = doneSegs,
                                    totalSegments = totalSegments,
                                    stageLabel = "Bloques procesados: $doneChunks/${initialChunks.size} · ${profile.name}"
                                )
                            )
                        }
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
                    summaryError = "${failedList.size} de ${orderedChunks.size} bloque(s) fallaron ($firstMsg). El avance ya traducido se conserva para reintentar."
                )
            )
        }

        onProgress(
            ChapterTranslationProgressInfo(
                completedSegments = totalSegments,
                totalSegments = totalSegments,
                stageLabel = "Reconstruyendo estructura XHTML..."
            )
        )

        return finalizePartialTranslation(partialState).map { BookChapterTranslationRun.Completed(it) }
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
        val completedBlocks = countCompletedBlocks(partialState.parsed.blocks, merged)
        return Result.success(
            BookChapterTranslationOutcome(
                translatedHtml = rebuilt,
                translatedSegmentsCount = completedBlocks,
                totalSegmentsCount = partialState.parsed.blocks.size,
                detectedOrUsedModel = partialState.effectiveModel
            )
        )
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

    private fun countCompletedBlocks(
        blocks: List<ExtractedBookBlock>,
        translatedMap: Map<String, String>
    ): Int {
        return blocks.count { block ->
            translatedMap.containsKey(block.id) ||
                translatedMap.keys.any { k -> k.startsWith("${block.id}__part_") }
        }
    }

    fun reconstructTranslatedHtml(
        parsed: ParsedChapterDocument,
        translations: Map<String, String>
    ): String {
        var result = parsed.templateHtml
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

            val replacementHtml = if (!assembled.isNullOrBlank()) {
                markersToSafeHtml(assembled)
            } else {
                block.originalInnerHtml
            }
            result = result.replace(block.placeholder, replacementHtml)
        }
        return result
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
