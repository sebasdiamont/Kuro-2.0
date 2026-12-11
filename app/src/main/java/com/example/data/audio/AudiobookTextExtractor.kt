package com.example.data.audio

import android.content.Context
import android.net.Uri
import android.text.Html
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import java.util.zip.ZipFile

data class AudiobookChapterText(
    val chapterIndex: Int,
    val title: String,
    val paragraphs: List<String>
)

data class AudiobookExtractionResult(
    val bookTitle: String,
    val chapters: List<AudiobookChapterText>,
    val isScannedImageOnlyPdf: Boolean = false,
    val warningMessage: String? = null
)

object AudiobookTextExtractor {

    suspend fun extractForMangaItem(context: Context, item: MangaItem): AudiobookExtractionResult = withContext(Dispatchers.IO) {
        when (item.format) {
            SupportedFormat.EPUB -> extractFromEpub(context, item)
            SupportedFormat.PDF -> extractFromPdf(context, item)
            else -> AudiobookExtractionResult(
                bookTitle = item.title,
                chapters = emptyList(),
                warningMessage = "Los audiolibros están disponibles para libros EPUB y documentos PDF con texto seleccionable."
            )
        }
    }

    private suspend fun extractFromEpub(context: Context, item: MangaItem): AudiobookExtractionResult {
        val session = runCatching { FileParserService.openEpubSession(context, item) }.getOrNull()
        val chaptersOut = mutableListOf<AudiobookChapterText>()
        if (session != null && session.chapters.isNotEmpty()) {
            session.chapters.forEachIndexed { idx, ch ->
                val rawHtml = runCatching { File(ch.filePath).readText() }.getOrNull().orEmpty()
                val paras = htmlToCleanParagraphs(rawHtml)
                if (paras.isNotEmpty()) {
                    chaptersOut.add(
                        AudiobookChapterText(
                            chapterIndex = idx,
                            title = ch.title.ifBlank { "Capítulo ${idx + 1}" },
                            paragraphs = paras
                        )
                    )
                }
            }
        }
        return AudiobookExtractionResult(
            bookTitle = item.title,
            chapters = chaptersOut,
            warningMessage = if (chaptersOut.isEmpty()) "No se encontró texto legible en este EPUB." else null
        )
    }

    /**
     * Lightweight pure-Kotlin PDF text stream extractor supporting plain & FlateDecode content streams.
     * Detects scanned image-only PDFs cleanly without inventing text.
     */
    private fun extractFromPdf(context: Context, item: MangaItem): AudiobookExtractionResult {
        val bytes = runCatching {
            when {
                !item.internalFilePath.isNullOrBlank() -> File(item.internalFilePath).readBytes()
                !item.fileUri.isNullOrBlank() -> context.contentResolver.openInputStream(Uri.parse(item.fileUri))?.use { it.readBytes() }
                else -> null
            }
        }.getOrNull() ?: return AudiobookExtractionResult(
            bookTitle = item.title,
            chapters = emptyList(),
            warningMessage = "No se pudo leer el archivo PDF."
        )

        val pdfText = String(bytes, Charsets.ISO_8859_1)
        val collectedChunks = mutableListOf<String>()

        // Locate stream ... endstream blocks and decompress FlateDecode streams if compressed
        val streamRegex = Regex("""<<(.*?)>>\s*stream\r?\n(.*?)\r?\nendstream""", setOf(RegexOption.DOT_MATCHES_ALL))
        streamRegex.findAll(pdfText).forEach { match ->
            val dict = match.groupValues[1]
            val rawStreamBytes = match.groupValues[2].toByteArray(Charsets.ISO_8859_1)
            val contentBytes = if (dict.contains("/FlateDecode", ignoreCase = true)) {
                inflateSafely(rawStreamBytes) ?: return@forEach
            } else {
                rawStreamBytes
            }
            val streamStr = String(contentBytes, Charsets.ISO_8859_1)
            if (streamStr.contains("BT") && (streamStr.contains("Tj") || streamStr.contains("TJ"))) {
                val extracted = extractTextOperatorsFromStream(streamStr)
                if (extracted.isNotBlank()) {
                    collectedChunks.add(extracted)
                }
            }
        }

        val combined = collectedChunks.joinToString("\n\n").trim()
        val paragraphs = combined.split(Regex("\\n\\s*\\n+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 3 && it.any { c -> c.isLetterOrDigit() } }

        if (paragraphs.isEmpty()) {
            return AudiobookExtractionResult(
                bookTitle = item.title,
                chapters = emptyList(),
                isScannedImageOnlyPdf = true,
                warningMessage = "Este PDF parece ser un documento escaneado (solo imágenes) o usa cifrado de fuentes sin texto seleccionable."
            )
        }

        // Group into manageable ~25-paragraph sections for navigation
        val chapters = paragraphs.chunked(25).mapIndexed { idx, chunk ->
            AudiobookChapterText(
                chapterIndex = idx,
                title = "Sección ${idx + 1}",
                paragraphs = chunk
            )
        }
        return AudiobookExtractionResult(bookTitle = item.title, chapters = chapters)
    }

    private fun inflateSafely(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var guard = 0
                while (!inflater.finished() && guard < 1000) {
                    val count = inflater.inflate(buf)
                    if (count <= 0) break
                    out.write(buf, 0, count)
                    guard++
                }
                out.toByteArray()
            } finally {
                inflater.end()
            }
        }.getOrNull()
    }

    private fun extractTextOperatorsFromStream(stream: String): String {
        val sb = StringBuilder()
        // Extract parenthesized PDF literals before Tj/TJ and array literals before TJ
        val tjRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj|\[(.*?)\]\s*TJ""", setOf(RegexOption.DOT_MATCHES_ALL))
        tjRegex.findAll(stream).forEach { m ->
            val single = m.groupValues[1]
            val array = m.groupValues[2]
            if (single.isNotEmpty()) {
                sb.append(unescapePdfLiteral(single)).append(' ')
            } else if (array.isNotEmpty()) {
                Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)""").findAll(array).forEach { inner ->
                    sb.append(unescapePdfLiteral(inner.groupValues[1]))
                }
                sb.append(' ')
            }
            if (m.value.contains("Td") || m.value.contains("TD") || m.value.contains("T*")) {
                sb.append('\n')
            }
        }
        return sb.toString()
    }

    private fun unescapePdfLiteral(raw: String): String {
        return raw
            .replace("\\n", "\n")
            .replace("\\r", "")
            .replace("\\t", " ")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
    }

    fun htmlToCleanParagraphs(html: String): List<String> {
        val cleaned = html
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(p|div|h1|h2|h3|h4|li|blockquote)>""", RegexOption.IGNORE_CASE), "\n\n")
        val plain = Html.fromHtml(cleaned, Html.FROM_HTML_MODE_LEGACY).toString()
        return plain.split(Regex("\\n\\s*\\n+"))
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
    }
}
