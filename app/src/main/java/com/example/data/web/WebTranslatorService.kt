package com.example.data.web

import com.example.data.model.DocumentTranslationProvider
import com.example.data.model.EditableTextChapter
import com.example.data.model.ExtractedNovelChapter
import com.example.data.system.DiagnosticSeverity
import com.example.data.system.KuroDiagnostics
import com.example.data.system.KuroErrorCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

data class TranslationProgress(
    val currentChapter: Int,
    val totalChapters: Int,
    val currentChunk: Int,
    val totalChunks: Int,
    val chapterTitle: String
)

data class GroupedBatchCheckpointUpdate(
    val batchIndex: Int,
    val totalBatches: Int,
    val translatedCountTotal: Int,
    val totalChapters: Int,
    val batchChapters: List<ExtractedNovelChapter>
)

data class TranslatorConfig(
    val provider: DocumentTranslationProvider = DocumentTranslationProvider.KURO_AUTO,
    val apiKey: String = "",
    val customBaseUrl: String = ""
)

object WebTranslatorService {

    private const val MAX_CHUNK_CHARS = 3600
    private const val IN_PAGE_CHUNK_CHARS = 1800
    private val inPageBatchSemaphore = Semaphore(2)

    suspend fun translateTextNodesBatch(
        items: List<Pair<Int, String>>,
        sourceLang: String = "auto",
        targetLang: String = "es"
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyMap()
        inPageBatchSemaphore.withPermit {
            translateNodesRecursive(items, sourceLang, targetLang)
        }
    }

    private suspend fun translateNodesRecursive(
        items: List<Pair<Int, String>>,
        sourceLang: String,
        targetLang: String
    ): Map<Int, String> {
        if (items.isEmpty()) return emptyMap()
        if (items.size == 1) {
            val (id, text) = items.first()
            val translated = runCatching {
                translateChunkWithFallback(text, sourceLang, targetLang)
            }.getOrDefault(text)
            return mapOf(id to translated)
        }

        val normalizedLines = items.map { (_, raw) ->
            raw.replace(Regex("[\\r\\n]+"), " ").trim().ifEmpty { raw }
        }
        val joined = normalizedLines.joinToString("\n")
        if (joined.length <= IN_PAGE_CHUNK_CHARS) {
            val translatedJoined = runCatching {
                translateChunkWithFallback(joined, sourceLang, targetLang)
            }.getOrNull()

            if (translatedJoined != null) {
                val lines = translatedJoined.split('\n')
                if (lines.size == items.size) {
                    val result = LinkedHashMap<Int, String>(items.size)
                    items.forEachIndexed { idx, (id, orig) ->
                        result[id] = lines[idx].trim().ifEmpty { orig }
                    }
                    return result
                }
            }
        }

        val mid = items.size / 2
        coroutineContext.ensureActive()
        val left = translateNodesRecursive(items.subList(0, mid), sourceLang, targetLang)
        coroutineContext.ensureActive()
        val right = translateNodesRecursive(items.subList(mid, items.size), sourceLang, targetLang)
        return left + right
    }

    suspend fun translateText(
        text: String,
        sourceLang: String = "auto",
        targetLang: String = "es",
        maxConcurrency: Int = 3,
        chunkChars: Int = MAX_CHUNK_CHARS,
        config: TranslatorConfig = TranslatorConfig(),
        onChunkProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext ""
        if (sourceLang != "auto" && sourceLang.equals(targetLang, ignoreCase = true)) {
            return@withContext text
        }

        val chunks = splitIntoChunks(trimmed, chunkChars.coerceIn(1200, 4200))
        if (chunks.size == 1) {
            coroutineContext.ensureActive()
            onChunkProgress(1, 1)
            return@withContext translateChunkWithFallback(chunks.first(), sourceLang, targetLang, config)
        }

        val sem = Semaphore(maxConcurrency.coerceIn(1, 5))
        var completedCount = 0
        val translatedChunks = coroutineScope {
            chunks.mapIndexed { idx, chunk ->
                async {
                    sem.withPermit {
                        coroutineContext.ensureActive()
                        val res = translateChunkWithFallback(chunk, sourceLang, targetLang, config)
                        completedCount++
                        onChunkProgress(completedCount.coerceAtMost(chunks.size), chunks.size)
                        idx to res
                    }
                }
            }.awaitAll()
        }.sortedBy { it.first }.joinToString("") { it.second }

        translatedChunks
    }

    /**
     * Unified grouped-document translator:
     * Merges consecutive chapters into delimited document batches (~3,600-4,100 chars),
     * verifies delimiter integrity and exact chapter alignment, and automatically isolates/splits
     * only mismatched batches. Persists progress per batch via [onBatchComplete].
     */
    suspend fun translateChaptersAsGroupedDocument(
        chapters: List<ExtractedNovelChapter>,
        sourceLang: String = "auto",
        targetLang: String = "es",
        batchCharLimit: Int = MAX_CHUNK_CHARS,
        maxConcurrency: Int = 2,
        config: TranslatorConfig = TranslatorConfig(),
        onProgress: (TranslationProgress) -> Unit = {},
        onBatchComplete: suspend (GroupedBatchCheckpointUpdate) -> Unit = {}
    ): List<ExtractedNovelChapter> = withContext(Dispatchers.IO) {
        if (chapters.isEmpty()) return@withContext emptyList()
        if (sourceLang != "auto" && sourceLang.equals(targetLang, ignoreCase = true)) {
            return@withContext chapters
        }

        val effectiveLimit = batchCharLimit.coerceIn(1800, 4200)
        val selectedIndexed = chapters.mapIndexedNotNull { idx, ch ->
            if (ch.selected) idx to ch else null
        }
        if (selectedIndexed.isEmpty()) return@withContext chapters

        data class PreparedChapter(
            val originalIndex: Int,
            val sourceChapter: ExtractedNovelChapter,
            val plainBody: String,
            val estimatedChars: Int
        )

        val prepared = selectedIndexed.map { (origIdx, ch) ->
            val plain = WebTextStorage.htmlToEditablePlainText(ch.htmlBody)
            val est = ch.title.length + plain.length + 72
            PreparedChapter(origIdx, ch, plain, est)
        }

        // Pack into grouped document batches
        val batches = mutableListOf<List<PreparedChapter>>()
        var currentBatch = mutableListOf<PreparedChapter>()
        var currentChars = 0
        for (item in prepared) {
            if (currentBatch.isNotEmpty() && currentChars + item.estimatedChars > effectiveLimit) {
                batches.add(currentBatch)
                currentBatch = mutableListOf()
                currentChars = 0
            }
            currentBatch.add(item)
            currentChars += item.estimatedChars
            if (item.estimatedChars >= effectiveLimit) {
                batches.add(currentBatch)
                currentBatch = mutableListOf()
                currentChars = 0
            }
        }
        if (currentBatch.isNotEmpty()) {
            batches.add(currentBatch)
        }

        val translatedByOrigIndex = HashMap<Int, ExtractedNovelChapter>(prepared.size)
        var cumulativeDone = 0

        suspend fun translateSinglePreparedChapter(
            prep: PreparedChapter,
            batchIdx: Int
        ): ExtractedNovelChapter {
            coroutineContext.ensureActive()
            val newTitle = if (prep.sourceChapter.title.isNotBlank()) {
                runCatching { translateChunkWithFallback(prep.sourceChapter.title, sourceLang, targetLang, config) }
                    .getOrDefault(prep.sourceChapter.title)
            } else prep.sourceChapter.title

            val newBodyPlain = translateText(
                text = prep.plainBody,
                sourceLang = sourceLang,
                targetLang = targetLang,
                maxConcurrency = maxConcurrency,
                chunkChars = effectiveLimit,
                config = config,
                onChunkProgress = { chunkDone, chunkTot ->
                    onProgress(
                        TranslationProgress(
                            currentChapter = (cumulativeDone + 1).coerceAtMost(prepared.size),
                            totalChapters = prepared.size,
                            currentChunk = chunkDone,
                            totalChunks = chunkTot,
                            chapterTitle = prep.sourceChapter.title
                        )
                    )
                }
            )
            val newHtml = WebTextStorage.plainTextToHtmlBody(newBodyPlain)
            val words = newBodyPlain.split(Regex("\\s+")).count { it.isNotBlank() }
            return prep.sourceChapter.copy(
                title = newTitle,
                htmlBody = newHtml,
                plainPreview = newBodyPlain.take(260),
                wordCount = words
            )
        }

        suspend fun translateSubGroup(
            group: List<PreparedChapter>,
            batchIdx: Int
        ): List<ExtractedNovelChapter> {
            coroutineContext.ensureActive()
            if (group.isEmpty()) return emptyList()
            if (group.size == 1) {
                return listOf(translateSinglePreparedChapter(group.first(), batchIdx))
            }

            // Build unified temporary grouped document with unique structural markers
            val groupedDoc = buildString {
                group.forEachIndexed { localIdx, prep ->
                    append("[[[KCH_${localIdx}_S]]]\n")
                    append("[[[KT_${localIdx}]]]\n")
                    append(prep.sourceChapter.title.ifBlank { "Capítulo ${prep.sourceChapter.chapterNumber}" }).append('\n')
                    append("[[[KB_${localIdx}]]]\n")
                    append(prep.plainBody).append('\n')
                    append("[[[KCH_${localIdx}_E]]]\n")
                }
            }

            val translatedGrouped = runCatching {
                translateChunkWithFallback(groupedDoc, sourceLang, targetLang, config)
            }.getOrNull()

            if (translatedGrouped != null) {
                val parsed = parseGroupedTranslatedDocument(translatedGrouped, group.size)
                if (parsed != null && parsed.size == group.size) {
                    return group.mapIndexed { localIdx, prep ->
                        val (tTitle, tBody) = parsed[localIdx]
                        val cleanBody = tBody.trim().ifBlank { prep.plainBody }
                        val cleanTitle = tTitle.trim().ifBlank { prep.sourceChapter.title }
                        val html = WebTextStorage.plainTextToHtmlBody(cleanBody)
                        val words = cleanBody.split(Regex("\\s+")).count { it.isNotBlank() }
                        prep.sourceChapter.copy(
                            title = cleanTitle,
                            htmlBody = html,
                            plainPreview = cleanBody.take(260),
                            wordCount = words
                        )
                    }
                }
            }

            // Verification failed or markers altered: log & bisect only this batch cleanly
            KuroDiagnostics.record(
                operation = "grouped_translate",
                stage = "REINTENTO_DIVIDIDO",
                message = "Lote ${batchIdx + 1} (${group.size} cap.) requirió subdivisión para preservar delimitadores.",
                severity = DiagnosticSeverity.WARN,
                category = KuroErrorCategory.TRANSLATION
            )
            val mid = group.size / 2
            coroutineContext.ensureActive()
            val left = translateSubGroup(group.subList(0, mid), batchIdx)
            coroutineContext.ensureActive()
            val right = translateSubGroup(group.subList(mid, group.size), batchIdx)
            return left + right
        }

        batches.forEachIndexed { bIdx, batch ->
            coroutineContext.ensureActive()
            onProgress(
                TranslationProgress(
                    currentChapter = (cumulativeDone + 1).coerceAtMost(prepared.size),
                    totalChapters = prepared.size,
                    currentChunk = bIdx + 1,
                    totalChunks = batches.size,
                    chapterTitle = if (batch.size == 1) {
                        batch.first().sourceChapter.title
                    } else {
                        "Lote ${bIdx + 1}/${batches.size} (${batch.size} cap. agrupados)"
                    }
                )
            )
            val batchTranslated = translateSubGroup(batch, bIdx)
            batch.forEachIndexed { localIdx, prep ->
                translatedByOrigIndex[prep.originalIndex] = batchTranslated[localIdx]
            }
            cumulativeDone += batch.size
            onBatchComplete(
                GroupedBatchCheckpointUpdate(
                    batchIndex = bIdx + 1,
                    totalBatches = batches.size,
                    translatedCountTotal = cumulativeDone,
                    totalChapters = prepared.size,
                    batchChapters = batchTranslated
                )
            )
        }

        chapters.mapIndexed { idx, orig ->
            translatedByOrigIndex[idx] ?: orig
        }
    }

    private fun parseGroupedTranslatedDocument(
        raw: String,
        expectedCount: Int
    ): List<Pair<String, String>>? {
        val out = ArrayList<Pair<String, String>>(expectedCount)
        for (i in 0 until expectedCount) {
            val startRegex = Regex("""\[\s*\[\s*\[\s*KCH_${i}_S\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)
            val titleRegex = Regex("""\[\s*\[\s*\[\s*KT_${i}\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)
            val bodyRegex = Regex("""\[\s*\[\s*\[\s*KB_${i}\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)
            val endRegex = Regex("""\[\s*\[\s*\[\s*KCH_${i}_E\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)

            val mStart = startRegex.find(raw) ?: return null
            val mTitle = titleRegex.find(raw, mStart.range.last + 1) ?: return null
            val mBody = bodyRegex.find(raw, mTitle.range.last + 1) ?: return null
            val mEnd = endRegex.find(raw, mBody.range.last + 1) ?: return null

            val titlePart = raw.substring(mTitle.range.last + 1, mBody.range.first).trim()
            val bodyPart = raw.substring(mBody.range.last + 1, mEnd.range.first).trim()
            if (bodyPart.isBlank()) return null
            out.add(titlePart to bodyPart)
        }
        return out
    }

    suspend fun translateEditableChapters(
        chapters: List<EditableTextChapter>,
        sourceLang: String = "auto",
        targetLang: String = "es",
        translateTitles: Boolean = true,
        onProgress: (TranslationProgress) -> Unit = {}
    ): List<EditableTextChapter> = withContext(Dispatchers.IO) {
        val asNovel = chapters.mapIndexed { idx, ch ->
            ExtractedNovelChapter(
                id = ch.id,
                chapterNumber = ch.chapterNumber.takeIf { it > 0 } ?: (idx + 1),
                title = ch.title,
                htmlBody = WebTextStorage.plainTextToHtmlBody(ch.bodyText),
                plainPreview = ch.bodyText.take(260),
                wordCount = ch.bodyText.split(Regex("\\s+")).count { it.isNotBlank() },
                selected = true
            )
        }
        val translated = translateChaptersAsGroupedDocument(
            chapters = asNovel,
            sourceLang = sourceLang,
            targetLang = targetLang,
            onProgress = onProgress
        )
        translated.mapIndexed { idx, tch ->
            val orig = chapters[idx]
            EditableTextChapter(
                id = orig.id,
                chapterNumber = orig.chapterNumber,
                title = if (translateTitles) tch.title else orig.title,
                bodyText = WebTextStorage.htmlToEditablePlainText(tch.htmlBody)
            )
        }
    }

    suspend fun translateNovelChapters(
        chapters: List<ExtractedNovelChapter>,
        sourceLang: String = "auto",
        targetLang: String = "es",
        onProgress: (TranslationProgress) -> Unit = {}
    ): List<ExtractedNovelChapter> = translateChaptersAsGroupedDocument(
        chapters = chapters,
        sourceLang = sourceLang,
        targetLang = targetLang,
        onProgress = onProgress
    )

    private class RateLimitedException(val retryAfterMs: Long, message: String) : IllegalStateException(message)

    private suspend fun translateChunkWithFallback(
        chunk: String,
        sourceLang: String,
        targetLang: String,
        config: TranslatorConfig = TranslatorConfig()
    ): String {
        if (chunk.isBlank()) return chunk
        coroutineContext.ensureActive()

        when (config.provider) {
            DocumentTranslationProvider.LIBRETRANSLATE -> {
                return callLibreTranslate(
                    text = chunk,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    baseUrl = config.customBaseUrl.ifBlank { "https://libretranslate.com" },
                    apiKey = config.apiKey
                )
            }
            DocumentTranslationProvider.DEEPL_API -> {
                if (config.apiKey.isBlank()) {
                    throw IllegalStateException("Falta la clave API de DeepL. Configúrala en Ajustes -> Traductor o en el modal de traducción.")
                }
                return callDeepLTranslate(
                    text = chunk,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    apiKey = config.apiKey
                )
            }
            DocumentTranslationProvider.GOOGLE_CLOUD -> {
                if (config.apiKey.isBlank()) {
                    throw IllegalStateException("Falta la clave API de Google Cloud Translation. Configúrala en Ajustes -> Traductor.")
                }
                return callGoogleCloudTranslateV2(
                    text = chunk,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    apiKey = config.apiKey
                )
            }
            DocumentTranslationProvider.KURO_AUTO -> Unit
        }

        val gtxResult = runCatching { callGoogleGtxTranslate(chunk, sourceLang, targetLang) }
        if (gtxResult.isSuccess && !gtxResult.getOrNull().isNullOrBlank()) {
            return gtxResult.getOrThrow()
        }

        val firstErr = gtxResult.exceptionOrNull()
        if (firstErr is RateLimitedException && firstErr.retryAfterMs > 0L) {
            delay(firstErr.retryAfterMs.coerceIn(500L, 6_000L))
        }
        coroutineContext.ensureActive()
        val retryGtx = runCatching { callGoogleGtxTranslate(chunk, sourceLang, targetLang) }
        if (retryGtx.isSuccess && !retryGtx.getOrNull().isNullOrBlank()) {
            return retryGtx.getOrThrow()
        }

        val effectiveSrc = if (sourceLang == "auto") {
            if (targetLang.equals("en", true)) "es" else "en"
        } else sourceLang
        coroutineContext.ensureActive()
        val myMemory = runCatching { callMyMemoryTranslate(chunk, effectiveSrc, targetLang) }
        if (myMemory.isSuccess && !myMemory.getOrNull().isNullOrBlank()) {
            return myMemory.getOrThrow()
        }

        throw firstErr
            ?: myMemory.exceptionOrNull()
            ?: IllegalStateException("El servicio de traducción no respondió. Intenta de nuevo en unos segundos.")
    }

    private fun normalizeIsoForLibre(lang: String): String {
        val clean = lang.trim().lowercase()
        if (clean == "auto" || clean.isBlank()) return "auto"
        return when (clean) {
            "zh-cn", "zh_cn" -> "zh"
            else -> clean.substringBefore('-')
        }
    }

    private fun normalizeIsoForDeepL(lang: String): String {
        val clean = lang.trim().uppercase()
        return when (clean) {
            "ZH-CN", "ZH" -> "ZH-HANS"
            "ZH-TW" -> "ZH-HANT"
            else -> clean.substringBefore('-')
        }
    }

    private fun callLibreTranslate(
        text: String,
        sourceLang: String,
        targetLang: String,
        baseUrl: String,
        apiKey: String
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/').ifBlank { "https://libretranslate.com" }
        val endpoint = URL("$cleanBase/translate")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 24_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "KuroLibrary/2.5")
        }
        return try {
            val payload = JSONObject().apply {
                put("q", text)
                put("source", normalizeIsoForLibre(sourceLang))
                put("target", normalizeIsoForLibre(targetLang))
                put("format", "text")
                if (apiKey.isNotBlank()) put("api_key", apiKey.trim())
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = runCatching { stream.bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault("")
            if (code !in 200..299) {
                val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                throw IllegalStateException(
                    errMsg.ifBlank { "LibreTranslate devolvió HTTP $code ($cleanBase)" }
                )
            }
            val translated = JSONObject(raw).optString("translatedText", "")
            if (translated.isBlank()) throw IllegalStateException("LibreTranslate devolvió una respuesta vacía.")
            translated
        } finally {
            conn.disconnect()
        }
    }

    private fun callDeepLTranslate(
        text: String,
        sourceLang: String,
        targetLang: String,
        apiKey: String
    ): String {
        val cleanKey = apiKey.trim()
        val host = if (cleanKey.endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        val endpoint = URL("$host/v2/translate")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 24_000
            setRequestProperty("Authorization", "DeepL-Auth-Key $cleanKey")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val payload = JSONObject().apply {
                put("text", JSONArray().put(text))
                put("target_lang", normalizeIsoForDeepL(targetLang))
                if (sourceLang != "auto" && sourceLang.isNotBlank()) {
                    put("source_lang", normalizeIsoForDeepL(sourceLang))
                }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = runCatching { stream.bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault("")
            if (code == 403) throw IllegalStateException("Clave API de DeepL inválida o no autorizada (HTTP 403).")
            if (code == 456) throw IllegalStateException("Cuota de DeepL agotada (HTTP 456).")
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(msg.ifBlank { "Error DeepL API (HTTP $code)" })
            }
            val arr = JSONObject(raw).optJSONArray("translations")
            val translated = arr?.optJSONObject(0)?.optString("text", "").orEmpty()
            if (translated.isBlank()) throw IllegalStateException("DeepL devolvió una traducción vacía.")
            translated
        } finally {
            conn.disconnect()
        }
    }

    private fun callGoogleCloudTranslateV2(
        text: String,
        sourceLang: String,
        targetLang: String,
        apiKey: String
    ): String {
        val cleanKey = URLEncoder.encode(apiKey.trim(), "UTF-8")
        val endpoint = URL("https://translation.googleapis.com/language/translate/v2?key=$cleanKey")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 24_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val payload = JSONObject().apply {
                put("q", text)
                put("target", targetLang.ifBlank { "es" })
                if (sourceLang != "auto" && sourceLang.isNotBlank()) {
                    put("source", sourceLang)
                }
                put("format", "text")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = runCatching { stream.bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrDefault("")
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(msg.ifBlank { "Google Cloud Translation devolvió HTTP $code" })
            }
            val data = JSONObject(raw).optJSONObject("data")
            val arr = data?.optJSONArray("translations")
            val translated = arr?.optJSONObject(0)?.optString("translatedText", "").orEmpty()
            if (translated.isBlank()) throw IllegalStateException("Google Cloud Translation devolvió texto vacío.")
            translated
        } finally {
            conn.disconnect()
        }
    }

    private fun callGoogleGtxTranslate(text: String, sourceLang: String, targetLang: String): String {
        val sl = URLEncoder.encode(sourceLang.ifBlank { "auto" }, "UTF-8")
        val tl = URLEncoder.encode(targetLang.ifBlank { "es" }, "UTF-8")
        val endpoint = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 16_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) KuroLibrary/2.5")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        return try {
            val body = "q=${URLEncoder.encode(text, "UTF-8")}"
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            if (code == 429 || code == 503) {
                val retryAfterSec = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull() ?: 2L
                throw RateLimitedException(retryAfterSec * 1000L, "Límite temporal del servidor traductor (HTTP $code).")
            }
            if (code !in 200..299) {
                throw IllegalStateException("Error del traductor (HTTP $code).")
            }
            val response = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONArray(response)
            val segments = root.optJSONArray(0)
                ?: throw IllegalStateException("Respuesta de traducción inesperada.")
            buildString {
                for (i in 0 until segments.length()) {
                    val seg = segments.optJSONArray(i) ?: continue
                    val part = seg.optString(0, "")
                    append(part)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun callMyMemoryTranslate(text: String, sourceLang: String, targetLang: String): String {
        val subChunks = splitIntoChunks(text, 460)
        val out = StringBuilder()
        for (sub in subChunks) {
            val q = URLEncoder.encode(sub, "UTF-8")
            val pair = URLEncoder.encode("${sourceLang}|${targetLang}", "UTF-8")
            val url = URL("https://api.mymemory.translated.net/get?q=$q&langpair=$pair")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "KuroLibrary/2.5")
            }
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("MyMemory HTTP ${conn.responseCode}")
                }
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(raw)
                val translated = json.optJSONObject("responseData")?.optString("translatedText", "")
                if (translated.isNullOrBlank()) {
                    throw IllegalStateException("MyMemory devolvió texto vacío")
                }
                out.append(translated)
            } finally {
                conn.disconnect()
            }
        }
        return out.toString()
    }

    internal fun splitIntoChunks(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val chunks = mutableListOf<String>()
        val paragraphs = text.split("\n")
        val current = StringBuilder()

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                chunks.add(current.toString())
                current.clear()
            }
        }

        for (i in paragraphs.indices) {
            val line = paragraphs[i]
            val lineWithNewline = if (i < paragraphs.lastIndex) "$line\n" else line
            if (current.length + lineWithNewline.length <= maxChars) {
                current.append(lineWithNewline)
            } else if (lineWithNewline.length <= maxChars) {
                flushCurrent()
                current.append(lineWithNewline)
            } else {
                flushCurrent()
                var start = 0
                while (start < lineWithNewline.length) {
                    val end = (start + maxChars).coerceAtMost(lineWithNewline.length)
                    var splitAt = end
                    if (end < lineWithNewline.length) {
                        val lastPeriod = lineWithNewline.lastIndexOf('.', end - 1)
                        val lastSpace = lineWithNewline.lastIndexOf(' ', end - 1)
                        splitAt = when {
                            lastPeriod > start + (maxChars / 2) -> lastPeriod + 1
                            lastSpace > start + (maxChars / 3) -> lastSpace + 1
                            else -> end
                        }
                    }
                    chunks.add(lineWithNewline.substring(start, splitAt))
                    start = splitAt
                }
            }
        }
        flushCurrent()
        return chunks.filter { it.isNotEmpty() }
    }
}
