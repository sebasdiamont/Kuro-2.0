package com.example.data.web

import android.content.Context
import android.text.Html
import com.example.data.model.EditableTextChapter
import com.example.data.model.EditableWebBookPayload
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.system.AdaptiveResourceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

object WebTextStorage {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private fun storageDir(context: Context): File =
        File(context.filesDir, "kuro_web_texts").apply { mkdirs() }

    private fun payloadFile(context: Context, mangaId: String): File =
        File(storageDir(context), "${mangaId}.json")

    suspend fun saveEditablePayload(context: Context, payload: EditableWebBookPayload) = withContext(Dispatchers.IO) {
        val id = payload.mangaId?.takeIf { it.isNotBlank() } ?: return@withContext
        val updated = payload.copy(updatedAt = System.currentTimeMillis())
        AdaptiveResourceManager.writeAtomicText(payloadFile(context, id), json.encodeToString(updated))
    }

    suspend fun deleteEditablePayload(context: Context, mangaId: String) = withContext(Dispatchers.IO) {
        runCatching { payloadFile(context, mangaId).delete() }
    }

    suspend fun loadEditableBookForManga(
        context: Context,
        manga: MangaItem
    ): EditableWebBookPayload? = withContext(Dispatchers.IO) {
        val file = payloadFile(context, manga.id)
        if (file.exists() && file.isFile) {
            runCatching {
                val parsed = json.decodeFromString<EditableWebBookPayload>(file.readText(Charsets.UTF_8))
                if (parsed.chapters.isNotEmpty()) return@withContext parsed
            }
        }

        if (!manga.format.isBookFormat) return@withContext null

        // Fallback: extract chapters from the EPUB archive directly so any EPUB can be edited offline
        runCatching {
            val session = FileParserService.openEpubSession(context, manga)
            val editableChapters = session.chapters.mapIndexed { idx, ch ->
                val rawXhtml = runCatching { File(ch.filePath).readText(Charsets.UTF_8) }.getOrDefault("")
                val plain = htmlToEditablePlainText(rawXhtml)
                EditableTextChapter(
                    id = "ed_ch_${idx + 1}_${System.currentTimeMillis()}",
                    chapterNumber = idx + 1,
                    title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                    bodyText = plain
                )
            }.filter { it.bodyText.isNotBlank() || it.title.isNotBlank() }

            if (editableChapters.isEmpty()) return@withContext null

            EditableWebBookPayload(
                mangaId = manga.id,
                title = manga.title,
                author = manga.author,
                summary = manga.description,
                sourceUrl = "",
                seriesId = manga.seriesId,
                chapters = editableChapters
            )
        }.getOrNull()
    }

    fun htmlToEditablePlainText(htmlOrXhtml: String): String {
        if (htmlOrXhtml.isBlank()) return ""
        var cleaned = htmlOrXhtml
            .replace(Regex("<head[^>]*>.*?</head>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<h1[^>]*class=[\"']chapter-title[\"'][^>]*>.*?</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
        cleaned = cleaned
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</div>|</h[1-6]>|</blockquote>|</li>", RegexOption.IGNORE_CASE), "\n\n")

        val spanned = runCatching {
            Html.fromHtml(cleaned, Html.FROM_HTML_MODE_LEGACY).toString()
        }.getOrElse {
            cleaned
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&#160;", " ")
        }
        return spanned
            .replace('\u00A0', ' ')
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    fun plainTextToHtmlBody(plainText: String): String {
        val paragraphs = plainText
            .replace("\r\n", "\n")
            .split(Regex("\\n\\s*\\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (paragraphs.isEmpty()) {
            val singleLines = plainText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            return singleLines.joinToString("\n") { "<p>${escapeHtml(it)}</p>" }
        }
        return paragraphs.joinToString("\n") { para ->
            val safe = escapeHtml(para).replace("\n", "<br/>")
            "<p>$safe</p>"
        }
    }

    fun toExtractedChapters(editable: List<EditableTextChapter>): List<ExtractedNovelChapter> {
        return editable.mapIndexedNotNull { idx, ch ->
            val cleanBody = ch.bodyText.trim()
            if (cleanBody.isBlank()) return@mapIndexedNotNull null
            val html = plainTextToHtmlBody(cleanBody)
            val words = cleanBody.split(Regex("\\s+")).count { it.isNotBlank() }
            ExtractedNovelChapter(
                id = ch.id,
                chapterNumber = idx + 1,
                title = ch.title.trim().ifBlank { "Capítulo ${idx + 1}" },
                htmlBody = html,
                plainPreview = cleanBody.take(260),
                wordCount = words,
                selected = true
            )
        }
    }

    fun fromExtractedChapters(chapters: List<ExtractedNovelChapter>): List<EditableTextChapter> {
        return chapters.mapIndexed { idx, ch ->
            val plain = if (ch.htmlBody.contains('<')) htmlToEditablePlainText(ch.htmlBody) else ch.htmlBody
            EditableTextChapter(
                id = ch.id,
                chapterNumber = idx + 1,
                title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                bodyText = plain
            )
        }
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
