package com.example.data.web

import com.example.data.model.EditableTextChapter
import com.example.data.model.ExtractedNovelChapter
import kotlinx.coroutines.Dispatchers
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

object WebTranslatorService {

    private const val MAX_CHUNK_CHARS = 1450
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
        if (joined.length <= MAX_CHUNK_CHARS) {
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
        val left = translateNodesRecursive(items.subList(0, mid), sourceLang, targetLang)
        delay(120L)
        val right = translateNodesRecursive(items.subList(mid, items.size), sourceLang, targetLang)
        return left + right
    }

    suspend fun translateText(
        text: String,
        sourceLang: String = "auto",
        targetLang: String = "es",
        onChunkProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): String = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext ""
        if (sourceLang != "auto" && sourceLang.equals(targetLang, ignoreCase = true)) {
            return@withContext text
        }

        val chunks = splitIntoChunks(trimmed, MAX_CHUNK_CHARS)
        val result = StringBuilder()

        chunks.forEachIndexed { idx, chunk ->
            coroutineContext.ensureActive()
            onChunkProgress(idx + 1, chunks.size)

            val translated = translateChunkWithFallback(chunk, sourceLang, targetLang)
            result.append(translated)

            if (idx < chunks.lastIndex) {
                delay(180L)
            }
        }
        result.toString()
    }

    suspend fun translateEditableChapters(
        chapters: List<EditableTextChapter>,
        sourceLang: String = "auto",
        targetLang: String = "es",
        translateTitles: Boolean = true,
        onProgress: (TranslationProgress) -> Unit = {}
    ): List<EditableTextChapter> = withContext(Dispatchers.IO) {
        val out = mutableListOf<EditableTextChapter>()
        chapters.forEachIndexed { chIdx, ch ->
            coroutineContext.ensureActive()
            val newTitle = if (translateTitles && ch.title.isNotBlank()) {
                runCatching { translateChunkWithFallback(ch.title, sourceLang, targetLang) }
                    .getOrDefault(ch.title)
            } else {
                ch.title
            }
            val newBody = translateText(
                text = ch.bodyText,
                sourceLang = sourceLang,
                targetLang = targetLang,
                onChunkProgress = { chunkDone, chunkTot ->
                    onProgress(
                        TranslationProgress(
                            currentChapter = chIdx + 1,
                            totalChapters = chapters.size,
                            currentChunk = chunkDone,
                            totalChunks = chunkTot,
                            chapterTitle = ch.title
                        )
                    )
                }
            )
            out.add(ch.copy(title = newTitle, bodyText = newBody))
            if (chIdx < chapters.lastIndex) {
                delay(240L)
            }
        }
        out
    }

    suspend fun translateNovelChapters(
        chapters: List<ExtractedNovelChapter>,
        sourceLang: String = "auto",
        targetLang: String = "es",
        onProgress: (TranslationProgress) -> Unit = {}
    ): List<ExtractedNovelChapter> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ExtractedNovelChapter>()
        chapters.forEachIndexed { idx, ch ->
            coroutineContext.ensureActive()
            if (!ch.selected) {
                out.add(ch)
                return@forEachIndexed
            }
            val plain = WebTextStorage.htmlToEditablePlainText(ch.htmlBody)
            val newTitle = if (ch.title.isNotBlank()) {
                runCatching { translateChunkWithFallback(ch.title, sourceLang, targetLang) }
                    .getOrDefault(ch.title)
            } else ch.title
            val translatedPlain = translateText(
                text = plain,
                sourceLang = sourceLang,
                targetLang = targetLang,
                onChunkProgress = { chunkDone, chunkTot ->
                    onProgress(
                        TranslationProgress(
                            currentChapter = idx + 1,
                            totalChapters = chapters.size,
                            currentChunk = chunkDone,
                            totalChunks = chunkTot,
                            chapterTitle = ch.title
                        )
                    )
                }
            )
            val newHtml = WebTextStorage.plainTextToHtmlBody(translatedPlain)
            val words = translatedPlain.split(Regex("\\s+")).count { it.isNotBlank() }
            out.add(
                ch.copy(
                    title = newTitle,
                    htmlBody = newHtml,
                    plainPreview = translatedPlain.take(260),
                    wordCount = words
                )
            )
            if (idx < chapters.lastIndex) delay(240L)
        }
        out
    }

    private suspend fun translateChunkWithFallback(
        chunk: String,
        sourceLang: String,
        targetLang: String
    ): String {
        if (chunk.isBlank()) return chunk
        val gtxResult = runCatching { callGoogleGtxTranslate(chunk, sourceLang, targetLang) }
        if (gtxResult.isSuccess && !gtxResult.getOrNull().isNullOrBlank()) {
            return gtxResult.getOrThrow()
        }

        // Brief backoff retry on GTX before falling back to MyMemory
        delay(500L)
        val retryGtx = runCatching { callGoogleGtxTranslate(chunk, sourceLang, targetLang) }
        if (retryGtx.isSuccess && !retryGtx.getOrNull().isNullOrBlank()) {
            return retryGtx.getOrThrow()
        }

        // Secondary fallback: MyMemory (requires explicit source lang; default to 'en' when source is 'auto' and target != 'en')
        val effectiveSrc = if (sourceLang == "auto") {
            if (targetLang.equals("en", true)) "es" else "en"
        } else sourceLang
        val myMemory = runCatching { callMyMemoryTranslate(chunk, effectiveSrc, targetLang) }
        if (myMemory.isSuccess && !myMemory.getOrNull().isNullOrBlank()) {
            return myMemory.getOrThrow()
        }

        throw gtxResult.exceptionOrNull()
            ?: myMemory.exceptionOrNull()
            ?: IllegalStateException("El servicio de traducción no respondió. Intenta de nuevo en unos segundos.")
    }

    private fun callGoogleGtxTranslate(text: String, sourceLang: String, targetLang: String): String {
        val sl = URLEncoder.encode(sourceLang.ifBlank { "auto" }, "UTF-8")
        val tl = URLEncoder.encode(targetLang.ifBlank { "es" }, "UTF-8")
        val endpoint = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 15_000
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
            if (code == 429) {
                throw IllegalStateException("Límite temporal del traductor alcanzado (HTTP 429).")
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
        // MyMemory caps GET query around 500 chars reliably, so sub-chunk if needed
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
                // Split very long paragraph by sentences or spaces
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
