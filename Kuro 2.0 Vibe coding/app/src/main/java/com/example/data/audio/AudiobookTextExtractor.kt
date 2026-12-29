package com.example.data.audio

import android.content.Context
import android.net.Uri
import android.text.Html
import com.example.data.model.MangaItem
import com.example.data.model.SupportedFormat
import com.example.data.parser.FileParserService
import com.example.data.parser.UniversalFormatHelper
import com.example.data.web.DocxConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.Inflater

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
        when {
            item.format == SupportedFormat.PDF -> extractFromPdf(context, item)
            item.format.isBookFormat -> extractFromEpub(context, item)
            else -> AudiobookExtractionResult(
                bookTitle = item.title,
                chapters = emptyList(),
                warningMessage = "La extracción de texto está disponible para libros (EPUB, DOCX, DOC, ODT, FB2, HTML, TXT, MD, RTF) y PDF con texto seleccionable."
            )
        }
    }

    suspend fun extractFromLocalFile(
        file: File,
        format: SupportedFormat,
        fallbackTitle: String
    ): AudiobookExtractionResult = withContext(Dispatchers.IO) {
        when {
            format == SupportedFormat.EPUB -> runCatching {
                val pkg = DocxConverter.extractPackageFromEpubFile(file)
                val chapters = pkg.chapters.mapIndexedNotNull { idx, ch ->
                    val paras = htmlToCleanParagraphs(ch.htmlBody)
                    if (paras.isEmpty()) null else AudiobookChapterText(idx, ch.title.ifBlank { "Capítulo ${idx + 1}" }, paras)
                }
                AudiobookExtractionResult(
                    bookTitle = pkg.title.ifBlank { fallbackTitle },
                    chapters = chapters,
                    warningMessage = if (chapters.isEmpty()) "No se encontró texto legible en el EPUB." else null
                )
            }.getOrElse { err ->
                AudiobookExtractionResult(
                    bookTitle = fallbackTitle,
                    chapters = emptyList(),
                    warningMessage = err.message ?: "No se pudo leer el EPUB."
                )
            }

            format.isBookFormat -> runCatching {
                val doc = UniversalFormatHelper.extractBookDocument(file, file.name, format)
                val chapters = doc.chapters.mapIndexedNotNull { idx, ch ->
                    val paras = htmlToCleanParagraphs(ch.htmlBody)
                    if (paras.isEmpty()) null else AudiobookChapterText(idx, ch.title.ifBlank { "Capítulo ${idx + 1}" }, paras)
                }
                AudiobookExtractionResult(
                    bookTitle = doc.title.ifBlank { fallbackTitle },
                    chapters = chapters,
                    warningMessage = if (chapters.isEmpty()) "No se encontró texto legible en el documento." else null
                )
            }.getOrElse { err ->
                AudiobookExtractionResult(
                    bookTitle = fallbackTitle,
                    chapters = emptyList(),
                    warningMessage = err.message ?: "No se pudo extraer texto del documento."
                )
            }

            format == SupportedFormat.PDF -> {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                if (bytes == null) {
                    AudiobookExtractionResult(
                        bookTitle = fallbackTitle,
                        chapters = emptyList(),
                        warningMessage = "No se pudo leer el archivo PDF."
                    )
                } else {
                    extractFromPdfBytes(bytes, fallbackTitle)
                }
            }

            else -> AudiobookExtractionResult(
                bookTitle = fallbackTitle,
                chapters = emptyList(),
                warningMessage = "Formato no soportado para extracción de texto."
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
        return extractFromPdfBytes(bytes, item.title)
    }

    fun extractFromPdfBytes(bytes: ByteArray, title: String): AudiobookExtractionResult {
        val pdfText = String(bytes, Charsets.ISO_8859_1)
        val collectedBlocks = mutableListOf<String>()

        val streamRegex = Regex("""<<(.*?)>>\s*stream\r?\n(.*?)\r?\nendstream""", setOf(RegexOption.DOT_MATCHES_ALL))
        streamRegex.findAll(pdfText).forEach { match ->
            val dict = match.groupValues[1]
            val rawStreamBytes = match.groupValues[2].toByteArray(Charsets.ISO_8859_1)
            val contentBytes = if (dict.contains("/FlateDecode", ignoreCase = true) || dict.contains("/Fl", ignoreCase = false)) {
                inflateSafely(rawStreamBytes) ?: return@forEach
            } else {
                rawStreamBytes
            }
            val streamStr = String(contentBytes, Charsets.ISO_8859_1)
            if (streamStr.contains("BT") &&
                (streamStr.contains("Tj") || streamStr.contains("TJ") || streamStr.contains("'") || streamStr.contains("\""))
            ) {
                val extracted = extractTextOperatorsFromStream(streamStr)
                if (extracted.isNotBlank()) {
                    collectedBlocks.add(extracted)
                }
            }
        }

        val combined = collectedBlocks.joinToString("\n\n").trim()
        val rawParagraphs = combined
            .split(Regex("\\n\\s*\\n+"))
            .map { chunk ->
                chunk
                    .replace(Regex("-\\s*\\n\\s*"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
            .filter { it.length >= 2 && it.any { c -> c.isLetterOrDigit() } }

        if (rawParagraphs.isEmpty()) {
            return AudiobookExtractionResult(
                bookTitle = title,
                chapters = emptyList(),
                isScannedImageOnlyPdf = true,
                warningMessage = "Este PDF parece escaneado (solo imágenes) o usa fuentes/codificación no extraíble sin OCR."
            )
        }

        val chapters = rawParagraphs.chunked(24).mapIndexed { idx, chunk ->
            AudiobookChapterText(
                chapterIndex = idx,
                title = "Sección ${idx + 1}",
                paragraphs = chunk
            )
        }
        return AudiobookExtractionResult(bookTitle = title, chapters = chapters)
    }

    private fun inflateSafely(compressed: ByteArray): ByteArray? {
        return runCatching {
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                var guard = 0
                while (!inflater.finished() && guard < 4000) {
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
        // Match PDF text blocks / operators cleanly including Tj, TJ, ', ", Td, TD, T*, Tm
        val tokenRegex = Regex(
            """\[(.*?)\]\s*TJ|\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*(?:Tj|'|")|<([0-9A-Fa-f\s]+)>\s*(?:Tj|TJ)|([-+]?\d*\.?\d+)\s+([-+]?\d*\.?\d+)\s+(?:Td|TD)|T\*""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        tokenRegex.findAll(stream).forEach { m ->
            val arrayBody = m.groupValues[1]
            val litSingle = m.groupValues[2]
            val hexSingle = m.groupValues[3]
            val tyStr = m.groupValues[5]

            when {
                arrayBody.isNotEmpty() -> {
                    val innerRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)|<([0-9A-Fa-f\s]+)>|(-?\d+(?:\.\d+)?)""")
                    innerRegex.findAll(arrayBody).forEach { inner ->
                        val lit = inner.groupValues[1]
                        val hex = inner.groupValues[2]
                        val kern = inner.groupValues[3].toFloatOrNull()
                        when {
                            lit.isNotEmpty() -> sb.append(unescapePdfLiteral(lit))
                            hex.isNotEmpty() -> sb.append(decodePdfHexString(hex))
                            kern != null && kern <= -180f -> {
                                if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') {
                                    sb.append(' ')
                                }
                            }
                        }
                    }
                    if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') sb.append(' ')
                }

                litSingle.isNotEmpty() -> {
                    sb.append(unescapePdfLiteral(litSingle))
                    if (m.value.endsWith("'") || m.value.endsWith("\"")) {
                        sb.append('\n')
                    } else if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') {
                        sb.append(' ')
                    }
                }

                hexSingle.isNotEmpty() -> {
                    sb.append(decodePdfHexString(hexSingle))
                    if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') sb.append(' ')
                }

                tyStr.isNotEmpty() -> {
                    val ty = tyStr.toFloatOrNull() ?: 0f
                    if (kotlin.math.abs(ty) > 18f) {
                        sb.append("\n\n")
                    } else if (kotlin.math.abs(ty) > 4f) {
                        sb.append('\n')
                    }
                }

                m.value == "T*" -> sb.append('\n')
            }
        }
        return sb.toString()
    }

    private fun decodePdfHexString(hex: String): String {
        val clean = hex.filter { !it.isWhitespace() }
        if (clean.length < 2) return ""
        val even = if (clean.length % 2 == 1) "${clean}0" else clean
        val bytes = ByteArray(even.length / 2) { idx ->
            even.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        } else if (bytes.size >= 2 && bytes.count { it == 0.toByte() } >= bytes.size / 3) {
            String(bytes, Charsets.UTF_16BE)
        } else {
            decodeWinAnsiBytes(bytes)
        }
    }

    private fun unescapePdfLiteral(raw: String): String {
        val bytesOut = ByteArrayOutputStream(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                val next = raw[i + 1]
                when (next) {
                    'n' -> { bytesOut.write('\n'.code); i += 2 }
                    'r' -> { i += 2 }
                    't' -> { bytesOut.write(' '.code); i += 2 }
                    'b' -> { i += 2 }
                    'f' -> { bytesOut.write('\n'.code); i += 2 }
                    '(', ')', '\\' -> { bytesOut.write(next.code); i += 2 }
                    '\r' -> {
                        i += if (i + 2 < raw.length && raw[i + 2] == '\n') 3 else 2
                    }
                    '\n' -> { i += 2 }
                    in '0'..'7' -> {
                        var octLen = 1
                        while (octLen < 3 && i + 1 + octLen < raw.length && raw[i + 1 + octLen] in '0'..'7') {
                            octLen++
                        }
                        val octVal = raw.substring(i + 1, i + 1 + octLen).toIntOrNull(8) ?: 32
                        bytesOut.write(octVal and 0xFF)
                        i += 1 + octLen
                    }
                    else -> {
                        bytesOut.write(next.code and 0xFF)
                        i += 2
                    }
                }
            } else {
                bytesOut.write(ch.code and 0xFF)
                i++
            }
        }
        val arr = bytesOut.toByteArray()
        return if (arr.size >= 2 && arr[0] == 0xFE.toByte() && arr[1] == 0xFF.toByte()) {
            String(arr, 2, arr.size - 2, Charsets.UTF_16BE)
        } else {
            decodeWinAnsiBytes(arr)
        }
    }

    private fun decodeWinAnsiBytes(bytes: ByteArray): String {
        val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        return String(bytes, cp1252)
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
