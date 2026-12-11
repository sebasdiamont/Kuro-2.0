package com.example.data.web

import android.content.Context
import android.text.Html
import com.example.data.model.ExtractedNovelChapter
import com.example.data.model.MangaItem
import com.example.data.system.AdaptiveResourceManager
import com.example.data.system.KuroDiagnostics
import org.w3c.dom.Node
import org.xml.sax.InputSource
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.StringReader
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

data class EpubExtractedPackage(
    val title: String,
    val author: String,
    val summary: String,
    val coverBytes: ByteArray?,
    val chapters: List<ExtractedNovelChapter>
)

data class DocxGenerationBatchResult(
    val docxFiles: List<File>,
    val totalChapters: Int,
    val wasSplitBySizeLimit: Boolean,
    val coverBytes: ByteArray?,
    val title: String,
    val author: String,
    val summary: String
)

/**
 * Pure-Kotlin OOXML (.docx) <-> EPUB converter with structural chapter markers and fuzzy recovery.
 */
object DocxConverter {

    private const val MAX_SINGLE_DOCX_RAW_XML_BYTES = 7_800_000L
    const val GOOGLE_DOCS_SPLIT_WORD_THRESHOLD = 1_000_000L

    fun countWordsInText(text: String): Long {
        if (text.isBlank()) return 0L
        var count = 0L
        var inWord = false
        for (ch in text) {
            if (ch.isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
    }

    fun countWordsInDocxFile(file: File): Long = runCatching {
        if (!file.exists() || !file.isFile || file.length() < 128L) return 0L
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml") ?: return 0L
            val xml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
            extractParagraphsFromWordDocumentXml(xml).sumOf { countWordsInText(it) }
        }
    }.getOrDefault(0L)

    fun extractPackageFromEpubFile(epubFile: File): EpubExtractedPackage {
        if (!epubFile.exists() || !epubFile.isFile || epubFile.length() == 0L) {
            throw IOException("El archivo EPUB no existe o está vacío.")
        }
        return ZipFile(epubFile).use { zip ->
            val containerXml = zip.getEntry("META-INF/container.xml")?.let {
                zip.getInputStream(it).bufferedReader(Charsets.UTF_8).readText()
            }.orEmpty()
            val opfPath = Regex("""full-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(containerXml)?.groupValues?.getOrNull(1)
                ?: zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.endsWith(".opf", true) }?.name
                ?: throw IOException("Archivo OPF no encontrado dentro del EPUB.")

            val opfEntry = zip.getEntry(opfPath) ?: throw IOException("No se pudo abrir $opfPath en el EPUB.")
            val opfXml = zip.getInputStream(opfEntry).bufferedReader(Charsets.UTF_8).readText()
            val opfDir = opfPath.substringBeforeLast('/', "")

            fun resolveHref(href: String): String {
                val clean = href.substringBefore('#').trimStart('/')
                return if (opfDir.isBlank()) clean else "$opfDir/$clean"
            }

            val title = extractTagText(opfXml, "dc:title")
                ?: extractTagText(opfXml, "title")
                ?: epubFile.nameWithoutExtension
            val author = extractTagText(opfXml, "dc:creator")
                ?: extractTagText(opfXml, "creator")
                ?: "Autor desconocido"
            val summary = extractTagText(opfXml, "dc:description")
                ?: extractTagText(opfXml, "description")
                ?: ""

            val manifestMap = linkedMapOf<String, Pair<String, String>>() // id -> (href, mediaType)
            Regex("""<item\b([^>]+)/?>""", RegexOption.IGNORE_CASE).findAll(opfXml).forEach { m ->
                val attrs = m.groupValues[1]
                val id = extractAttr(attrs, "id") ?: return@forEach
                val href = extractAttr(attrs, "href") ?: return@forEach
                val media = extractAttr(attrs, "media-type").orEmpty()
                manifestMap[id] = resolveHref(href) to media
            }

            var coverBytes: ByteArray? = null
            val coverId = Regex("""<meta\b[^>]*name=["']cover["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(opfXml)?.groupValues?.getOrNull(1)
            val coverHref = coverId?.let { manifestMap[it]?.first }
                ?: manifestMap.values.firstOrNull { (href, media) ->
                    media.startsWith("image/") && href.contains("cover", true)
                }?.first
            if (!coverHref.isNullOrBlank()) {
                zip.getEntry(coverHref)?.let { entry ->
                    coverBytes = runCatching { zip.getInputStream(entry).readBytes() }.getOrNull()
                }
            }

            val spineHrefs = mutableListOf<String>()
            Regex("""<itemref\b([^>]+)/?>""", RegexOption.IGNORE_CASE).findAll(opfXml).forEach { m ->
                val idref = extractAttr(m.groupValues[1], "idref") ?: return@forEach
                val item = manifestMap[idref] ?: return@forEach
                if (item.second.contains("html", true) || item.first.endsWith("html", true) || item.first.endsWith(".htm", true)) {
                    spineHrefs.add(item.first)
                }
            }

            val fallbackHtmlEntries = if (spineHrefs.isEmpty()) {
                zip.entries().asSequence()
                    .filter { !it.isDirectory && (it.name.endsWith(".xhtml", true) || it.name.endsWith(".html", true)) }
                    .filter { !it.name.endsWith("nav.xhtml", true) && !it.name.endsWith("toc.xhtml", true) }
                    .map { it.name }
                    .sorted()
                    .toList()
            } else spineHrefs

            val chapters = mutableListOf<ExtractedNovelChapter>()
            fallbackHtmlEntries.forEachIndexed { idx, entryPath ->
                val entry = zip.getEntry(entryPath) ?: return@forEachIndexed
                val rawXhtml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                val baseName = entryPath.substringAfterLast('/').lowercase(Locale.ROOT)
                if (baseName == "nav.xhtml" || baseName == "toc.xhtml") return@forEachIndexed

                val chTitle = extractTagText(rawXhtml, "h1")
                    ?: extractTagText(rawXhtml, "h2")
                    ?: extractTagText(rawXhtml, "title")
                    ?: "Capítulo ${chapters.size + 1}"

                val bodyStart = rawXhtml.indexOf("<body", ignoreCase = true)
                val bodyClose = rawXhtml.lastIndexOf("</body>", ignoreCase = true)
                val bodyHtml = if (bodyStart >= 0) {
                    val gt = rawXhtml.indexOf('>', bodyStart)
                    if (gt >= 0 && bodyClose > gt) rawXhtml.substring(gt + 1, bodyClose) else rawXhtml
                } else rawXhtml

                val cleanedPlain = htmlBodyToParagraphs(bodyHtml).joinToString("\n\n")
                val words = cleanedPlain.split(Regex("\\s+")).count { it.isNotBlank() }
                if (words == 0) return@forEachIndexed

                val chNum = chapters.size + 1
                chapters.add(
                    ExtractedNovelChapter(
                        id = "epub_ch_${chNum}",
                        chapterNumber = chNum,
                        title = chTitle.trim().ifBlank { "Capítulo $chNum" },
                        htmlBody = WebTextStorage.plainTextToHtmlBody(cleanedPlain),
                        plainPreview = cleanedPlain.take(240),
                        wordCount = words,
                        selected = true
                    )
                )
            }

            if (chapters.isEmpty()) {
                throw IOException("El EPUB no contiene capítulos de texto legibles.")
            }

            EpubExtractedPackage(
                title = title,
                author = author,
                summary = summary,
                coverBytes = coverBytes,
                chapters = chapters
            )
        }
    }

    fun generateDocxBatchesFromChapters(
        outputDir: File,
        baseName: String,
        title: String,
        author: String,
        summary: String,
        coverBytes: ByteArray?,
        chapters: List<ExtractedNovelChapter>,
        maxRawXmlBytesPerDocx: Long = MAX_SINGLE_DOCX_RAW_XML_BYTES,
        allowSplitting: Boolean = true,
        splitOnlyIfWordsExceed: Long = 0L
    ): DocxGenerationBatchResult {
        val selected = chapters.filter { it.selected && it.htmlBody.isNotBlank() }
        if (selected.isEmpty()) {
            throw IllegalArgumentException("No hay capítulos con texto para convertir a DOCX.")
        }
        outputDir.mkdirs()

        val safeBase = baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(42).ifBlank { "kuro_novel" }
        val chapterParagraphBlocks = selected.mapIndexed { idx, ch ->
            val chNum = idx + 1
            val numStr = String.format(Locale.US, "%04d", chNum)
            val paragraphs = htmlBodyToParagraphs(ch.htmlBody)
            val xmlEstimate = (ch.title.length + paragraphs.sumOf { it.length * 2 + 120 } + 400).toLong()
            val words = if (ch.wordCount > 0) {
                ch.wordCount.toLong()
            } else {
                paragraphs.sumOf { countWordsInText(it) }
            }
            QuadChapterXml(chNum, numStr, ch.title.ifBlank { "Capítulo $chNum" }, paragraphs, xmlEstimate, words)
        }

        val totalWords = chapterParagraphBlocks.sumOf { it.wordCount }
        val chunks = mutableListOf<List<QuadChapterXml>>()

        when {
            // WordBridge never splits files regardless of word count or byte size
            !allowSplitting -> {
                chunks.add(chapterParagraphBlocks)
            }
            // Google Docs only splits when the document strictly exceeds splitOnlyIfWordsExceed (1,000,000 words)
            splitOnlyIfWordsExceed > 0L -> {
                if (totalWords <= splitOnlyIfWordsExceed) {
                    chunks.add(chapterParagraphBlocks)
                } else {
                    var currentChunk = mutableListOf<QuadChapterXml>()
                    var currentWords = 0L
                    for (ch in chapterParagraphBlocks) {
                        if (ch.wordCount > splitOnlyIfWordsExceed && ch.paragraphs.size > 1) {
                            if (currentChunk.isNotEmpty()) {
                                chunks.add(currentChunk)
                                currentChunk = mutableListOf()
                                currentWords = 0L
                            }
                            var sliceParas = mutableListOf<String>()
                            var sliceWords = 0L
                            for (p in ch.paragraphs) {
                                val pWords = countWordsInText(p)
                                if (sliceParas.isNotEmpty() && sliceWords + pWords > splitOnlyIfWordsExceed) {
                                    chunks.add(
                                        listOf(
                                            ch.copy(
                                                paragraphs = sliceParas,
                                                wordCount = sliceWords
                                            )
                                        )
                                    )
                                    sliceParas = mutableListOf()
                                    sliceWords = 0L
                                }
                                sliceParas.add(p)
                                sliceWords += pWords
                            }
                            if (sliceParas.isNotEmpty()) {
                                currentChunk.add(ch.copy(paragraphs = sliceParas, wordCount = sliceWords))
                                currentWords = sliceWords
                            }
                        } else {
                            if (currentChunk.isNotEmpty() && currentWords + ch.wordCount > splitOnlyIfWordsExceed) {
                                chunks.add(currentChunk)
                                currentChunk = mutableListOf()
                                currentWords = 0L
                            }
                            currentChunk.add(ch)
                            currentWords += ch.wordCount
                        }
                    }
                    if (currentChunk.isNotEmpty()) chunks.add(currentChunk)
                }
            }
            // Explicit raw-XML byte budget mode (used by direct callers / tests specifying maxRawXmlBytesPerDocx)
            else -> {
                var currentChunk = mutableListOf<QuadChapterXml>()
                var currentSize = 0L
                for (ch in chapterParagraphBlocks) {
                    if (currentChunk.isNotEmpty() && currentSize + ch.estimatedXmlBytes > maxRawXmlBytesPerDocx) {
                        chunks.add(currentChunk)
                        currentChunk = mutableListOf()
                        currentSize = 0L
                    }
                    currentChunk.add(ch)
                    currentSize += ch.estimatedXmlBytes
                }
                if (currentChunk.isNotEmpty()) chunks.add(currentChunk)
            }
        }

        val outFiles = chunks.mapIndexed { partIdx, chunk ->
            val fileName = if (chunks.size == 1) {
                "${safeBase}.docx"
            } else {
                String.format(Locale.US, "%s_part_%02d_of_%02d.docx", safeBase, partIdx + 1, chunks.size)
            }
            val dest = File(outputDir, fileName)
            AdaptiveResourceManager.writeFileAtomically(
                targetFile = dest,
                validateStaging = ::validateDocxFile
            ) { tmp ->
                writeChunkToDocx(tmp, chunk)
            }
            dest
        }

        KuroDiagnostics.record(
            operation = "docx_converter",
            stage = "EPUB_TO_DOCX",
            message = "Generados ${outFiles.size} DOCX para ${selected.size} capítulos ($totalWords palabras)"
        )
        return DocxGenerationBatchResult(
            docxFiles = outFiles,
            totalChapters = selected.size,
            wasSplitBySizeLimit = chunks.size > 1,
            coverBytes = coverBytes,
            title = title,
            author = author,
            summary = summary
        )
    }

    fun generateDocxBatchesFromEpub(
        context: Context,
        epubFile: File,
        workDir: File,
        maxRawXmlBytesPerDocx: Long = MAX_SINGLE_DOCX_RAW_XML_BYTES,
        allowSplitting: Boolean = true,
        splitOnlyIfWordsExceed: Long = 0L
    ): DocxGenerationBatchResult {
        val pkg = extractPackageFromEpubFile(epubFile)
        return generateDocxBatchesFromChapters(
            outputDir = workDir,
            baseName = epubFile.nameWithoutExtension,
            title = pkg.title,
            author = pkg.author,
            summary = pkg.summary,
            coverBytes = pkg.coverBytes,
            chapters = pkg.chapters,
            maxRawXmlBytesPerDocx = maxRawXmlBytesPerDocx,
            allowSplitting = allowSplitting,
            splitOnlyIfWordsExceed = splitOnlyIfWordsExceed
        )
    }

    fun validateDocxFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 256L) return false
        ZipFile(file).use { zip ->
            val ct = zip.getEntry("[Content_Types].xml") != null
            val docEntry = zip.getEntry("word/document.xml") ?: return false
            val xml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
            ct && xml.contains("<w:document") && xml.contains("<w:body")
        }
    }.getOrDefault(false)

    fun parseTranslatedDocxFilesToChapters(
        docxFiles: List<File>,
        expectedChapterCount: Int = 0
    ): List<ExtractedNovelChapter> {
        if (docxFiles.isEmpty()) throw IllegalArgumentException("No se recibieron archivos DOCX para reconstruir.")

        val allLines = mutableListOf<String>()
        docxFiles.forEach { file ->
            if (!validateDocxFile(file)) {
                throw IOException("El DOCX descargado está dañado o es inválido: ${file.name}")
            }
            ZipFile(file).use { zip ->
                val docEntry = zip.getEntry("word/document.xml") ?: throw IOException("Falta word/document.xml en ${file.name}")
                val xml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
                allLines.addAll(extractParagraphsFromWordDocumentXml(xml))
            }
        }

        // Primary structural parsing with fuzzy tolerance for spaces inside markers
        val startRegex = Regex("""\[\s*\[\s*\[\s*KCH[_\s-]*(\d+)[_\s-]*S\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("""\[\s*\[\s*\[\s*KT[_\s-]*(\d+)\s*\]\s*\]\s*\]\s*(.*)""", RegexOption.IGNORE_CASE)
        val bodyRegex = Regex("""\[\s*\[\s*\[\s*KB[_\s-]*(\d+)\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)
        val endRegex = Regex("""\[\s*\[\s*\[\s*KCH[_\s-]*(\d+)[_\s-]*E\s*\]\s*\]\s*\]""", RegexOption.IGNORE_CASE)

        val chapters = mutableListOf<ExtractedNovelChapter>()
        var activeChNum = -1
        var activeTitle = ""
        var inBody = false
        val bodyParagraphs = mutableListOf<String>()

        fun flushActiveChapter() {
            if (activeChNum <= 0 && bodyParagraphs.isEmpty()) return
            val plain = bodyParagraphs.joinToString("\n\n").trim()
            val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
            if (words > 0) {
                val chNum = if (activeChNum > 0) activeChNum else chapters.size + 1
                chapters.add(
                    ExtractedNovelChapter(
                        id = "tr_docx_$chNum",
                        chapterNumber = chapters.size + 1,
                        title = activeTitle.trim().ifBlank { "Capítulo $chNum" },
                        htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                        plainPreview = plain.take(240),
                        wordCount = words,
                        selected = true
                    )
                )
            }
            activeChNum = -1
            activeTitle = ""
            inBody = false
            bodyParagraphs.clear()
        }

        for (rawLine in allLines) {
            val line = rawLine.trim()
            if (line.isBlank()) continue

            val sm = startRegex.find(line)
            if (sm != null) {
                flushActiveChapter()
                activeChNum = sm.groupValues[1].toIntOrNull() ?: (chapters.size + 1)
                inBody = false
                continue
            }
            val tm = titleRegex.find(line)
            if (tm != null) {
                if (activeChNum <= 0) activeChNum = tm.groupValues[1].toIntOrNull() ?: (chapters.size + 1)
                activeTitle = tm.groupValues[2].trim()
                continue
            }
            val bm = bodyRegex.find(line)
            if (bm != null) {
                if (activeChNum <= 0) activeChNum = bm.groupValues[1].toIntOrNull() ?: (chapters.size + 1)
                inBody = true
                continue
            }
            val em = endRegex.find(line)
            if (em != null) {
                flushActiveChapter()
                continue
            }

            if (activeChNum > 0) {
                if (!inBody && activeTitle.isBlank() && line.length < 160) {
                    activeTitle = line
                } else {
                    inBody = true
                    bodyParagraphs.add(line)
                }
            }
        }
        flushActiveChapter()

        if (chapters.isNotEmpty()) {
            return chapters.sortedBy { it.chapterNumber }.mapIndexed { idx, ch ->
                ch.copy(chapterNumber = idx + 1)
            }
        }

        // Secondary recovery when translator altered/stripped brackets entirely: split on chapter headings
        val headingRegex = Regex("""^(Cap[íi]tulo|Chapter|Parte|Part|Pr[óo]logo|Prologue|Ep[íi]logo|Epilogue)\b.*""", RegexOption.IGNORE_CASE)
        val recovered = mutableListOf<ExtractedNovelChapter>()
        var curHeading = "Capítulo 1"
        val curParas = mutableListOf<String>()
        for (rawLine in allLines) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            val cleanMarkerResidue = line
                .replace(Regex("""\[{1,3}K(?:CH|T|B)[_\s-]*\d+[_\s-]*(?:S|E)?\]{1,3}""", RegexOption.IGNORE_CASE), "")
                .trim()
            if (cleanMarkerResidue.isBlank()) continue

            if (headingRegex.matches(cleanMarkerResidue) && cleanMarkerResidue.length < 140 && curParas.isNotEmpty()) {
                val plain = curParas.joinToString("\n\n")
                val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
                if (words > 0) {
                    val idx = recovered.size + 1
                    recovered.add(
                        ExtractedNovelChapter(
                            id = "tr_rec_$idx",
                            chapterNumber = idx,
                            title = curHeading,
                            htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                            plainPreview = plain.take(240),
                            wordCount = words,
                            selected = true
                        )
                    )
                }
                curParas.clear()
                curHeading = cleanMarkerResidue
            } else if (headingRegex.matches(cleanMarkerResidue) && curParas.isEmpty() && cleanMarkerResidue.length < 140) {
                curHeading = cleanMarkerResidue
            } else {
                curParas.add(cleanMarkerResidue)
            }
        }
        if (curParas.isNotEmpty()) {
            val plain = curParas.joinToString("\n\n")
            val words = plain.split(Regex("\\s+")).count { it.isNotBlank() }
            if (words > 0) {
                val idx = recovered.size + 1
                recovered.add(
                    ExtractedNovelChapter(
                        id = "tr_rec_$idx",
                        chapterNumber = idx,
                        title = curHeading,
                        htmlBody = WebTextStorage.plainTextToHtmlBody(plain),
                        plainPreview = plain.take(240),
                        wordCount = words,
                        selected = true
                    )
                )
            }
        }

        if (recovered.isEmpty()) {
            throw IOException(
                "No se pudieron recuperar capítulos válidos desde el DOCX traducido" +
                    if (expectedChapterCount > 0) " (se esperaban $expectedChapterCount capítulos)." else "."
            )
        }
        return recovered
    }

    suspend fun rebuildTranslatedEpubFromDocx(
        context: Context,
        docxFiles: List<File>,
        title: String,
        author: String,
        summary: String,
        sourceUrl: String,
        seriesId: String?,
        targetLang: String,
        originalCoverBytes: ByteArray? = null,
        expectedChapterCount: Int = 0
    ): MangaItem {
        val chapters = parseTranslatedDocxFilesToChapters(docxFiles, expectedChapterCount)
        val langLabel = targetLang.uppercase(Locale.ROOT)
        val cleanTitle = if (title.contains("[$langLabel]", ignoreCase = true)) {
            title
        } else {
            "$title [$langLabel]"
        }
        val created = EpubBuilder.createNovelEpubMangaItem(
            context = context,
            title = cleanTitle,
            author = author.ifBlank { "Autor desconocido" },
            summary = summary.ifBlank { "Traducido ($langLabel) vía flujo automático desde $sourceUrl" },
            sourceUrl = sourceUrl,
            seriesId = seriesId,
            chapters = chapters
        )
        // Preserve original cover bytes when provided
        if (originalCoverBytes != null && originalCoverBytes.isNotEmpty() && created.coverPath.isNotBlank()) {
            runCatching {
                File(created.coverPath).writeBytes(originalCoverBytes)
            }
        }
        return created
    }

    private data class QuadChapterXml(
        val chapterNumber: Int,
        val numStr: String,
        val title: String,
        val paragraphs: List<String>,
        val estimatedXmlBytes: Long,
        val wordCount: Long
    )

    private fun writeChunkToDocx(destFile: File, chapters: List<QuadChapterXml>) {
        ZipOutputStream(FileOutputStream(destFile)).use { zos ->
            writeZipText(
                zos,
                "[Content_Types].xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
                """.trimIndent()
            )
            writeZipText(
                zos,
                "_rels/.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
                """.trimIndent()
            )

            val docXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append('\n')
                append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
                append("<w:body>")
                chapters.forEach { ch ->
                    appendParagraph(this, "[[[KCH_${ch.numStr}_S]]]", isHeading = false)
                    appendParagraph(this, "[[[KT_${ch.numStr}]]] ${ch.title}", isHeading = true)
                    appendParagraph(this, "[[[KB_${ch.numStr}]]]", isHeading = false)
                    ch.paragraphs.forEach { p ->
                        if (p.isNotBlank()) appendParagraph(this, p, isHeading = false)
                    }
                    appendParagraph(this, "[[[KCH_${ch.numStr}_E]]]", isHeading = false)
                }
                append("<w:sectPr/>")
                append("</w:body></w:document>")
            }
            writeZipText(zos, "word/document.xml", docXml)
        }
    }

    private fun appendParagraph(sb: StringBuilder, text: String, isHeading: Boolean) {
        val sanitized = sanitizeXmlChars(text)
        sb.append("<w:p>")
        if (isHeading) {
            sb.append("<w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>")
        }
        sb.append("<w:r><w:t xml:space=\"preserve\">")
        sb.append(escapeXml(sanitized))
        sb.append("</w:t></w:r></w:p>")
    }

    private fun extractParagraphsFromWordDocumentXml(xml: String): List<String> {
        val pullParsed = runCatching {
            val out = mutableListOf<String>()
            val factory = XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var event = parser.eventType
            var inParagraph = false
            var inText = false
            val paraBuf = StringBuilder()

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val local = parser.name.substringAfter(':')
                        when (local) {
                            "p" -> {
                                inParagraph = true
                                paraBuf.clear()
                            }
                            "t", "delText" -> if (inParagraph) inText = true
                            "br", "cr" -> if (inParagraph) paraBuf.append('\n')
                            "tab" -> if (inParagraph) paraBuf.append('\t')
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inParagraph && inText) {
                            paraBuf.append(parser.text)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val local = parser.name.substringAfter(':')
                        when (local) {
                            "t", "delText" -> inText = false
                            "p" -> {
                                if (inParagraph) {
                                    val text = paraBuf.toString().trim()
                                    if (text.isNotEmpty()) out.add(text)
                                    inParagraph = false
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
            out
        }.getOrNull()
        if (pullParsed != null) return pullParsed

        // Standard JDK DOM parser fallback (runs identically on Android and plain JVM unit tests)
        val out = mutableListOf<String>()
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val bodyNodes = doc.documentElement

        fun collectParagraphText(node: Node, buf: StringBuilder) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                val local = (child.localName ?: child.nodeName).substringAfter(':')
                when (child.nodeType) {
                    Node.ELEMENT_NODE -> when (local) {
                        "t", "delText" -> buf.append(child.textContent ?: "")
                        "br", "cr" -> buf.append('\n')
                        "tab" -> buf.append('\t')
                        else -> collectParagraphText(child, buf)
                    }
                }
            }
        }

        fun walkForParagraphs(node: Node) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    val local = (child.localName ?: child.nodeName).substringAfter(':')
                    if (local == "p") {
                        val buf = StringBuilder()
                        collectParagraphText(child, buf)
                        val text = buf.toString().trim()
                        if (text.isNotEmpty()) out.add(text)
                    } else {
                        walkForParagraphs(child)
                    }
                }
            }
        }
        walkForParagraphs(bodyNodes)
        return out
    }

    private fun htmlBodyToParagraphs(html: String): List<String> {
        val norm = html
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(p|div|h1|h2|h3|h4|li|blockquote)>""", RegexOption.IGNORE_CASE), "\n\n")
        val plain = safeHtmlToPlainText(norm)
        return plain.split(Regex("\\n\\s*\\n+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    private fun writeZipText(zos: ZipOutputStream, path: String, content: String) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun extractTagText(xml: String, tagName: String): String? {
        val m = Regex("""<$tagName\b[^>]*>(.*?)</$tagName>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(xml)?.groupValues?.getOrNull(1) ?: return null
        return safeHtmlToPlainText(m).trim().takeIf { it.isNotBlank() }
    }

    private fun safeHtmlToPlainText(raw: String): String {
        val androidResult = try {
            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY)?.toString()
        } catch (_: Throwable) {
            null
        }
        if (androidResult != null) return androidResult

        // Pure-Kotlin fallback for JVM unit tests
        val stripped = raw
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
        return Regex("""&#(\d+);""").replace(stripped) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp > 0) cp.toChar().toString() else ""
        }
    }

    private fun extractAttr(attrs: String, attrName: String): String? {
        return Regex("""\b$attrName\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(attrs)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun sanitizeXmlChars(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (code == 0x9 || code == 0xA || code == 0xD || code in 0x20..0xD7FF || code in 0xE000..0xFFFD) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
